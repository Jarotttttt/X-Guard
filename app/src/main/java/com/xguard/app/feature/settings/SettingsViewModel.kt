package com.xguard.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xguard.app.core.common.DataError
import com.xguard.app.core.notifications.NotificationChannelManager
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.DeleteAllDataUseCase
import com.xguard.app.domain.usecase.TestSecurityAlarmUseCase
import com.xguard.app.feature.permissions.DeviceReadiness
import com.xguard.app.service.admin.DeviceAdminController
import com.xguard.app.service.location.LocationPermissionChecker
import com.xguard.app.worker.maintenance.RetentionScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SettingsEffect {
    data object RequestDeviceAdminActivation : SettingsEffect
    data object RequestNotificationPermission : SettingsEffect
    data object RequestLocationPermission : SettingsEffect
    data object OpenChannelSettings : SettingsEffect
    data class LaunchRingtonePicker(val currentSoundUri: String?) : SettingsEffect
    data object NavigateToOnboarding : SettingsEffect
}

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val deleteAllDataUseCase: DeleteAllDataUseCase,
    private val testSecurityAlarmUseCase: TestSecurityAlarmUseCase,
    private val notificationChannelManager: NotificationChannelManager,
    private val retentionScheduler: RetentionScheduler,
    private val deviceAdminController: DeviceAdminController,
    private val notificationPermissionChecker: NotificationPermissionChecker,
    private val locationPermissionChecker: LocationPermissionChecker,
) : ViewModel() {

    private val readinessState = MutableStateFlow(readDeviceReadiness())
    private val locationPermissionState = MutableStateFlow(readLocationPermissionState())
    private val actionFlagsState = MutableStateFlow(ActionFlags())
    private val feedbackState = MutableStateFlow(SettingsFeedback.NONE)

    private val _effects = Channel<SettingsEffect>(Channel.BUFFERED)
    val effects: Flow<SettingsEffect> = _effects.receiveAsFlow()

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        readinessState,
        locationPermissionState,
        actionFlagsState,
        feedbackState,
    ) { settings, readiness, locationPermission, flags, feedback ->
        SettingsUiState(
            protectionEnabled = settings.protectionEnabled,
            attemptThreshold = settings.attemptThreshold,
            retentionDays = settings.retentionDays,
            locationEnabled = settings.locationEnabled,
            hasAnyLocationPermission = locationPermission.hasAnyLocationPermission,
            hasFineLocationPermission = locationPermission.hasFineLocationPermission,
            alarmEnabled = settings.alarmEnabled,
            alarmSoundUri = settings.alarmSoundUri,
            alarmChannelVersion = settings.alarmChannelVersion,
            cameraEnabled = settings.cameraEnabled,
            telegramEnabled = settings.telegramEnabled,
            telegramBotToken = settings.telegramBotToken,
            telegramChatId = settings.telegramChatId,
            readiness = readiness,
            isDeletingAll = flags.isDeletingAll,
            isTestingAlarm = flags.isTestingAlarm,
            feedback = feedback,
        )
    }
        .catch { throwable ->
            if (throwable is CancellationException) throw throwable
            emit(
                SettingsUiState(
                    hasAnyLocationPermission = locationPermissionState.value.hasAnyLocationPermission,
                    hasFineLocationPermission = locationPermissionState.value.hasFineLocationPermission,
                    readiness = readinessState.value,
                    isDeletingAll = actionFlagsState.value.isDeletingAll,
                    isTestingAlarm = actionFlagsState.value.isTestingAlarm,
                    feedback = SettingsFeedback.SAVE_FAILED,
                ),
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SettingsUiState(
                hasAnyLocationPermission = locationPermissionState.value.hasAnyLocationPermission,
                hasFineLocationPermission = locationPermissionState.value.hasFineLocationPermission,
                readiness = readinessState.value,
            ),
        )

    fun onProtectionToggled(enabled: Boolean) {
        viewModelScope.launch {
            val result = settingsRepository.setProtectionEnabled(enabled)
            feedbackState.value = if (result.isSuccess) {
                SettingsFeedback.NONE
            } else {
                SettingsFeedback.SAVE_FAILED
            }
        }
    }

    fun onThresholdChanged(threshold: Int) {
        viewModelScope.launch {
            val normalized = SecuritySettings.normalizeThreshold(threshold)
            val result = settingsRepository.setAttemptThreshold(normalized)
            feedbackState.value = if (result.isSuccess) {
                SettingsFeedback.NONE
            } else {
                SettingsFeedback.SAVE_FAILED
            }
        }
    }

    fun onActivateDeviceAdmin() {
        viewModelScope.launch {
            _effects.send(SettingsEffect.RequestDeviceAdminActivation)
        }
    }

    fun onDeactivateDeviceAdmin() {
        val removed = deviceAdminController.removeActiveAdmin()
        refreshReadiness()
        feedbackState.value = if (removed) {
            SettingsFeedback.ADMIN_DEACTIVATED
        } else {
            SettingsFeedback.ADMIN_DEACTIVATE_FAILED
        }
    }

    fun onRetentionDaysSelected(days: Int) {
        viewModelScope.launch {
            val normalized = SecuritySettings.normalizeRetentionDays(days)
            val previousDays = settingsRepository.getCurrentSettings()
                .getOrNull()
                ?.retentionDays
                ?: SecuritySettings.DEFAULT_RETENTION_DAYS
            val result = settingsRepository.setRetentionDays(normalized)
            if (result.isSuccess) {
                feedbackState.value = SettingsFeedback.NONE
                if (normalized < previousDays) {
                    retentionScheduler.triggerImmediateCleanup()
                }
            } else {
                feedbackState.value = SettingsFeedback.SAVE_FAILED
            }
        }
    }

    fun onLocationToggled(enabled: Boolean) {
        viewModelScope.launch {
            val result = settingsRepository.setLocationEnabled(enabled)
            if (result.isSuccess) {
                feedbackState.value = SettingsFeedback.NONE
                if (enabled && !locationPermissionChecker.hasAnyLocationPermission()) {
                    _effects.send(SettingsEffect.RequestLocationPermission)
                }
            } else {
                feedbackState.value = SettingsFeedback.SAVE_FAILED
            }
        }
    }

    fun onRequestLocationPermission() {
        viewModelScope.launch {
            _effects.send(SettingsEffect.RequestLocationPermission)
        }
    }

    fun onCameraToggled(enabled: Boolean) {
        viewModelScope.launch {
            val result = settingsRepository.setCameraEnabled(enabled)
            feedbackState.value = if (result.isSuccess) {
                SettingsFeedback.NONE
            } else {
                SettingsFeedback.SAVE_FAILED
            }
        }
    }

    fun onTelegramToggled(enabled: Boolean) {
        viewModelScope.launch {
            val result = settingsRepository.setTelegramEnabled(enabled)
            feedbackState.value = if (result.isSuccess) {
                SettingsFeedback.NONE
            } else {
                SettingsFeedback.SAVE_FAILED
            }
        }
    }

    fun onTelegramConfigSaved(botToken: String?, chatId: String?) {
        viewModelScope.launch {
            val result = settingsRepository.setTelegramConfig(botToken = botToken, chatId = chatId)
            feedbackState.value = if (result.isSuccess) {
                SettingsFeedback.NONE
            } else {
                SettingsFeedback.SAVE_FAILED
            }
        }
    }

    fun onAlarmToggled(enabled: Boolean) {
        viewModelScope.launch {
            val result = settingsRepository.setAlarmEnabled(enabled)
            feedbackState.value = if (result.isSuccess) {
                SettingsFeedback.NONE
            } else {
                SettingsFeedback.SAVE_FAILED
            }
        }
    }

    fun onSelectAlarmSound() {
        viewModelScope.launch {
            val currentUri = settingsRepository.getCurrentSettings()
                .getOrNull()
                ?.alarmSoundUri
                ?: uiState.value.alarmSoundUri
            _effects.send(SettingsEffect.LaunchRingtonePicker(currentSoundUri = currentUri))
        }
    }

    fun onAlarmSoundSelected(soundUri: String?) {
        viewModelScope.launch {
            val result = settingsRepository.updateAlarmSound(soundUri)
            result.fold(
                onSuccess = { newVersion ->
                    notificationChannelManager.ensureChannel(
                        version = newVersion,
                        soundUri = soundUri,
                    )
                    notificationChannelManager.deletePreviousChannels(
                        currentVersion = newVersion,
                    )
                    feedbackState.value = SettingsFeedback.ALARM_SOUND_UPDATED
                },
                onFailure = {
                    feedbackState.value = SettingsFeedback.SAVE_FAILED
                },
            )
        }
    }

    fun onTestAlarm() {
        if (actionFlagsState.value.isTestingAlarm) return
        viewModelScope.launch {
            actionFlagsState.value = actionFlagsState.value.copy(isTestingAlarm = true)
            try {
                val result = testSecurityAlarmUseCase()
                feedbackState.value = when {
                    result.isSuccess -> SettingsFeedback.TEST_ALARM_SENT
                    result.exceptionOrNull() is DataError.PermissionDenied ->
                        SettingsFeedback.NOTIFICATION_PERMISSION_REQUIRED
                    else -> SettingsFeedback.ALARM_TEST_FAILED
                }
            } finally {
                actionFlagsState.value = actionFlagsState.value.copy(isTestingAlarm = false)
            }
        }
    }

    fun onOpenChannelSettings() {
        viewModelScope.launch {
            _effects.send(SettingsEffect.OpenChannelSettings)
        }
    }

    fun onRequestNotificationPermission() {
        viewModelScope.launch {
            _effects.send(SettingsEffect.RequestNotificationPermission)
        }
    }

    fun onDeleteAllConfirmed() {
        if (actionFlagsState.value.isDeletingAll) return
        viewModelScope.launch {
            actionFlagsState.value = actionFlagsState.value.copy(isDeletingAll = true)
            try {
                val result = deleteAllDataUseCase()
                if (result.isSuccess) {
                    refreshReadiness()
                    _effects.send(SettingsEffect.NavigateToOnboarding)
                } else {
                    feedbackState.value = SettingsFeedback.SAVE_FAILED
                }
            } finally {
                actionFlagsState.value = actionFlagsState.value.copy(isDeletingAll = false)
            }
        }
    }

    fun refreshReadiness() {
        val updated = readDeviceReadiness()
        readinessState.value = updated
        locationPermissionState.value = readLocationPermissionState()
        when (feedbackState.value) {
            SettingsFeedback.ADMIN_DEACTIVATED -> if (updated.isDeviceAdminActive) {
                feedbackState.value = SettingsFeedback.NONE
            }
            SettingsFeedback.NOTIFICATION_PERMISSION_REQUIRED -> if (updated.canPostNotifications) {
                feedbackState.value = SettingsFeedback.NONE
            }
            else -> Unit
        }
    }

    private fun readDeviceReadiness(): DeviceReadiness = DeviceReadiness(
        isDeviceAdminSupported = deviceAdminController.isDeviceAdminSupported(),
        isDeviceAdminActive = deviceAdminController.isDeviceAdminActive(),
        isLockScreenSecure = deviceAdminController.isLockScreenSecure(),
        canPostNotifications = notificationPermissionChecker.canPostNotifications(),
    )

    private fun readLocationPermissionState(): LocationPermissionState = LocationPermissionState(
        hasAnyLocationPermission = locationPermissionChecker.hasAnyLocationPermission(),
        hasFineLocationPermission = locationPermissionChecker.hasFineLocationPermission(),
    )

    private data class LocationPermissionState(
        val hasAnyLocationPermission: Boolean = false,
        val hasFineLocationPermission: Boolean = false,
    )

    private data class ActionFlags(
        val isDeletingAll: Boolean = false,
        val isTestingAlarm: Boolean = false,
    )
}
