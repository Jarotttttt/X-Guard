package com.xguard.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.xguard.app.data.local.entity.IntrusionEventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface IntrusionEventDao {

    @Query(
        """
        SELECT * FROM intrusion_events
        WHERE (:startMillis IS NULL OR timestamp >= :startMillis)
          AND (:endMillis IS NULL OR timestamp <= :endMillis)
        ORDER BY timestamp DESC
        """,
    )
    fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEventEntity>>

    @Query("SELECT COUNT(*) FROM intrusion_events")
    fun observeEventCount(): Flow<Int>

    @Query("SELECT * FROM intrusion_events ORDER BY timestamp DESC LIMIT 1")
    fun observeLatestEvent(): Flow<IntrusionEventEntity?>

    @Query("SELECT * FROM intrusion_events WHERE id = :id LIMIT 1")
    fun observeEventById(id: String): Flow<IntrusionEventEntity?>

    @Query("SELECT * FROM intrusion_events WHERE id = :id LIMIT 1")
    suspend fun getEventById(id: String): IntrusionEventEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: IntrusionEventEntity)

    @Query("UPDATE intrusion_events SET alarmStatus = :alarmStatus WHERE id = :id")
    suspend fun updateAlarmStatus(id: String, alarmStatus: String)

    @Query(
        """
        UPDATE intrusion_events
        SET latitude = :latitude,
            longitude = :longitude,
            locationAccuracy = :accuracy,
            locationTimestamp = :locationTimestamp,
            locationSource = :locationSource
        WHERE id = :id
        """,
    )
    suspend fun updateLocation(
        id: String,
        latitude: Double?,
        longitude: Double?,
        accuracy: Float?,
        locationTimestamp: Long?,
        locationSource: String?,
    )

    @Query("UPDATE intrusion_events SET emailStatus = :telegramStatus WHERE id = :id")
    suspend fun updateTelegramStatus(id: String, telegramStatus: String)

    @Query("UPDATE intrusion_events SET photoPath = :photoPath, photoStatus = :photoStatus WHERE id = :id")
    suspend fun updatePhoto(id: String, photoPath: String?, photoStatus: String)

    @Query(
        """
        UPDATE intrusion_events
        SET unlockedAfterTimestamp = :unlockedAt
        WHERE timestamp >= :sinceTimestamp
          AND unlockedAfterTimestamp IS NULL
        """,
    )
    suspend fun markSessionEventsUnlocked(sinceTimestamp: Long, unlockedAt: Long)

    @Query("DELETE FROM intrusion_events WHERE id = :id")
    suspend fun deleteEventById(id: String)

    @Query("DELETE FROM intrusion_events")
    suspend fun deleteAllEvents()

    @Query("SELECT id FROM intrusion_events WHERE timestamp < :cutoffMillis")
    suspend fun getExpiredEventIds(cutoffMillis: Long): List<String>

    @Query("SELECT photoPath FROM intrusion_events WHERE timestamp < :cutoffMillis AND photoPath IS NOT NULL")
    suspend fun getExpiredPhotoPaths(cutoffMillis: Long): List<String>

    @Query("DELETE FROM intrusion_events WHERE timestamp < :cutoffMillis")
    suspend fun deleteEventsBefore(cutoffMillis: Long): Int
}
