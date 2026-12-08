package com.xguard.app.domain.model

data class SecuritySettings(
    val onboardingCompleted: Boolean = false,
    val protectionEnabled: Boolean = false,
    val attemptThreshold: Int = DEFAULT_THRESHOLD,
    val alarmEnabled: Boolean = true,
    val alarmSoundUri: String? = null,
    val alarmChannelVersion: Int = 1,
    val retentionDays: Int = DEFAULT_RETENTION_DAYS,
    val sessionFailedAttempts: Int = 0,
    val sessionStartedAt: Long? = null,
    val lastAuthSuccessAt: Long? = null,
    val locationEnabled: Boolean = false,
    val cameraEnabled: Boolean = false,
    val cameraCaptureMode: CameraCaptureMode = CameraCaptureMode.FRONT,
    val telegramEnabled: Boolean = false,
    val telegramBotToken: String? = null,
    val telegramChatId: String? = null,
) {
    companion object {
        val ALLOWED_RETENTION_DAYS = setOf(7, 30, 90)
        const val MIN_THRESHOLD = 1
        const val MAX_THRESHOLD = 10
        const val DEFAULT_THRESHOLD = 3
        const val DEFAULT_RETENTION_DAYS = 30
        const val SILENT_SOUND_URI = ""

        fun normalizeThreshold(value: Int): Int = value.coerceIn(MIN_THRESHOLD, MAX_THRESHOLD)

        fun normalizeRetentionDays(days: Int): Int =
            if (days in ALLOWED_RETENTION_DAYS) days else DEFAULT_RETENTION_DAYS
    }
}
