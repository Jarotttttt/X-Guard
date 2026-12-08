package com.xguard.app.domain.model

data class EvidenceFile(
    val id: String,
    val eventId: String,
    val filePath: String,
    val mimeType: String,
    val fileSize: Long,
    val createdAt: Long,
)
