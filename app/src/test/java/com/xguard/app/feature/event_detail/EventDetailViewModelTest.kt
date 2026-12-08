package com.xguard.app.feature.event_detail

import app.cash.turbine.test
import com.xguard.app.core.common.DataError
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.DeleteEventUseCase
import com.xguard.app.domain.usecase.SendTelegramAlertUseCase
import com.xguard.app.service.location.LocationSnapshot
import com.xguard.app.service.telegram.TelegramAlertFormatter
import com.xguard.app.service.telegram.TelegramBotApiClient
import com.xguard.app.testing.MainDispatcherRule
import java.io.File
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class EventDetailViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `observes event by id and loads associated evidence files`() =
        runTest(mainRule.dispatcher) {
            val event = IntrusionEvent(
                id = "evt-7",
                timestamp = 1_765_100_000_000L,
                failedAttempts = 3,
                unlockedAfterTimestamp = 1_765_100_060_000L,
                alarmStatus = AlarmStatus.TRIGGERED,
            )
            val evidence = EvidenceFile(
                id = "file-1",
                eventId = "evt-7",
                filePath = "/data/user/0/com.xguard.app/files/evidence/photos/sample.jpg",
                mimeType = "image/jpeg",
                fileSize = 2048L,
                createdAt = 1_765_100_001_000L,
            )
            val repo = FakeIntrusionRepository(
                events = listOf(event),
                evidenceFilesByEvent = mapOf("evt-7" to listOf(evidence)),
            )
            val viewModel = createViewModel(eventId = "evt-7", repository = repo)

            viewModel.uiState.test {
                advanceUntilIdle()
                val state = expectMostRecentItem()
                assertFalse(state.isLoading)
                assertFalse(state.notFound)
                assertEquals(event, state.event)
                assertEquals(listOf(evidence), state.evidenceFiles)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `emits notFound true when event does not exist`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel(
                eventId = "missing-id",
                repository = FakeIntrusionRepository(),
            )

            viewModel.uiState.test {
                advanceUntilIdle()
                val state = expectMostRecentItem()
                assertFalse(state.isLoading)
                assertTrue(state.notFound)
                assertNull(state.event)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onDeleteConfirmed deletes event via DeleteEventUseCase and emits NavigateBack`() =
        runTest(mainRule.dispatcher) {
            val event = IntrusionEvent(
                id = "evt-delete-1",
                timestamp = 1_765_100_000_000L,
                failedAttempts = 5,
                alarmStatus = AlarmStatus.DISABLED,
            )
            val repo = FakeIntrusionRepository(events = listOf(event))
            val viewModel = createViewModel(eventId = "evt-delete-1", repository = repo)

            viewModel.effects.test {
                viewModel.onDeleteConfirmed()
                advanceUntilIdle()

                assertEquals(EventDetailEffect.NavigateBack, awaitItem())
                assertEquals(listOf("evt-delete-1"), repo.deletedEventIds)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onDeleteConfirmed emits ShowDeleteError when DeleteEventUseCase fails`() =
        runTest(mainRule.dispatcher) {
            val event = IntrusionEvent(
                id = "evt-fail",
                timestamp = 1_765_100_000_000L,
                failedAttempts = 3,
                alarmStatus = AlarmStatus.FAILED,
            )
            val repo = FakeIntrusionRepository(
                events = listOf(event),
                deleteResult = Result.failure(DataError.Local(message = "delete failed")),
            )
            val viewModel = createViewModel(eventId = "evt-fail", repository = repo)

            viewModel.effects.test {
                viewModel.onDeleteConfirmed()
                advanceUntilIdle()

                assertEquals(EventDetailEffect.ShowDeleteError, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `observes telegramConfigured and telegramChatId from SettingsRepository into uiState`() =
        runTest(mainRule.dispatcher) {
            val event = IntrusionEvent(
                id = "evt-tg-state",
                timestamp = 1_765_100_000_000L,
                failedAttempts = 3,
                alarmStatus = AlarmStatus.TRIGGERED,
            )
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(
                    telegramEnabled = true,
                    telegramBotToken = "123:ABC",
                    telegramChatId = "-100777",
                ),
            )
            val viewModel = createViewModel(
                eventId = "evt-tg-state",
                repository = FakeIntrusionRepository(events = listOf(event)),
                settingsRepository = settingsRepo,
            )

            viewModel.uiState.test {
                advanceUntilIdle()
                val state = expectMostRecentItem()
                assertTrue(state.telegramConfigured)
                assertEquals("-100777", state.telegramChatId)
                assertEquals(event, state.event)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `continues showing event when SettingsRepository flow emits DataError Local`() =
        runTest(mainRule.dispatcher) {
            val event = IntrusionEvent(
                id = "evt-settings-err",
                timestamp = 1_765_100_000_000L,
                failedAttempts = 3,
                alarmStatus = AlarmStatus.TRIGGERED,
            )
            val failingSettingsRepo = FakeSettingsRepository(
                settingsFlowOverride = flow {
                    throw DataError.Local(message = "datastore failed")
                },
            )
            val viewModel = createViewModel(
                eventId = "evt-settings-err",
                repository = FakeIntrusionRepository(events = listOf(event)),
                settingsRepository = failingSettingsRepo,
            )

            viewModel.uiState.test {
                advanceUntilIdle()
                val state = expectMostRecentItem()
                assertFalse(state.notFound)
                assertEquals(event, state.event)
                assertFalse(state.telegramConfigured)
                assertNull(state.telegramChatId)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onOpenLocationInMaps emits OpenLocationInMaps only when coordinates exist`() =
        runTest(mainRule.dispatcher) {
            val withCoords = IntrusionEvent(
                id = "evt-maps",
                timestamp = 1_765_100_000_000L,
                failedAttempts = 3,
                latitude = -6.200000,
                longitude = 106.816666,
                locationSource = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
                alarmStatus = AlarmStatus.TRIGGERED,
            )
            val viewModelWithCoords = createViewModel(
                eventId = "evt-maps",
                repository = FakeIntrusionRepository(events = listOf(withCoords)),
            )

            viewModelWithCoords.effects.test {
                viewModelWithCoords.onOpenLocationInMaps()
                advanceUntilIdle()
                assertEquals(
                    EventDetailEffect.OpenLocationInMaps(-6.200000, 106.816666),
                    awaitItem(),
                )
                cancelAndIgnoreRemainingEvents()
            }

            val withoutCoords = IntrusionEvent(
                id = "evt-no-maps",
                timestamp = 1_765_100_000_000L,
                failedAttempts = 3,
                alarmStatus = AlarmStatus.TRIGGERED,
            )
            val viewModelNoCoords = createViewModel(
                eventId = "evt-no-maps",
                repository = FakeIntrusionRepository(events = listOf(withoutCoords)),
            )

            viewModelNoCoords.effects.test {
                viewModelNoCoords.onOpenLocationInMaps()
                advanceUntilIdle()
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onSendTelegramAlert updates status to SENT on success and FAILED with error effect on failure`() =
        runTest(mainRule.dispatcher) {
            val event = IntrusionEvent(
                id = "evt-tg-send",
                timestamp = 1_765_100_000_000L,
                failedAttempts = 4,
                alarmStatus = AlarmStatus.TRIGGERED,
                telegramStatus = TelegramAlertStatus.PENDING,
            )
            val repo = FakeIntrusionRepository(events = listOf(event))
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(
                    telegramEnabled = true,
                    telegramBotToken = "123:ABC",
                    telegramChatId = "999",
                ),
            )
            val apiClient = FakeTelegramBotApiClient()
            val viewModel = createViewModel(
                eventId = "evt-tg-send",
                repository = repo,
                settingsRepository = settingsRepo,
                apiClient = apiClient,
            )

            viewModel.uiState.test {
                advanceUntilIdle()

                viewModel.onSendTelegramAlert()
                advanceUntilIdle()
                val sentState = expectMostRecentItem()
                assertEquals(TelegramAlertStatus.SENT, sentState.event?.telegramStatus)
                assertEquals(EventDetailTelegramFeedback.SENT, sentState.telegramFeedback)

                apiClient.sendMessageResult = Result.failure(IOException("offline"))
                viewModel.effects.test {
                    viewModel.onSendTelegramAlert()
                    advanceUntilIdle()
                    assertEquals(EventDetailEffect.ShowTelegramError, awaitItem())
                    cancelAndIgnoreRemainingEvents()
                }
                val failedState = expectMostRecentItem()
                assertEquals(TelegramAlertStatus.FAILED, failedState.event?.telegramStatus)
                assertEquals(EventDetailTelegramFeedback.FAILED, failedState.telegramFeedback)
                assertTrue(repo.deletedEventIds.isEmpty())

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onSendTelegramAlert attaches local photo file via sendPhoto when photoPath exists`() =
        runTest(mainRule.dispatcher) {
            val photoFile = tempFolder.newFile("intruder_test.jpg").apply {
                writeBytes(byteArrayOf(1, 2, 3, 4))
            }
            val event = IntrusionEvent(
                id = "evt-tg-photo",
                timestamp = 1_765_100_000_000L,
                failedAttempts = 3,
                photoPath = photoFile.absolutePath,
                photoStatus = PhotoStatus.CAPTURED,
                alarmStatus = AlarmStatus.TRIGGERED,
                telegramStatus = TelegramAlertStatus.FAILED,
            )
            val repo = FakeIntrusionRepository(events = listOf(event))
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(
                    telegramEnabled = true,
                    telegramBotToken = "123:ABC",
                    telegramChatId = "-100111",
                ),
            )
            val apiClient = FakeTelegramBotApiClient()
            val viewModel = createViewModel(
                eventId = "evt-tg-photo",
                repository = repo,
                settingsRepository = settingsRepo,
                apiClient = apiClient,
            )

            viewModel.uiState.test {
                advanceUntilIdle()

                viewModel.onSendTelegramAlert()
                advanceUntilIdle()

                val state = expectMostRecentItem()
                assertEquals(TelegramAlertStatus.SENT, state.event?.telegramStatus)
                assertEquals(EventDetailTelegramFeedback.SENT, state.telegramFeedback)
                assertEquals(listOf(photoFile.absolutePath), apiClient.sentPhotoPaths)
                assertTrue(repo.deletedEventIds.isEmpty())

                cancelAndIgnoreRemainingEvents()
            }
        }

    private fun createViewModel(
        eventId: String,
        repository: FakeIntrusionRepository,
        settingsRepository: FakeSettingsRepository = FakeSettingsRepository(),
        apiClient: TelegramBotApiClient = FakeTelegramBotApiClient(),
    ): EventDetailViewModel = EventDetailViewModel(
        eventId = eventId,
        intrusionRepository = repository,
        settingsRepository = settingsRepository,
        deleteEventUseCase = DeleteEventUseCase(intrusionRepository = repository),
        sendTelegramAlertUseCase = SendTelegramAlertUseCase(
            intrusionRepository = repository,
            settingsRepository = settingsRepository,
            apiClient = apiClient,
            formatter = TelegramAlertFormatter(
                zoneId = ZoneId.of("Asia/Jakarta"),
                deviceNameProvider = { "Test Device" },
            ),
        ),
    )

    private class FakeTelegramBotApiClient(
        var sendMessageResult: Result<Unit> = Result.success(Unit),
    ) : TelegramBotApiClient {
        val sentPhotoPaths = mutableListOf<String>()

        override suspend fun sendMessage(botToken: String, chatId: String, text: String): Result<Unit> =
            sendMessageResult

        override suspend fun sendPhoto(
            botToken: String,
            chatId: String,
            photoFile: File,
            caption: String,
        ): Result<Unit> {
            sentPhotoPaths.add(photoFile.absolutePath)
            return sendMessageResult
        }

        override suspend fun detectLatestChatId(botToken: String): Result<String> = Result.success("999")
    }

    private class FakeSettingsRepository(
        initialSettings: SecuritySettings = SecuritySettings(),
        settingsFlowOverride: Flow<SecuritySettings>? = null,
    ) : SettingsRepository {
        private val flow = MutableStateFlow(initialSettings)
        override val settings: Flow<SecuritySettings> = settingsFlowOverride ?: flow
        override suspend fun getCurrentSettings(): Result<SecuritySettings> = Result.success(flow.value)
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
        events: List<IntrusionEvent> = emptyList(),
        private val evidenceFilesByEvent: Map<String, List<EvidenceFile>> = emptyMap(),
        private val deleteResult: Result<Unit> = Result.success(Unit),
    ) : IntrusionRepository {
        private val eventsFlow = MutableStateFlow(events.associateBy { it.id })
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

        override suspend fun updateTelegramStatus(
            id: String,
            status: TelegramAlertStatus,
        ): Result<Unit> {
            val existing = eventsFlow.value[id] ?: return Result.failure(DataError.Local(message = "Not found"))
            eventsFlow.value = eventsFlow.value + (id to existing.copy(telegramStatus = status))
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
            Result.success(evidenceFilesByEvent[eventId].orEmpty())

        override suspend fun deleteEvent(id: String): Result<Unit> {
            deletedEventIds.add(id)
            if (deleteResult.isSuccess) {
                eventsFlow.value = eventsFlow.value - id
            }
            return deleteResult
        }

        override suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int> = Result.success(0)
        override suspend fun deleteAllEvents(): Result<Unit> = Result.success(Unit)
    }
}
