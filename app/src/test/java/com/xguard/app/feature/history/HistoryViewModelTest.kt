package com.xguard.app.feature.history

import app.cash.turbine.test
import com.xguard.app.core.common.Clock
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.DateFilter
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.usecase.DateFilterRangeResolver
import com.xguard.app.domain.usecase.GetHistoryUseCase
import com.xguard.app.testing.MainDispatcherRule
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val jakartaZone: ZoneId = ZoneId.of("Asia/Jakarta")
    private val nowMillis: Long = LocalDateTime.of(2026, 12, 7, 14, 0, 0)
        .atZone(jakartaZone)
        .toInstant()
        .toEpochMilli()

    private val todayEvent = createEvent(
        id = "evt-today",
        timestamp = LocalDateTime.of(2026, 12, 7, 9, 30, 0)
            .atZone(jakartaZone)
            .toInstant()
            .toEpochMilli(),
        unlockedAfterTimestamp = LocalDateTime.of(2026, 12, 7, 9, 35, 0)
            .atZone(jakartaZone)
            .toInstant()
            .toEpochMilli(),
    )
    private val threeDaysAgoEvent = createEvent(
        id = "evt-3d",
        timestamp = LocalDateTime.of(2026, 12, 4, 18, 0, 0)
            .atZone(jakartaZone)
            .toInstant()
            .toEpochMilli(),
    )
    private val twentyDaysAgoEvent = createEvent(
        id = "evt-20d",
        timestamp = LocalDateTime.of(2026, 11, 17, 11, 0, 0)
            .atZone(jakartaZone)
            .toInstant()
            .toEpochMilli(),
    )
    private val fortyDaysAgoEvent = createEvent(
        id = "evt-40d",
        timestamp = LocalDateTime.of(2026, 10, 28, 8, 0, 0)
            .atZone(jakartaZone)
            .toInstant()
            .toEpochMilli(),
    )

    @Test
    fun `initial filter is All and emits all stored events in descending order`() =
        runTest(mainRule.dispatcher) {
            val repo = FakeIntrusionRepository(
                listOf(fortyDaysAgoEvent, todayEvent, twentyDaysAgoEvent, threeDaysAgoEvent),
            )
            val viewModel = createViewModel(repo)

            viewModel.uiState.test {
                advanceUntilIdle()
                val state = expectMostRecentItem()
                assertEquals(DateFilter.All, state.selectedFilter)
                assertFalse(state.isLoading)
                assertEquals(
                    listOf("evt-today", "evt-3d", "evt-20d", "evt-40d"),
                    state.events.map { it.id },
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onSelectFilter updates events using DateFilterRangeResolver bounds`() =
        runTest(mainRule.dispatcher) {
            val repo = FakeIntrusionRepository(
                listOf(todayEvent, threeDaysAgoEvent, twentyDaysAgoEvent, fortyDaysAgoEvent),
            )
            val viewModel = createViewModel(repo)

            viewModel.uiState.test {
                advanceUntilIdle()
                assertEquals(4, expectMostRecentItem().events.size)

                viewModel.onSelectFilter(DateFilter.Today)
                advanceUntilIdle()
                val todayState = expectMostRecentItem()
                assertEquals(DateFilter.Today, todayState.selectedFilter)
                assertEquals(listOf("evt-today"), todayState.events.map { it.id })

                viewModel.onSelectFilter(DateFilter.Last7Days)
                advanceUntilIdle()
                val sevenDaysState = expectMostRecentItem()
                assertEquals(DateFilter.Last7Days, sevenDaysState.selectedFilter)
                assertEquals(listOf("evt-today", "evt-3d"), sevenDaysState.events.map { it.id })

                val newEventAfterFilterSelected = createEvent(
                    id = "evt-new",
                    timestamp = nowMillis + 60_000L,
                )
                repo.addEvent(newEventAfterFilterSelected)
                advanceUntilIdle()
                assertEquals(
                    listOf("evt-new", "evt-today", "evt-3d"),
                    expectMostRecentItem().events.map { it.id },
                )

                val customStart = LocalDateTime.of(2026, 11, 15, 0, 0)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli()
                val customEnd = LocalDateTime.of(2026, 12, 5, 0, 0)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli()
                val customFilter = DateFilter.CustomRange(customStart, customEnd)
                viewModel.onSelectFilter(customFilter)
                advanceUntilIdle()
                val customState = expectMostRecentItem()
                assertEquals(customFilter, customState.selectedFilter)
                assertEquals(listOf("evt-3d", "evt-20d"), customState.events.map { it.id })

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onEventClick emits NavigateToEventDetail effect`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel(FakeIntrusionRepository())

            viewModel.effects.test {
                viewModel.onEventClick("evt-123")
                assertEquals(HistoryEffect.NavigateToEventDetail("evt-123"), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `empty repository emits empty list with isLoading false`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel(FakeIntrusionRepository(emptyList()))

            viewModel.uiState.test {
                advanceUntilIdle()
                val state = expectMostRecentItem()
                assertFalse(state.isLoading)
                assertEquals(emptyList<IntrusionEvent>(), state.events)
                cancelAndIgnoreRemainingEvents()
            }
        }

    private fun createViewModel(repository: FakeIntrusionRepository): HistoryViewModel {
        val resolver = DateFilterRangeResolver(
            clock = object : Clock {
                override fun nowMillis(): Long = nowMillis
            },
            zoneId = jakartaZone,
        )
        return HistoryViewModel(
            getHistoryUseCase = GetHistoryUseCase(
                intrusionRepository = repository,
                rangeResolver = resolver,
            ),
        )
    }

    private fun createEvent(
        id: String,
        timestamp: Long,
        unlockedAfterTimestamp: Long? = null,
    ): IntrusionEvent = IntrusionEvent(
        id = id,
        timestamp = timestamp,
        failedAttempts = 3,
        unlockedAfterTimestamp = unlockedAfterTimestamp,
        alarmStatus = AlarmStatus.TRIGGERED,
    )

    private class FakeIntrusionRepository(
        initialEvents: List<IntrusionEvent> = emptyList(),
    ) : IntrusionRepository {
        private val eventsFlow = MutableStateFlow(initialEvents.sortedByDescending { it.timestamp })

        fun addEvent(event: IntrusionEvent) {
            eventsFlow.value = (eventsFlow.value + event).sortedByDescending { it.timestamp }
        }

        override fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>> =
            eventsFlow.map { events ->
                events.filter { event ->
                    val afterStart = startMillis == null || event.timestamp >= startMillis
                    val beforeEnd = endMillis == null || event.timestamp <= endMillis
                    afterStart && beforeEnd
                }
            }

        override fun observeEventCount(): Flow<Int> = eventsFlow.map { it.size }
        override fun observeLatestEvent(): Flow<IntrusionEvent?> = eventsFlow.map { it.firstOrNull() }
        override fun observeEventById(id: String): Flow<IntrusionEvent?> =
            eventsFlow.map { list -> list.firstOrNull { it.id == id } }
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
        override suspend fun markSessionEventsUnlocked(sinceTimestamp: Long, unlockedAt: Long): Result<Unit> =
            Result.success(Unit)
        override suspend fun getEvidenceFilesForEvent(eventId: String): Result<List<EvidenceFile>> =
            Result.success(emptyList())
        override suspend fun deleteEvent(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int> = Result.success(0)
        override suspend fun deleteAllEvents(): Result<Unit> = Result.success(Unit)
    }
}
