package com.xguard.app.feature.permissions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xguard.app.R
import com.xguard.app.domain.model.ProtectionIssue
import com.xguard.app.ui.theme.LocalXGuardStatusColors
import com.xguard.app.ui.theme.XGuardIcons

data class DeviceReadiness(
    val isDeviceAdminSupported: Boolean = true,
    val isDeviceAdminActive: Boolean = false,
    val isLockScreenSecure: Boolean = false,
    val canPostNotifications: Boolean = false,
)

@Composable
fun ReadinessChecklistCard(
    readiness: DeviceReadiness,
    alarmRequired: Boolean,
    onFixIssue: (ProtectionIssue) -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalXGuardStatusColors.current

    Card(
        modifier = modifier.fillMaxWidth(),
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
        ) {
            Text(
                text = stringResource(R.string.readiness_section_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )

            val adminStatusText = when {
                !readiness.isDeviceAdminSupported -> stringResource(R.string.readiness_status_unsupported)
                readiness.isDeviceAdminActive -> stringResource(R.string.readiness_status_active)
                else -> stringResource(R.string.readiness_status_inactive)
            }
            val adminStatusColor = when {
                !readiness.isDeviceAdminSupported -> MaterialTheme.colorScheme.error
                readiness.isDeviceAdminActive -> statusColors.armed
                else -> statusColors.attentionRequired
            }
            val adminIcon = when {
                !readiness.isDeviceAdminSupported -> XGuardIcons.Error
                readiness.isDeviceAdminActive -> XGuardIcons.CheckCircle
                else -> XGuardIcons.Warning
            }
            ReadinessChecklistRow(
                icon = adminIcon,
                iconTint = adminStatusColor,
                title = stringResource(R.string.readiness_item_device_admin),
                statusText = adminStatusText,
                statusColor = adminStatusColor,
                actionLabel = if (readiness.isDeviceAdminSupported && !readiness.isDeviceAdminActive) {
                    stringResource(R.string.readiness_action_activate)
                } else {
                    null
                },
                onActionClick = { onFixIssue(ProtectionIssue.DEVICE_ADMIN_INACTIVE) },
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            val lockStatusText = if (readiness.isLockScreenSecure) {
                stringResource(R.string.readiness_status_lock_secure)
            } else {
                stringResource(R.string.readiness_status_lock_insecure)
            }
            val lockColor = if (readiness.isLockScreenSecure) {
                statusColors.armed
            } else {
                statusColors.attentionRequired
            }
            ReadinessChecklistRow(
                icon = if (readiness.isLockScreenSecure) XGuardIcons.CheckCircle else XGuardIcons.Warning,
                iconTint = lockColor,
                title = stringResource(R.string.readiness_item_lock_screen),
                statusText = lockStatusText,
                statusColor = lockColor,
                actionLabel = if (!readiness.isLockScreenSecure) {
                    stringResource(R.string.readiness_action_configure)
                } else {
                    null
                },
                onActionClick = { onFixIssue(ProtectionIssue.LOCK_SCREEN_NOT_SECURE) },
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            val notificationStatusText = when {
                readiness.canPostNotifications -> stringResource(R.string.readiness_status_notification_granted)
                alarmRequired -> stringResource(R.string.readiness_status_notification_denied)
                else -> stringResource(R.string.readiness_status_notification_optional)
            }
            val notificationColor = when {
                readiness.canPostNotifications -> statusColors.armed
                alarmRequired -> statusColors.attentionRequired
                else -> statusColors.disabled
            }
            val notificationIcon = when {
                readiness.canPostNotifications -> XGuardIcons.CheckCircle
                alarmRequired -> XGuardIcons.Warning
                else -> XGuardIcons.Notifications
            }
            ReadinessChecklistRow(
                icon = notificationIcon,
                iconTint = notificationColor,
                title = stringResource(R.string.readiness_item_notifications),
                statusText = notificationStatusText,
                statusColor = notificationColor,
                actionLabel = if (!readiness.canPostNotifications) {
                    stringResource(R.string.readiness_action_allow)
                } else {
                    null
                },
                onActionClick = { onFixIssue(ProtectionIssue.NOTIFICATION_PERMISSION_DENIED) },
            )
        }
    }
}

@Composable
private fun ReadinessChecklistRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    statusText: String,
    statusColor: Color,
    actionLabel: String?,
    onActionClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColor,
                )
            }
        }
        if (actionLabel != null) {
            TextButton(
                onClick = onActionClick,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}
