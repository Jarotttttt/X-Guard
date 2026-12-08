package com.xguard.app.service.email

import android.os.Build
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.service.location.LocationSnapshot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

data class EmailReportDraft(
    val recipient: String?,
    val subject: String,
    val body: String,
)

class EmailReportFormatter(
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    private val deviceNameProvider: () -> String = {
        formatDeviceName(Build.MANUFACTURER, Build.MODEL)
    },
) {
    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm:ss", INDONESIAN_LOCALE).withZone(zoneId)
    private val timeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss", INDONESIAN_LOCALE).withZone(zoneId)

    fun format(
        event: IntrusionEvent,
        recipient: String?,
    ): EmailReportDraft {
        val normalizedRecipient = recipient?.trim()?.takeIf { it.isNotEmpty() }
        val deviceName = deviceNameProvider().trim().ifBlank { DEFAULT_DEVICE_NAME }
        val eventTimeText = formatDateTime(event.timestamp)
        val breakInText = formatBreakInStatus(event.unlockedAfterTimestamp)
        val alarmText = alarmStatusLabel(event.alarmStatus)
        val locationLines = formatLocationLines(event)

        val body = buildString {
            appendLine("Laporan Aktivitas Autentikasi Gagal - X-Guard")
            appendLine()
            appendLine("Perangkat: $deviceName")
            appendLine("Waktu kejadian: $eventTimeText")
            appendLine("Jumlah percobaan gagal: ${event.failedAttempts}")
            appendLine("Status Break-in: $breakInText")
            appendLine("Status Alarm: $alarmText")
            appendLine("Status Foto: $PHOTO_STATUS_TEXT")
            appendLine()
            locationLines.forEach(::appendLine)
            appendLine()
            append(PRIVACY_FOOTER)
        }

        return EmailReportDraft(
            recipient = normalizedRecipient,
            subject = REPORT_SUBJECT,
            body = body,
        )
    }

    private fun formatDateTime(epochMillis: Long): String =
        dateTimeFormatter.format(Instant.ofEpochMilli(epochMillis))

    private fun formatBreakInStatus(unlockedAfterTimestamp: Long?): String =
        if (unlockedAfterTimestamp != null) {
            val unlockTime = timeFormatter.format(Instant.ofEpochMilli(unlockedAfterTimestamp))
            "Perangkat berhasil dibuka pukul $unlockTime setelah percobaan gagal ini"
        } else {
            "Tidak tercatat pembukaan kunci pada sesi ini"
        }

    private fun alarmStatusLabel(status: AlarmStatus): String = when (status) {
        AlarmStatus.TRIGGERED -> "Alarm dipicu"
        AlarmStatus.DISABLED -> "Alarm nonaktif"
        AlarmStatus.PERMISSION_DENIED -> "Izin notifikasi ditolak"
        AlarmStatus.FAILED -> "Alarm gagal"
    }

    private fun formatLocationLines(event: IntrusionEvent): List<String> {
        val latitude = event.latitude
        val longitude = event.longitude
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return listOf("Informasi Lokasi: ${unavailableLocationStatus(event.locationSource)}")
        }

        // Format coordinates and Google Maps URL with Locale.US so decimals always use '.' instead of ','.
        val formattedLat = String.format(Locale.US, "%.6f", latitude)
        val formattedLng = String.format(Locale.US, "%.6f", longitude)

        return buildList {
            add("Informasi Lokasi:")
            add("- Koordinat: $formattedLat, $formattedLng")

            val accuracy = event.locationAccuracy
            if (accuracy != null && accuracy.isFinite() && accuracy >= 0f) {
                add("- Akurasi: ${accuracy.roundToInt()} meter")
            }

            val source = event.locationSource?.trim()?.takeIf { it.isNotEmpty() }
            if (source != null) {
                add("- Sumber: $source")
            }

            val locationTimestamp = event.locationTimestamp
            if (locationTimestamp != null) {
                add("- Waktu pengukuran: ${formatDateTime(locationTimestamp)}")
                if ((event.timestamp - locationTimestamp) > LocationSnapshot.STALE_THRESHOLD_MILLIS) {
                    add("- $STALE_LOCATION_NOTE")
                }
            }

            add("- Peta: https://maps.google.com/?q=$formattedLat,$formattedLng")
        }
    }

    private fun unavailableLocationStatus(locationSource: String?): String = when (locationSource) {
        LocationSnapshot.SOURCE_PERMISSION_DENIED -> "Izin lokasi belum diberikan"
        LocationSnapshot.SOURCE_UNAVAILABLE -> "Lokasi tidak tersedia"
        null -> "Fitur lokasi nonaktif"
        else -> if (locationSource.isBlank()) "Fitur lokasi nonaktif" else "Lokasi tidak tersedia"
    }

    companion object {
        const val REPORT_SUBJECT: String = "[X-Guard] Laporan Aktivitas Autentikasi Gagal"
        private const val DEFAULT_DEVICE_NAME: String = "Perangkat Android"
        private const val PHOTO_STATUS_TEXT: String = "Belum aktif (Tahap lanjutan)"
        private const val STALE_LOCATION_NOTE: String =
            "Catatan: Lokasi terakhir yang tersedia (mungkin sudah kedaluwarsa, bukan lokasi real-time)"
        private const val PRIVACY_FOOTER: String =
            "Laporan ini dibuat secara lokal oleh X-Guard atas persetujuan pemilik perangkat. X-Guard tidak meminta atau menyimpan kata sandi email."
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
