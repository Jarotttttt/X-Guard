package com.xguard.app.domain.usecase

import android.content.Intent
import app.cash.turbine.test
import com.xguard.app.core.common.Clock
import com.xguard.app.core.common.DataError
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.DateFilter
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.service.admin.DeviceAdminController
import com.xguard.app.service.alarm.SecurityAlarmService
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteAndRetentionUseCasesTest {

    @Test
    fun `GetHistoryUseCase resolves filter range and delegates to observeEventsBetween`() = runTest {
        val jakartaZone = ZoneId.of("Asia/Jakarta")
        val now = Instant.parse("2026-12-07T10:00:00Z").toEpochMilli()
        val resolver = DateFilterRangeResolver(clock = FakeClock(now), zoneId = jakartaZone)
        val intrusionRepo = FakeIntrusionRepository(
            initialEvents = listOf(
                createEvent(id = "e-old", timestamp = Instant.parse("2026-12-01T10:00:00Z").toEpochMilli()),
                createEvent(id = "e-today", timestamp = Instant.parse("2026-12-07T08:00:00Z").toEpochMilli()),
            ),
        )
        val useCase = GetHistoryUseCase(
            intrusionRepository = intrusionRepo,
            rangeResolver = resolver,
        )

        useCase(DateFilter.All).test {
            assertEquals(listOf("e-today", "e-old"), awaitItem().map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(null to null, intrusionRepo.observedRanges.last())

        val expectedTodayRange = resolver.resolve(DateFilter.Today)
        useCase(DateFilter.Today).test {
            assertEquals(listOf("e-today"), awaitItem().map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(
            expectedTodayRange.startMillis to expectedTodayRange.endMillis,
            intrusionRepo.observedRanges.last(),
        )
    }

    @Test
    fun `DeleteEventUseCase delegates to intrusionRepository deleteEvent and propagates errors`() = runTest {
        val intrusionRepo = FakeIntrusionRepository(
            initialEvents = listOf(createEvent(id = "evt-1", timestamp = 1_000L)),
        )
        val useCase = DeleteEventUseCase(intrusionRepo)

        val result = useCase("evt-1")

        assertTrue(result.isSuccess)
        assertEquals(listOf("evt-1"), intrusionRepo.deletedEventIds)
        assertTrue(intrusionRepo.storedEvents.isEmpty())

        val dbError = DataError.Local(message = "delete failed")
        val failingUseCase = DeleteEventUseCase(
            FakeIntrusionRepository(deleteEventResult = Result.failure(dbError)),
        )
        val failedResult = failingUseCase("evt-2")
        assertTrue(failedResult.isFailure)
        assertEquals(dbError, failedResult.exceptionOrNull())

        val cancellingUseCase = DeleteEventUseCase(
            FakeIntrusionRepository(onDeleteEvent = { throw CancellationException("cancelled") }),
        )
        var rethrown = false
        try {
            cancellingUseCase("evt-3")
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
    }

    @Test
    fun `DeleteAllDataUseCase clears events resets settings cancels alarms and removes active admin in order`() =
        runTest {
            val operationLog = mutableListOf<String>()
            val intrusionRepo = FakeIntrusionRepository(
                initialEvents = listOf(
                    createEvent(id = "e1", timestamp = 1_000L),
                    createEvent(id = "e2", timestamp = 2_000L),
                ),
                operationLog = operationLog,
            )
            val settingsRepo = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    onboardingCompleted = true,
                    protectionEnabled = true,
                    attemptThreshold = 5,
                    retentionDays = 90,
                ),
                operationLog = operationLog,
            )
            val alarmService = FakeSecurityAlarmService(operationLog = operationLog)
            val adminController = FakeDeviceAdminController(
                adminActive = true,
                operationLog = operationLog,
            )
            val useCase = DeleteAllDataUseCase(
                intrusionRepository = intrusionRepo,
                settingsRepository = settingsRepo,
                securityAlarmService = alarmService,
                deviceAdminController = adminController,
            )

            val result = useCase()

            assertTrue(result.isSuccess)
            assertEquals(
                listOf(
                    "deleteAllEvents",
                    "resetAll",
                    "cancelAllAlarms",
                    "removeActiveAdmin",
                ),
                operationLog,
            )
            assertTrue(intrusionRepo.storedEvents.isEmpty())
            assertEquals(SecuritySettings(), settingsRepo.current)
            assertEquals(1, alarmService.cancelAllCalls)
            assertEquals(1, adminController.removeActiveAdminCalls)
            assertFalse(adminController.adminActive)
        }

    @Test
    fun `DeleteAllDataUseCase succeeds when admin is inactive and propagates repository failures`() = runTest {
        val operationLog = mutableListOf<String>()
        val inactiveAdminUseCase = DeleteAllDataUseCase(
            intrusionRepository = FakeIntrusionRepository(operationLog = operationLog),
            settingsRepository = FakeSettingsRepository(operationLog = operationLog),
            securityAlarmService = FakeSecurityAlarmService(operationLog = operationLog),
            deviceAdminController = FakeDeviceAdminController(
                adminActive = false,
                operationLog = operationLog,
            ),
        )
        assertTrue(inactiveAdminUseCase().isSuccess)
        assertEquals(
            listOf("deleteAllEvents", "resetAll", "cancelAllAlarms", "removeActiveAdmin"),
            operationLog,
        )

        val deleteEventsError = DataError.Local(message = "Evidence clear failed")
        val settingsRepoAfterDbError = FakeSettingsRepository()
        val alarmAfterDbError = FakeSecurityAlarmService()
        val adminAfterDbError = FakeDeviceAdminController(adminActive = true)
        val failingEventsUseCase = DeleteAllDataUseCase(
            intrusionRepository = FakeIntrusionRepository(deleteAllResult = Result.failure(deleteEventsError)),
            settingsRepository = settingsRepoAfterDbError,
            securityAlarmService = alarmAfterDbError,
            deviceAdminController = adminAfterDbError,
        )

        val eventsFailResult = failingEventsUseCase()
        assertTrue(eventsFailResult.isFailure)
        assertEquals(deleteEventsError, eventsFailResult.exceptionOrNull())
        assertEquals(0, settingsRepoAfterDbError.resetCalls)
        assertEquals(0, alarmAfterDbError.cancelAllCalls)
        assertEquals(0, adminAfterDbError.removeActiveAdminCalls)

        val resetError = DataError.Local(message = "DataStore write failed")
        val alarmAfterResetError = FakeSecurityAlarmService()
        val adminAfterResetError = FakeDeviceAdminController(adminActive = true)
        val failingResetUseCase = DeleteAllDataUseCase(
            intrusionRepository = FakeIntrusionRepository(),
            settingsRepository = FakeSettingsRepository(resetAllResult = Result.failure(resetError)),
            securityAlarmService = alarmAfterResetError,
            deviceAdminController = adminAfterResetError,
        )

        val resetFailResult = failingResetUseCase()
        assertTrue(resetFailResult.isFailure)
        assertEquals(resetError, resetFailResult.exceptionOrNull())
        assertEquals(0, alarmAfterResetError.cancelAllCalls)
        assertEquals(0, adminAfterResetError.removeActiveAdminCalls)
    }

    @Test
    fun `DeleteAllDataUseCase rethrows CancellationException without wrapping`() = runTest {
        val useCase = DeleteAllDataUseCase(
            intrusionRepository = FakeIntrusionRepository(
                onDeleteAllEvents = { throw CancellationException("cancelled") },
            ),
            settingsRepository = FakeSettingsRepository(),
            securityAlarmService = FakeSecurityAlarmService(),
            deviceAdminController = FakeDeviceAdminController(),
        )

        var rethrown = false
        try {
            useCase()
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
    }

    @Test
    fun `RunRetentionCleanupUseCase deletes events strictly before cutoff and preserves boundary and newer events`() =
        runTest {
            val now = 1_800_000_000_000L
            val retentionDays = 7
            val expectedCutoff = now - retentionDays.toLong() * 86_400_000L
            val intrusionRepo = FakeIntrusionRepository(
                initialEvents = listOf(
                    createEvent(id = "expired", timestamp = expectedCutoff - 1L),
                    createEvent(id = "boundary", timestamp = expectedCutoff),
                    createEvent(id = "recent", timestamp = expectedCutoff + 5_000L),
                ),
            )
            val useCase = RunRetentionCleanupUseCase(
                settingsRepository = FakeSettingsRepository(
                    initialSettings = SecuritySettings(retentionDays = retentionDays),
                ),
                intrusionRepository = intrusionRepo,
                clock = FakeClock(now),
            )

            val result = useCase()

            assertTrue(result.isSuccess)
            assertEquals(1, result.getOrNull())
            assertEquals(listOf(expectedCutoff), intrusionRepo.expiredCutoffCalls)
            assertEquals(setOf("boundary", "recent"), intrusionRepo.storedEvents.keys)
        }

    @Test
    fun `RunRetentionCleanupUseCase handles 90 day retention without overflow and propagates failures`() = runTest {
        val now = 1_800_000_000_000L
        val expected90DayCutoff = now - 90L * 86_400_000L
        val intrusionRepo = FakeIntrusionRepository(
            initialEvents = listOf(
                createEvent(id = "expired-90", timestamp = expected90DayCutoff - 10L),
                createEvent(id = "kept-90", timestamp = expected90DayCutoff),
            ),
        )
        val useCase90 = RunRetentionCleanupUseCase(
            settingsRepository = FakeSettingsRepository(
                initialSettings = SecuritySettings(retentionDays = 90),
            ),
            intrusionRepository = intrusionRepo,
            clock = FakeClock(now),
        )

        val result90 = useCase90()
        assertTrue(result90.isSuccess)
        assertEquals(1, result90.getOrNull())
        assertEquals(expected90DayCutoff, intrusionRepo.expiredCutoffCalls.single())
        assertEquals(setOf("kept-90"), intrusionRepo.storedEvents.keys)

        val settingsError = DataError.Local(message = "settings failure")
        val failingSettingsUseCase = RunRetentionCleanupUseCase(
            settingsRepository = FakeSettingsRepository(
                getCurrentSettingsResult = Result.failure(settingsError),
            ),
            intrusionRepository = FakeIntrusionRepository(),
            clock = FakeClock(now),
        )
        val failedSettingsResult = failingSettingsUseCase()
        assertTrue(failedSettingsResult.isFailure)
        assertEquals(settingsError, failedSettingsResult.exceptionOrNull())

        val dbError = DataError.Local(message = "cleanup failure")
        val failingCleanupUseCase = RunRetentionCleanupUseCase(
            settingsRepository = FakeSettingsRepository(),
            intrusionRepository = FakeIntrusionRepository(deleteExpiredResult = Result.failure(dbError)),
            clock = FakeClock(now),
        )
        val failedCleanupResult = failingCleanupUseCase()
        assertTrue(failedCleanupResult.isFailure)
        assertEquals(dbError, failedCleanupResult.exceptionOrNull())

        val cancellingUseCase = RunRetentionCleanupUseCase(
            settingsRepository = FakeSettingsRepository(
                onGetCurrentSettings = { throw CancellationException("cancelled") },
            ),
            intrusionRepository = FakeIntrusionRepository(),
            clock = FakeClock(now),
        )
        var rethrown = false
        try {
            cancellingUseCase()
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
    }

    private fun createEvent(id: String, timestamp: Long): IntrusionEvent = IntrusionEvent(
        id = id,
        timestamp = timestamp,
        failedAttempts = 3,
        alarmStatus = AlarmStatus.TRIGGERED,
        photoStatus = PhotoStatus.NOT_ENABLED,
        telegramStatus = TelegramAlertStatus.NOT_CONFIGURED,
    )

    private class FakeClock(private val now: Long) : Clock {
        override fun nowMillis(): Long = now
    }

    private class FakeSettingsRepository(
        initialSettings: SecuritySettings = SecuritySettings(),
        private val operationLog: MutableList<String>? = null,
        private val getCurrentSettingsResult: Result<SecuritySettings>? = null,
        private val onGetCurrentSettings: (suspend () -> Result<SecuritySettings>)? = null,
        private val resetAllResult: Result<Unit> = Result.success(Unit),
    ) : SettingsRepository {
        var current: SecuritySettings = initialSettings
            private set
        var resetCalls = 0
            private set
        private val state = MutableStateFlow(initialSettings)

        override val settings: Flow<SecuritySettings> = state

        override suspend fun getCurrentSettings(): Result<SecuritySettings> =
            onGetCurrentSettings?.invoke() ?: getCurrentSettingsResult ?: Result.success(current)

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

        override suspend fun clearFailedSession(succeededAt: Long): Result<Unit> = Result.success(Unit)

        override suspend fun resetAll(): Result<Unit> {
            operationLog?.add("resetAll")
            resetCalls++
            if (resetAllResult.isFailure) {
                return resetAllResult
            }
            current = SecuritySettings()
            state.value = current
            return Result.success(Unit)
        }
    }

    private class FakeIntrusionRepository(
        initialEvents: List<IntrusionEvent> = emptyList(),
        private val operationLog: MutableList<String>? = null,
        private val deleteEventResult: Result<Unit> = Result.success(Unit),
        private val onDeleteEvent: (suspend (String) -> Result<Unit>)? = null,
        private val deleteAllResult: Result<Unit> = Result.success(Unit),
        private val onDeleteAllEvents: (suspend () -> Result<Unit>)? = null,
        private val deleteExpiredResult: Result<Int>? = null,
    ) : IntrusionRepository {
        val storedEvents = linkedMapOf<String, IntrusionEvent>().apply {
            initialEvents.forEach { put(it.id, it) }
        }
        private val eventsFlow = MutableStateFlow(storedEvents.values.sortedByDescending { it.timestamp })
        val observedRanges = mutableListOf<Pair<Long?, Long?>>()
        val deletedEventIds = mutableListOf<String>()
        val expiredCutoffCalls = mutableListOf<Long>()

        override fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>> {
            observedRanges.add(startMillis to endMillis)
            return eventsFlow.map { events ->
                events.filter { event ->
                    (startMillis == null || event.timestamp >= startMillis) &&
                        (endMillis == null || event.timestamp <= endMillis)
                }
            }
        }

        override fun observeEventCount(): Flow<Int> = eventsFlow.map { it.size }
        override fun observeLatestEvent(): Flow<IntrusionEvent?> = eventsFlow.map { it.firstOrNull() }
        override fun observeEventById(id: String): Flow<IntrusionEvent?> = eventsFlow.map { list ->
            list.firstOrNull { it.id == id }
        }

        override suspend fun insertEvent(event: IntrusionEvent): Result<Unit> {
            storedEvents[event.id] = event
            eventsFlow.value = storedEvents.values.sortedByDescending { it.timestamp }
            return Result.success(Unit)
        }

        override suspend fun updateAlarmStatus(id: String, alarmStatus: AlarmStatus): Result<Unit> =
            Result.success(Unit)

        override suspend fun updateLocation(
            id: String,
            latitude: Double?,
            longitude: Double?,
            accuracy: Float?,
            locationTimestamp: Long?,
            locationSource: String?,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun updateTelegramStatus(id: String, status: TelegramAlertStatus): Result<Unit> =
            Result.success(Unit)

        override suspend fun updatePhoto(
            id: String,
            photoPath: String?,
            photoStatus: PhotoStatus,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun insertEvidenceFile(evidenceFile: EvidenceFile): Result<Unit> =
            Result.success(Unit)

        override suspend fun markSessionEventsUnlocked(sinceTimestamp: Long, unlockedAt: Long): Result<Unit> =
            Result.success(Unit)

        override suspend fun getEvidenceFilesForEvent(eventId: String): Result<List<EvidenceFile>> =
            Result.success(emptyList())

        override suspend fun deleteEvent(id: String): Result<Unit> {
            onDeleteEvent?.let { return it(id) }
            if (deleteEventResult.isFailure) {
                return deleteEventResult
            }
            deletedEventIds.add(id)
            storedEvents.remove(id)
            eventsFlow.value = storedEvents.values.sortedByDescending { it.timestamp }
            return Result.success(Unit)
        }

        override suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int> {
            expiredCutoffCalls.add(cutoffMillis)
            deleteExpiredResult?.let { return it }
            val expiredIds = storedEvents.values
                .filter { it.timestamp < cutoffMillis }
                .map { it.id }
            expiredIds.forEach { storedEvents.remove(it) }
            eventsFlow.value = storedEvents.values.sortedByDescending { it.timestamp }
            return Result.success(expiredIds.size)
        }

        override suspend fun deleteAllEvents(): Result<Unit> {
            operationLog?.add("deleteAllEvents")
            onDeleteAllEvents?.let { return it() }
            if (deleteAllResult.isFailure) {
                return deleteAllResult
            }
            storedEvents.clear()
            eventsFlow.value = emptyList()
            return Result.success(Unit)
        }
    }

    private class FakeSecurityAlarmService(
        private val operationLog: MutableList<String>? = null,
    ) : SecurityAlarmService {
        var cancelAllCalls = 0
            private set

        override fun triggerSecurityAlarm(
            eventId: String,
            failedAttempts: Int,
            settings: SecuritySettings,
        ): Result<Unit> = Result.success(Unit)

        override fun triggerTestAlarm(settings: SecuritySettings): Result<Unit> = Result.success(Unit)

        override fun cancelAllAlarms() {
            operationLog?.add("cancelAllAlarms")
            cancelAllCalls++
        }
    }

    private class FakeDeviceAdminController(
        var adminActive: Boolean = false,
        private val operationLog: MutableList<String>? = null,
    ) : DeviceAdminController {
        var removeActiveAdminCalls = 0
            private set

        override fun isDeviceAdminSupported(): Boolean = true
        override fun isDeviceAdminActive(): Boolean = adminActive
        override fun isLockScreenSecure(): Boolean = true
        override fun getCurrentFailedPasswordAttempts(): Int = 0
        override fun createActivateAdminIntent(explanation: CharSequence): Intent = Intent()

        override fun removeActiveAdmin(): Boolean {
            operationLog?.add("removeActiveAdmin")
            removeActiveAdminCalls++
            if (!adminActive) {
                return false
            }
            adminActive = false
            return true
        }
    }
}
