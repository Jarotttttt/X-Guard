package com.xguard.app.worker.maintenance

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.xguard.app.core.common.Clock
import com.xguard.app.core.common.DataError
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.RunRetentionCleanupUseCase
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RetentionCleanupWorkerTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `doWork returns Result success and deletes expired events when cleanup succeeds`() = runTest {
        val now = 1_800_000_000_000L
        val cutoff = now - 30L * 86_400_000L
        val intrusionRepo = FakeIntrusionRepository(
            initialEvents = listOf(
                createEvent("old", cutoff - 1L),
                createEvent("boundary", cutoff),
            ),
        )
        val useCase = RunRetentionCleanupUseCase(
            settingsRepository = FakeSettingsRepository(SecuritySettings(retentionDays = 30)),
            intrusionRepository = intrusionRepo,
            clock = FakeClock(now),
        )
        val worker = TestListenableWorkerBuilder<RetentionCleanupWorker>(app)
            .setWorkerFactory(XGuardWorkerFactory(useCase))
            .build()

        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(setOf("boundary"), intrusionRepo.storedEvents.keys)
    }

    @Test
    fun `doWork returns Result retry when RunRetentionCleanupUseCase returns failure`() = runTest {
        val useCase = RunRetentionCleanupUseCase(
            settingsRepository = FakeSettingsRepository(
                getCurrentSettingsResult = Result.failure(DataError.Local(message = "read failed")),
            ),
            intrusionRepository = FakeIntrusionRepository(),
            clock = FakeClock(1_800_000_000_000L),
        )
        val worker = TestListenableWorkerBuilder<RetentionCleanupWorker>(app)
            .setWorkerFactory(XGuardWorkerFactory(useCase))
            .build()

        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.retry(), result)
    }

    @Test
    fun `XGuardWorkerFactory creates RetentionCleanupWorker and returns null for unknown worker class`() {
        val useCase = RunRetentionCleanupUseCase(
            settingsRepository = FakeSettingsRepository(),
            intrusionRepository = FakeIntrusionRepository(),
            clock = FakeClock(1_000L),
        )
        val factory = XGuardWorkerFactory(useCase)
        var capturedParams: WorkerParameters? = null
        val probingFactory = object : androidx.work.WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker? {
                capturedParams = workerParameters
                return factory.createWorker(appContext, workerClassName, workerParameters)
            }
        }

        TestListenableWorkerBuilder<RetentionCleanupWorker>(app)
            .setWorkerFactory(probingFactory)
            .build()

        val params = requireNotNull(capturedParams)
        val createdWorker = factory.createWorker(
            appContext = app,
            workerClassName = RetentionCleanupWorker::class.java.name,
            workerParameters = params,
        )
        assertTrue(createdWorker is RetentionCleanupWorker)
        assertNull(factory.createWorker(app, "com.xguard.app.worker.UnknownWorker", params))
    }

    @Test
    fun `RetentionScheduler schedules unique 24h periodic work with KEEP and triggers immediate cleanup`() {
        val now = 1_800_000_000_000L
        val cutoff = now - 7L * 86_400_000L
        val intrusionRepo = FakeIntrusionRepository(
            initialEvents = listOf(
                createEvent("expired", cutoff - 10L),
                createEvent("kept", cutoff),
            ),
        )
        val useCase = RunRetentionCleanupUseCase(
            settingsRepository = FakeSettingsRepository(SecuritySettings(retentionDays = 7)),
            intrusionRepository = intrusionRepo,
            clock = FakeClock(now),
        )
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setTaskExecutor(SynchronousExecutor())
            .setWorkerFactory(XGuardWorkerFactory(useCase))
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(app, config)
        val workManager = WorkManager.getInstance(app)
        val scheduler = RetentionScheduler(workManager)

        scheduler.schedulePeriodicCleanup()
        val firstInfos = workManager.getWorkInfosForUniqueWork("xguard_retention_cleanup").get()
        assertEquals(1, firstInfos.size)
        val firstInfo = firstInfos.single()
        assertEquals(WorkInfo.State.ENQUEUED, firstInfo.state)
        assertNotNull(firstInfo.periodicityInfo)
        assertEquals(TimeUnit.HOURS.toMillis(24), firstInfo.periodicityInfo?.repeatIntervalMillis)

        scheduler.schedulePeriodicCleanup()
        val secondInfos = workManager.getWorkInfosForUniqueWork("xguard_retention_cleanup").get()
        assertEquals(1, secondInfos.size)
        assertEquals(firstInfo.id, secondInfos.single().id)

        scheduler.triggerImmediateCleanup()
        val immediateInfos = workManager
            .getWorkInfosForUniqueWork(RetentionScheduler.IMMEDIATE_WORK_NAME)
            .get()
        assertEquals(1, immediateInfos.size)
        assertEquals(WorkInfo.State.SUCCEEDED, immediateInfos.single().state)
        assertEquals(setOf("kept"), intrusionRepo.storedEvents.keys)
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
        private val currentSettings: SecuritySettings = SecuritySettings(),
        private val getCurrentSettingsResult: Result<SecuritySettings>? = null,
    ) : SettingsRepository {
        private val state = MutableStateFlow(currentSettings)
        override val settings: Flow<SecuritySettings> = state

        override suspend fun getCurrentSettings(): Result<SecuritySettings> =
            getCurrentSettingsResult ?: Result.success(currentSettings)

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
        override suspend fun resetAll(): Result<Unit> = Result.success(Unit)
    }

    private class FakeIntrusionRepository(
        initialEvents: List<IntrusionEvent> = emptyList(),
    ) : IntrusionRepository {
        val storedEvents = linkedMapOf<String, IntrusionEvent>().apply {
            initialEvents.forEach { put(it.id, it) }
        }

        override fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>> =
            MutableStateFlow(emptyList())

        override fun observeEventCount(): Flow<Int> = MutableStateFlow(storedEvents.size)
        override fun observeLatestEvent(): Flow<IntrusionEvent?> = MutableStateFlow(null)
        override fun observeEventById(id: String): Flow<IntrusionEvent?> = MutableStateFlow(storedEvents[id])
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
            status: TelegramAlertStatus,
        ): Result<Unit> = Result.success(Unit)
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
        override suspend fun deleteEvent(id: String): Result<Unit> = Result.success(Unit)

        override suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int> {
            val expiredIds = storedEvents.values
                .filter { it.timestamp < cutoffMillis }
                .map { it.id }
            expiredIds.forEach { storedEvents.remove(it) }
            return Result.success(expiredIds.size)
        }

        override suspend fun deleteAllEvents(): Result<Unit> = Result.success(Unit)
    }
}
