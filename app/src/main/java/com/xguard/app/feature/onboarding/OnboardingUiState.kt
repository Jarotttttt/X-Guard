package com.xguard.app.feature.onboarding

import com.xguard.app.feature.permissions.DeviceReadiness

enum class OnboardingStep(val stepNumber: Int) {
    PRIVACY_AND_DISCLOSURE(1),
    DEVICE_ADMIN(2),
    NOTIFICATIONS_AND_ALARM(3),
    READINESS_AND_ACTIVATION(4),
}

enum class OnboardingFeedback {
    NONE,
    TEST_ALARM_SENT,
    NOTIFICATION_PERMISSION_REQUIRED,
    ALARM_TEST_FAILED,
    SAVE_FAILED,
}

data class OnboardingUiState(
    val currentStep: OnboardingStep = OnboardingStep.PRIVACY_AND_DISCLOSURE,
    val totalSteps: Int = OnboardingStep.entries.size,
    val consentAccepted: Boolean = false,
    val readiness: DeviceReadiness = DeviceReadiness(),
    val isSubmitting: Boolean = false,
    val isTestingAlarm: Boolean = false,
    val feedback: OnboardingFeedback = OnboardingFeedback.NONE,
) {
    val canAdvanceFromCurrentStep: Boolean
        get() = when (currentStep) {
            OnboardingStep.PRIVACY_AND_DISCLOSURE -> consentAccepted
            OnboardingStep.DEVICE_ADMIN,
            OnboardingStep.NOTIFICATIONS_AND_ALARM,
            OnboardingStep.READINESS_AND_ACTIVATION,
            -> true
        }
}
