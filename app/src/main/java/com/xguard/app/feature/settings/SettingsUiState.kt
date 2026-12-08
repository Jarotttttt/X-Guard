package com.xguard.app.feature.settings

import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.feature.permissions.DeviceReadiness

enum class SettingsFeedback {
    NONE,
    TEST_ALARM_SENT,
    NOTIFICATION_PERMISSION_REQUIRED,
    ALARM_TEST_FAILED,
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
    val alarmEnabled: Boolean = true,
    val alarmSoundUri: String? = null,
    val alarmChannelVersion: Int = 1,
    val cameraEnabled: Boolean = false,
    val telegramEnabled: Boolean = false,
    val telegramBotToken: String? = null,
    val telegramChatId: String? = null,
    val readiness: DeviceReadiness = DeviceReadiness(),
    val isDeletingAll: Boolean = false,
    val isTestingAlarm: Boolean = false,
    val feedback: SettingsFeedback = SettingsFeedback.NONE,
)
