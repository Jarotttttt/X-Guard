package com.xguard.app.feature.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xguard.app.R
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.DateFilter
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.service.location.LocationSnapshot
import com.xguard.app.ui.theme.LocalXGuardStatusColors
import com.xguard.app.ui.theme.XGuardIcons
import com.xguard.app.ui.theme.XGuardStatusColors
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    state: HistoryUiState,
    onSelectFilter: (DateFilter) -> Unit,
    onEventClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDatePicker by remember { mutableStateOf(false) }

    if (showDatePicker) {
        val currentRange = state.selectedFilter as? DateFilter.CustomRange
        val dateRangePickerState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = currentRange?.startMillis,
            initialSelectedEndDateMillis = currentRange?.endMillis,
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val startMillis = dateRangePickerState.selectedStartDateMillis
                        if (startMillis != null) {
                            val endMillis = dateRangePickerState.selectedEndDateMillis ?: startMillis
                            onSelectFilter(
                                DateFilter.CustomRange(
                                    startMillis = startMillis,
                                    endMillis = endMillis,
                                ),
                            )
                            showDatePicker = false
                        }
                    },
                    enabled = dateRangePickerState.selectedStartDateMillis != null,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.history_date_picker_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePicker = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.history_date_picker_cancel))
                }
            },
        ) {
            DateRangePicker(
                state = dateRangePickerState,
                title = {
                    Text(
                        text = stringResource(R.string.history_date_picker_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 16.dp),
                    )
                },
            )
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
                .padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.history_screen_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.history_screen_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            FilterBar(
                selectedFilter = state.selectedFilter,
                onSelectFilter = onSelectFilter,
                onOpenCustomPicker = { showDatePicker = true },
            )

            val customRange = state.selectedFilter as? DateFilter.CustomRange
            if (customRange != null) {
                val startBound = minOf(customRange.startMillis, customRange.endMillis)
                val endBound = maxOf(customRange.startMillis, customRange.endMillis)
                Text(
                    text = stringResource(
                        R.string.history_filter_custom_active,
                        formatUtcDate(startBound),
                        formatUtcDate(endBound),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            when {
                state.isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(R.string.history_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                state.events.isEmpty() -> {
                    EmptyHistoryState(
                        isFiltered = state.selectedFilter != DateFilter.All,
                        onResetFilter = { onSelectFilter(DateFilter.All) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = 16.dp),
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = state.events,
                            key = { it.id },
                        ) { event ->
                            HistoryEventCard(
                                event = event,
                                onClick = { onEventClick(event.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterBar(
    selectedFilter: DateFilter,
    onSelectFilter: (DateFilter) -> Unit,
    onOpenCustomPicker: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val presetFilters = listOf(
            DateFilter.All to stringResource(R.string.history_filter_all),
            DateFilter.Today to stringResource(R.string.history_filter_today),
            DateFilter.Last7Days to stringResource(R.string.history_filter_7_days),
            DateFilter.Last30Days to stringResource(R.string.history_filter_30_days),
        )
        presetFilters.forEach { (filter, label) ->
            FilterChip(
                selected = selectedFilter == filter,
                onClick = { onSelectFilter(filter) },
                label = { Text(text = label) },
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            )
        }
        FilterChip(
            selected = selectedFilter is DateFilter.CustomRange,
            onClick = onOpenCustomPicker,
            label = { Text(text = stringResource(R.string.history_filter_custom)) },
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        )
    }
}

@Composable
private fun EmptyHistoryState(
    isFiltered: Boolean,
    onResetFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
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
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = XGuardIcons.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = stringResource(
                        if (isFiltered) {
                            R.string.history_empty_filtered_title
                        } else {
                            R.string.history_empty_title
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(
                        if (isFiltered) {
                            R.string.history_empty_filtered_body
                        } else {
                            R.string.history_empty_body
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isFiltered) {
                    OutlinedButton(
                        onClick = onResetFilter,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(text = stringResource(R.string.history_empty_reset_filter))
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryEventCard(
    event: IntrusionEvent,
    onClick: () -> Unit,
) {
    val statusColors = LocalXGuardStatusColors.current

    Card(
        onClick = onClick,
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
                    text = formatDateTime(event.timestamp),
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
                    event.failedAttempts,
                    event.failedAttempts,
                ),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val hasCoordinates = event.latitude != null &&
                event.longitude != null &&
                event.latitude.isFinite() &&
                event.longitude.isFinite()
            val isStaleLocation = hasCoordinates &&
                event.locationTimestamp != null &&
                (event.timestamp - event.locationTimestamp) > LocationSnapshot.STALE_THRESHOLD_MILLIS
            val (locationText, locationBg, locationFg) = when {
                isStaleLocation -> Triple(
                    stringResource(R.string.history_location_available_stale),
                    statusColors.attentionRequiredContainer,
                    statusColors.onAttentionRequired,
                )
                hasCoordinates -> Triple(
                    stringResource(R.string.history_location_available),
                    statusColors.armedContainer,
                    statusColors.onArmed,
                )
                else -> Triple(
                    stringResource(R.string.history_location_unavailable),
                    MaterialTheme.colorScheme.surfaceContainerHigh,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val (photoText, photoBg, photoFg) = resolvePhotoBadge(event, statusColors)
            val telegramBadge = resolveTelegramBadge(event.telegramStatus, statusColors)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HistoryStatusBadge(
                    text = alarmStatusLabel(event.alarmStatus),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HistoryStatusBadge(
                    text = locationText,
                    containerColor = locationBg,
                    contentColor = locationFg,
                )
                HistoryStatusBadge(
                    text = photoText,
                    containerColor = photoBg,
                    contentColor = photoFg,
                )
                if (telegramBadge != null) {
                    val (telegramText, telegramBg, telegramFg) = telegramBadge
                    HistoryStatusBadge(
                        text = telegramText,
                        containerColor = telegramBg,
                        contentColor = telegramFg,
                    )
                }
            }
            val unlockedAt = event.unlockedAfterTimestamp
            if (unlockedAt != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = statusColors.breakInContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(
                            R.string.history_break_in_badge,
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
private fun HistoryStatusBadge(
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = containerColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            modifier = Modifier.padding(8.dp),
        )
    }
}

@Composable
private fun resolvePhotoBadge(
    event: IntrusionEvent,
    statusColors: XGuardStatusColors,
): Triple<String, androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> =
    when {
        event.photoStatus == PhotoStatus.CAPTURED && !event.photoPath.isNullOrBlank() -> Triple(
            stringResource(R.string.history_photo_available),
            statusColors.armedContainer,
            statusColors.onArmed,
        )
        event.photoStatus == PhotoStatus.FAILED -> Triple(
            stringResource(R.string.history_photo_failed),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        event.photoStatus == PhotoStatus.UNAVAILABLE ||
            event.photoStatus == PhotoStatus.CAPTURED -> Triple(
            stringResource(R.string.history_photo_unavailable),
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> Triple(
            stringResource(R.string.history_photo_inactive),
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

@Composable
private fun resolveTelegramBadge(
    status: TelegramAlertStatus,
    statusColors: XGuardStatusColors,
): Triple<String, androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color>? =
    when (status) {
        TelegramAlertStatus.SENT -> Triple(
            stringResource(R.string.history_telegram_sent),
            statusColors.armedContainer,
            statusColors.onArmed,
        )
        TelegramAlertStatus.PENDING -> Triple(
            stringResource(R.string.history_telegram_pending),
            statusColors.attentionRequiredContainer,
            statusColors.onAttentionRequired,
        )
        TelegramAlertStatus.FAILED -> Triple(
            stringResource(R.string.history_telegram_failed),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        TelegramAlertStatus.NOT_CONFIGURED -> null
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

private fun formatUtcDate(millis: Long): String =
    Instant.ofEpochMilli(millis)
        .atZone(ZoneOffset.UTC)
        .toLocalDate()
        .format(DATE_ONLY_FORMATTER)

private val INDONESIAN_LOCALE: Locale = Locale.forLanguageTag("id-ID")
private val DATE_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", INDONESIAN_LOCALE)
private val TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", INDONESIAN_LOCALE)
private val DATE_ONLY_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd MMM yyyy", INDONESIAN_LOCALE)
