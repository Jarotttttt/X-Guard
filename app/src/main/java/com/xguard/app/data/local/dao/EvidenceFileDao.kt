package com.xguard.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.xguard.app.data.local.entity.EvidenceFileEntity

@Dao
interface EvidenceFileDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvidenceFile(file: EvidenceFileEntity)

    @Query("SELECT * FROM evidence_files WHERE eventId = :eventId")
    suspend fun getEvidenceFilesForEvent(eventId: String): List<EvidenceFileEntity>

    @Query("SELECT * FROM evidence_files WHERE eventId IN (:eventIds)")
    suspend fun getEvidenceFilesForEvents(eventIds: List<String>): List<EvidenceFileEntity>
}
