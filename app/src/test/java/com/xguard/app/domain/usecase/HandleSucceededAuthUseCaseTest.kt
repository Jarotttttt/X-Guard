package com.xguard.app.domain.usecase

import com.xguard.app.core.common.Clock
import com.xguard.app.core.common.DataError
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandleSucceededAuthUseCaseTest {

    @Test
    fun `marks session events unlocked and clears session when sessionFailedAttempts gt 0`() = runTest {
        val operationLog = mutableListOf<String>()
        val settingsRepo = FakeSettingsRepository(
            initialSettings = SecuritySettings(
                protectionEnabled = true,
                sessionFailedAttempts = 3,
                sessionStartedAt = 1_000L,
                lastAuthSuccessAt = 500L,
            ),
            operationLog = operationLog,
        )
        val intrusionRepo = FakeIntrusionRepository(operationLog = operationLog)
        val useCase = HandleSucceededAuthUseCase(
            settingsRepository = settingsRepo,
            intrusionRepository = intrusionRepo,
            clock = FakeClock(5_000L),
        )

        val result = useCase()

        assertTrue(result.isSuccess)
        assertEquals(
            listOf(
                "markSessionEventsUnlocked(1000, 5000)",
                "clearFailedSession(5000)",
            ),
            operationLog,
        )
        assertEquals(listOf(1_000L to 5_000L), intrusionRepo.markUnlockedCalls)
        assertEquals(listOf(5_000L), settingsRepo.clearCalls)
        assertEquals(0, settingsRepo.current.sessionFailedAttempts)
        assertNull(settingsRepo.current.sessionStartedAt)
        assertEquals(5_000L, settingsRepo.current.lastAuthSuccessAt)
    }

    @Test
    fun `does not call markSessionEventsUnlocked on everyday unlock when sessionFailedAttempts == 0`() = runTest {
        val settingsRepo = FakeSettingsRepository(
            initialSettings = SecuritySettings(
                protectionEnabled = true,
                sessionFailedAttempts = 0,
                sessionStartedAt = null,
                lastAuthSuccessAt = 500L,
            ),
        )
        val intrusionRepo = FakeIntrusionRepository()
        val useCase = HandleSucceededAuthUseCase(
            settingsRepository = settingsRepo,
            intrusionRepository = intrusionRepo,
            clock = FakeClock(9_000L),
        )

        val result = useCase()

        assertTrue(result.isSuccess)
        assertTrue(intrusionRepo.markUnlockedCalls.isEmpty())
        assertEquals(listOf(9_000L), settingsRepo.clearCalls)
        assertEquals(0, settingsRepo.current.sessionFailedAttempts)
        assertNull(settingsRepo.current.sessionStartedAt)
        assertEquals(9_000L, settingsRepo.current.lastAuthSuccessAt)
    }

    @Test
    fun `does not call markSessionEventsUnlocked when sessionStartedAt is null and still clears session`() = runTest {
        val settingsRepo = FakeSettingsRepository(
            initialSettings = SecuritySettings(
                protectionEnabled = true,
                sessionFailedAttempts = 2,
                sessionStartedAt = null,
            ),
        )
        val intrusionRepo = FakeIntrusionRepository()
        val useCase = HandleSucceededAuthUseCase(
            settingsRepository = settingsRepo,
            intrusionRepository = intrusionRepo,
            clock = FakeClock(7_000L),
        )

        val result = useCase()

        assertTrue(result.isSuccess)
        assertTrue(intrusionRepo.markUnlockedCalls.isEmpty())
        assertEquals(listOf(7_000L), settingsRepo.clearCalls)
        assertEquals(0, settingsRepo.current.sessionFailedAttempts)
    }

    @Test
    fun `does not clear session when markSessionEventsUnlocked fails and rethrows CancellationException`() = runTest {
        val dbError = DataError.Local(message = "Room update failed")
        val settingsRepo = FakeSettingsRepository(
            initialSettings = SecuritySettings(
                protectionEnabled = true,
                sessionFailedAttempts = 3,
                sessionStartedAt = 1_000L,
            ),
        )
        val intrusionRepo = FakeIntrusionRepository(
            markUnlockedResult = Result.failure(dbError),
        )
        val failingUseCase = HandleSucceededAuthUseCase(
            settingsRepository = settingsRepo,
            intrusionRepository = intrusionRepo,
            clock = FakeClock(5_000L),
        )

        val failedResult = failingUseCase()
        assertTrue(failedResult.isFailure)
        assertEquals(dbError, failedResult.exceptionOrNull())
        assertTrue(settingsRepo.clearCalls.isEmpty())
        assertEquals(3, settingsRepo.current.sessionFailedAttempts)
        assertEquals(1_000L, settingsRepo.current.sessionStartedAt)

        val cancellingUseCase = HandleSucceededAuthUseCase(
            settingsRepository = FakeSettingsRepository(
                onGetCurrentSettings = { throw CancellationException("cancelled") },
            ),
            intrusionRepository = FakeIntrusionRepository(),
            clock = FakeClock(5_000L),
        )
        var rethrown = false
        try {
            cancellingUseCase()
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
    }

    private class FakeClock(var now: Long) : Clock {
        override fun nowMillis(): Long = now
    }

    private class FakeSettingsRepository(
        initialSettings: SecuritySettings = SecuritySettings(),
        private val operationLog: MutableList<String>? = null,
        private val onGetCurrentSettings: (suspend () -> Result<SecuritySettings>)? = null,
    ) : SettingsRepository {
        var current: SecuritySettings = initialSettings
            private set
        val clearCalls = mutableListOf<Long>()
        private val state = MutableStateFlow(initialSettings)

        override val settings: Flow<SecuritySettings> = state

        override suspend fun getCurrentSettings(): Result<SecuritySettings> =
            onGetCurrentSettings?.invoke() ?: Result.success(current)

        override suspend fun setOnboardingCompleted(completed: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun setProtectionEnabled(enabled: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun setAttemptThreshold(threshold: Int): Result<Unit> = Result.success(Unit)
        override suspend fun setAlarmEnabled(enabled: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun updateAlarmSound(soundUri: String?): Result<Int> = Result.success(1)
        override suspend fun setRetentionDays(days: Int): Result<Unit> = Result.success(Unit)
        override suspend fun setLocationEnabled(enabled: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun setCameraEnabled(enabled: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun setTelegramEnabled(enabled: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun setTelegramConfig(botToken: String?, chatId: String?): Result<Unit> =
            Result.success(Unit)
        override suspend fun recordSessionFailedAttempt(attemptCount: Int, timestamp: Long): Result<Unit> =
            Result.success(Unit)

        override suspend fun clearFailedSession(succeededAt: Long): Result<Unit> {
            operationLog?.add("clearFailedSession($succeededAt)")
            clearCalls.add(succeededAt)
            current = current.copy(
                sessionFailedAttempts = 0,
                sessionStartedAt = null,
                lastAuthSuccessAt = succeededAt,
            )
            state.value = current
            return Result.success(Unit)
        }

        override suspend fun resetAll(): Result<Unit> = Result.success(Unit)
    }

    private class FakeIntrusionRepository(
        private val operationLog: MutableList<String>? = null,
        private val markUnlockedResult: Result<Unit> = Result.success(Unit),
    ) : IntrusionRepository {
        val markUnlockedCalls = mutableListOf<Pair<Long, Long>>()

        override fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>> =
            MutableStateFlow(emptyList())

        override fun observeEventCount(): Flow<Int> = MutableStateFlow(0)
        override fun observeLatestEvent(): Flow<IntrusionEvent?> = MutableStateFlow(null)
        override fun observeEventById(id: String): Flow<IntrusionEvent?> = MutableStateFlow(null)
        override suspend fun insertEvent(event: IntrusionEvent): Result<Unit> = Result.success(Unit)
        override suspend fun updateAlarmStatus(id: String, alarmStatus: AlarmStatus): Result<Unit> = Result.success(Unit)
        override suspend fun updateLocation(
            id: String,
            latitude: Double?,
            longitude: Double?,
            accuracy: Float?,
            locationTimestamp: Long?,
            locationSource: String?,
        ): Result<Unit> = Result.success(Unit)
        override suspend fun updateTelegramStatus(
            id: String,
            status: com.xguard.app.domain.model.TelegramAlertStatus,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun updatePhoto(
            id: String,
            photoPath: String?,
            photoStatus: PhotoStatus,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun insertEvidenceFile(evidenceFile: EvidenceFile): Result<Unit> =
            Result.success(Unit)

        override suspend fun markSessionEventsUnlocked(sinceTimestamp: Long, unlockedAt: Long): Result<Unit> {
            operationLog?.add("markSessionEventsUnlocked($sinceTimestamp, $unlockedAt)")
            markUnlockedCalls.add(sinceTimestamp to unlockedAt)
            return markUnlockedResult
        }

        override suspend fun getEvidenceFilesForEvent(eventId: String): Result<List<EvidenceFile>> =
            Result.success(emptyList())

        override suspend fun deleteEvent(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int> = Result.success(0)
        override suspend fun deleteAllEvents(): Result<Unit> = Result.success(Unit)
    }
}
