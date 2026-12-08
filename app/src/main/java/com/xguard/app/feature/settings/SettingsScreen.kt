package com.xguard.app.feature.settings

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.core.net.toUri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.xguard.app.R
import com.xguard.app.domain.model.CameraCaptureMode
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.service.alarm.BuiltInAlarmSounds
import com.xguard.app.ui.theme.LocalXGuardStatusColors
import com.xguard.app.ui.theme.XGuardIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onProtectionToggled: (Boolean) -> Unit,
    onThresholdChanged: (Int) -> Unit,
    onActivateDeviceAdmin: () -> Unit,
    onDeactivateDeviceAdmin: () -> Unit,
    onRetentionDaysSelected: (Int) -> Unit,
    onLocationToggled: (Boolean) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onCameraToggled: (Boolean) -> Unit,
    onRequestCameraPermission: () -> Unit,
    onAlarmToggled: (Boolean) -> Unit,
    onSelectAlarmSound: () -> Unit,
    onTestAlarm: () -> Unit,
    onOpenChannelSettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onTelegramToggled: (Boolean) -> Unit,
    onTelegramConfigSaved: (String?, String?) -> Unit,
    onDetectTelegramChatId: (String) -> Unit,
    onTestTelegram: () -> Unit,
    onDeleteAllConfirmed: () -> Unit,
    onRefreshReadiness: () -> Unit,
    modifier: Modifier = Modifier,
    onCameraCaptureModeSelected: (CameraCaptureMode) -> Unit = {},
    onAlarmSoundPicked: (String?) -> Unit = {},
    onAlarmDurationSelected: (Int) -> Unit = {},
    onStopAlarm: () -> Unit = {},
    onResetTelegramDialogState: () -> Unit = {},
    onOpenLockScreenSettings: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val resolvedOpenLockScreenSettings: () -> Unit =
        onOpenLockScreenSettings ?: { openSecuritySettings(context) }

    var showDeactivateAdminDialog by remember { mutableStateOf(false) }
    var showDeleteAllDialog by remember { mutableStateOf(false) }
    var showTelegramConfigDialog by remember { mutableStateOf(false) }
    var showAlarmSoundDialog by remember { mutableStateOf(false) }
    var draftBotToken by remember { mutableStateOf("") }
    var draftChatId by remember { mutableStateOf("") }
    var showBotToken by remember { mutableStateOf(false) }

    LaunchedEffect(showTelegramConfigDialog, state.detectedTelegramChatId) {
        val detected = state.detectedTelegramChatId?.takeIf { it.isNotBlank() }
        if (showTelegramConfigDialog && detected != null) {
            draftChatId = detected
        }
    }

    LifecycleResumeEffect(Unit) {
        onRefreshReadiness()
        onPauseOrDispose {}
    }

    if (showDeactivateAdminDialog) {
        AlertDialog(
            onDismissRequest = { showDeactivateAdminDialog = false },
            title = {
                Text(text = stringResource(R.string.settings_admin_deactivate_dialog_title))
            },
            text = {
                Text(text = stringResource(R.string.settings_admin_deactivate_dialog_body))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeactivateAdminDialog = false
                        onDeactivateDeviceAdmin()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.settings_admin_deactivate_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeactivateAdminDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.settings_admin_deactivate_cancel))
                }
            },
        )
    }

    if (showDeleteAllDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllDialog = false },
            title = {
                Text(text = stringResource(R.string.settings_delete_all_dialog_title))
            },
            text = {
                Text(text = stringResource(R.string.settings_delete_all_dialog_body))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllDialog = false
                        onDeleteAllConfirmed()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.settings_delete_all_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteAllDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.settings_delete_all_cancel))
                }
            },
        )
    }

    if (showTelegramConfigDialog) {
        AlertDialog(
            onDismissRequest = {
                showTelegramConfigDialog = false
                showBotToken = false
                onResetTelegramDialogState()
            },
            title = {
                Text(text = stringResource(R.string.settings_telegram_config_dialog_title))
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_telegram_config_dialog_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = draftBotToken,
                        onValueChange = { draftBotToken = it },
                        label = {
                            Text(text = stringResource(R.string.settings_telegram_bot_token_label))
                        },
                        supportingText = {
                            Text(text = stringResource(R.string.settings_telegram_bot_token_hint))
                        },
                        singleLine = true,
                        visualTransformation = if (showBotToken) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showBotToken = !showBotToken },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = if (showBotToken) {
                                        XGuardIcons.VisibilityOff
                                    } else {
                                        XGuardIcons.Visibility
                                    },
                                    contentDescription = stringResource(
                                        if (showBotToken) {
                                            R.string.settings_telegram_bot_token_hide_cd
                                        } else {
                                            R.string.settings_telegram_bot_token_show_cd
                                        },
                                    ),
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = { onDetectTelegramChatId(draftBotToken) },
                        enabled = !state.isDetectingTelegramChatId,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        if (state.isDetectingTelegramChatId) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        Text(text = stringResource(R.string.settings_telegram_action_detect_chat_id))
                    }
                    val detectError = state.telegramDetectError
                    if (!detectError.isNullOrBlank()) {
                        Text(
                            text = detectError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    OutlinedTextField(
                        value = draftChatId,
                        onValueChange = { draftChatId = it },
                        label = {
                            Text(text = stringResource(R.string.settings_telegram_chat_id_label))
                        },
                        supportingText = {
                            Text(text = stringResource(R.string.settings_telegram_chat_id_hint))
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTelegramConfigDialog = false
                        showBotToken = false
                        onResetTelegramDialogState()
                        onTelegramConfigSaved(
                            draftBotToken.trim().ifEmpty { null },
                            draftChatId.trim().ifEmpty { null },
                        )
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.settings_telegram_config_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showTelegramConfigDialog = false
                        showBotToken = false
                        onResetTelegramDialogState()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.settings_telegram_config_cancel))
                }
            },
        )
    }

    if (showAlarmSoundDialog) {
        AlarmSoundPickerDialog(
            currentSoundUri = state.alarmSoundUri,
            onSelectSoundUri = { uri ->
                showAlarmSoundDialog = false
                onAlarmSoundPicked(uri)
            },
            onPickFromDevice = {
                showAlarmSoundDialog = false
                onSelectAlarmSound()
            },
            onDismiss = { showAlarmSoundDialog = false },
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() },
            )

            SettingsFeedbackBanner(feedback = state.feedback)

            ProtectionSettingsSection(
                state = state,
                onProtectionToggled = onProtectionToggled,
                onThresholdChanged = onThresholdChanged,
                onActivateDeviceAdmin = onActivateDeviceAdmin,
                onRequestDeactivateAdmin = { showDeactivateAdminDialog = true },
                onOpenLockScreenSettings = resolvedOpenLockScreenSettings,
            )

            EvidenceSettingsSection(
                retentionDays = state.retentionDays,
                locationEnabled = state.locationEnabled,
                hasAnyLocationPermission = state.hasAnyLocationPermission,
                hasFineLocationPermission = state.hasFineLocationPermission,
                hasBackgroundLocationPermission = state.hasBackgroundLocationPermission,
                cameraEnabled = state.cameraEnabled,
                cameraCaptureMode = state.cameraCaptureMode,
                hasCameraPermission = state.hasCameraPermission,
                hasFrontCamera = state.hasFrontCamera,
                hasBackCamera = state.hasBackCamera,
                onRetentionDaysSelected = onRetentionDaysSelected,
                onLocationToggled = onLocationToggled,
                onRequestLocationPermission = onRequestLocationPermission,
                onCameraToggled = onCameraToggled,
                onCameraCaptureModeSelected = onCameraCaptureModeSelected,
                onRequestCameraPermission = onRequestCameraPermission,
            )

            AlertsSettingsSection(
                state = state,
                alarmSoundLabel = resolveAlarmSoundLabel(context = context, soundUri = state.alarmSoundUri),
                onAlarmToggled = onAlarmToggled,
                onSelectAlarmSound = { showAlarmSoundDialog = true },
                onAlarmDurationSelected = onAlarmDurationSelected,
                onTestAlarm = onTestAlarm,
                onStopAlarm = onStopAlarm,
                onOpenChannelSettings = onOpenChannelSettings,
                onRequestNotificationPermission = onRequestNotificationPermission,
                onTelegramToggled = onTelegramToggled,
                onOpenTelegramConfigDialog = {
                    draftBotToken = state.telegramBotToken.orEmpty()
                    draftChatId = state.telegramChatId.orEmpty()
                    showBotToken = false
                    onResetTelegramDialogState()
                    showTelegramConfigDialog = true
                },
                onTestTelegram = onTestTelegram,
            )

            PrivacySettingsSection(
                isDeletingAll = state.isDeletingAll,
                onRequestDeleteAll = { showDeleteAllDialog = true },
            )

            AboutAppSection()
        }
    }
}

