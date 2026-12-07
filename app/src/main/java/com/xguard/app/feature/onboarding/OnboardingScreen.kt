package com.xguard.app.feature.onboarding

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.xguard.app.R
import com.xguard.app.domain.model.ProtectionIssue
import com.xguard.app.feature.permissions.ReadinessChecklistCard
import com.xguard.app.ui.theme.LocalXGuardStatusColors
import com.xguard.app.ui.theme.XGuardIcons

@Composable
fun OnboardingScreen(
    state: OnboardingUiState,
    onConsentChanged: (Boolean) -> Unit,
    onNextStep: () -> Unit,
    onPreviousStep: () -> Unit,
    onRequestDeviceAdmin: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onTestAlarm: () -> Unit,
    onRefreshReadiness: () -> Unit,
    onCompleteOnboarding: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onOpenLockScreenSettings: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val resolvedOpenLockScreenSettings: () -> Unit =
        onOpenLockScreenSettings ?: { openSecuritySettings(context) }

    LifecycleResumeEffect(Unit) {
        onRefreshReadiness()
        onPauseOrDispose {}
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OnboardingHeader(state = state)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (state.currentStep) {
                        OnboardingStep.PRIVACY_AND_DISCLOSURE -> PrivacyAndDisclosureStep(
                            consentAccepted = state.consentAccepted,
                            onConsentChanged = onConsentChanged,
                        )
                        OnboardingStep.DEVICE_ADMIN -> DeviceAdminStep(
                            state = state,
                            onRequestDeviceAdmin = onRequestDeviceAdmin,
                        )
                        OnboardingStep.NOTIFICATIONS_AND_ALARM -> NotificationsAndAlarmStep(
                            state = state,
                            onRequestNotificationPermission = onRequestNotificationPermission,
                            onTestAlarm = onTestAlarm,
                        )
                        OnboardingStep.READINESS_AND_ACTIVATION -> ReadinessAndActivationStep(
                            state = state,
                            onRequestDeviceAdmin = onRequestDeviceAdmin,
                            onRequestNotificationPermission = onRequestNotificationPermission,
                            onOpenLockScreenSettings = resolvedOpenLockScreenSettings,
                        )
                    }

                    FeedbackBanner(feedback = state.feedback)
                }

                OnboardingFooter(
                    state = state,
                    onPreviousStep = onPreviousStep,
                    onNextStep = onNextStep,
                    onCompleteOnboarding = onCompleteOnboarding,
                )
            }
        }
    }
}

