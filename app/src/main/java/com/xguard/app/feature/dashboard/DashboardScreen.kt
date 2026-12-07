package com.xguard.app.feature.dashboard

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.xguard.app.R
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.ProtectionIssue
import com.xguard.app.domain.model.ProtectionState
import com.xguard.app.feature.permissions.ReadinessChecklistCard
import com.xguard.app.ui.theme.LocalXGuardStatusColors
import com.xguard.app.ui.theme.XGuardIcons
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onToggleProtection: (Boolean) -> Unit,
    onFixIssue: (ProtectionIssue) -> Unit,
    onLatestEventClick: (String) -> Unit,
    onRefreshReadiness: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LifecycleResumeEffect(Unit) {
        onRefreshReadiness()
        onPauseOrDispose {}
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
            DashboardHeader()

            ProtectionStatusCard(
                state = state,
                onToggleProtection = onToggleProtection,
                onFixIssue = onFixIssue,
            )

            Text(
                text = stringResource(R.string.dashboard_metrics_section_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() },
            )

            TotalEventCountCard(totalCount = state.totalEventCount)

            LatestEventCard(
                latestEvent = state.latestEvent,
                onLatestEventClick = onLatestEventClick,
            )

            ReadinessChecklistCard(
                readiness = state.readiness,
                alarmRequired = state.alarmEnabled,
                onFixIssue = onFixIssue,
            )

            DisclosuresCard()
        }
    }
}

@Composable
private fun DashboardHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = XGuardIcons.ShieldLogo,
                    contentDescription = stringResource(R.string.dashboard_logo_content_description),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.app_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProtectionStatusCard(
    state: DashboardUiState,
    onToggleProtection: (Boolean) -> Unit,
    onFixIssue: (ProtectionIssue) -> Unit,
) {
    val statusColors = LocalXGuardStatusColors.current
    val (title, body, icon, badgeBg, badgeFg) = when (state.protectionState) {
        ProtectionState.Armed -> StatusVisuals(
            title = stringResource(R.string.dashboard_status_armed_title),
            body = stringResource(R.string.dashboard_status_armed_body, state.attemptThreshold),
            icon = XGuardIcons.ShieldArmed,
            badgeContainer = statusColors.armedContainer,
            badgeContent = statusColors.onArmed,
        )
        ProtectionState.Disabled -> StatusVisuals(
            title = stringResource(R.string.dashboard_status_disabled_title),
            body = stringResource(R.string.dashboard_status_disabled_body),
            icon = XGuardIcons.ShieldDisabled,
            badgeContainer = statusColors.disabledContainer,
            badgeContent = statusColors.onDisabled,
        )
        is ProtectionState.AttentionRequired -> StatusVisuals(
            title = stringResource(R.string.dashboard_status_attention_title),
            body = stringResource(R.string.dashboard_status_attention_body),
            icon = XGuardIcons.ShieldAttention,
            badgeContainer = statusColors.attentionRequiredContainer,
            badgeContent = statusColors.onAttentionRequired,
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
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
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = badgeBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {},
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(28.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = badgeFg,
                        )
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = badgeFg,
                        )
                    }
                }
            }

            if (state.protectionState is ProtectionState.AttentionRequired) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.protectionState.issues.forEach { issue ->
                        when (issue) {
                            ProtectionIssue.DEVICE_ADMIN_UNSUPPORTED -> {
                                Text(
                                    text = stringResource(R.string.dashboard_fix_admin_unsupported),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            ProtectionIssue.DEVICE_ADMIN_INACTIVE -> {
                                OutlinedButton(
                                    onClick = { onFixIssue(issue) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text(text = stringResource(R.string.dashboard_fix_admin_inactive))
                                }
                            }
                            ProtectionIssue.LOCK_SCREEN_NOT_SECURE -> {
                                OutlinedButton(
                                    onClick = { onFixIssue(issue) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text(text = stringResource(R.string.dashboard_fix_lock_screen))
                                }
                            }
                            ProtectionIssue.NOTIFICATION_PERMISSION_DENIED -> {
                                OutlinedButton(
                                    onClick = { onFixIssue(issue) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text(text = stringResource(R.string.dashboard_fix_notification))
                                }
                            }
                        }
                    }
                }
            }

            if (state.protectionEnabled) {
                OutlinedButton(
                    onClick = { onToggleProtection(false) },
                    enabled = !state.isUpdatingProtection,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.dashboard_action_disable_protection))
                }
            } else {
                Button(
                    onClick = { onToggleProtection(true) },
                    enabled = !state.isUpdatingProtection,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.dashboard_action_enable_protection))
                }
            }
        }
    }
}

@Composable
private fun TotalEventCountCard(totalCount: Int) {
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.dashboard_total_events_label),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = totalCount.toString(),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun LatestEventCard(
    latestEvent: IntrusionEvent?,
    onLatestEventClick: (String) -> Unit,
) {
    val statusColors = LocalXGuardStatusColors.current

    if (latestEvent == null) {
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.dashboard_latest_event_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.dashboard_latest_event_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.dashboard_latest_event_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    Card(
        onClick = { onLatestEventClick(latestEvent.id) },
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .semantics(mergeDescendants = true) {},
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.dashboard_latest_event_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = XGuardIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = pluralStringResource(
                    R.plurals.dashboard_failed_attempts_count,
                    latestEvent.failedAttempts,
                    latestEvent.failedAttempts,
                ),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "${formatDateTime(latestEvent.timestamp)} • ${alarmStatusLabel(latestEvent.alarmStatus)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val unlockedAt = latestEvent.unlockedAfterTimestamp
            if (unlockedAt != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = statusColors.breakInContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(
                            R.string.dashboard_break_in_note,
                            formatTime(unlockedAt),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColors.onBreakIn,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DisclosuresCard() {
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = XGuardIcons.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.disclosure_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
            }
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

@Composable
private fun alarmStatusLabel(status: AlarmStatus): String = when (status) {
    AlarmStatus.TRIGGERED -> stringResource(R.string.dashboard_alarm_status_triggered)
    AlarmStatus.DISABLED -> stringResource(R.string.dashboard_alarm_status_disabled)
    AlarmStatus.PERMISSION_DENIED -> stringResource(R.string.dashboard_alarm_status_permission_denied)
    AlarmStatus.FAILED -> stringResource(R.string.dashboard_alarm_status_failed)
}

private fun formatDateTime(millis: Long): String =
    Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .format(DATE_TIME_FORMATTER)

private fun formatTime(millis: Long): String =
    Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .format(TIME_FORMATTER)

private val INDONESIAN_LOCALE: Locale = Locale.forLanguageTag("id-ID")
private val DATE_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", INDONESIAN_LOCALE)
private val TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", INDONESIAN_LOCALE)

private data class StatusVisuals(
    val title: String,
    val body: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val badgeContainer: androidx.compose.ui.graphics.Color,
    val badgeContent: androidx.compose.ui.graphics.Color,
)