@Composable
private fun ProtectionSettingsSection(
    state: SettingsUiState,
    onProtectionToggled: (Boolean) -> Unit,
    onThresholdChanged: (Int) -> Unit,
    onActivateDeviceAdmin: () -> Unit,
    onRequestDeactivateAdmin: () -> Unit,
    onOpenLockScreenSettings: () -> Unit,
) {
    val statusColors = LocalXGuardStatusColors.current

    SettingsSectionCard(title = stringResource(R.string.settings_section_protection)) {
        SettingsSwitchRow(
                title = stringResource(R.string.settings_protection_toggle_title),
                description = stringResource(R.string.settings_protection_toggle_body),
                checked = state.protectionEnabled,
                onCheckedChange = onProtectionToggled,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_threshold_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.settings_threshold_value,
                            state.attemptThreshold,
                            state.attemptThreshold,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val decreaseCd = stringResource(R.string.settings_threshold_decrease_cd)
                        val increaseCd = stringResource(R.string.settings_threshold_increase_cd)
                        OutlinedButton(
                            onClick = {
                                onThresholdChanged(
                                    (state.attemptThreshold - 1).coerceAtLeast(SecuritySettings.MIN_THRESHOLD),
                                )
                            },
                            enabled = state.attemptThreshold > SecuritySettings.MIN_THRESHOLD,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .semantics { contentDescription = decreaseCd },
                        ) {
                            Text(text = "−", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = state.attemptThreshold.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        OutlinedButton(
                            onClick = {
                                onThresholdChanged(
                                    (state.attemptThreshold + 1).coerceAtMost(SecuritySettings.MAX_THRESHOLD),
                                )
                            },
                            enabled = state.attemptThreshold < SecuritySettings.MAX_THRESHOLD,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .semantics { contentDescription = increaseCd },
                        ) {
                            Text(text = "+", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val adminStatusText = when {
                    !state.readiness.isDeviceAdminSupported ->
                        stringResource(R.string.readiness_status_unsupported)
                    state.readiness.isDeviceAdminActive ->
                        stringResource(R.string.readiness_status_active)
                    else -> stringResource(R.string.readiness_status_inactive)
                }
                val adminStatusColor = when {
                    !state.readiness.isDeviceAdminSupported -> MaterialTheme.colorScheme.error
                    state.readiness.isDeviceAdminActive -> statusColors.armed
                    else -> statusColors.attentionRequired
                }

                SettingsStatusRow(
                    icon = XGuardIcons.Admin,
                    title = stringResource(R.string.readiness_item_device_admin),
                    status = adminStatusText,
                    statusColor = adminStatusColor,
                )

                when {
                    !state.readiness.isDeviceAdminSupported -> {
                        Text(
                            text = stringResource(R.string.dashboard_fix_admin_unsupported),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    state.readiness.isDeviceAdminActive -> {
                        OutlinedButton(
                            onClick = onRequestDeactivateAdmin,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(text = stringResource(R.string.settings_admin_deactivate_button))
                        }
                    }
                    else -> {
                        Button(
                            onClick = onActivateDeviceAdmin,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(text = stringResource(R.string.onboarding_action_request_admin))
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingsStatusRow(
                    icon = XGuardIcons.Lock,
                    title = stringResource(R.string.readiness_item_lock_screen),
                    status = if (state.readiness.isLockScreenSecure) {
                        stringResource(R.string.readiness_status_lock_secure)
                    } else {
                        stringResource(R.string.readiness_status_lock_insecure)
                    },
                    statusColor = if (state.readiness.isLockScreenSecure) {
                        statusColors.armed
                    } else {
                        statusColors.attentionRequired
                    },
                    modifier = Modifier.weight(1f),
                )
                if (!state.readiness.isLockScreenSecure) {
                    TextButton(
                        onClick = onOpenLockScreenSettings,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Text(text = stringResource(R.string.readiness_action_configure))
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.disclosure_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.disclosure_afu),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.disclosure_min_input),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.disclosure_non_biometric),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EvidenceSettingsSection(
    retentionDays: Int,
    locationEnabled: Boolean,
    hasAnyLocationPermission: Boolean,
    hasFineLocationPermission: Boolean,
    hasBackgroundLocationPermission: Boolean,
    cameraEnabled: Boolean,
    cameraCaptureMode: CameraCaptureMode,
    hasCameraPermission: Boolean,
    hasFrontCamera: Boolean,
    hasBackCamera: Boolean,
    onRetentionDaysSelected: (Int) -> Unit,
    onLocationToggled: (Boolean) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onCameraToggled: (Boolean) -> Unit,
    onCameraCaptureModeSelected: (CameraCaptureMode) -> Unit,
    onRequestCameraPermission: () -> Unit,
) {
    val statusColors = LocalXGuardStatusColors.current

    SettingsSectionCard(title = stringResource(R.string.settings_section_evidence)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_retention_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.settings_retention_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val retentionOptions = listOf(
                    7 to stringResource(R.string.settings_retention_7_days),
                    30 to stringResource(R.string.settings_retention_30_days),
                    90 to stringResource(R.string.settings_retention_90_days),
                )
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    retentionOptions.forEachIndexed { index, (days, label) ->
                        SegmentedButton(
                            selected = retentionDays == days,
                            onClick = { onRetentionDaysSelected(days) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = retentionOptions.size,
                            ),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(text = label)
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_location_toggle_title),
                    description = stringResource(R.string.settings_location_toggle_body),
                    checked = locationEnabled,
                    onCheckedChange = onLocationToggled,
                )

                val locationStatusText = when {
                    hasFineLocationPermission ->
                        stringResource(R.string.settings_location_permission_precise)
                    hasAnyLocationPermission ->
                        stringResource(R.string.settings_location_permission_approximate)
                    else ->
                        stringResource(R.string.settings_location_permission_denied)
                }
                val locationStatusColor = when {
                    hasAnyLocationPermission -> statusColors.armed
                    locationEnabled -> statusColors.attentionRequired
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = XGuardIcons.Location,
                            contentDescription = null,
                            tint = locationStatusColor,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = locationStatusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = locationStatusColor,
                        )
                    }
                    if (locationEnabled && !hasAnyLocationPermission) {
                        TextButton(
                            onClick = onRequestLocationPermission,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Text(text = stringResource(R.string.readiness_action_allow))
                        }
                    }
                }

                if (locationEnabled && hasAnyLocationPermission && !hasBackgroundLocationPermission) {
                    Text(
                        text = stringResource(R.string.settings_location_permission_background_needed),
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColors.attentionRequired,
                    )
                    OutlinedButton(
                        onClick = onRequestLocationPermission,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(text = stringResource(R.string.settings_location_action_allow_background))
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_camera_toggle_title),
                    description = stringResource(R.string.settings_camera_toggle_body),
                    checked = cameraEnabled,
                    onCheckedChange = onCameraToggled,
                )

                if (cameraEnabled) {
                    Text(
                        text = stringResource(R.string.settings_camera_mode_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val cameraModeOptions = listOf(
                        CameraCaptureMode.FRONT to stringResource(R.string.settings_camera_mode_front),
                        CameraCaptureMode.BACK to stringResource(R.string.settings_camera_mode_back),
                        CameraCaptureMode.BOTH to stringResource(R.string.settings_camera_mode_both),
                    )
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        cameraModeOptions.forEachIndexed { index, (mode, label) ->
                            SegmentedButton(
                                selected = cameraCaptureMode == mode,
                                onClick = { onCameraCaptureModeSelected(mode) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = cameraModeOptions.size,
                                ),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text(
                                    text = label,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                val hasSelectedCameraHardware = when (cameraCaptureMode) {
                    CameraCaptureMode.FRONT -> hasFrontCamera
                    CameraCaptureMode.BACK -> hasBackCamera
                    CameraCaptureMode.BOTH -> hasFrontCamera || hasBackCamera
                }
                val cameraStatusText = when {
                    !hasSelectedCameraHardware && cameraCaptureMode == CameraCaptureMode.BACK ->
                        stringResource(R.string.settings_camera_back_unavailable)
                    !hasSelectedCameraHardware ->
                        stringResource(R.string.settings_camera_front_unavailable)
                    hasCameraPermission ->
                        stringResource(R.string.settings_camera_permission_granted)
                    else ->
                        stringResource(R.string.settings_camera_permission_denied)
                }
                val cameraStatusColor = when {
                    !hasSelectedCameraHardware -> statusColors.attentionRequired
                    hasCameraPermission -> statusColors.armed
                    cameraEnabled -> statusColors.attentionRequired
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = XGuardIcons.Camera,
                            contentDescription = null,
                            tint = cameraStatusColor,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = cameraStatusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = cameraStatusColor,
                        )
                    }
                    if (cameraEnabled && !hasCameraPermission && hasSelectedCameraHardware) {
                        TextButton(
                            onClick = onRequestCameraPermission,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Text(text = stringResource(R.string.readiness_action_allow))
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.settings_camera_privacy_disclosure),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertsSettingsSection(
    state: SettingsUiState,
    alarmSoundLabel: String,
    onAlarmToggled: (Boolean) -> Unit,
    onSelectAlarmSound: () -> Unit,
    onAlarmDurationSelected: (Int) -> Unit,
    onTestAlarm: () -> Unit,
    onStopAlarm: () -> Unit,
    onOpenChannelSettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onTelegramToggled: (Boolean) -> Unit,
    onOpenTelegramConfigDialog: () -> Unit,
    onTestTelegram: () -> Unit,
) {
    val statusColors = LocalXGuardStatusColors.current

    SettingsSectionCard(title = stringResource(R.string.settings_section_alerts)) {
        SettingsSwitchRow(
                title = stringResource(R.string.settings_alarm_toggle_title),
                description = stringResource(R.string.settings_alarm_toggle_body),
                checked = state.alarmEnabled,
                onCheckedChange = onAlarmToggled,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SettingsNavigationRow(
                title = stringResource(R.string.settings_alarm_sound_title),
                subtitle = alarmSoundLabel,
                onClick = onSelectAlarmSound,
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.settings_alarm_duration_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.settings_alarm_duration_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SecuritySettings.ALLOWED_ALARM_DURATION_MINUTES.forEach { minutes ->
                        val label = if (minutes == SecuritySettings.ALARM_DURATION_CONTINUOUS) {
                            stringResource(R.string.settings_alarm_duration_continuous)
                        } else {
                            stringResource(R.string.settings_alarm_duration_minutes, minutes)
                        }
                        FilterChip(
                            selected = state.alarmDurationMinutes == minutes,
                            onClick = { onAlarmDurationSelected(minutes) },
                            label = { Text(text = label) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onTestAlarm,
                enabled = !state.isTestingAlarm,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
            ) {
                Text(text = stringResource(R.string.settings_action_test_alarm))
            }

            if (state.isAlarmRinging) {
                Button(
                    onClick = onStopAlarm,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = XGuardIcons.Stop,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(20.dp),
                    )
                    Text(text = stringResource(R.string.settings_action_stop_alarm))
                }
            }

            OutlinedButton(
                onClick = onOpenChannelSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
            ) {
                Text(text = stringResource(R.string.settings_action_channel_settings))
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val permissionGranted = state.readiness.canPostNotifications
                SettingsStatusRow(
                    icon = XGuardIcons.Notifications,
                    title = stringResource(R.string.settings_notification_permission_title),
                    status = if (permissionGranted) {
                        stringResource(R.string.readiness_status_notification_granted)
                    } else {
                        stringResource(R.string.readiness_status_notification_denied)
                    },
                    statusColor = if (permissionGranted) {
                        statusColors.armed
                    } else {
                        statusColors.attentionRequired
                    },
                )
                if (!permissionGranted) {
                    Button(
                        onClick = onRequestNotificationPermission,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(text = stringResource(R.string.settings_action_request_notification))
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SettingsSwitchRow(
                title = stringResource(R.string.settings_telegram_toggle_title),
                description = stringResource(R.string.settings_telegram_toggle_body),
                checked = state.telegramEnabled,
                onCheckedChange = onTelegramToggled,
            )

            val isTelegramConfigured = !state.telegramBotToken.isNullOrBlank() &&
                !state.telegramChatId.isNullOrBlank()
            val telegramSubtitle = if (isTelegramConfigured) {
                stringResource(
                    R.string.settings_telegram_config_configured,
                    state.telegramChatId.orEmpty().trim(),
                )
            } else {
                stringResource(R.string.settings_telegram_config_not_set)
            }

            SettingsNavigationRow(
                title = stringResource(R.string.settings_telegram_config_title),
                subtitle = telegramSubtitle,
                onClick = onOpenTelegramConfigDialog,
            )

            OutlinedButton(
                onClick = onTestTelegram,
                enabled = isTelegramConfigured && !state.isTestingTelegram,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
            ) {
                if (state.isTestingTelegram) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(18.dp),
                        strokeWidth = 2.dp,
                    )
                }
                Text(text = stringResource(R.string.settings_telegram_action_test))
            }

            TelegramFeedbackBanner(
                feedback = state.feedback,
                errorMessage = state.telegramTestErrorMessage,
            )

            Text(
                text = stringResource(R.string.settings_telegram_privacy_disclosure),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
    }
}

@Composable
private fun SettingsNavigationRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .semantics(mergeDescendants = true) {},
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = XGuardIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PrivacySettingsSection(
    isDeletingAll: Boolean,
    onRequestDeleteAll: () -> Unit,
) {
    SettingsSectionCard(title = stringResource(R.string.settings_section_privacy)) {
        Text(
            text = stringResource(R.string.settings_reset_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.settings_reset_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = onRequestDeleteAll,
            enabled = !isDeletingAll,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(
                imageVector = XGuardIcons.Delete,
                contentDescription = null,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(20.dp),
            )
            Text(text = stringResource(R.string.settings_action_delete_all))
        }
    }
}

@Composable
private fun AboutAppSection() {
    SettingsSectionCard(title = stringResource(R.string.settings_section_about)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = XGuardIcons.ShieldLogo,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(32.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.settings_about_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.settings_about_version_label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.settings_about_version_value),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.settings_about_author_label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.settings_about_author_value),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() },
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

@Composable
private fun SettingsStatusRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    status: String,
    statusColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = statusColor,
            modifier = Modifier.size(20.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = statusColor,
            )
        }
    }
}

@Composable
private fun TelegramFeedbackBanner(
    feedback: SettingsFeedback,
    errorMessage: String?,
) {
    val statusColors = LocalXGuardStatusColors.current
    val (message, containerColor, textColor) = when (feedback) {
        SettingsFeedback.TEST_TELEGRAM_SENT -> Triple(
            stringResource(R.string.settings_feedback_test_telegram_sent),
            statusColors.armedContainer,
            statusColors.onArmed,
        )
        SettingsFeedback.TELEGRAM_TEST_FAILED -> Triple(
            errorMessage?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.settings_feedback_test_telegram_failed),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        else -> return
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun SettingsFeedbackBanner(feedback: SettingsFeedback) {
    val statusColors = LocalXGuardStatusColors.current
    val (message, containerColor, textColor) = when (feedback) {
        SettingsFeedback.NONE,
        SettingsFeedback.TEST_TELEGRAM_SENT,
        SettingsFeedback.TELEGRAM_TEST_FAILED,
        -> return
        SettingsFeedback.TEST_ALARM_SENT -> Triple(
            stringResource(R.string.onboarding_feedback_test_sent),
            statusColors.armedContainer,
            statusColors.onArmed,
        )
        SettingsFeedback.NOTIFICATION_PERMISSION_REQUIRED -> Triple(
            stringResource(R.string.onboarding_feedback_permission_required),
            statusColors.attentionRequiredContainer,
            statusColors.onAttentionRequired,
        )
        SettingsFeedback.ALARM_TEST_FAILED -> Triple(
            stringResource(R.string.onboarding_feedback_alarm_failed),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        SettingsFeedback.ADMIN_DEACTIVATED -> Triple(
            stringResource(R.string.settings_feedback_admin_deactivated),
            statusColors.disabledContainer,
            statusColors.onDisabled,
        )
        SettingsFeedback.ADMIN_DEACTIVATE_FAILED -> Triple(
            stringResource(R.string.settings_feedback_admin_deactivate_failed),
            statusColors.attentionRequiredContainer,
            statusColors.onAttentionRequired,
        )
        SettingsFeedback.ALARM_SOUND_UPDATED -> Triple(
            stringResource(R.string.settings_feedback_alarm_sound_updated),
            statusColors.armedContainer,
            statusColors.onArmed,
        )
        SettingsFeedback.SAVE_FAILED -> Triple(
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
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun AlarmSoundPickerDialog(
    currentSoundUri: String?,
    onSelectSoundUri: (String?) -> Unit,
    onPickFromDevice: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var playingPresetId by remember { mutableStateOf<String?>(null) }
    var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    fun stopPreview() {
        runCatching {
            activePlayer?.stop()
        }
        runCatching {
            activePlayer?.release()
        }
        activePlayer = null
        playingPresetId = null
    }

    fun togglePreview(presetId: String, rawResId: Int) {
        if (playingPresetId == presetId) {
            stopPreview()
            return
        }
        stopPreview()
        val player = runCatching {
            val afd = context.resources.openRawResourceFd(rawResId)
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                setOnCompletionListener {
                    stopPreview()
                }
                prepare()
                start()
            }
        }.getOrNull()
        if (player != null) {
            activePlayer = player
            playingPresetId = presetId
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopPreview()
        }
    }

    AlertDialog(
        onDismissRequest = {
            stopPreview()
            onDismiss()
        },
        title = {
            Text(text = stringResource(R.string.settings_alarm_sound_picker_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_alarm_sound_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )

                val isDefaultSelected = currentSoundUri == null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable {
                            stopPreview()
                            onSelectSoundUri(null)
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RadioButton(
                        selected = isDefaultSelected,
                        onClick = null,
                    )
                    Text(
                        text = stringResource(R.string.settings_alarm_sound_default),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }

                val isSilentSelected = currentSoundUri == SecuritySettings.SILENT_SOUND_URI
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable {
                            stopPreview()
                            onSelectSoundUri(SecuritySettings.SILENT_SOUND_URI)
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RadioButton(
                        selected = isSilentSelected,
                        onClick = null,
                    )
                    Text(
                        text = stringResource(R.string.settings_alarm_sound_silent),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )

                BuiltInAlarmSounds.all.forEach { preset ->
                    val presetUri = preset.toUriString(context.packageName)
                    val isSelected = currentSoundUri == presetUri
                    val isPlaying = playingPresetId == preset.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .clickable {
                                stopPreview()
                                onSelectSoundUri(presetUri)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = null,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(preset.titleResId),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(preset.descriptionResId),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { togglePreview(preset.id, preset.rawResId) },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = if (isPlaying) XGuardIcons.Stop else XGuardIcons.Play,
                                contentDescription = stringResource(
                                    if (isPlaying) {
                                        R.string.settings_alarm_sound_preview_stop_cd
                                    } else {
                                        R.string.settings_alarm_sound_preview_play_cd
                                    },
                                ),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )

                OutlinedButton(
                    onClick = {
                        stopPreview()
                        onPickFromDevice()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.settings_alarm_sound_option_device))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    stopPreview()
                    onDismiss()
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(text = stringResource(R.string.settings_alarm_sound_dialog_close))
            }
        },
    )
}

@Composable
private fun resolveAlarmSoundLabel(
    context: Context,
    soundUri: String?,
): String {
    if (soundUri == SecuritySettings.SILENT_SOUND_URI) {
        return stringResource(R.string.settings_alarm_sound_silent)
    }
    if (soundUri.isNullOrBlank()) {
        return stringResource(R.string.settings_alarm_sound_default)
    }
    val builtIn = BuiltInAlarmSounds.findByUri(context, soundUri)
    if (builtIn != null) {
        return stringResource(builtIn.titleResId)
    }
    val resolvedTitle = remember(soundUri) {
        runCatching {
            RingtoneManager.getRingtone(context, soundUri.toUri())?.getTitle(context)
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
    return resolvedTitle ?: stringResource(R.string.settings_alarm_sound_custom)
}

fun createRingtonePickerIntent(
    currentSoundUri: String?,
    pickerTitle: String,
): Intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
    val defaultNotificationUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    putExtra(
        RingtoneManager.EXTRA_RINGTONE_TYPE,
        RingtoneManager.TYPE_NOTIFICATION or RingtoneManager.TYPE_ALARM,
    )
    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, pickerTitle)
    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
    putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, defaultNotificationUri)
    val existingUri: Uri? = when {
        currentSoundUri == SecuritySettings.SILENT_SOUND_URI -> null
        currentSoundUri.isNullOrBlank() -> defaultNotificationUri
        else -> currentSoundUri.toUri()
    }
    putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
}

fun createChannelNotificationSettingsIntent(
    context: Context,
    channelId: String,
): Intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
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
