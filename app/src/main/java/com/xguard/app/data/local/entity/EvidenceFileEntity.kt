package com.xguard.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.xguard.app.domain.model.EvidenceFile

@Entity(
    tableName = "evidence_files",
    foreignKeys = [
        ForeignKey(
            entity = IntrusionEventEntity::class,
            parentColumns = ["id"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["eventId"])],
)
data class EvidenceFileEntity(
    @PrimaryKey
    val id: String,
    val eventId: String,
    val filePath: String,
    val mimeType: String,
    val fileSize: Long,
    val createdAt: Long,
)

fun EvidenceFileEntity.toDomain(): EvidenceFile = EvidenceFile(
    id = id,
    eventId = eventId,
    filePath = filePath,
    mimeType = mimeType,
    fileSize = fileSize,
    createdAt = createdAt,
)

fun EvidenceFile.toEntity(): EvidenceFileEntity = EvidenceFileEntity(
    id = id,
    eventId = eventId,
    filePath = filePath,
    mimeType = mimeType,
    fileSize = fileSize,
    createdAt = createdAt,
)
