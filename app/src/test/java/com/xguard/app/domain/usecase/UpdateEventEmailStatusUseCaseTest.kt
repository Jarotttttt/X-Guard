package com.xguard.app.domain.usecase

import com.xguard.app.core.common.DataError
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EmailStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.repository.IntrusionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateEventEmailStatusUseCaseTest {

    @Test
    fun `invoke delegates to intrusionRepository updateEmailStatus for each EmailStatus`() = runTest {
        val event = createRichEvent(emailStatus = EmailStatus.PENDING)
        val repository = FakeIntrusionRepository(initialEvents = listOf(event))
        val useCase = UpdateEventEmailStatusUseCase(repository)

        EmailStatus.entries.forEach { status ->
            val result = useCase(event.id, status)
            assertTrue(result.isSuccess)
            assertEquals(status, repository.storedEvents[event.id]?.emailStatus)
        }

        assertEquals(
            EmailStatus.entries.map { event.id to it },
            repository.updatedEmailStatuses,
        )
    }

    @Test
    fun `marking email status FAILED preserves full IntrusionEvent and never deletes local evidence`() = runTest {
        val originalEvent = createRichEvent(emailStatus = EmailStatus.PENDING)
        val repository = FakeIntrusionRepository(initialEvents = listOf(originalEvent))
        val useCase = UpdateEventEmailStatusUseCase(repository)

        val result = useCase(originalEvent.id, EmailStatus.FAILED)

        assertTrue(result.isSuccess)
        assertEquals(0, repository.deleteEventCalls)
        assertEquals(0, repository.deleteAllEventsCalls)
        assertEquals(1, repository.storedEvents.size)
        assertEquals(
            originalEvent.copy(emailStatus = EmailStatus.FAILED),
            repository.storedEvents[originalEvent.id],
        )
    }

    @Test
    fun `invoke propagates repository failures and unexpected exceptions as Result failure`() = runTest {
        val dbError = DataError.Local(message = "update email status failed")
        val failingRepoUseCase = UpdateEventEmailStatusUseCase(
            FakeIntrusionRepository(updateEmailStatusResult = Result.failure(dbError)),
        )

        val failedResult = failingRepoUseCase("evt-1", EmailStatus.SENT)
        assertTrue(failedResult.isFailure)
        assertEquals(dbError, failedResult.exceptionOrNull())

        val throwingUseCase = UpdateEventEmailStatusUseCase(
            FakeIntrusionRepository(onUpdateEmailStatus = { _, _ -> throw IllegalStateException("unexpected") }),
        )
        val thrownResult = throwingUseCase("evt-1", EmailStatus.FAILED)
        assertTrue(thrownResult.isFailure)
        assertTrue(thrownResult.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `invoke rethrows CancellationException without wrapping`() = runTest {
        val useCase = UpdateEventEmailStatusUseCase(
            FakeIntrusionRepository(
                onUpdateEmailStatus = { _, _ -> throw CancellationException("cancelled") },
            ),
        )

        var rethrown = false
        try {
            useCase("evt-1", EmailStatus.SENT)
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
    }

    private fun createRichEvent(emailStatus: EmailStatus): IntrusionEvent = IntrusionEvent(
        id = "evt-rich-1",
        timestamp = 1_765_156_530_000L,
        failedAttempts = 5,
        unlockedAfterTimestamp = 1_765_156_590_000L,
        latitude = -6.2088,
        longitude = 106.8456,
        locationAccuracy = 12.5f,
        locationTimestamp = 1_765_156_500_000L,
        locationSource = "Fused Last Known",
        photoPath = "/data/user/0/com.xguard.app/files/evidence/photo.jpg",
        photoStatus = PhotoStatus.NOT_ENABLED,
        alarmStatus = AlarmStatus.TRIGGERED,
        emailStatus = emailStatus,
    )

    private class FakeIntrusionRepository(
        initialEvents: List<IntrusionEvent> = emptyList(),
        private val updateEmailStatusResult: Result<Unit> = Result.success(Unit),
        private val onUpdateEmailStatus: (suspend (String, EmailStatus) -> Result<Unit>)? = null,
    ) : IntrusionRepository {
        val storedEvents = linkedMapOf<String, IntrusionEvent>().apply {
            initialEvents.forEach { put(it.id, it) }
        }
        private val eventsFlow = MutableStateFlow(storedEvents.values.toList())
        val updatedEmailStatuses = mutableListOf<Pair<String, EmailStatus>>()
        var deleteEventCalls = 0
            private set
        var deleteAllEventsCalls = 0
            private set

        override fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>> =
            eventsFlow

        override fun observeEventCount(): Flow<Int> = eventsFlow.map { it.size }
        override fun observeLatestEvent(): Flow<IntrusionEvent?> = eventsFlow.map { it.firstOrNull() }
        override fun observeEventById(id: String): Flow<IntrusionEvent?> =
            eventsFlow.map { list -> list.firstOrNull { it.id == id } }

        override suspend fun insertEvent(event: IntrusionEvent): Result<Unit> = Result.success(Unit)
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

        override suspend fun updateEmailStatus(id: String, emailStatus: EmailStatus): Result<Unit> {
            onUpdateEmailStatus?.let { return it(id, emailStatus) }
            if (updateEmailStatusResult.isFailure) {
                return updateEmailStatusResult
            }
            updatedEmailStatuses.add(id to emailStatus)
            storedEvents[id]?.let { existing ->
                storedEvents[id] = existing.copy(emailStatus = emailStatus)
                eventsFlow.value = storedEvents.values.toList()
            }
            return Result.success(Unit)
        }

        override suspend fun markSessionEventsUnlocked(sinceTimestamp: Long, unlockedAt: Long): Result<Unit> =
            Result.success(Unit)

        override suspend fun getEvidenceFilesForEvent(eventId: String): Result<List<EvidenceFile>> =
            Result.success(emptyList())

        override suspend fun deleteEvent(id: String): Result<Unit> {
            deleteEventCalls++
            storedEvents.remove(id)
            return Result.success(Unit)
        }

        override suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int> = Result.success(0)

        override suspend fun deleteAllEvents(): Result<Unit> {
            deleteAllEventsCalls++
            storedEvents.clear()
            return Result.success(Unit)
        }
    }
}