@Composable
private fun OnboardingHeader(state: OnboardingUiState) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = XGuardIcons.ShieldLogo,
                contentDescription = stringResource(R.string.dashboard_logo_content_description),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Text(
            text = stringResource(
                R.string.onboarding_step_indicator,
                state.currentStep.stepNumber,
                state.totalSteps,
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(
            progress = { state.currentStep.stepNumber.toFloat() / state.totalSteps.toFloat() },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }
}

@Composable
private fun PrivacyAndDisclosureStep(
    consentAccepted: Boolean,
    onConsentChanged: (Boolean) -> Unit,
) {
    Text(
        text = stringResource(R.string.onboarding_step_1_title),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text = stringResource(R.string.onboarding_step_1_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.disclosure_section_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            DisclosureBullet(text = stringResource(R.string.disclosure_local_first))
            DisclosureBullet(text = stringResource(R.string.disclosure_afu))
            DisclosureBullet(text = stringResource(R.string.disclosure_min_input))
            DisclosureBullet(text = stringResource(R.string.disclosure_non_biometric))
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .toggleable(
                value = consentAccepted,
                role = Role.Checkbox,
                onValueChange = onConsentChanged,
            ),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(
                checked = consentAccepted,
                onCheckedChange = null,
            )
            Text(
                text = stringResource(R.string.onboarding_consent_label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun DeviceAdminStep(
    state: OnboardingUiState,
    onRequestDeviceAdmin: () -> Unit,
) {
    val statusColors = LocalXGuardStatusColors.current

    Text(
        text = stringResource(R.string.onboarding_step_2_title),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text = stringResource(R.string.onboarding_step_2_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val adminStatusText = when {
        !state.readiness.isDeviceAdminSupported -> stringResource(R.string.readiness_status_unsupported)
        state.readiness.isDeviceAdminActive -> stringResource(R.string.readiness_status_active)
        else -> stringResource(R.string.readiness_status_inactive)
    }
    val adminContainer = when {
        !state.readiness.isDeviceAdminSupported -> MaterialTheme.colorScheme.errorContainer
        state.readiness.isDeviceAdminActive -> statusColors.armedContainer
        else -> statusColors.attentionRequiredContainer
    }
    val adminTextColor = when {
        !state.readiness.isDeviceAdminSupported -> MaterialTheme.colorScheme.onErrorContainer
        state.readiness.isDeviceAdminActive -> statusColors.onArmed
        else -> statusColors.onAttentionRequired
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = adminContainer),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = XGuardIcons.Admin,
                contentDescription = null,
                tint = adminTextColor,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.readiness_item_device_admin),
                    style = MaterialTheme.typography.titleMedium,
                    color = adminTextColor,
                )
                Text(
                    text = adminStatusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = adminTextColor,
                )
            }
        }
    }

    if (!state.readiness.isDeviceAdminSupported) {
        Text(
            text = stringResource(R.string.onboarding_step_2_unsupported),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    } else if (!state.readiness.isDeviceAdminActive) {
        Button(
            onClick = onRequestDeviceAdmin,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Text(text = stringResource(R.string.onboarding_action_request_admin))
        }
    }

    if (!state.readiness.isLockScreenSecure) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {},
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(
                containerColor = statusColors.attentionRequiredContainer,
            ),
        ) {
            Text(
                text = stringResource(R.string.onboarding_step_2_lockscreen_warning),
                style = MaterialTheme.typography.bodyMedium,
                color = statusColors.onAttentionRequired,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun NotificationsAndAlarmStep(
    state: OnboardingUiState,
    onRequestNotificationPermission: () -> Unit,
    onTestAlarm: () -> Unit,
) {
    val statusColors = LocalXGuardStatusColors.current

    Text(
        text = stringResource(R.string.onboarding_step_3_title),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text = stringResource(R.string.onboarding_step_3_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val granted = state.readiness.canPostNotifications
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (granted) {
                statusColors.armedContainer
            } else {
                statusColors.attentionRequiredContainer
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = XGuardIcons.Notifications,
                contentDescription = null,
                tint = if (granted) statusColors.onArmed else statusColors.onAttentionRequired,
            )
            Text(
                text = if (granted) {
                    stringResource(R.string.readiness_status_notification_granted)
                } else {
                    stringResource(R.string.readiness_status_notification_denied)
                },
                style = MaterialTheme.typography.titleMedium,
                color = if (granted) statusColors.onArmed else statusColors.onAttentionRequired,
            )
        }
    }

    if (!granted) {
        Button(
            onClick = onRequestNotificationPermission,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Text(text = stringResource(R.string.onboarding_action_request_notification))
        }
        Text(
            text = stringResource(R.string.onboarding_skip_warning),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    OutlinedButton(
        onClick = onTestAlarm,
        enabled = !state.isTestingAlarm,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
    ) {
        Text(text = stringResource(R.string.onboarding_action_test_alarm))
    }
}

@Composable
private fun ReadinessAndActivationStep(
    state: OnboardingUiState,
    onRequestDeviceAdmin: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenLockScreenSettings: () -> Unit,
) {
    Text(
        text = stringResource(R.string.onboarding_step_4_title),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text = stringResource(R.string.onboarding_step_4_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    ReadinessChecklistCard(
        readiness = state.readiness,
        alarmRequired = true,
        onFixIssue = { issue ->
            when (issue) {
                ProtectionIssue.DEVICE_ADMIN_INACTIVE -> onRequestDeviceAdmin()
                ProtectionIssue.NOTIFICATION_PERMISSION_DENIED -> onRequestNotificationPermission()
                ProtectionIssue.LOCK_SCREEN_NOT_SECURE -> onOpenLockScreenSettings()
                ProtectionIssue.DEVICE_ADMIN_UNSUPPORTED -> Unit
            }
        },
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.disclosure_section_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            DisclosureBullet(text = stringResource(R.string.disclosure_afu))
            DisclosureBullet(text = stringResource(R.string.disclosure_min_input))
        }
    }
}

@Composable
private fun FeedbackBanner(feedback: OnboardingFeedback) {
    val statusColors = LocalXGuardStatusColors.current
    val (text, containerColor, textColor) = when (feedback) {
        OnboardingFeedback.NONE -> return
        OnboardingFeedback.TEST_ALARM_SENT -> Triple(
            stringResource(R.string.onboarding_feedback_test_sent),
            statusColors.armedContainer,
            statusColors.onArmed,
        )
        OnboardingFeedback.NOTIFICATION_PERMISSION_REQUIRED -> Triple(
            stringResource(R.string.onboarding_feedback_permission_required),
            statusColors.attentionRequiredContainer,
            statusColors.onAttentionRequired,
        )
        OnboardingFeedback.ALARM_TEST_FAILED -> Triple(
            stringResource(R.string.onboarding_feedback_alarm_failed),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        OnboardingFeedback.SAVE_FAILED -> Triple(
            stringResource(R.string.onboarding_feedback_save_failed),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun OnboardingFooter(
    state: OnboardingUiState,
    onPreviousStep: () -> Unit,
    onNextStep: () -> Unit,
    onCompleteOnboarding: (Boolean) -> Unit,
) {
    if (state.currentStep == OnboardingStep.READINESS_AND_ACTIVATION) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { onCompleteOnboarding(true) },
                enabled = !state.isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
            ) {
                Text(text = stringResource(R.string.onboarding_action_enable_and_finish))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onPreviousStep,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.onboarding_action_back))
                }
                OutlinedButton(
                    onClick = { onCompleteOnboarding(false) },
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.onboarding_action_skip_and_finish))
                }
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.currentStep != OnboardingStep.PRIVACY_AND_DISCLOSURE) {
                OutlinedButton(
                    onClick = onPreviousStep,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.onboarding_action_back))
                }
            }
            Button(
                onClick = onNextStep,
                enabled = state.canAdvanceFromCurrentStep,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp),
            ) {
                Text(text = stringResource(R.string.onboarding_action_next))
            }
        }
    }
}

@Composable
private fun DisclosureBullet(text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "•",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun openSecuritySettings(context: Context) {
    val securityIntent = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val fallbackIntent = Intent(Settings.ACTION_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val targetIntent = if (securityIntent.resolveActivity(context.packageManager) != null) {
        securityIntent
    } else {
        fallbackIntent
    }
    runCatching { context.startActivity(targetIntent) }
}
