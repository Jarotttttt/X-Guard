package com.xguard.app.service.telegram

import android.os.Build
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.service.location.LocationSnapshot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

class TelegramAlertFormatter(
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    private val deviceNameProvider: () -> String = {
        formatDeviceName(Build.MANUFACTURER, Build.MODEL)
    },
) {
    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm:ss", INDONESIAN_LOCALE).withZone(zoneId)
    private val timeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss", INDONESIAN_LOCALE).withZone(zoneId)

    fun formatAlertCaption(event: IntrusionEvent): String {
        val deviceName = deviceNameProvider()
            .trim()
            .ifBlank { DEFAULT_DEVICE_NAME }
            .take(MAX_DEVICE_NAME_LENGTH)
        val eventTimeText = formatDateTime(event.timestamp)
        val locationLines = formatLocationLines(event)
        val photoLine = formatPhotoLineIfMissing(event)

        val rawCaption = buildString {
            appendLine(CAPTION_HEADER)
            appendLine()
            appendLine("Perangkat: $deviceName")
            appendLine("Waktu kejadian: $eventTimeText")
            appendLine("Jumlah percobaan gagal: ${event.failedAttempts}")
            val unlockedAt = event.unlockedAfterTimestamp
            if (unlockedAt != null) {
                val unlockTime = timeFormatter.format(Instant.ofEpochMilli(unlockedAt))
                appendLine("Status Break-in: Perangkat dibuka pukul $unlockTime setelah percobaan gagal ini")
            }
            locationLines.forEach(::appendLine)
            if (photoLine != null) {
                append(photoLine)
            }
        }.trimEnd()

        return if (rawCaption.length > MAX_CAPTION_LENGTH) {
            rawCaption.take(MAX_CAPTION_LENGTH - 3) + "..."
        } else {
            rawCaption
        }
    }

    private fun formatDateTime(epochMillis: Long): String =
        dateTimeFormatter.format(Instant.ofEpochMilli(epochMillis))

    private fun formatLocationLines(event: IntrusionEvent): List<String> {
        val latitude = event.latitude
        val longitude = event.longitude
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return listOf("Lokasi: ${unavailableLocationStatus(event.locationSource)}")
        }

        // Format coordinates and Maps URL with Locale.US so decimals always use '.' instead of ','.
        val formattedLat = String.format(Locale.US, "%.6f", latitude)
        val formattedLng = String.format(Locale.US, "%.6f", longitude)

        return buildList {
            add("Lokasi: $formattedLat, $formattedLng")

            val accuracy = event.locationAccuracy
            if (accuracy != null && accuracy.isFinite() && accuracy >= 0f) {
                add("Akurasi: ${accuracy.roundToInt()} meter")
            }

            val source = event.locationSource?.trim()?.takeIf { it.isNotEmpty() }
            if (source != null) {
                add("Sumber: ${source.take(MAX_SOURCE_LENGTH)}")
            }

            val locationTimestamp = event.locationTimestamp
            if (locationTimestamp != null) {
                add("Waktu lokasi: ${formatDateTime(locationTimestamp)}")
                if ((event.timestamp - locationTimestamp) > LocationSnapshot.STALE_THRESHOLD_MILLIS) {
                    add("Peringatan: Lokasi terakhir sudah kedaluwarsa (> 15 menit, bukan real-time)")
                }
            }

            add("Peta: https://maps.google.com/?q=$formattedLat,$formattedLng")
        }
    }

    private fun unavailableLocationStatus(locationSource: String?): String = when (locationSource) {
        LocationSnapshot.SOURCE_PERMISSION_DENIED ->
            "Lokasi tidak tersedia (izin lokasi belum diberikan)"
        null ->
            "Lokasi tidak tersedia (fitur lokasi nonaktif)"
        else ->
            if (locationSource.isBlank()) {
                "Lokasi tidak tersedia (fitur lokasi nonaktif)"
            } else {
                "Lokasi tidak tersedia"
            }
    }

    private fun formatPhotoLineIfMissing(event: IntrusionEvent): String? {
        if (!event.photoPath.isNullOrBlank() && event.photoStatus == PhotoStatus.CAPTURED) {
            return null
        }
        return when (event.photoStatus) {
            PhotoStatus.NOT_ENABLED -> "Foto: Belum aktif"
            PhotoStatus.UNAVAILABLE -> "Foto: Tidak tersedia"
            PhotoStatus.FAILED -> "Foto: Gagal diambil"
            PhotoStatus.CAPTURED -> "Foto: Tidak tersedia"
        }
    }

    companion object {
        const val MAX_CAPTION_LENGTH = 1024
        private const val CAPTION_HEADER = "X-Guard — Peringatan Autentikasi Gagal"
        private const val DEFAULT_DEVICE_NAME = "Perangkat Android"
        private const val MAX_DEVICE_NAME_LENGTH = 80
        private const val MAX_SOURCE_LENGTH = 80
        private val INDONESIAN_LOCALE: Locale = Locale.forLanguageTag("id-ID")

        fun formatDeviceName(manufacturer: String?, model: String?): String {
            val cleanManufacturer = normalizeBuildField(manufacturer)
            val cleanModel = normalizeBuildField(model)
            return when {
                cleanManufacturer.isEmpty() && cleanModel.isEmpty() -> DEFAULT_DEVICE_NAME
                cleanManufacturer.isEmpty() -> cleanModel
                cleanModel.isEmpty() -> cleanManufacturer
                cleanModel.startsWith(cleanManufacturer, ignoreCase = true) -> cleanModel
                else -> "$cleanManufacturer $cleanModel"
            }
        }

        private fun normalizeBuildField(value: String?): String =
            value?.trim()?.takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }.orEmpty()
    }
}
