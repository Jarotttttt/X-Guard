package com.xguard.app.domain.repository

import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.TelegramAlertStatus
import kotlinx.coroutines.flow.Flow

interface IntrusionRepository {
    fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>>
    fun observeEventCount(): Flow<Int>
    fun observeLatestEvent(): Flow<IntrusionEvent?>
    fun observeEventById(id: String): Flow<IntrusionEvent?>
    suspend fun insertEvent(event: IntrusionEvent): Result<Unit>
    suspend fun updateAlarmStatus(id: String, alarmStatus: AlarmStatus): Result<Unit>
    suspend fun updateLocation(
        id: String,
        latitude: Double?,
        longitude: Double?,
        accuracy: Float?,
        locationTimestamp: Long?,
        locationSource: String?,
    ): Result<Unit>
    suspend fun updateTelegramStatus(id: String, status: TelegramAlertStatus): Result<Unit>
    suspend fun updatePhoto(id: String, photoPath: String?, photoStatus: PhotoStatus): Result<Unit>
    suspend fun insertEvidenceFile(evidenceFile: EvidenceFile): Result<Unit>
    suspend fun markSessionEventsUnlocked(sinceTimestamp: Long, unlockedAt: Long): Result<Unit>
    suspend fun getEvidenceFilesForEvent(eventId: String): Result<List<EvidenceFile>>
    suspend fun deleteEvent(id: String): Result<Unit>
    suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int>
    suspend fun deleteAllEvents(): Result<Unit>
}
