package com.xguard.app.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xguard.app.core.common.DataError
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.TestSecurityAlarmUseCase
import com.xguard.app.feature.permissions.DeviceReadiness
import com.xguard.app.service.admin.DeviceAdminController
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface OnboardingEffect {
    data object NavigateToDashboard : OnboardingEffect
}

class OnboardingViewModel(
    private val settingsRepository: SettingsRepository,
    private val deviceAdminController: DeviceAdminController,
    private val notificationPermissionChecker: NotificationPermissionChecker,
    private val testSecurityAlarmUseCase: TestSecurityAlarmUseCase,
) : ViewModel() {

    private val currentStepState = MutableStateFlow(OnboardingStep.PRIVACY_AND_DISCLOSURE)
    private val consentAcceptedState = MutableStateFlow(false)
    private val readinessState = MutableStateFlow(readDeviceReadiness())
    private val actionFlagsState = MutableStateFlow(ActionFlags())
    private val feedbackState = MutableStateFlow(OnboardingFeedback.NONE)

    private val _effects = Channel<OnboardingEffect>(Channel.BUFFERED)
    val effects: Flow<OnboardingEffect> = _effects.receiveAsFlow()

    val uiState: StateFlow<OnboardingUiState> = combine(
        currentStepState,
        consentAcceptedState,
        readinessState,
        actionFlagsState,
        feedbackState,
    ) { step, consentAccepted, readiness, flags, feedback ->
        OnboardingUiState(
            currentStep = step,
            totalSteps = OnboardingStep.entries.size,
            consentAccepted = consentAccepted,
            readiness = readiness,
            isSubmitting = flags.isSubmitting,
            isTestingAlarm = flags.isTestingAlarm,
            feedback = feedback,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = OnboardingUiState(
            readiness = readinessState.value,
        ),
    )

    fun onConsentChanged(accepted: Boolean) {
        consentAcceptedState.value = accepted
    }

    fun onNextStep() {
        val current = currentStepState.value
        if (current == OnboardingStep.PRIVACY_AND_DISCLOSURE && !consentAcceptedState.value) {
            return
        }
        val nextIndex = (current.ordinal + 1).coerceAtMost(OnboardingStep.entries.lastIndex)
        currentStepState.value = OnboardingStep.entries[nextIndex]
        feedbackState.value = OnboardingFeedback.NONE
    }

    fun onPreviousStep() {
        val current = currentStepState.value
        val previousIndex = (current.ordinal - 1).coerceAtLeast(0)
        currentStepState.value = OnboardingStep.entries[previousIndex]
        feedbackState.value = OnboardingFeedback.NONE
    }

    fun refreshReadiness() {
        readinessState.value = readDeviceReadiness()
    }

    fun onTestAlarm() {
        if (actionFlagsState.value.isTestingAlarm) return
        viewModelScope.launch {
            actionFlagsState.value = actionFlagsState.value.copy(isTestingAlarm = true)
            try {
                val result = testSecurityAlarmUseCase()
                feedbackState.value = when {
                    result.isSuccess -> OnboardingFeedback.TEST_ALARM_SENT
                    result.exceptionOrNull() is DataError.PermissionDenied ->
                        OnboardingFeedback.NOTIFICATION_PERMISSION_REQUIRED
                    else -> OnboardingFeedback.ALARM_TEST_FAILED
                }
            } finally {
                actionFlagsState.value = actionFlagsState.value.copy(isTestingAlarm = false)
            }
        }
    }

    fun completeOnboarding(enableProtection: Boolean) {
        if (actionFlagsState.value.isSubmitting) return
        viewModelScope.launch {
            actionFlagsState.value = actionFlagsState.value.copy(isSubmitting = true)
            try {
                val protectionResult = settingsRepository.setProtectionEnabled(enableProtection)
                if (protectionResult.isFailure) {
                    feedbackState.value = OnboardingFeedback.SAVE_FAILED
                    return@launch
                }
                val onboardingResult = settingsRepository.setOnboardingCompleted(true)
                if (onboardingResult.isFailure) {
                    feedbackState.value = OnboardingFeedback.SAVE_FAILED
                    return@launch
                }
                _effects.send(OnboardingEffect.NavigateToDashboard)
            } finally {
                actionFlagsState.value = actionFlagsState.value.copy(isSubmitting = false)
            }
        }
    }

    private fun readDeviceReadiness(): DeviceReadiness = DeviceReadiness(
        isDeviceAdminSupported = deviceAdminController.isDeviceAdminSupported(),
        isDeviceAdminActive = deviceAdminController.isDeviceAdminActive(),
        isLockScreenSecure = deviceAdminController.isLockScreenSecure(),
        canPostNotifications = notificationPermissionChecker.canPostNotifications(),
    )

    private data class ActionFlags(
        val isSubmitting: Boolean = false,
        val isTestingAlarm: Boolean = false,
    )
}
