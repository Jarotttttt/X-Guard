package com.xguard.app.data.repository

import android.database.sqlite.SQLiteException
import com.xguard.app.core.common.DataError
import com.xguard.app.core.common.DispatchersProvider
import com.xguard.app.data.local.dao.EvidenceFileDao
import com.xguard.app.data.local.dao.IntrusionEventDao
import com.xguard.app.data.local.entity.toDomain
import com.xguard.app.data.local.entity.toEntity
import com.xguard.app.data.storage.EvidenceStorageManager
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.domain.repository.IntrusionRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class IntrusionRepositoryImpl(
    private val intrusionEventDao: IntrusionEventDao,
    private val evidenceFileDao: EvidenceFileDao,
    private val storageManager: EvidenceStorageManager,
    private val dispatchers: DispatchersProvider,
) : IntrusionRepository {

    override fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>> =
        intrusionEventDao.observeEventsBetween(startMillis, endMillis)
            .map { entities -> entities.map { it.toDomain() } }
            .asLocalDatabaseFlow()

    override fun observeEventCount(): Flow<Int> =
        intrusionEventDao.observeEventCount()
            .asLocalDatabaseFlow()

    override fun observeLatestEvent(): Flow<IntrusionEvent?> =
        intrusionEventDao.observeLatestEvent()
            .map { entity -> entity?.toDomain() }
            .asLocalDatabaseFlow()

    override fun observeEventById(id: String): Flow<IntrusionEvent?> =
        intrusionEventDao.observeEventById(id)
            .map { entity -> entity?.toDomain() }
            .asLocalDatabaseFlow()

    override suspend fun insertEvent(event: IntrusionEvent): Result<Unit> = runLocalOperation {
        intrusionEventDao.insertEvent(event.toEntity())
    }

    override suspend fun updateAlarmStatus(id: String, alarmStatus: AlarmStatus): Result<Unit> =
        runLocalOperation {
            intrusionEventDao.updateAlarmStatus(id = id, alarmStatus = alarmStatus.name)
        }

    override suspend fun updateLocation(
        id: String,
        latitude: Double?,
        longitude: Double?,
        accuracy: Float?,
        locationTimestamp: Long?,
        locationSource: String?,
    ): Result<Unit> = runLocalOperation {
        intrusionEventDao.updateLocation(
            id = id,
            latitude = latitude,
            longitude = longitude,
            accuracy = accuracy,
            locationTimestamp = locationTimestamp,
            locationSource = locationSource,
        )
    }

    override suspend fun updateTelegramStatus(id: String, status: TelegramAlertStatus): Result<Unit> =
        runLocalOperation {
            intrusionEventDao.updateTelegramStatus(id = id, telegramStatus = status.name)
        }

    override suspend fun updatePhoto(
        id: String,
        photoPath: String?,
        photoStatus: PhotoStatus,
    ): Result<Unit> = runLocalOperation {
        intrusionEventDao.updatePhoto(
            id = id,
            photoPath = photoPath,
            photoStatus = photoStatus.name,
        )
    }

    override suspend fun insertEvidenceFile(evidenceFile: EvidenceFile): Result<Unit> =
        runLocalOperation {
            evidenceFileDao.insertEvidenceFile(evidenceFile.toEntity())
        }

    override suspend fun markSessionEventsUnlocked(sinceTimestamp: Long, unlockedAt: Long): Result<Unit> =
        runLocalOperation {
            intrusionEventDao.markSessionEventsUnlocked(
                sinceTimestamp = sinceTimestamp,
                unlockedAt = unlockedAt,
            )
        }

    override suspend fun getEvidenceFilesForEvent(eventId: String): Result<List<EvidenceFile>> =
        runLocalOperation {
            evidenceFileDao.getEvidenceFilesForEvent(eventId).map { it.toDomain() }
        }

    override suspend fun deleteEvent(id: String): Result<Unit> = runLocalOperation {
        val pathsToDelete = buildSet {
            evidenceFileDao.getEvidenceFilesForEvent(id).forEach { add(it.filePath) }
            intrusionEventDao.getEventById(id)?.photoPath?.let(::add)
        }
        pathsToDelete.forEach { path ->
            storageManager.deleteFileSafely(path)
        }
        intrusionEventDao.deleteEventById(id)
    }

    override suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int> = runLocalOperation {
        val expiredIds = intrusionEventDao.getExpiredEventIds(cutoffMillis)
        if (expiredIds.isEmpty()) {
            return@runLocalOperation 0
        }
        val pathsToDelete = buildSet {
            intrusionEventDao.getExpiredPhotoPaths(cutoffMillis).forEach(::add)
            expiredIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                evidenceFileDao.getEvidenceFilesForEvents(chunk).forEach { add(it.filePath) }
            }
        }
        pathsToDelete.forEach { path ->
            storageManager.deleteFileSafely(path)
        }
        intrusionEventDao.deleteEventsBefore(cutoffMillis)
    }

    override suspend fun deleteAllEvents(): Result<Unit> = runLocalOperation {
        if (!storageManager.clearAllEvidence()) {
            throw IOException("Failed to clear evidence directory")
        }
        intrusionEventDao.deleteAllEvents()
    }

    private fun <T> Flow<T>.asLocalDatabaseFlow(): Flow<T> =
        catch { throwable ->
            if (throwable is SQLiteException) throw DataError.Local(cause = throwable) else throw throwable
        }.flowOn(dispatchers.io)

    private suspend inline fun <T> runLocalOperation(
        crossinline block: suspend () -> T,
    ): Result<T> = withContext(dispatchers.io) {
        try {
            Result.success(block())
        } catch (cancellationException: CancellationException) {
            throw cancellationException
        } catch (e: SQLiteException) {
            Result.failure(DataError.Local(cause = e))
        } catch (e: IOException) {
            Result.failure(DataError.Local(cause = e))
        } catch (e: SecurityException) {
            Result.failure(DataError.Local(cause = e))
        }
    }

    private companion object {
        const val SQLITE_BIND_CHUNK_SIZE = 500
    }
}
