package com.xguard.app.feature.settings

import com.xguard.app.domain.model.CameraCaptureMode
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.feature.permissions.DeviceReadiness

enum class SettingsFeedback {
    NONE,
    TEST_ALARM_SENT,
    NOTIFICATION_PERMISSION_REQUIRED,
    ALARM_TEST_FAILED,
    TEST_TELEGRAM_SENT,
    TELEGRAM_TEST_FAILED,
    ADMIN_DEACTIVATED,
    ADMIN_DEACTIVATE_FAILED,
    ALARM_SOUND_UPDATED,
    SAVE_FAILED,
}

data class SettingsUiState(
    val protectionEnabled: Boolean = false,
    val attemptThreshold: Int = SecuritySettings.DEFAULT_THRESHOLD,
    val retentionDays: Int = SecuritySettings.DEFAULT_RETENTION_DAYS,
    val locationEnabled: Boolean = false,
    val hasAnyLocationPermission: Boolean = false,
    val hasFineLocationPermission: Boolean = false,
    val hasBackgroundLocationPermission: Boolean = true,
    val alarmEnabled: Boolean = true,
    val alarmSoundUri: String? = null,
    val alarmChannelVersion: Int = 1,
    val alarmDurationMinutes: Int = SecuritySettings.DEFAULT_ALARM_DURATION_MINUTES,
    val isAlarmRinging: Boolean = false,
    val cameraEnabled: Boolean = false,
    val cameraCaptureMode: CameraCaptureMode = CameraCaptureMode.FRONT,
    val hasCameraPermission: Boolean = false,
    val hasFrontCamera: Boolean = true,
    val hasBackCamera: Boolean = true,
    val telegramEnabled: Boolean = false,
    val telegramBotToken: String? = null,
    val telegramChatId: String? = null,
    val isDetectingTelegramChatId: Boolean = false,
    val detectedTelegramChatId: String? = null,
    val telegramDetectError: String? = null,
    val isTestingTelegram: Boolean = false,
    val telegramTestErrorMessage: String? = null,
    val readiness: DeviceReadiness = DeviceReadiness(),
    val isDeletingAll: Boolean = false,
    val isTestingAlarm: Boolean = false,
    val feedback: SettingsFeedback = SettingsFeedback.NONE,
)
