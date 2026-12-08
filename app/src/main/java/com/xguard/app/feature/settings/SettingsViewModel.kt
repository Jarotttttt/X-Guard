package com.xguard.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xguard.app.core.common.DataError
import com.xguard.app.core.notifications.NotificationChannelManager
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.CameraCaptureMode
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.DeleteAllDataUseCase
import com.xguard.app.domain.usecase.DetectTelegramChatIdUseCase
import com.xguard.app.domain.usecase.TestSecurityAlarmUseCase
import com.xguard.app.domain.usecase.TestTelegramAlertUseCase
import com.xguard.app.feature.permissions.DeviceReadiness
import com.xguard.app.service.admin.DeviceAdminController
import com.xguard.app.service.alarm.AlarmAudioController
import com.xguard.app.service.alarm.SecurityAlarmService
import com.xguard.app.service.camera.CameraPermissionChecker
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
    data object RequestCameraPermission : SettingsEffect
    data object OpenChannelSettings : SettingsEffect
    data class LaunchRingtonePicker(val currentSoundUri: String?) : SettingsEffect
    data object NavigateToOnboarding : SettingsEffect
}

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val deleteAllDataUseCase: DeleteAllDataUseCase,
    private val testSecurityAlarmUseCase: TestSecurityAlarmUseCase,
    private val detectTelegramChatIdUseCase: DetectTelegramChatIdUseCase,
    private val testTelegramAlertUseCase: TestTelegramAlertUseCase,
    private val notificationChannelManager: NotificationChannelManager,
    private val retentionScheduler: RetentionScheduler,
    private val deviceAdminController: DeviceAdminController,
    private val notificationPermissionChecker: NotificationPermissionChecker,
    private val locationPermissionChecker: LocationPermissionChecker,
    private val cameraPermissionChecker: CameraPermissionChecker,
    private val securityAlarmService: SecurityAlarmService? = null,
    private val alarmAudioController: AlarmAudioController? = null,
) : ViewModel() {

    private val permissionReadinessState = MutableStateFlow(readPermissionAndReadinessState())
    private val actionFlagsState = MutableStateFlow(ActionFlags())
    private val telegramTransientState = MutableStateFlow(TelegramTransientState())
    private val feedbackState = MutableStateFlow(SettingsFeedback.NONE)

    private val _effects = Channel<SettingsEffect>(Channel.BUFFERED)
    val effects: Flow<SettingsEffect> = _effects.receiveAsFlow()

    private val alarmRingingFlow: Flow<Boolean> =
        alarmAudioController?.isPlaying ?: MutableStateFlow(false)

    val uiState: StateFlow<SettingsUiState> = combine(
        combine(
            settingsRepository.settings,
            permissionReadinessState,
            actionFlagsState,
            telegramTransientState,
            feedbackState,
        ) { settings, permissionReadiness, flags, telegramTransient, feedback ->
            SettingsUiState(
                protectionEnabled = settings.protectionEnabled,
                attemptThreshold = settings.attemptThreshold,
                retentionDays = settings.retentionDays,
                locationEnabled = settings.locationEnabled,
                hasAnyLocationPermission = permissionReadiness.hasAnyLocationPermission,
                hasFineLocationPermission = permissionReadiness.hasFineLocationPermission,
                hasBackgroundLocationPermission = permissionReadiness.hasBackgroundLocationPermission,
                alarmEnabled = settings.alarmEnabled,
                alarmSoundUri = settings.alarmSoundUri,
                alarmChannelVersion = settings.alarmChannelVersion,
                alarmDurationMinutes = settings.alarmDurationMinutes,
                cameraEnabled = settings.cameraEnabled,
                cameraCaptureMode = settings.cameraCaptureMode,
                hasCameraPermission = permissionReadiness.hasCameraPermission,
                hasFrontCamera = permissionReadiness.hasFrontCamera,
                hasBackCamera = permissionReadiness.hasBackCamera,
                telegramEnabled = settings.telegramEnabled,
                telegramBotToken = settings.telegramBotToken,
                telegramChatId = settings.telegramChatId,
                isDetectingTelegramChatId = flags.isDetectingTelegramChatId,
                detectedTelegramChatId = telegramTransient.detectedTelegramChatId,
                telegramDetectError = telegramTransient.telegramDetectError,
                isTestingTelegram = flags.isTestingTelegram,
                telegramTestErrorMessage = telegramTransient.telegramTestErrorMessage,
                readiness = permissionReadiness.readiness,
                isDeletingAll = flags.isDeletingAll,
                isTestingAlarm = flags.isTestingAlarm,
                feedback = feedback,
            )
        },
        alarmRingingFlow,
    ) { state, isAlarmRinging ->
        state.copy(isAlarmRinging = isAlarmRinging)
    }
        .catch { throwable ->
            if (throwable is CancellationException) throw throwable
            val currentPermissions = permissionReadinessState.value
            val currentFlags = actionFlagsState.value
            val currentTelegram = telegramTransientState.value
            emit(
                SettingsUiState(
                    hasAnyLocationPermission = currentPermissions.hasAnyLocationPermission,
                    hasFineLocationPermission = currentPermissions.hasFineLocationPermission,
                    hasBackgroundLocationPermission = currentPermissions.hasBackgroundLocationPermission,
                    hasCameraPermission = currentPermissions.hasCameraPermission,
                    hasFrontCamera = currentPermissions.hasFrontCamera,
                    hasBackCamera = currentPermissions.hasBackCamera,
                    isDetectingTelegramChatId = currentFlags.isDetectingTelegramChatId,
                    detectedTelegramChatId = currentTelegram.detectedTelegramChatId,
                    telegramDetectError = currentTelegram.telegramDetectError,
                    isTestingTelegram = currentFlags.isTestingTelegram,
                    telegramTestErrorMessage = currentTelegram.telegramTestErrorMessage,
                    readiness = currentPermissions.readiness,
                    isDeletingAll = currentFlags.isDeletingAll,
                    isTestingAlarm = currentFlags.isTestingAlarm,
                    feedback = SettingsFeedback.SAVE_FAILED,
                ),
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SettingsUiState(
                hasAnyLocationPermission = permissionReadinessState.value.hasAnyLocationPermission,
                hasFineLocationPermission = permissionReadinessState.value.hasFineLocationPermission,
                hasBackgroundLocationPermission = permissionReadinessState.value.hasBackgroundLocationPermission,
                hasCameraPermission = permissionReadinessState.value.hasCameraPermission,
                hasFrontCamera = permissionReadinessState.value.hasFrontCamera,
                hasBackCamera = permissionReadinessState.value.hasBackCamera,
                readiness = permissionReadinessState.value.readiness,
            ),
        )

    fun onProtectionToggled(enabled: Boolean) {
        viewModelScope.launch {
            val result = settingsRepository.setProtectionEnabled(enabled)
            if (result.isSuccess) {
                clearFeedback()
            } else {
                setSaveFailedFeedback()
            }
        }
    }

    fun onThresholdChanged(threshold: Int) {
        viewModelScope.launch {
            val normalized = SecuritySettings.normalizeThreshold(threshold)
            val result = settingsRepository.setAttemptThreshold(normalized)
            if (result.isSuccess) {
                clearFeedback()
            } else {
                setSaveFailedFeedback()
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
        telegramTransientState.value = telegramTransientState.value.copy(telegramTestErrorMessage = null)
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
                clearFeedback()
                if (normalized < previousDays) {
                    retentionScheduler.triggerImmediateCleanup()
                }
            } else {
                setSaveFailedFeedback()
            }
        }
    }

    fun onLocationToggled(enabled: Boolean) {
        viewModelScope.launch {
            val result = settingsRepository.setLocationEnabled(enabled)
            if (result.isSuccess) {
                clearFeedback()
                if (enabled && !locationPermissionChecker.hasAnyLocationPermission()) {
                    _effects.send(SettingsEffect.RequestLocationPermission)
                }
            } else {
                setSaveFailedFeedback()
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
            if (result.isSuccess) {
                clearFeedback()
                if (enabled && !cameraPermissionChecker.hasCameraPermission()) {
                    _effects.send(SettingsEffect.RequestCameraPermission)
                }
            } else {
                setSaveFailedFeedback()
            }
        }
    }

    fun onCameraCaptureModeSelected(mode: CameraCaptureMode) {
        viewModelScope.launch {
            val result = settingsRepository.setCameraCaptureMode(mode)
            if (result.isSuccess) {
                clearFeedback()
            } else {
                setSaveFailedFeedback()
            }
        }
    }

    fun onRequestCameraPermission() {
        viewModelScope.launch {
            _effects.send(SettingsEffect.RequestCameraPermission)
        }
    }

    fun onTelegramToggled(enabled: Boolean) {
        viewModelScope.launch {
            val result = settingsRepository.setTelegramEnabled(enabled)
            if (result.isSuccess) {
                clearFeedback()
            } else {
                setSaveFailedFeedback()
            }
        }
    }

    fun onTelegramConfigSaved(botToken: String?, chatId: String?) {
        viewModelScope.launch {
            val result = settingsRepository.setTelegramConfig(botToken = botToken, chatId = chatId)
            if (result.isSuccess) {
                if (!botToken.isNullOrBlank() && !chatId.isNullOrBlank()) {
                    settingsRepository.setTelegramEnabled(true)
                }
                clearFeedback()
            } else {
                setSaveFailedFeedback()
            }
        }
    }

    fun detectTelegramChatId(botToken: String) {
        if (actionFlagsState.value.isDetectingTelegramChatId) return
        viewModelScope.launch {
            actionFlagsState.value = actionFlagsState.value.copy(isDetectingTelegramChatId = true)
            telegramTransientState.value = telegramTransientState.value.copy(
                detectedTelegramChatId = null,
                telegramDetectError = null,
            )
            try {
                val result = detectTelegramChatIdUseCase(botToken)
                result.fold(
                    onSuccess = { chatId ->
                        telegramTransientState.value = telegramTransientState.value.copy(
                            detectedTelegramChatId = chatId,
                            telegramDetectError = null,
                        )
                    },
                    onFailure = { throwable ->
                        telegramTransientState.value = telegramTransientState.value.copy(
                            detectedTelegramChatId = null,
                            telegramDetectError = sanitizeTelegramError(
                                throwable = throwable,
                                botToken = botToken,
                                fallback = DEFAULT_DETECT_CHAT_ID_ERROR,
                            ),
                        )
                    },
                )
            } finally {
                actionFlagsState.value = actionFlagsState.value.copy(isDetectingTelegramChatId = false)
            }
        }
    }

    fun onTelegramDialogOpenedOrDismissed() {
        telegramTransientState.value = telegramTransientState.value.copy(
            detectedTelegramChatId = null,
            telegramDetectError = null,
        )
    }

    fun onTestTelegram() {
        if (actionFlagsState.value.isTestingTelegram) return
        viewModelScope.launch {
            actionFlagsState.value = actionFlagsState.value.copy(isTestingTelegram = true)
            try {
                val currentSettings = settingsRepository.getCurrentSettings().getOrNull()
                val token = currentSettings?.telegramBotToken ?: uiState.value.telegramBotToken.orEmpty()
                val chatId = currentSettings?.telegramChatId ?: uiState.value.telegramChatId.orEmpty()
                val result = testTelegramAlertUseCase(botToken = token, chatId = chatId)
                result.fold(
                    onSuccess = {
                        telegramTransientState.value = telegramTransientState.value.copy(
                            telegramTestErrorMessage = null,
                        )
                        feedbackState.value = SettingsFeedback.TEST_TELEGRAM_SENT
                    },
                    onFailure = { throwable ->
                        telegramTransientState.value = telegramTransientState.value.copy(
                            telegramTestErrorMessage = sanitizeTelegramError(
                                throwable = throwable,
                                botToken = token,
                                fallback = DEFAULT_TEST_TELEGRAM_ERROR,
                            ),
                        )
                        feedbackState.value = SettingsFeedback.TELEGRAM_TEST_FAILED
                    },
                )
            } finally {
                actionFlagsState.value = actionFlagsState.value.copy(isTestingTelegram = false)
            }
        }
    }

    fun onAlarmToggled(enabled: Boolean) {
        viewModelScope.launch {
            val result = settingsRepository.setAlarmEnabled(enabled)
            if (result.isSuccess) {
                if (!enabled) {
                    securityAlarmService?.cancelAllAlarms()
                }
                clearFeedback()
            } else {
                setSaveFailedFeedback()
            }
        }
    }

    fun onAlarmDurationSelected(minutes: Int) {
        viewModelScope.launch {
            val normalized = SecuritySettings.normalizeAlarmDurationMinutes(minutes)
            val result = settingsRepository.setAlarmDurationMinutes(normalized)
            if (result.isSuccess) {
                clearFeedback()
            } else {
                setSaveFailedFeedback()
            }
        }
    }

    fun onStopAlarm() {
        securityAlarmService?.cancelAllAlarms()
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
                    telegramTransientState.value = telegramTransientState.value.copy(
                        telegramTestErrorMessage = null,
                    )
                    feedbackState.value = SettingsFeedback.ALARM_SOUND_UPDATED
                },
                onFailure = {
                    setSaveFailedFeedback()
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
                telegramTransientState.value = telegramTransientState.value.copy(
                    telegramTestErrorMessage = null,
                )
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
                    setSaveFailedFeedback()
                }
            } finally {
                actionFlagsState.value = actionFlagsState.value.copy(isDeletingAll = false)
            }
        }
    }

    fun refreshReadiness() {
        val updated = readPermissionAndReadinessState()
        permissionReadinessState.value = updated
        when (feedbackState.value) {
            SettingsFeedback.ADMIN_DEACTIVATED -> if (updated.readiness.isDeviceAdminActive) {
                clearFeedback()
            }
            SettingsFeedback.NOTIFICATION_PERMISSION_REQUIRED -> if (updated.readiness.canPostNotifications) {
                clearFeedback()
            }
            else -> Unit
        }
    }

    private fun clearFeedback() {
        telegramTransientState.value = telegramTransientState.value.copy(telegramTestErrorMessage = null)
        feedbackState.value = SettingsFeedback.NONE
    }

    private fun setSaveFailedFeedback() {
        telegramTransientState.value = telegramTransientState.value.copy(telegramTestErrorMessage = null)
        feedbackState.value = SettingsFeedback.SAVE_FAILED
    }

    private fun sanitizeTelegramError(
        throwable: Throwable,
        botToken: String,
        fallback: String,
    ): String {
        val trimmedToken = botToken.trim()
        val raw = throwable.message?.trim()?.takeIf { it.isNotEmpty() } ?: fallback
        return if (trimmedToken.isNotEmpty()) {
            raw.replace(trimmedToken, "[REDACTED]")
        } else {
            raw
        }
    }

    private fun readPermissionAndReadinessState(): PermissionAndReadinessState =
        PermissionAndReadinessState(
            readiness = DeviceReadiness(
                isDeviceAdminSupported = deviceAdminController.isDeviceAdminSupported(),
                isDeviceAdminActive = deviceAdminController.isDeviceAdminActive(),
                isLockScreenSecure = deviceAdminController.isLockScreenSecure(),
                canPostNotifications = notificationPermissionChecker.canPostNotifications(),
            ),
            hasAnyLocationPermission = locationPermissionChecker.hasAnyLocationPermission(),
            hasFineLocationPermission = locationPermissionChecker.hasFineLocationPermission(),
            hasBackgroundLocationPermission = locationPermissionChecker.hasBackgroundLocationPermission(),
            hasCameraPermission = cameraPermissionChecker.hasCameraPermission(),
            hasFrontCamera = cameraPermissionChecker.hasFrontCamera(),
            hasBackCamera = cameraPermissionChecker.hasBackCamera(),
        )

    private data class PermissionAndReadinessState(
        val readiness: DeviceReadiness = DeviceReadiness(),
        val hasAnyLocationPermission: Boolean = false,
        val hasFineLocationPermission: Boolean = false,
        val hasBackgroundLocationPermission: Boolean = true,
        val hasCameraPermission: Boolean = false,
        val hasFrontCamera: Boolean = true,
        val hasBackCamera: Boolean = true,
    )

    private data class TelegramTransientState(
        val detectedTelegramChatId: String? = null,
        val telegramDetectError: String? = null,
        val telegramTestErrorMessage: String? = null,
    )

    private data class ActionFlags(
        val isDeletingAll: Boolean = false,
        val isTestingAlarm: Boolean = false,
        val isDetectingTelegramChatId: Boolean = false,
        val isTestingTelegram: Boolean = false,
    )

    private companion object {
        const val DEFAULT_DETECT_CHAT_ID_ERROR =
            "Kirim /start ke bot Telegram Anda terlebih dahulu."
        const val DEFAULT_TEST_TELEGRAM_ERROR =
            "Uji kirim Telegram gagal. Periksa token, Chat ID, dan koneksi internet."
    }
}
