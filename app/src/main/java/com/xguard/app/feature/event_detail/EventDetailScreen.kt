package com.xguard.app.feature.event_detail

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xguard.app.R
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.service.location.LocationSnapshot
import com.xguard.app.ui.theme.LocalXGuardStatusColors
import com.xguard.app.ui.theme.XGuardIcons
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventDetailScreen(
    state: EventDetailUiState,
    onBack: () -> Unit,
    onDeleteConfirmed: () -> Unit,
    onOpenLocationInMaps: () -> Unit,
    onSendTelegramAlert: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDeleteConfirmation by remember { mutableStateOf(false) }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = {
                Text(text = stringResource(R.string.event_detail_delete_dialog_title))
            },
            text = {
                Text(text = stringResource(R.string.event_detail_delete_dialog_body))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmation = false
                        onDeleteConfirmed()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.event_detail_delete_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirmation = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.event_detail_delete_dialog_cancel))
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.event_detail_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = XGuardIcons.ArrowBack,
                            contentDescription = stringResource(R.string.event_detail_back_content_description),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            when {
                state.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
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
                                text = stringResource(R.string.event_detail_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                state.notFound || state.event == null -> {
                    EventNotFoundContent(onBack = onBack)
                }
                else -> {
                    EventDetailContent(
                        event = state.event,
                        evidenceFiles = state.evidenceFiles,
                        telegramConfigured = state.telegramConfigured,
                        telegramChatId = state.telegramChatId,
                        isSendingTelegram = state.isSendingTelegram,
                        telegramFeedback = state.telegramFeedback,
                        isDeleting = state.isDeleting,
                        onOpenLocationInMaps = onOpenLocationInMaps,
                        onSendTelegramAlert = onSendTelegramAlert,
                        onRequestDelete = { showDeleteConfirmation = true },
                    )
                }
            }
        }
    }
}

