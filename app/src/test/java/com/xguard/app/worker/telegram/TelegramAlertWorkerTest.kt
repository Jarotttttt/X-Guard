package com.xguard.app.worker.telegram

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.BackoffPolicy
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.xguard.app.core.common.Clock
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.RunRetentionCleanupUseCase
import com.xguard.app.domain.usecase.SendTelegramAlertUseCase
import com.xguard.app.service.telegram.TelegramAlertFormatter
import com.xguard.app.service.telegram.TelegramBotApiClient
import com.xguard.app.worker.maintenance.XGuardWorkerFactory
import java.io.File
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TelegramAlertWorkerTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `doWork returns failure when eventId input data is missing`() = runTest {
        val sendUseCase = createSendUseCase()
        val worker = TestListenableWorkerBuilder<TelegramAlertWorker>(app)
            .setWorkerFactory(createFactory(sendUseCase))
            .build()

        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.failure(), result)
    }

    @Test
    fun `doWork returns success when SendTelegramAlertUseCase succeeds`() = runTest {
        val event = createEvent("evt-worker-ok")
        val intrusionRepo = FakeIntrusionRepository(listOf(event))
        val sendUseCase = createSendUseCase(intrusionRepo = intrusionRepo)
        val worker = TestListenableWorkerBuilder<TelegramAlertWorker>(app)
            .setInputData(workDataOf(TelegramAlertWorker.KEY_EVENT_ID to "evt-worker-ok"))
            .setWorkerFactory(createFactory(sendUseCase))
            .build()

        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(TelegramAlertStatus.SENT, intrusionRepo.storedEvents["evt-worker-ok"]?.telegramStatus)
    }

    @Test
    fun `doWork returns retry when failing below 5 attempts and failure at attempt 5 or above`() = runTest {
        val event = createEvent("evt-worker-retry")
        val failingUseCase = createSendUseCase(
            intrusionRepo = FakeIntrusionRepository(listOf(event)),
            apiResult = Result.failure(IOException("offline")),
        )
        val factory = createFactory(failingUseCase)

        val attempt0Worker = TestListenableWorkerBuilder<TelegramAlertWorker>(app)
            .setInputData(workDataOf(TelegramAlertWorker.KEY_EVENT_ID to "evt-worker-retry"))
            .setRunAttemptCount(0)
            .setWorkerFactory(factory)
            .build()
        assertEquals(ListenableWorker.Result.retry(), attempt0Worker.doWork())

        val attempt4Worker = TestListenableWorkerBuilder<TelegramAlertWorker>(app)
            .setInputData(workDataOf(TelegramAlertWorker.KEY_EVENT_ID to "evt-worker-retry"))
            .setRunAttemptCount(4)
            .setWorkerFactory(factory)
            .build()
        assertEquals(ListenableWorker.Result.retry(), attempt4Worker.doWork())

        val attempt5Worker = TestListenableWorkerBuilder<TelegramAlertWorker>(app)
            .setInputData(workDataOf(TelegramAlertWorker.KEY_EVENT_ID to "evt-worker-retry"))
            .setRunAttemptCount(5)
            .setWorkerFactory(factory)
            .build()
        assertEquals(ListenableWorker.Result.failure(), attempt5Worker.doWork())
    }

    @Test
    fun `XGuardWorkerFactory creates TelegramAlertWorker alongside RetentionCleanupWorker`() {
        val sendUseCase = createSendUseCase()
        val factory = createFactory(sendUseCase)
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

        TestListenableWorkerBuilder<TelegramAlertWorker>(app)
            .setWorkerFactory(probingFactory)
            .build()

        val params = requireNotNull(capturedParams)
        val created = factory.createWorker(app, TelegramAlertWorker::class.java.name, params)
        assertTrue(created is TelegramAlertWorker)
        assertNull(factory.createWorker(app, "com.xguard.app.worker.Unknown", params))
    }

    @Test
    fun `TelegramAlertScheduler enqueues unique connected exponential-backoff work per eventId`() {
        val event = createEvent("evt-sched-1")
        val intrusionRepo = FakeIntrusionRepository(listOf(event))
        val sendUseCase = createSendUseCase(intrusionRepo = intrusionRepo)
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setTaskExecutor(SynchronousExecutor())
            .setWorkerFactory(createFactory(sendUseCase))
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(app, config)
        val workManager = WorkManager.getInstance(app)
        val scheduler = TelegramAlertScheduler(workManager)

        scheduler.scheduleAlert("evt-sched-1")

        val infos = workManager.getWorkInfosForUniqueWork("xguard_telegram_alert_evt-sched-1").get()
        assertEquals(1, infos.size)
        val info = infos.single()
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertTrue(info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.SUCCEEDED)
        assertEquals(TelegramAlertScheduler.BACKOFF_DELAY_SECONDS, 15L)

        // When network constraint is met in test harness, drive execution and verify delivery.
        WorkManagerTestInitHelper.getTestDriver(app)?.setAllConstraintsMet(info.id)
        val completed = workManager.getWorkInfosForUniqueWork("xguard_telegram_alert_evt-sched-1").get().single()
        assertEquals(WorkInfo.State.SUCCEEDED, completed.state)
        assertEquals(TelegramAlertStatus.SENT, intrusionRepo.storedEvents["evt-sched-1"]?.telegramStatus)
    }

    private fun createFactory(sendUseCase: SendTelegramAlertUseCase): XGuardWorkerFactory {
        val retentionUseCase = RunRetentionCleanupUseCase(
            settingsRepository = FakeSettingsRepository(),
            intrusionRepository = FakeIntrusionRepository(),
            clock = object : Clock {
                override fun nowMillis(): Long = 1_800_000_000_000L
            },
        )
        return XGuardWorkerFactory(
            runRetentionCleanupUseCase = retentionUseCase,
            sendTelegramAlertUseCase = sendUseCase,
        )
    }

    private fun createSendUseCase(
        intrusionRepo: FakeIntrusionRepository = FakeIntrusionRepository(),
        apiResult: Result<Unit> = Result.success(Unit),
    ): SendTelegramAlertUseCase = SendTelegramAlertUseCase(
        intrusionRepository = intrusionRepo,
        settingsRepository = FakeSettingsRepository(
            SecuritySettings(
                telegramEnabled = true,
                telegramBotToken = "123:ABC",
                telegramChatId = "999",
            ),
        ),
        apiClient = object : TelegramBotApiClient {
            override suspend fun sendMessage(botToken: String, chatId: String, text: String): Result<Unit> =
                apiResult

            override suspend fun sendPhoto(
                botToken: String,
                chatId: String,
                photoFile: File,
                caption: String,
            ): Result<Unit> = apiResult

            override suspend fun detectLatestChatId(botToken: String): Result<String> =
                Result.success("999")
        },
        formatter = TelegramAlertFormatter(
            zoneId = ZoneId.of("Asia/Jakarta"),
            deviceNameProvider = { "Infinix X692" },
        ),
    )

    private fun createEvent(id: String): IntrusionEvent = IntrusionEvent(
        id = id,
        timestamp = 1_765_100_000_000L,
        failedAttempts = 3,
        photoStatus = PhotoStatus.NOT_ENABLED,
        alarmStatus = AlarmStatus.TRIGGERED,
        telegramStatus = TelegramAlertStatus.PENDING,
    )

    private class FakeSettingsRepository(
        private val current: SecuritySettings = SecuritySettings(),
    ) : SettingsRepository {
        override val settings: Flow<SecuritySettings> = MutableStateFlow(current)
        override suspend fun getCurrentSettings(): Result<SecuritySettings> = Result.success(current)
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
        private val eventsFlow = MutableStateFlow(storedEvents.toMap())

        override fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>> =
            eventsFlow.map { it.values.toList() }

        override fun observeEventCount(): Flow<Int> = eventsFlow.map { it.size }
        override fun observeLatestEvent(): Flow<IntrusionEvent?> = eventsFlow.map { it.values.firstOrNull() }
        override fun observeEventById(id: String): Flow<IntrusionEvent?> = eventsFlow.map { it[id] }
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

        override suspend fun updateTelegramStatus(id: String, status: TelegramAlertStatus): Result<Unit> {
            val existing = storedEvents[id]
            if (existing != null) {
                storedEvents[id] = existing.copy(telegramStatus = status)
                eventsFlow.value = storedEvents.toMap()
            }
            return Result.success(Unit)
        }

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
        override suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int> = Result.success(0)
        override suspend fun deleteAllEvents(): Result<Unit> = Result.success(Unit)
    }
}
