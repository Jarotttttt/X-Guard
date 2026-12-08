package com.xguard.app.feature.event_detail

import app.cash.turbine.test
import com.xguard.app.core.common.DataError
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.usecase.DeleteEventUseCase
import com.xguard.app.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EventDetailViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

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

    private fun createViewModel(
        eventId: String,
        repository: FakeIntrusionRepository,
    ): EventDetailViewModel = EventDetailViewModel(
        eventId = eventId,
        intrusionRepository = repository,
        deleteEventUseCase = DeleteEventUseCase(intrusionRepository = repository),
    )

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
        override suspend fun updateEmailStatus(
            id: String,
            emailStatus: com.xguard.app.domain.model.EmailStatus,
        ): Result<Unit> = Result.success(Unit)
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