@Composable
private fun EventDetailContent(
    event: IntrusionEvent,
    evidenceFiles: List<EvidenceFile>,
    telegramConfigured: Boolean,
    telegramChatId: String?,
    isSendingTelegram: Boolean,
    telegramFeedback: EventDetailTelegramFeedback,
    isDeleting: Boolean,
    onOpenLocationInMaps: () -> Unit,
    onSendTelegramAlert: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val statusColors = LocalXGuardStatusColors.current

    Column(
        modifier = Modifier
            .widthIn(max = 840.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        EventDetailSectionCard(
            heading = stringResource(R.string.event_detail_summary_heading),
        ) {
            DetailRow(
                label = stringResource(R.string.event_detail_timestamp_label),
                value = formatDateTime(event.timestamp),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            DetailRow(
                label = stringResource(R.string.event_detail_failed_attempts_label),
                value = pluralStringResource(
                    R.plurals.dashboard_failed_attempts_count,
                    event.failedAttempts,
                    event.failedAttempts,
                ),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            DetailRow(
                label = stringResource(R.string.event_detail_alarm_status_label),
                value = alarmStatusLabel(event.alarmStatus),
            )
            Text(
                text = stringResource(R.string.event_detail_neutral_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        val unlockedAt = event.unlockedAfterTimestamp
        if (unlockedAt != null) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {},
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(
                    containerColor = statusColors.breakInContainer,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(
                        imageVector = XGuardIcons.Warning,
                        contentDescription = null,
                        tint = statusColors.onBreakIn,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.event_detail_break_in_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = statusColors.onBreakIn,
                        )
                        Text(
                            text = stringResource(
                                R.string.event_detail_break_in_body,
                                formatDateTime(unlockedAt),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = statusColors.onBreakIn,
                        )
                    }
                }
            }
        }

        LocationSectionCard(
            event = event,
            onOpenLocationInMaps = onOpenLocationInMaps,
        )

        TelegramAlertSectionCard(
            event = event,
            telegramConfigured = telegramConfigured,
            telegramChatId = telegramChatId,
            isSendingTelegram = isSendingTelegram,
            telegramFeedback = telegramFeedback,
            onSendTelegramAlert = onSendTelegramAlert,
        )

        PhotoEvidenceSectionCard(
            event = event,
            evidenceFiles = evidenceFiles,
        )

        if (evidenceFiles.isNotEmpty()) {
            EventDetailSectionCard(
                heading = stringResource(R.string.event_detail_evidence_files_heading),
                itemSpacing = 8.dp,
            ) {
                evidenceFiles.forEach { file ->
                    Text(
                        text = "${file.mimeType} • ${file.filePath}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onRequestDelete,
            enabled = !isDeleting,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error,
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
            Text(text = stringResource(R.string.event_detail_action_delete))
        }
    }
}

@Composable
private fun EventNotFoundContent(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .widthIn(max = 840.dp)
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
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
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.event_detail_not_found_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.event_detail_not_found_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(R.string.event_detail_back_content_description))
                }
            }
        }
    }
}

@Composable
private fun EventDetailSectionCard(
    heading: String,
    itemSpacing: androidx.compose.ui.unit.Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(itemSpacing),
        ) {
            Text(
                text = heading,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun LocationSectionCard(
    event: IntrusionEvent,
    onOpenLocationInMaps: () -> Unit,
) {
    val statusColors = LocalXGuardStatusColors.current
    val latitude = event.latitude
    val longitude = event.longitude
    val hasValidCoordinates = latitude != null &&
        longitude != null &&
        latitude.isFinite() &&
        longitude.isFinite()

    EventDetailSectionCard(
        heading = stringResource(R.string.event_detail_location_heading),
    ) {
        if (hasValidCoordinates) {
            val locationTimestamp = event.locationTimestamp
            val isStale = locationTimestamp != null &&
                (event.timestamp - locationTimestamp) > LocationSnapshot.STALE_THRESHOLD_MILLIS
            if (isStale) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = statusColors.attentionRequiredContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.event_detail_location_stale_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColors.onAttentionRequired,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }

            DetailRow(
                label = stringResource(R.string.event_detail_location_coordinates_label),
                value = String.format(Locale.US, "%.6f, %.6f", latitude, longitude),
            )

            val accuracy = event.locationAccuracy
            if (accuracy != null && accuracy.isFinite() && accuracy >= 0f) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DetailRow(
                    label = stringResource(R.string.event_detail_location_accuracy_label),
                    value = stringResource(
                        R.string.event_detail_location_accuracy_value,
                        accuracy.roundToInt(),
                    ),
                )
            }

            val source = event.locationSource?.trim()?.takeIf { it.isNotEmpty() }
            if (source != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DetailRow(
                    label = stringResource(R.string.event_detail_location_source_label),
                    value = source,
                )
            }

            if (locationTimestamp != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DetailRow(
                    label = stringResource(R.string.event_detail_location_timestamp_label),
                    value = formatDateTime(locationTimestamp),
                )
            }

            OutlinedButton(
                onClick = onOpenLocationInMaps,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = XGuardIcons.Location,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(20.dp),
                )
                Text(text = stringResource(R.string.event_detail_location_action_open_maps))
            }
        } else {
            DetailRow(
                label = stringResource(R.string.event_detail_location_status_label),
                value = nullLocationStatusLabel(event.locationSource),
            )
        }
    }
}

@Composable
private fun PhotoEvidenceSectionCard(
    event: IntrusionEvent,
    evidenceFiles: List<EvidenceFile>,
) {
    val photoPaths = remember(event.photoPath, evidenceFiles) {
        buildList {
            event.photoPath?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            evidenceFiles
                .filter { it.mimeType.startsWith("image/", ignoreCase = true) }
                .map { it.filePath.trim() }
                .filter { it.isNotEmpty() }
                .forEach(::add)
        }.distinct()
    }
    var photoLoadAttempted by remember(photoPaths) { mutableStateOf(false) }
    val loadedPhotos by produceState<List<Pair<String, ImageBitmap>>>(
        initialValue = emptyList(),
        key1 = photoPaths,
    ) {
        photoLoadAttempted = false
        value = if (photoPaths.isEmpty()) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) {
                photoPaths.mapNotNull { path ->
                    decodeSampledImageBitmap(
                        filePath = path,
                        maxDimensionPx = MAX_PHOTO_PREVIEW_DIMENSION_PX,
                    )?.let { bitmap -> path to bitmap }
                }
            }
        }
        photoLoadAttempted = true
    }

    EventDetailSectionCard(
        heading = stringResource(R.string.event_detail_photo_heading),
    ) {
        when {
            loadedPhotos.isNotEmpty() -> {
                loadedPhotos.forEachIndexed { index, (path, bitmap) ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    if (loadedPhotos.size > 1) {
                        val lensLabel = if (path.contains("_back", ignoreCase = true)) {
                            stringResource(R.string.settings_camera_mode_back)
                        } else {
                            stringResource(R.string.settings_camera_mode_front)
                        }
                        Text(
                            text = lensLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Image(
                        bitmap = bitmap,
                        contentDescription = stringResource(R.string.event_detail_photo_content_description),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(PHOTO_PREVIEW_ASPECT_RATIO)
                            .clip(MaterialTheme.shapes.medium),
                    )
                }
                DetailRow(
                    label = stringResource(R.string.event_detail_photo_label),
                    value = stringResource(R.string.event_detail_photo_captured),
                )
            }
            photoPaths.isNotEmpty() && !photoLoadAttempted -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            else -> {
                DetailRow(
                    label = stringResource(R.string.event_detail_photo_label),
                    value = missingPhotoStatusLabel(
                        status = event.photoStatus,
                        hadPhotoPath = photoPaths.isNotEmpty(),
                    ),
                )
            }
        }
    }
}

@Composable
private fun TelegramAlertSectionCard(
    event: IntrusionEvent,
    telegramConfigured: Boolean,
    telegramChatId: String?,
    isSendingTelegram: Boolean,
    telegramFeedback: EventDetailTelegramFeedback,
    onSendTelegramAlert: () -> Unit,
) {
    val statusColors = LocalXGuardStatusColors.current

    EventDetailSectionCard(
        heading = stringResource(R.string.event_detail_telegram_heading),
    ) {
        DetailRow(
            label = stringResource(R.string.event_detail_telegram_label),
            value = telegramStatusLabel(event.telegramStatus),
        )
        val chatId = telegramChatId?.trim()?.takeIf { it.isNotEmpty() }
        if (chatId != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            DetailRow(
                label = stringResource(R.string.event_detail_telegram_chat_id_label),
                value = chatId,
            )
        }
        when (telegramFeedback) {
            EventDetailTelegramFeedback.SENT -> {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = statusColors.armedContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.event_detail_telegram_feedback_sent),
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColors.onArmed,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
            EventDetailTelegramFeedback.FAILED -> {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.event_detail_telegram_inline_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
            EventDetailTelegramFeedback.NONE -> Unit
        }
        Button(
            onClick = onSendTelegramAlert,
            enabled = telegramConfigured && !isSendingTelegram,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
        ) {
            if (isSendingTelegram) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
            Text(text = stringResource(R.string.event_detail_telegram_action_send))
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

@Composable
private fun missingPhotoStatusLabel(
    status: PhotoStatus,
    hadPhotoPath: Boolean,
): String = when (status) {
    PhotoStatus.NOT_ENABLED -> stringResource(R.string.event_detail_photo_not_enabled)
    PhotoStatus.UNAVAILABLE -> stringResource(R.string.event_detail_photo_unavailable)
    PhotoStatus.FAILED -> stringResource(R.string.event_detail_photo_failed)
    PhotoStatus.CAPTURED -> if (hadPhotoPath) {
        stringResource(R.string.event_detail_photo_missing_file)
    } else {
        stringResource(R.string.event_detail_photo_unavailable)
    }
}

@Composable
private fun nullLocationStatusLabel(locationSource: String?): String = when (locationSource) {
    LocationSnapshot.SOURCE_PERMISSION_DENIED ->
        stringResource(R.string.event_detail_location_permission_denied)
    LocationSnapshot.SOURCE_UNAVAILABLE ->
        stringResource(R.string.event_detail_location_unavailable)
    else ->
        stringResource(R.string.event_detail_location_disabled_at_event)
}

@Composable
private fun telegramStatusLabel(status: TelegramAlertStatus): String = when (status) {
    TelegramAlertStatus.NOT_CONFIGURED -> stringResource(R.string.event_detail_telegram_not_configured)
    TelegramAlertStatus.PENDING -> stringResource(R.string.event_detail_telegram_pending)
    TelegramAlertStatus.SENT -> stringResource(R.string.event_detail_telegram_sent)
    TelegramAlertStatus.FAILED -> stringResource(R.string.event_detail_telegram_failed)
}

private fun formatDateTime(millis: Long): String =
    Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .format(DATE_TIME_FORMATTER)

private fun decodeSampledImageBitmap(
    filePath: String,
    maxDimensionPx: Int,
): ImageBitmap? {
    val file = File(filePath)
    if (!file.exists() || !file.isFile || file.length() <= 0L) {
        return null
    }
    val boundsOptions = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
    }
    BitmapFactory.decodeFile(file.absolutePath, boundsOptions)
    val rawWidth = boundsOptions.outWidth
    val rawHeight = boundsOptions.outHeight
    if (rawWidth <= 0 || rawHeight <= 0) {
        return null
    }
    var inSampleSize = 1
    while ((rawWidth / inSampleSize) > maxDimensionPx ||
        (rawHeight / inSampleSize) > maxDimensionPx
    ) {
        inSampleSize *= 2
    }
    val decodeOptions = BitmapFactory.Options().apply {
        this.inSampleSize = inSampleSize
    }
    return try {
        BitmapFactory.decodeFile(file.absolutePath, decodeOptions)?.asImageBitmap()
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private const val MAX_PHOTO_PREVIEW_DIMENSION_PX = 1080
private const val PHOTO_PREVIEW_ASPECT_RATIO = 4f / 3f
private val INDONESIAN_LOCALE: Locale = Locale.forLanguageTag("id-ID")
private val DATE_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", INDONESIAN_LOCALE)
