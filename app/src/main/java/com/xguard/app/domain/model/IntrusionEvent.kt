package com.xguard.app.domain.model

data class IntrusionEvent(
    val id: String,
    val timestamp: Long,
    val failedAttempts: Int,
    val unlockedAfterTimestamp: Long? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationAccuracy: Float? = null,
    val locationTimestamp: Long? = null,
    val locationSource: String? = null,
    val photoPath: String? = null,
    val photoStatus: PhotoStatus = PhotoStatus.NOT_ENABLED,
    val alarmStatus: AlarmStatus,
    val telegramStatus: TelegramAlertStatus = TelegramAlertStatus.NOT_CONFIGURED,
)
