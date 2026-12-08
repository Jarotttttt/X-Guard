package com.xguard.app.domain.usecase

import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.service.telegram.TelegramAlertFormatter
import com.xguard.app.service.telegram.TelegramBotApiClient
import java.io.File
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SendTelegramAlertUseCaseTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun `returns success without calling API when event does not exist`() = runTest {
        val apiClient = FakeTelegramBotApiClient()
        val intrusionRepo = FakeIntrusionRepository()
        val useCase = createUseCase(
            intrusionRepository = intrusionRepo,
            settingsRepository = FakeSettingsRepository(configuredSettings()),
            apiClient = apiClient,
        )

        val result = useCase("missing-event")

        assertTrue(result.isSuccess)
        assertTrue(apiClient.sendMessageCalls.isEmpty())
        assertTrue(apiClient.sendPhotoCalls.isEmpty())
        assertTrue(intrusionRepo.telegramStatusUpdates.isEmpty())
    }

    @Test
    fun `marks NOT_CONFIGURED and succeeds without API call when telegram disabled or missing credentials`() =
        runTest {
            val cases = listOf(
                SecuritySettings(telegramEnabled = false, telegramBotToken = "123:abc", telegramChatId = "999"),
                SecuritySettings(telegramEnabled = true, telegramBotToken = "   ", telegramChatId = "999"),
                SecuritySettings(telegramEnabled = true, telegramBotToken = null, telegramChatId = "999"),
                SecuritySettings(telegramEnabled = true, telegramBotToken = "123:abc", telegramChatId = " "),
                SecuritySettings(telegramEnabled = true, telegramBotToken = "123:abc", telegramChatId = null),
            )

            cases.forEachIndexed { index, settings ->
                val event = createEvent(id = "evt-$index", telegramStatus = TelegramAlertStatus.PENDING)
                val intrusionRepo = FakeIntrusionRepository(listOf(event))
                val apiClient = FakeTelegramBotApiClient()
                val useCase = createUseCase(
                    intrusionRepository = intrusionRepo,
                    settingsRepository = FakeSettingsRepository(settings),
                    apiClient = apiClient,
                )

                val result = useCase(event.id)

                assertTrue(result.isSuccess)
                assertTrue(apiClient.sendMessageCalls.isEmpty())
                assertTrue(apiClient.sendPhotoCalls.isEmpty())
                assertEquals(TelegramAlertStatus.NOT_CONFIGURED, intrusionRepo.storedEvents[event.id]?.telegramStatus)
            }
        }

    @Test
    fun `sends photo via sendPhoto when photo file exists and marks status SENT`() = runTest {
        val photoFile = tempFolder.newFile("capture.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val event = createEvent(
            id = "evt-photo",
            photoPath = photoFile.absolutePath,
            photoStatus = PhotoStatus.CAPTURED,
        )
        val intrusionRepo = FakeIntrusionRepository(listOf(event))
        val apiClient = FakeTelegramBotApiClient()
        val useCase = createUseCase(
            intrusionRepository = intrusionRepo,
            settingsRepository = FakeSettingsRepository(configuredSettings()),
            apiClient = apiClient,
        )

        val result = useCase("evt-photo")

        assertTrue(result.isSuccess)
        assertEquals(1, apiClient.sendPhotoCalls.size)
        assertEquals(photoFile.absolutePath, apiClient.sendPhotoCalls.single().photoFile.absolutePath)
        assertTrue(apiClient.sendMessageCalls.isEmpty())
        assertEquals(TelegramAlertStatus.SENT, intrusionRepo.storedEvents["evt-photo"]?.telegramStatus)
    }

    @Test
    fun `falls back to sendMessage when sendPhoto fails and marks status SENT`() = runTest {
        val photoFile = tempFolder.newFile("capture_fail.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val event = createEvent(
            id = "evt-fallback",
            photoPath = photoFile.absolutePath,
            photoStatus = PhotoStatus.CAPTURED,
        )
        val intrusionRepo = FakeIntrusionRepository(listOf(event))
        val apiClient = FakeTelegramBotApiClient(
            sendPhotoResult = Result.failure(IOException("photo upload timeout")),
            sendMessageResult = Result.success(Unit),
        )
        val useCase = createUseCase(
            intrusionRepository = intrusionRepo,
            settingsRepository = FakeSettingsRepository(configuredSettings()),
            apiClient = apiClient,
        )

        val result = useCase("evt-fallback")

        assertTrue(result.isSuccess)
        assertEquals(1, apiClient.sendPhotoCalls.size)
        assertEquals(1, apiClient.sendMessageCalls.size)
        assertEquals(TelegramAlertStatus.SENT, intrusionRepo.storedEvents["evt-fallback"]?.telegramStatus)
    }

    @Test
    fun `sends text via sendMessage when photo is absent or empty file and marks status SENT`() = runTest {
        val emptyFile = tempFolder.newFile("empty.jpg")
        val noPhotoEvent = createEvent(id = "evt-no-photo", photoPath = null)
        val emptyPhotoEvent = createEvent(id = "evt-empty-photo", photoPath = emptyFile.absolutePath)
        val intrusionRepo = FakeIntrusionRepository(listOf(noPhotoEvent, emptyPhotoEvent))
        val apiClient = FakeTelegramBotApiClient()
        val useCase = createUseCase(
            intrusionRepository = intrusionRepo,
            settingsRepository = FakeSettingsRepository(configuredSettings()),
            apiClient = apiClient,
        )

        assertTrue(useCase("evt-no-photo").isSuccess)
        assertTrue(useCase("evt-empty-photo").isSuccess)
        assertTrue(apiClient.sendPhotoCalls.isEmpty())
        assertEquals(2, apiClient.sendMessageCalls.size)
        assertEquals(TelegramAlertStatus.SENT, intrusionRepo.storedEvents["evt-no-photo"]?.telegramStatus)
        assertEquals(TelegramAlertStatus.SENT, intrusionRepo.storedEvents["evt-empty-photo"]?.telegramStatus)
    }

    @Test
    fun `marks status FAILED without deleting local event when delivery fails`() = runTest {
        val photoFile = tempFolder.newFile("capture_offline.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val event = createEvent(
            id = "evt-offline",
            photoPath = photoFile.absolutePath,
            photoStatus = PhotoStatus.CAPTURED,
        )
        val intrusionRepo = FakeIntrusionRepository(listOf(event))
        val networkError = IOException("network unreachable")
        val apiClient = FakeTelegramBotApiClient(
            sendPhotoResult = Result.failure(IOException("photo failed")),
            sendMessageResult = Result.failure(networkError),
        )
        val useCase = createUseCase(
            intrusionRepository = intrusionRepo,
            settingsRepository = FakeSettingsRepository(configuredSettings()),
            apiClient = apiClient,
        )

        val result = useCase("evt-offline")

        assertTrue(result.isFailure)
        assertEquals(networkError, result.exceptionOrNull())
        val stored = intrusionRepo.storedEvents["evt-offline"]
        assertNotNull(stored)
        assertEquals(TelegramAlertStatus.FAILED, stored?.telegramStatus)
        assertTrue(intrusionRepo.deletedEventIds.isEmpty())
    }

    @Test
    fun `rethrows CancellationException without marking FAILED`() = runTest {
        val event = createEvent(id = "evt-cancel", telegramStatus = TelegramAlertStatus.PENDING)
        val intrusionRepo = FakeIntrusionRepository(listOf(event))
        val apiClient = FakeTelegramBotApiClient(
            onSendMessage = { throw CancellationException("cancelled") },
        )
        val useCase = createUseCase(
            intrusionRepository = intrusionRepo,
            settingsRepository = FakeSettingsRepository(configuredSettings()),
            apiClient = apiClient,
        )

        var rethrown = false
        try {
            useCase("evt-cancel")
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
        assertEquals(TelegramAlertStatus.PENDING, intrusionRepo.storedEvents["evt-cancel"]?.telegramStatus)
    }

    private fun createUseCase(
        intrusionRepository: IntrusionRepository,
        settingsRepository: SettingsRepository,
        apiClient: TelegramBotApiClient,
    ): SendTelegramAlertUseCase = SendTelegramAlertUseCase(
        intrusionRepository = intrusionRepository,
        settingsRepository = settingsRepository,
        apiClient = apiClient,
        formatter = TelegramAlertFormatter(
            zoneId = ZoneId.of("Asia/Jakarta"),
            deviceNameProvider = { "Infinix X692" },
        ),
    )

    private fun configuredSettings(): SecuritySettings = SecuritySettings(
        telegramEnabled = true,
        telegramBotToken = "12345:BOT_TOKEN",
        telegramChatId = "999888",
    )

    private fun createEvent(
        id: String,
        photoPath: String? = null,
        photoStatus: PhotoStatus = PhotoStatus.NOT_ENABLED,
        telegramStatus: TelegramAlertStatus = TelegramAlertStatus.PENDING,
    ): IntrusionEvent = IntrusionEvent(
        id = id,
        timestamp = 1_765_100_000_000L,
        failedAttempts = 3,
        photoPath = photoPath,
        photoStatus = photoStatus,
        alarmStatus = AlarmStatus.TRIGGERED,
        telegramStatus = telegramStatus,
    )

    private data class SendMessageCall(val token: String, val chatId: String, val text: String)
    private data class SendPhotoCall(val token: String, val chatId: String, val photoFile: File, val caption: String)

    private class FakeTelegramBotApiClient(
        private val sendMessageResult: Result<Unit> = Result.success(Unit),
        private val sendPhotoResult: Result<Unit> = Result.success(Unit),
        private val onSendMessage: (suspend () -> Result<Unit>)? = null,
    ) : TelegramBotApiClient {
        val sendMessageCalls = mutableListOf<SendMessageCall>()
        val sendPhotoCalls = mutableListOf<SendPhotoCall>()

        override suspend fun sendMessage(botToken: String, chatId: String, text: String): Result<Unit> {
            sendMessageCalls.add(SendMessageCall(botToken, chatId, text))
            return onSendMessage?.invoke() ?: sendMessageResult
        }

        override suspend fun sendPhoto(
            botToken: String,
            chatId: String,
            photoFile: File,
            caption: String,
        ): Result<Unit> {
            sendPhotoCalls.add(SendPhotoCall(botToken, chatId, photoFile, caption))
            return sendPhotoResult
        }

        override suspend fun detectLatestChatId(botToken: String): Result<String> =
            Result.failure(UnsupportedOperationException())
    }

    private class FakeSettingsRepository(
        private val current: SecuritySettings,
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
        val telegramStatusUpdates = mutableListOf<Pair<String, TelegramAlertStatus>>()
        val deletedEventIds = mutableListOf<String>()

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
            telegramStatusUpdates.add(id to status)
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

        override suspend fun deleteEvent(id: String): Result<Unit> {
            deletedEventIds.add(id)
            storedEvents.remove(id)
            eventsFlow.value = storedEvents.toMap()
            return Result.success(Unit)
        }

        override suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int> = Result.success(0)
        override suspend fun deleteAllEvents(): Result<Unit> = Result.success(Unit)
    }
}
