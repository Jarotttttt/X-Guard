package com.xguard.app.navigation

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.core.net.toUri
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xguard.app.MainActivity
import com.xguard.app.XGuardApplication
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.service.alarm.SecurityAlarmService
import com.xguard.app.service.location.LocationSnapshot
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivity

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class XGuardNavigationTest {

    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private lateinit var app: XGuardApplication
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        scenario?.close()
        scenario = null
        app.container.database.close()
        app.applicationScope.cancel()
    }

    @Test
    fun `route contracts and top level destinations match specification`() {
        assertEquals("onboarding", XGuardRoutes.ONBOARDING)
        assertEquals("dashboard", XGuardRoutes.DASHBOARD)
        assertEquals("history", XGuardRoutes.HISTORY)
        assertEquals("settings", XGuardRoutes.SETTINGS)
        assertEquals("event_detail/{eventId}", XGuardRoutes.EVENT_DETAIL_PATTERN)
        assertEquals("event_detail/evt-42", XGuardRoutes.eventDetail("evt-42"))
        assertEquals(
            listOf(
                TopLevelDestination.DASHBOARD,
                TopLevelDestination.HISTORY,
                TopLevelDestination.SETTINGS,
            ),
            TopLevelDestination.entries,
        )
    }

    @Test
    fun `starts at Onboarding when onboardingCompleted is false`() {
        scenario = ActivityScenario.launch(MainActivity::class.java)

        composeTestRule.waitUntilTextDisplayed("Cara Kerja & Persetujuan Privasi")
        composeTestRule.onNodeWithText("Cara Kerja & Persetujuan Privasi").assertIsDisplayed()
        composeTestRule.onNodeWithText("Dashboard").assertDoesNotExist()
        composeTestRule.onNodeWithText("Riwayat").assertDoesNotExist()
        composeTestRule.onNodeWithText("Pengaturan").assertDoesNotExist()
    }

    @Test
    fun `starts at Dashboard with bottom navigation bar when onboardingCompleted is true`() {
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
        }

        scenario = ActivityScenario.launch(MainActivity::class.java)

        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
        composeTestRule.onNodeWithText("Perlindungan Nonaktif").assertIsDisplayed()
        composeTestRule.onNode(hasText("Dashboard") and isSelectable())
            .assertIsDisplayed()
            .assertIsSelected()
        composeTestRule.onNode(hasText("Riwayat") and isSelectable()).assertIsDisplayed()
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).assertIsDisplayed()
    }

    @Test
    fun `tapping History and Settings bottom tabs navigates cleanly and hides bottom bar on EventDetail`() {
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
            app.container.intrusionRepository.insertEvent(
                createSampleEvent(id = "evt-nav-1", failedAttempts = 4),
            ).getOrThrow()
        }

        scenario = ActivityScenario.launch(MainActivity::class.java)
        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")

        composeTestRule.onNode(hasText("Riwayat") and isSelectable()).performClick()
        composeTestRule.waitUntilTextDisplayed("Riwayat Kejadian")
        composeTestRule.onNodeWithText("Riwayat Kejadian").assertIsDisplayed()
        composeTestRule.onNode(hasText("Riwayat") and isSelectable()).assertIsSelected()

        composeTestRule.waitUntilTextDisplayed("4 percobaan autentikasi gagal", substring = true)
        composeTestRule.onNodeWithText("4 percobaan autentikasi gagal", substring = true)
            .performClick()

        composeTestRule.waitUntilTextDisplayed("Detail Kejadian")
        composeTestRule.onNodeWithText("Detail Kejadian").assertIsDisplayed()
        composeTestRule.onNode(hasText("Dashboard") and isSelectable()).assertDoesNotExist()
        composeTestRule.onNode(hasText("Riwayat") and isSelectable()).assertDoesNotExist()
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).assertDoesNotExist()

        composeTestRule.onNodeWithContentDescription("Kembali").performClick()
        composeTestRule.waitUntilTextDisplayed("Riwayat Kejadian")
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable())
            .assertIsDisplayed()
            .performClick()

        composeTestRule.waitUntilTextDisplayed("Bukti & Retensi")
        composeTestRule.onNodeWithText("Bukti & Retensi").performScrollTo().assertIsDisplayed()
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).assertIsSelected()
    }

    @Test
    fun `launching with EXTRA_EVENT_ID deep-links directly to EventDetail`() {
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
            app.container.intrusionRepository.insertEvent(
                createSampleEvent(id = "evt-deep-1", failedAttempts = 5),
            ).getOrThrow()
        }

        val launchIntent = Intent(app, MainActivity::class.java).apply {
            putExtra(SecurityAlarmService.EXTRA_EVENT_ID, "evt-deep-1")
        }
        scenario = ActivityScenario.launch(launchIntent)

        composeTestRule.waitUntilTextDisplayed("Detail Kejadian")
        composeTestRule.onNodeWithText("Detail Kejadian").assertIsDisplayed()
        composeTestRule.waitUntilTextDisplayed("5 percobaan autentikasi gagal", substring = true)
        composeTestRule.onNodeWithText("5 percobaan autentikasi gagal", substring = true)
            .assertIsDisplayed()
        composeTestRule.onNode(hasText("Dashboard") and isSelectable()).assertDoesNotExist()
        composeTestRule.onNode(hasText("Riwayat") and isSelectable()).assertDoesNotExist()
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).assertDoesNotExist()

        scenario?.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
        composeTestRule.onNodeWithText("Perlindungan Nonaktif").assertIsDisplayed()
        composeTestRule.onNode(hasText("Dashboard") and isSelectable())
            .assertIsDisplayed()
            .assertIsSelected()
    }

    @Test
    fun `onNewIntent with EXTRA_EVENT_ID navigates to EventDetail and Back returns cleanly to Dashboard`() {
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
            app.container.intrusionRepository.insertEvent(
                createSampleEvent(id = "evt-warm-2", failedAttempts = 6),
            ).getOrThrow()
        }

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
            composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).performClick()
            composeTestRule.waitUntilTextDisplayed("Bukti & Retensi")

            val newIntent = Intent(app, MainActivity::class.java).apply {
                putExtra(SecurityAlarmService.EXTRA_EVENT_ID, "evt-warm-2")
            }
            controller.newIntent(newIntent)

            composeTestRule.waitUntilTextDisplayed("Detail Kejadian")
            composeTestRule.waitUntilTextDisplayed("6 percobaan autentikasi gagal", substring = true)
            composeTestRule.onNodeWithText("6 percobaan autentikasi gagal", substring = true)
                .assertIsDisplayed()

            controller.get().onBackPressedDispatcher.onBackPressed()
            composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
            composeTestRule.onNodeWithText("Perlindungan Nonaktif").assertIsDisplayed()
            composeTestRule.onNode(hasText("Dashboard") and isSelectable())
                .assertIsDisplayed()
                .assertIsSelected()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `completing onboarding transitions to Dashboard and Hapus Semua Data returns to Onboarding`() {
        scenario = ActivityScenario.launch(MainActivity::class.java)

        completeOnboardingFlow()

        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
        composeTestRule.onNode(hasText("Dashboard") and isSelectable())
            .assertIsDisplayed()
            .assertIsSelected()

        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).performClick()
        composeTestRule.waitUntilTextDisplayed("Hapus Semua Data")
        composeTestRule.onNodeWithText("Hapus Semua Data").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Ya, Hapus Semua").performClick()

        composeTestRule.waitUntilTextDisplayed("Cara Kerja & Persetujuan Privasi")
        composeTestRule.onNodeWithText("Cara Kerja & Persetujuan Privasi").assertIsDisplayed()
        composeTestRule.onNode(hasText("Dashboard") and isSelectable()).assertDoesNotExist()
        composeTestRule.onNode(hasText("Riwayat") and isSelectable()).assertDoesNotExist()
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).assertDoesNotExist()
    }

    @Test
    fun `deep-link EXTRA_EVENT_ID waits for onboarding completion before opening EventDetail`() {
        runBlocking {
            app.container.intrusionRepository.insertEvent(
                createSampleEvent(id = "evt-after-onboarding", failedAttempts = 7),
            ).getOrThrow()
        }

        val launchIntent = Intent(app, MainActivity::class.java).apply {
            putExtra(SecurityAlarmService.EXTRA_EVENT_ID, "evt-after-onboarding")
        }
        scenario = ActivityScenario.launch(launchIntent)

        composeTestRule.waitUntilTextDisplayed("Cara Kerja & Persetujuan Privasi")
        completeOnboardingFlow()

        composeTestRule.waitUntilTextDisplayed("Detail Kejadian")
        composeTestRule.waitUntilTextDisplayed("7 percobaan autentikasi gagal", substring = true)
        composeTestRule.onNodeWithText("7 percobaan autentikasi gagal", substring = true)
            .assertIsDisplayed()
        composeTestRule.onNode(hasText("Dashboard") and isSelectable()).assertDoesNotExist()
    }

    @Test
    fun `Settings system launchers wire DeviceAdmin RingtonePicker ChannelSettings and NotificationPermission`() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN, true)
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
        }

        scenario = ActivityScenario.launch(MainActivity::class.java)
        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).performClick()

        composeTestRule.waitUntilTextDisplayed("Aktifkan Device Admin")
        composeTestRule.onNodeWithText("Aktifkan Device Admin").performScrollTo().performClick()
        scenario?.onActivity { activity ->
            val startedAdmin = shadowOf(activity).nextStartedActivityForResult
            assertNotNull(startedAdmin)
            assertEquals(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN, startedAdmin.intent.action)
        }

        composeTestRule.onNodeWithText("Nada Alarm").performScrollTo().performClick()
        composeTestRule.waitUntilTextDisplayed("Pilih Nada Kustom dari Perangkat…")
        composeTestRule.onNodeWithText("Pilih Nada Kustom dari Perangkat…").performScrollTo().performClick()
        val startedPicker = waitForNextStartedActivityForResult()
        assertEquals(RingtoneManager.ACTION_RINGTONE_PICKER, startedPicker.intent.action)
        scenario?.onActivity { activity ->
            val resultData = Intent().apply {
                putExtra(
                    RingtoneManager.EXTRA_RINGTONE_PICKED_URI,
                    "content://settings/system/alarm_alert".toUri(),
                )
            }
            shadowOf(activity).receiveResult(startedPicker.intent, Activity.RESULT_OK, resultData)
        }
        composeTestRule.waitUntilTextDisplayed("Nada alarm dan saluran notifikasi berhasil diperbarui.")

        composeTestRule.onNodeWithText("Pengaturan Saluran Notifikasi").performScrollTo().performClick()
        scenario?.onActivity { activity ->
            val startedChannelSettings = shadowOf(activity).nextStartedActivity
            assertNotNull(startedChannelSettings)
            assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, startedChannelSettings.action)
        }

        composeTestRule.onNodeWithText("Izinkan Notifikasi").performScrollTo().performClick()
        scenario?.onActivity { activity ->
            val permissionRequest = shadowOf(activity).lastRequestedPermission
            assertNotNull(permissionRequest)
            assertTrue(
                permissionRequest.requestedPermissions.contains(Manifest.permission.POST_NOTIFICATIONS),
            )
        }
    }

    @Test
    fun `Settings ringtone picker delivers result across Activity recreation without losing callback`() {
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
        }

        scenario = ActivityScenario.launch(MainActivity::class.java)
        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).performClick()
        composeTestRule.waitUntilTextDisplayed("Nada Alarm")

        composeTestRule.onNodeWithText("Nada Alarm").performScrollTo().performClick()
        composeTestRule.waitUntilTextDisplayed("Pilih Nada Kustom dari Perangkat…")
        composeTestRule.onNodeWithText("Pilih Nada Kustom dari Perangkat…").performScrollTo().performClick()
        val startedPicker = waitForNextStartedActivityForResult()
        assertEquals(RingtoneManager.ACTION_RINGTONE_PICKER, startedPicker.intent.action)
        val launchedPickerIntent = startedPicker.intent

        scenario?.recreate()
        composeTestRule.waitUntilTextDisplayed("Nada Alarm")

        val expectedUri = "content://settings/system/alarm_alert_after_recreate"
        scenario?.onActivity { activity ->
            val resultData = Intent().apply {
                putExtra(
                    RingtoneManager.EXTRA_RINGTONE_PICKED_URI,
                    expectedUri.toUri(),
                )
            }
            shadowOf(activity).receiveResult(
                launchedPickerIntent,
                Activity.RESULT_OK,
                resultData,
            )
        }

        composeTestRule.waitUntilTextDisplayed("Nada alarm dan saluran notifikasi berhasil diperbarui.")
        val updatedSettings = runBlocking {
            app.container.settingsRepository.getCurrentSettings().getOrThrow()
        }
        assertEquals(expectedUri, updatedSettings.alarmSoundUri)
    }

    @Test
    fun `Settings ringtone picker selecting silent persists empty URI clears channel sound and displays silent label`() {
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
        }

        scenario = ActivityScenario.launch(MainActivity::class.java)
        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).performClick()
        composeTestRule.waitUntilTextDisplayed("Nada Alarm")

        composeTestRule.onNodeWithText("Nada Alarm").performScrollTo().performClick()
        composeTestRule.waitUntilTextDisplayed("Pilih Nada Kustom dari Perangkat…")
        composeTestRule.onNodeWithText("Pilih Nada Kustom dari Perangkat…").performScrollTo().performClick()
        val startedPicker = waitForNextStartedActivityForResult()
        assertEquals(RingtoneManager.ACTION_RINGTONE_PICKER, startedPicker.intent.action)
        scenario?.onActivity { activity ->
            val silentResult = Intent().apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, null as Uri?)
            }
            shadowOf(activity).receiveResult(startedPicker.intent, Activity.RESULT_OK, silentResult)
        }

        composeTestRule.waitUntilTextDisplayed("Hening (tanpa suara)")
        composeTestRule.onNodeWithText("Hening (tanpa suara)").performScrollTo().assertIsDisplayed()

        val updatedSettings = runBlocking {
            app.container.settingsRepository.getCurrentSettings().getOrThrow()
        }
        assertEquals(SecuritySettings.SILENT_SOUND_URI, updatedSettings.alarmSoundUri)
        val notificationManager = app.getSystemService(NotificationManager::class.java)
        val channel = notificationManager.getNotificationChannel(
            "xguard_security_alarm_v${updatedSettings.alarmChannelVersion}",
        )
        assertNotNull(channel)
        assertNull(channel.sound)
    }

    @Suppress("DEPRECATION")
    @Test
    fun `Settings falls back to app notification settings when POST_NOTIFICATIONS is permanently denied`() {
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
        }

        scenario = ActivityScenario.launch(MainActivity::class.java)
        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).performClick()
        composeTestRule.waitUntilTextDisplayed("Izinkan Notifikasi")

        composeTestRule.onNodeWithText("Izinkan Notifikasi").performScrollTo().performClick()
        scenario?.onActivity { activity ->
            val permissionRequest = shadowOf(activity).lastRequestedPermission
            assertNotNull(permissionRequest)
            shadowOf(activity).clearNextStartedActivities()
            shadowOf(activity).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
            activity.onRequestPermissionsResult(
                permissionRequest.requestCode,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                intArrayOf(PackageManager.PERMISSION_DENIED),
            )

            val settingsIntent = shadowOf(activity).nextStartedActivity
            assertNotNull(settingsIntent)
            assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, settingsIntent.action)
            assertEquals(app.packageName, settingsIntent.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        }

        composeTestRule.onNodeWithText("Izinkan Notifikasi").performScrollTo().performClick()
        scenario?.onActivity { activity ->
            val repeatSettingsIntent = shadowOf(activity).nextStartedActivity
            assertNotNull(repeatSettingsIntent)
            assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, repeatSettingsIntent.action)
            assertEquals(app.packageName, repeatSettingsIntent.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        }
    }

    @Test
    fun `Onboarding never requests location or camera permissions across all four steps`() {
        scenario = ActivityScenario.launch(MainActivity::class.java)

        completeOnboardingFlow()

        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
        scenario?.onActivity { activity ->
            val requested = shadowOf(activity).lastRequestedPermission?.requestedPermissions?.toList().orEmpty()
            assertTrue(Manifest.permission.ACCESS_FINE_LOCATION !in requested)
            assertTrue(Manifest.permission.ACCESS_COARSE_LOCATION !in requested)
            assertTrue(Manifest.permission.CAMERA !in requested)
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun `Settings location toggle requests runtime permissions updates status and falls back to app details on permanent denial`() {
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
        }

        scenario = ActivityScenario.launch(MainActivity::class.java)
        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).performClick()
        composeTestRule.waitUntilTextDisplayed("Rekam Lokasi Kejadian")

        composeTestRule.onNodeWithText("Rekam Lokasi Kejadian").performScrollTo().performClick()
        val permissionRequest = waitForLastRequestedPermission()
        val requested = permissionRequest.requestedPermissions.toSet()
        assertTrue(requested.contains(Manifest.permission.ACCESS_FINE_LOCATION))
        assertTrue(requested.contains(Manifest.permission.ACCESS_COARSE_LOCATION))

        scenario?.onActivity { activity ->
            shadowOf(activity).clearNextStartedActivities()
            shadowOf(activity).denyPermissions(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            )
            activity.onRequestPermissionsResult(
                permissionRequest.requestCode,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
                intArrayOf(
                    PackageManager.PERMISSION_DENIED,
                    PackageManager.PERMISSION_DENIED,
                ),
            )

            val detailsIntent = shadowOf(activity).nextStartedActivity
            assertNotNull(detailsIntent)
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, detailsIntent.action)
            assertEquals("package:${app.packageName}".toUri(), detailsIntent.data)
        }

        composeTestRule.waitUntilTextDisplayed("Izinkan")
        composeTestRule.onNodeWithText("Izinkan").performScrollTo().performClick()
        scenario?.onActivity { activity ->
            val repeatDetailsIntent = shadowOf(activity).nextStartedActivity
            assertNotNull(repeatDetailsIntent)
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, repeatDetailsIntent.action)
            assertEquals("package:${app.packageName}".toUri(), repeatDetailsIntent.data)
        }
    }

    @Test
    fun `EventDetail Buka di Peta launches geo intent when maps app exists`() {
        val mapsComponent = ComponentName("com.example.maps", "com.example.maps.MapsActivity")
        shadowOf(app.packageManager).addActivityIfNotPresent(mapsComponent)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            mapsComponent,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("geo")
            },
        )

        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
            app.container.intrusionRepository.insertEvent(
                createSampleEvent(
                    id = "evt-maps-geo",
                    failedAttempts = 4,
                    latitude = -6.200000,
                    longitude = 106.816666,
                ),
            ).getOrThrow()
        }

        val launchIntent = Intent(app, MainActivity::class.java).apply {
            putExtra(SecurityAlarmService.EXTRA_EVENT_ID, "evt-maps-geo")
        }
        scenario = ActivityScenario.launch(launchIntent)
        composeTestRule.waitUntilTextDisplayed("Buka di Peta")
        composeTestRule.onNodeWithText("Buka di Peta").performScrollTo().performClick()

        scenario?.onActivity { activity ->
            val startedMaps = shadowOf(activity).nextStartedActivity
            assertNotNull(startedMaps)
            assertEquals(Intent.ACTION_VIEW, startedMaps.action)
            assertEquals(
                "geo:-6.200000,106.816666?q=-6.200000,106.816666(X-Guard)",
                startedMaps.data?.toString(),
            )
        }
    }

    @Test
    fun `EventDetail Buka di Peta falls back to Google Maps web URL when geo handler is absent`() {
        val browserComponent = ComponentName("com.example.browser", "com.example.browser.BrowserActivity")
        shadowOf(app.packageManager).addActivityIfNotPresent(browserComponent)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            browserComponent,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("https")
            },
        )

        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
            app.container.intrusionRepository.insertEvent(
                createSampleEvent(
                    id = "evt-maps-web",
                    failedAttempts = 4,
                    latitude = -6.200000,
                    longitude = 106.816666,
                ),
            ).getOrThrow()
        }

        val launchIntent = Intent(app, MainActivity::class.java).apply {
            putExtra(SecurityAlarmService.EXTRA_EVENT_ID, "evt-maps-web")
        }
        scenario = ActivityScenario.launch(launchIntent)
        composeTestRule.waitUntilTextDisplayed("Buka di Peta")
        composeTestRule.onNodeWithText("Buka di Peta").performScrollTo().performClick()

        scenario?.onActivity { activity ->
            val startedWeb = shadowOf(activity).nextStartedActivity
            assertNotNull(startedWeb)
            assertEquals(Intent.ACTION_VIEW, startedWeb.action)
            assertEquals(
                "https://maps.google.com/?q=-6.200000,106.816666",
                startedWeb.data?.toString(),
            )
        }
    }

    @Test
    fun `EventDetail Buka di Peta shows Snackbar safely when neither geo nor web handler exists`() {
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
            app.container.intrusionRepository.insertEvent(
                createSampleEvent(
                    id = "evt-no-maps-app",
                    failedAttempts = 3,
                    latitude = -6.200000,
                    longitude = 106.816666,
                ),
            ).getOrThrow()
        }

        val launchIntent = Intent(app, MainActivity::class.java).apply {
            putExtra(SecurityAlarmService.EXTRA_EVENT_ID, "evt-no-maps-app")
        }
        scenario = ActivityScenario.launch(launchIntent)
        composeTestRule.waitUntilTextDisplayed("Buka di Peta")
        composeTestRule.onNodeWithText("Buka di Peta").performScrollTo().performClick()

        composeTestRule.waitUntilTextDisplayed(
            "Tidak ditemukan aplikasi peta atau peramban di perangkat ini.",
        )
    }

    @Test
    fun `Settings Telegram configuration saves encrypted token safely and EventDetail displays Telegram section`() {
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
            app.container.intrusionRepository.insertEvent(
                createSampleEvent(
                    id = "evt-tg-nav",
                    failedAttempts = 5,
                    telegramStatus = TelegramAlertStatus.PENDING,
                ),
            ).getOrThrow()
        }

        scenario = ActivityScenario.launch(MainActivity::class.java)
        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).performClick()

        composeTestRule.waitUntilTextDisplayed("Konfigurasi Bot Telegram")
        composeTestRule.onNodeWithText("Konfigurasi Bot Telegram").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Token Bot Telegram").performTextReplacement("12345:ROBO_TOKEN")
        composeTestRule.onNodeWithText("Chat ID Telegram").performTextReplacement("-100555")
        composeTestRule.onNodeWithText("Simpan").performClick()

        composeTestRule.waitUntilTextDisplayed("Bot terhubung • Chat ID: -100555")
        val savedSettings = runBlocking {
            app.container.settingsRepository.getCurrentSettings().getOrThrow()
        }
        assertEquals("12345:ROBO_TOKEN", savedSettings.telegramBotToken)
        assertEquals("-100555", savedSettings.telegramChatId)

        composeTestRule.onNode(hasText("Riwayat") and isSelectable()).performClick()
        composeTestRule.waitUntilTextDisplayed("5 percobaan autentikasi gagal", substring = true)
        composeTestRule.onNodeWithText("5 percobaan autentikasi gagal", substring = true).performClick()

        composeTestRule.waitUntilTextDisplayed("Peringatan Telegram")
        composeTestRule.onNodeWithText("Menunggu jaringan (otomatis)").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("-100555").performScrollTo().assertIsDisplayed()
    }

    @Suppress("DEPRECATION")
    @Test
    fun `Settings camera toggle requests CAMERA permission and falls back to app details on permanent denial`() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_FRONT, true)
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
        }

        scenario = ActivityScenario.launch(MainActivity::class.java)
        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).performClick()
        composeTestRule.waitUntilTextDisplayed("Ambil Foto Kamera")

        composeTestRule.onNodeWithText("Ambil Foto Kamera").performScrollTo().performClick()
        val permissionRequest = waitForLastRequestedPermission()
        assertTrue(permissionRequest.requestedPermissions.contains(Manifest.permission.CAMERA))

        scenario?.onActivity { activity ->
            shadowOf(activity).clearNextStartedActivities()
            shadowOf(activity).denyPermissions(Manifest.permission.CAMERA)
            activity.onRequestPermissionsResult(
                permissionRequest.requestCode,
                arrayOf(Manifest.permission.CAMERA),
                intArrayOf(PackageManager.PERMISSION_DENIED),
            )

            val detailsIntent = shadowOf(activity).nextStartedActivity
            assertNotNull(detailsIntent)
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, detailsIntent.action)
            assertEquals("package:${app.packageName}".toUri(), detailsIntent.data)
        }

        composeTestRule.waitUntilTextDisplayed("Izinkan")
        composeTestRule.onNodeWithText("Izinkan").performScrollTo().performClick()
        scenario?.onActivity { activity ->
            val repeatDetailsIntent = shadowOf(activity).nextStartedActivity
            assertNotNull(repeatDetailsIntent)
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, repeatDetailsIntent.action)
            assertEquals("package:${app.packageName}".toUri(), repeatDetailsIntent.data)
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun `Settings camera toggle refreshes permission label when CAMERA permission is granted`() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_FRONT, true)
        runBlocking {
            app.container.settingsRepository.setOnboardingCompleted(true).getOrThrow()
        }

        scenario = ActivityScenario.launch(MainActivity::class.java)
        composeTestRule.waitUntilTextDisplayed("Perlindungan Nonaktif")
        composeTestRule.onNode(hasText("Pengaturan") and isSelectable()).performClick()
        composeTestRule.waitUntilTextDisplayed("Ambil Foto Kamera")

        composeTestRule.onNodeWithText("Ambil Foto Kamera").performScrollTo().performClick()
        val permissionRequest = waitForLastRequestedPermission()
        assertTrue(permissionRequest.requestedPermissions.contains(Manifest.permission.CAMERA))

        scenario?.onActivity { activity ->
            shadowOf(activity).grantPermissions(Manifest.permission.CAMERA)
            activity.onRequestPermissionsResult(
                permissionRequest.requestCode,
                arrayOf(Manifest.permission.CAMERA),
                intArrayOf(PackageManager.PERMISSION_GRANTED),
            )
        }

        composeTestRule.waitUntilTextDisplayed("Izin kamera diberikan")
        composeTestRule.onNodeWithText("Izin kamera diberikan").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Izinkan").assertDoesNotExist()
    }

    private fun completeOnboardingFlow() {
        composeTestRule.waitUntilTextDisplayed("Cara Kerja & Persetujuan Privasi")
        composeTestRule.onNodeWithText("Saya memahami batasan sistem di atas", substring = true)
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithText("Lanjut").performClick()

        composeTestRule.waitUntilTextDisplayed("Aktifkan Device Administrator")
        composeTestRule.onNodeWithText("Lanjut").performClick()

        composeTestRule.waitUntilTextDisplayed("Notifikasi & Uji Alarm")
        composeTestRule.onNodeWithText("Lanjut").performClick()

        composeTestRule.waitUntilTextDisplayed("Kesiapan & Aktivasi")
        composeTestRule.onNodeWithText("Masuk Tanpa Mengaktifkan").performClick()
    }

    private fun createSampleEvent(
        id: String,
        failedAttempts: Int,
        latitude: Double? = null,
        longitude: Double? = null,
        telegramStatus: TelegramAlertStatus = TelegramAlertStatus.NOT_CONFIGURED,
    ): IntrusionEvent = IntrusionEvent(
        id = id,
        timestamp = 1_765_100_000_000L,
        failedAttempts = failedAttempts,
        unlockedAfterTimestamp = null,
        latitude = latitude,
        longitude = longitude,
        locationSource = if (latitude != null && longitude != null) {
            LocationSnapshot.SOURCE_FUSED_LAST_KNOWN
        } else {
            null
        },
        alarmStatus = AlarmStatus.TRIGGERED,
        photoStatus = PhotoStatus.NOT_ENABLED,
        telegramStatus = telegramStatus,
    )

    private fun waitForNextStartedActivityForResult(
        timeoutMillis: Long = 5_000L,
    ): ShadowActivity.IntentForResult {
        var started: ShadowActivity.IntentForResult? = null
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            scenario?.onActivity { activity ->
                if (started == null) {
                    started = shadowOf(activity).nextStartedActivityForResult
                }
            }
            started != null
        }
        return requireNotNull(started)
    }

    private fun waitForLastRequestedPermission(
        timeoutMillis: Long = 5_000L,
    ): ShadowActivity.PermissionsRequest {
        var request: ShadowActivity.PermissionsRequest? = null
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            scenario?.onActivity { activity ->
                if (request == null) {
                    request = shadowOf(activity).lastRequestedPermission
                }
            }
            request != null
        }
        return requireNotNull(request)
    }

    private fun ComposeTestRule.waitUntilTextDisplayed(
        text: String,
        substring: Boolean = false,
        timeoutMillis: Long = 5_000L,
    ) {
        waitUntil(timeoutMillis = timeoutMillis) {
            onAllNodesWithText(text, substring = substring)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }
}
