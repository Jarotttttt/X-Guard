package com.xguard.app.service.email

import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EmailStatus
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.service.location.LocationSnapshot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailReportFormatterTest {

    private val jakartaZone: ZoneId = ZoneId.of("Asia/Jakarta")
    private val indonesianLocale: Locale = Locale.forLanguageTag("id-ID")
    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm:ss", indonesianLocale).withZone(jakartaZone)
    private val timeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss", indonesianLocale).withZone(jakartaZone)

    @Test
    fun `format sets expected subject and normalizes recipient`() {
        val formatter = EmailReportFormatter(
            zoneId = jakartaZone,
            deviceNameProvider = { "Google Pixel 8" },
        )
        val event = createEvent()

        val withEmail = formatter.format(event, "  owner@example.com  ")
        assertEquals("[X-Guard] Laporan Aktivitas Autentikasi Gagal", withEmail.subject)
        assertEquals("owner@example.com", withEmail.recipient)

        val withBlankEmail = formatter.format(event, "   ")
        assertNull(withBlankEmail.recipient)

        val withNullEmail = formatter.format(event, null)
        assertNull(withNullEmail.recipient)
    }

    @Test
    fun `format includes device name, local event timestamp, failed attempts, photo status, and privacy footer`() {
        val eventTimestamp = Instant.parse("2026-12-08T01:15:30Z").toEpochMilli()
        val formatter = EmailReportFormatter(
            zoneId = jakartaZone,
            deviceNameProvider = { "Google Pixel 8" },
        )
        val event = createEvent(
            timestamp = eventTimestamp,
            failedAttempts = 4,
        )

        val draft = formatter.format(event, "owner@example.com")
        val expectedTimestamp = dateTimeFormatter.format(Instant.ofEpochMilli(eventTimestamp))

        assertTrue(draft.body.contains("Perangkat: Google Pixel 8"))
        assertTrue(draft.body.contains("Waktu kejadian: $expectedTimestamp"))
        assertTrue(draft.body.contains("Jumlah percobaan gagal: 4"))
        assertTrue(draft.body.contains("Belum aktif (Tahap lanjutan)"))
        assertTrue(
            draft.body.contains(
                "Laporan ini dibuat secara lokal oleh X-Guard atas persetujuan pemilik perangkat. X-Guard tidak meminta atau menyimpan kata sandi email.",
            ),
        )
    }

    @Test
    fun `format renders factual break-in status when unlocked or not unlocked`() {
        val formatter = EmailReportFormatter(
            zoneId = jakartaZone,
            deviceNameProvider = { "Samsung Galaxy S24" },
        )
        val eventTime = Instant.parse("2026-12-08T01:15:30Z").toEpochMilli()
        val unlockTime = Instant.parse("2026-12-08T01:16:05Z").toEpochMilli()
        val expectedUnlockTime = timeFormatter.format(Instant.ofEpochMilli(unlockTime))

        val breakInDraft = formatter.format(
            createEvent(timestamp = eventTime, unlockedAfterTimestamp = unlockTime),
            "owner@example.com",
        )
        assertTrue(
            breakInDraft.body.contains(
                "Perangkat berhasil dibuka pukul $expectedUnlockTime setelah percobaan gagal ini",
            ),
        )

        val noUnlockDraft = formatter.format(
            createEvent(timestamp = eventTime, unlockedAfterTimestamp = null),
            "owner@example.com",
        )
        assertTrue(noUnlockDraft.body.contains("Tidak tercatat pembukaan kunci pada sesi ini"))
    }

    @Test
    fun `format maps all AlarmStatus variants to factual Indonesian labels`() {
        val formatter = EmailReportFormatter(
            zoneId = jakartaZone,
            deviceNameProvider = { "Google Pixel 8" },
        )

        assertTrue(
            formatter.format(createEvent(alarmStatus = AlarmStatus.TRIGGERED), null).body
                .contains("Alarm dipicu"),
        )
        assertTrue(
            formatter.format(createEvent(alarmStatus = AlarmStatus.DISABLED), null).body
                .contains("Alarm nonaktif"),
        )
        assertTrue(
            formatter.format(createEvent(alarmStatus = AlarmStatus.PERMISSION_DENIED), null).body
                .contains("Izin notifikasi ditolak"),
        )
        assertTrue(
            formatter.format(createEvent(alarmStatus = AlarmStatus.FAILED), null).body
                .contains("Alarm gagal"),
        )
    }

    @Test
    fun `format renders coordinates, accuracy, source, timestamp, and US-locale map link without comma decimals`() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("id-ID"))
        try {
            val eventTime = Instant.parse("2026-12-08T01:15:30Z").toEpochMilli()
            val locationTime = eventTime - 60_000L
            val formatter = EmailReportFormatter(
                zoneId = jakartaZone,
                deviceNameProvider = { "Google Pixel 8" },
            )
            val event = createEvent(
                timestamp = eventTime,
                latitude = -6.2088,
                longitude = 106.8456,
                locationAccuracy = 14.6f,
                locationTimestamp = locationTime,
                locationSource = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
            )

            val draft = formatter.format(event, "owner@example.com")
            val expectedLocationTime = dateTimeFormatter.format(Instant.ofEpochMilli(locationTime))

            assertTrue(draft.body.contains("-6.208800, 106.845600"))
            assertTrue(draft.body.contains("15 meter"))
            assertTrue(draft.body.contains(LocationSnapshot.SOURCE_FUSED_LAST_KNOWN))
            assertTrue(draft.body.contains(expectedLocationTime))
            assertTrue(draft.body.contains("https://maps.google.com/?q=-6.208800,106.845600"))
            assertFalse(draft.body.contains("-6,208800"))
            assertFalse(draft.body.contains("106,845600"))
            assertFalse(
                draft.body.contains(
                    "Catatan: Lokasi terakhir yang tersedia (mungkin sudah kedaluwarsa, bukan lokasi real-time)",
                ),
            )
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun `format omits accuracy when locationAccuracy is null`() {
        val eventTime = Instant.parse("2026-12-08T01:15:30Z").toEpochMilli()
        val formatter = EmailReportFormatter(
            zoneId = jakartaZone,
            deviceNameProvider = { "Google Pixel 8" },
        )
        val event = createEvent(
            timestamp = eventTime,
            latitude = -7.2575,
            longitude = 112.7521,
            locationAccuracy = null,
            locationTimestamp = eventTime - 10_000L,
            locationSource = "LocationManager (gps)",
        )

        val draft = formatter.format(event, null)

        assertTrue(draft.body.contains("-7.257500, 112.752100"))
        assertFalse(draft.body.contains("Akurasi:"))
        assertFalse(draft.body.contains("meter"))
    }

    @Test
    fun `format adds stale location note strictly when location age exceeds threshold`() {
        val eventTime = Instant.parse("2026-12-08T01:30:00Z").toEpochMilli()
        val formatter = EmailReportFormatter(
            zoneId = jakartaZone,
            deviceNameProvider = { "Google Pixel 8" },
        )
        val staleNote =
            "Catatan: Lokasi terakhir yang tersedia (mungkin sudah kedaluwarsa, bukan lokasi real-time)"

        val boundaryEvent = createEvent(
            timestamp = eventTime,
            latitude = -6.2,
            longitude = 106.8,
            locationAccuracy = 20f,
            locationTimestamp = eventTime - LocationSnapshot.STALE_THRESHOLD_MILLIS,
            locationSource = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
        )
        assertFalse(formatter.format(boundaryEvent, null).body.contains(staleNote))

        val staleEvent = createEvent(
            timestamp = eventTime,
            latitude = -6.2,
            longitude = 106.8,
            locationAccuracy = 20f,
            locationTimestamp = eventTime - LocationSnapshot.STALE_THRESHOLD_MILLIS - 1L,
            locationSource = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
        )
        assertTrue(formatter.format(staleEvent, null).body.contains(staleNote))
    }

    @Test
    fun `format shows factual location status when coordinates are missing`() {
        val formatter = EmailReportFormatter(
            zoneId = jakartaZone,
            deviceNameProvider = { "Google Pixel 8" },
        )

        val disabledBody = formatter.format(createEvent(locationSource = null), null).body
        assertTrue(disabledBody.contains("Fitur lokasi nonaktif"))
        assertFalse(disabledBody.contains("https://maps.google.com"))

        val deniedBody = formatter.format(
            createEvent(locationSource = LocationSnapshot.SOURCE_PERMISSION_DENIED),
            null,
        ).body
        assertTrue(deniedBody.contains("Izin lokasi belum diberikan"))
        assertFalse(deniedBody.contains("https://maps.google.com"))

        val unavailableBody = formatter.format(
            createEvent(locationSource = LocationSnapshot.SOURCE_UNAVAILABLE),
            null,
        ).body
        assertTrue(unavailableBody.contains("Lokasi tidak tersedia"))
        assertFalse(unavailableBody.contains("https://maps.google.com"))
    }

    @Test
    fun `formatDeviceName avoids duplicating manufacturer prefix and handles blanks safely`() {
        assertEquals("Google Pixel 8", EmailReportFormatter.formatDeviceName("Google", "Pixel 8"))
        assertEquals("Xiaomi 14", EmailReportFormatter.formatDeviceName("Xiaomi", "Xiaomi 14"))
        assertEquals(
            "Samsung Galaxy S24",
            EmailReportFormatter.formatDeviceName("samsung", "Samsung Galaxy S24"),
        )
        assertEquals("asus_ai2202", EmailReportFormatter.formatDeviceName("ASUS", "asus_ai2202"))
        assertEquals("Pixel 8", EmailReportFormatter.formatDeviceName(null, "Pixel 8"))
        assertEquals("Google", EmailReportFormatter.formatDeviceName("Google", "  "))
        assertEquals("Pixel 8", EmailReportFormatter.formatDeviceName("unknown", "Pixel 8"))
        assertEquals("Perangkat Android", EmailReportFormatter.formatDeviceName(null, null))
        assertEquals("Perangkat Android", EmailReportFormatter.formatDeviceName("unknown", ""))

        val defaultDraft = EmailReportFormatter(zoneId = jakartaZone).format(createEvent(), null)
        assertTrue(defaultDraft.body.contains("Perangkat: "))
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
        photoPath = null,
        photoStatus = PhotoStatus.NOT_ENABLED,
        alarmStatus = alarmStatus,
        emailStatus = EmailStatus.PENDING,
    )
}
