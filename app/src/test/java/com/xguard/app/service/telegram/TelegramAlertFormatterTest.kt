package com.xguard.app.service.telegram

import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.service.location.LocationSnapshot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramAlertFormatterTest {

    private val jakartaZone: ZoneId = ZoneId.of("Asia/Jakarta")
    private val indonesianLocale: Locale = Locale.forLanguageTag("id-ID")
    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm:ss", indonesianLocale).withZone(jakartaZone)
    private val timeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss", indonesianLocale).withZone(jakartaZone)

    @Test
    fun `formatAlertCaption includes header device name timestamp failed attempts and omits break-in when null`() {
        val eventTime = Instant.parse("2026-12-08T01:15:30Z").toEpochMilli()
        val formatter = TelegramAlertFormatter(
            zoneId = jakartaZone,
            deviceNameProvider = { "Infinix X692" },
        )
        val event = createEvent(
            timestamp = eventTime,
            failedAttempts = 4,
            unlockedAfterTimestamp = null,
            photoPath = null,
            photoStatus = PhotoStatus.NOT_ENABLED,
        )

        val caption = formatter.formatAlertCaption(event)
        val expectedTime = dateTimeFormatter.format(Instant.ofEpochMilli(eventTime))

        assertTrue(caption.contains("X-Guard — Peringatan Autentikasi Gagal"))
        assertTrue(caption.contains("Perangkat: Infinix X692"))
        assertTrue(caption.contains("Waktu kejadian: $expectedTime"))
        assertTrue(caption.contains("Jumlah percobaan gagal: 4"))
        assertFalse(caption.contains("Break-in"))
        assertTrue(caption.contains("Lokasi tidak tersedia"))
        assertTrue(caption.contains("Foto:"))
        assertTrue(caption.length <= TelegramAlertFormatter.MAX_CAPTION_LENGTH)
    }

    @Test
    fun `formatAlertCaption includes break-in status when unlockedAfterTimestamp is present`() {
        val eventTime = Instant.parse("2026-12-08T01:15:30Z").toEpochMilli()
        val unlockTime = Instant.parse("2026-12-08T01:17:45Z").toEpochMilli()
        val formatter = TelegramAlertFormatter(
            zoneId = jakartaZone,
            deviceNameProvider = { "Infinix X692" },
        )
        val event = createEvent(
            timestamp = eventTime,
            unlockedAfterTimestamp = unlockTime,
        )

        val caption = formatter.formatAlertCaption(event)
        val expectedUnlock = timeFormatter.format(Instant.ofEpochMilli(unlockTime))

        assertTrue(caption.contains("Break-in"))
        assertTrue(caption.contains(expectedUnlock))
    }

    @Test
    fun `formatAlertCaption formats coordinates in Locale US with accuracy source time maps link and stale warning`() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(indonesianLocale)
        try {
            val eventTime = Instant.parse("2026-12-08T01:30:00Z").toEpochMilli()
            val freshLocationTime = eventTime - 60_000L
            val staleLocationTime = eventTime - LocationSnapshot.STALE_THRESHOLD_MILLIS - 1_000L
            val boundaryLocationTime = eventTime - LocationSnapshot.STALE_THRESHOLD_MILLIS

            val formatter = TelegramAlertFormatter(
                zoneId = jakartaZone,
                deviceNameProvider = { "Google Pixel 8" },
            )

            val freshCaption = formatter.formatAlertCaption(
                createEvent(
                    timestamp = eventTime,
                    latitude = -6.2088,
                    longitude = 106.8456,
                    locationAccuracy = 14.6f,
                    locationTimestamp = freshLocationTime,
                    locationSource = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
                ),
            )
            assertTrue(freshCaption.contains("-6.208800, 106.845600"))
            assertFalse(freshCaption.contains("-6,208800"))
            assertTrue(freshCaption.contains("15 meter"))
            assertTrue(freshCaption.contains(LocationSnapshot.SOURCE_FUSED_LAST_KNOWN))
            assertTrue(freshCaption.contains(dateTimeFormatter.format(Instant.ofEpochMilli(freshLocationTime))))
            assertTrue(freshCaption.contains("https://maps.google.com/?q=-6.208800,106.845600"))
            assertFalse(freshCaption.contains("kedaluwarsa"))

            val boundaryCaption = formatter.formatAlertCaption(
                createEvent(
                    timestamp = eventTime,
                    latitude = -6.2088,
                    longitude = 106.8456,
                    locationAccuracy = 10f,
                    locationTimestamp = boundaryLocationTime,
                    locationSource = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
                ),
            )
            assertFalse(boundaryCaption.contains("kedaluwarsa"))

            val staleCaption = formatter.formatAlertCaption(
                createEvent(
                    timestamp = eventTime,
                    latitude = -6.2088,
                    longitude = 106.8456,
                    locationAccuracy = 10f,
                    locationTimestamp = staleLocationTime,
                    locationSource = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
                ),
            )
            assertTrue(staleCaption.contains("kedaluwarsa"))
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun `formatAlertCaption guarantees caption never exceeds 1024 characters`() {
        val formatter = TelegramAlertFormatter(
            zoneId = jakartaZone,
            deviceNameProvider = { "X".repeat(600) },
        )
        val event = createEvent(
            unlockedAfterTimestamp = Instant.parse("2026-12-08T01:20:00Z").toEpochMilli(),
            latitude = -6.2088,
            longitude = 106.8456,
            locationAccuracy = 12f,
            locationTimestamp = Instant.parse("2026-12-08T00:00:00Z").toEpochMilli(),
            locationSource = "S".repeat(600),
        )

        val caption = formatter.formatAlertCaption(event)

        assertTrue(caption.length <= 1024)
        assertTrue(caption.contains("https://maps.google.com/?q=-6.208800,106.845600"))
    }

    @Test
    fun `formatAlertCaption omits no-photo warning when photo is captured and present`() {
        val formatter = TelegramAlertFormatter(
            zoneId = jakartaZone,
            deviceNameProvider = { "Infinix X692" },
        )
        val event = createEvent(
            photoPath = "/data/user/0/com.xguard.app/files/evidence/photos/evt.jpg",
            photoStatus = PhotoStatus.CAPTURED,
        )

        val caption = formatter.formatAlertCaption(event)
        assertFalse(caption.contains("Foto:"))
    }

    @Test
    fun `formatDeviceName avoids duplicate manufacturer prefix and handles blanks`() {
        assertEquals("Google Pixel 8", TelegramAlertFormatter.formatDeviceName("Google", "Pixel 8"))
        assertEquals("Infinix X692", TelegramAlertFormatter.formatDeviceName("Infinix", "Infinix X692"))
        assertEquals("Perangkat Android", TelegramAlertFormatter.formatDeviceName(null, "unknown"))
    }

    private fun createEvent(
        id: String = "evt-1",
        timestamp: Long = Instant.parse("2026-12-08T01:15:30Z").toEpochMilli(),
        failedAttempts: Int = 3,
        unlockedAfterTimestamp: Long? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        locationAccuracy: Float? = null,
        locationTimestamp: Long? = null,
        locationSource: String? = null,
        photoPath: String? = null,
        photoStatus: PhotoStatus = PhotoStatus.NOT_ENABLED,
        alarmStatus: AlarmStatus = AlarmStatus.TRIGGERED,
    ): IntrusionEvent = IntrusionEvent(
        id = id,
        timestamp = timestamp,
        failedAttempts = failedAttempts,
        unlockedAfterTimestamp = unlockedAfterTimestamp,
        latitude = latitude,
        longitude = longitude,
        locationAccuracy = locationAccuracy,
        locationTimestamp = locationTimestamp,
        locationSource = locationSource,
        photoPath = photoPath,
        photoStatus = photoStatus,
        alarmStatus = alarmStatus,
        telegramStatus = TelegramAlertStatus.PENDING,
    )
}
