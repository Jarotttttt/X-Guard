package com.xguard.app.feature.settings

import android.app.Application
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.feature.permissions.DeviceReadiness
import com.xguard.app.ui.theme.XGuardTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class SettingsScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `renders all sections with AFU and 4-digit disclosures and refreshes readiness on resume`() {
        var refreshCount = 0

        composeTestRule.setContent {
            XGuardTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        readiness = DeviceReadiness(
                            isDeviceAdminSupported = true,
                            isDeviceAdminActive = true,
                            isLockScreenSecure = true,
                            canPostNotifications = true,
                        ),
                    ),
                    onProtectionToggled = {},
                    onThresholdChanged = {},
                    onActivateDeviceAdmin = {},
                    onDeactivateDeviceAdmin = {},
                    onRetentionDaysSelected = {},
                    onLocationToggled = {},
                    onRequestLocationPermission = {},
                    onCameraToggled = {},
                    onRequestCameraPermission = {},
                    onAlarmToggled = {},
                    onSelectAlarmSound = {},
                    onTestAlarm = {},
                    onOpenChannelSettings = {},
                    onRequestNotificationPermission = {},
                    onTelegramToggled = {},
                    onTelegramConfigSaved = { _, _ -> },
                    onDetectTelegramChatId = {},
                    onTestTelegram = {},
                    onDeleteAllConfirmed = {},
                    onRefreshReadiness = { refreshCount++ },
                )
            }
        }

        assertTrue(refreshCount >= 1)
        composeTestRule.onNodeWithText("Perlindungan").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Buka kunci perangkat minimal satu kali setelah restart", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("minimal 4 digit atau 4 titik pola", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Bukti & Retensi").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Ambil Foto Kamera").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Izin kamera belum diberikan").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(
            "Pengambilan foto latar belakang tunduk pada kebijakan Android dan menampilkan indikator privasi kamera sistem.",
        ).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Rekam Lokasi Kejadian").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Peringatan & Alarm").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Privasi & Data").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `threshold stepper and retention selector invoke callbacks`() {
        var updatedThreshold: Int? = null
        var updatedRetention: Int? = null

        composeTestRule.setContent {
            XGuardTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        attemptThreshold = 3,
                        retentionDays = 30,
                    ),
                    onProtectionToggled = {},
                    onThresholdChanged = { updatedThreshold = it },
                    onActivateDeviceAdmin = {},
                    onDeactivateDeviceAdmin = {},
                    onRetentionDaysSelected = { updatedRetention = it },
                    onLocationToggled = {},
                    onRequestLocationPermission = {},
                    onCameraToggled = {},
                    onRequestCameraPermission = {},
                    onAlarmToggled = {},
                    onSelectAlarmSound = {},
                    onTestAlarm = {},
                    onOpenChannelSettings = {},
                    onRequestNotificationPermission = {},
                    onTelegramToggled = {},
                    onTelegramConfigSaved = { _, _ -> },
                    onDetectTelegramChatId = {},
                    onTestTelegram = {},
                    onDeleteAllConfirmed = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Tambah ambang batas")
            .performScrollTo()
            .performClick()
        assertEquals(4, updatedThreshold)

        composeTestRule.onNodeWithText("7 Hari").performScrollTo().performClick()
        assertEquals(7, updatedRetention)
    }

    @Test
    fun `clicking Nonaktifkan Device Admin Siapkan Uninstall opens confirmation dialog and invokes onDeactivateDeviceAdmin`() {
        var deactivateCalled = false

        composeTestRule.setContent {
            XGuardTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        readiness = DeviceReadiness(
                            isDeviceAdminSupported = true,
                            isDeviceAdminActive = true,
                            isLockScreenSecure = true,
                            canPostNotifications = true,
                        ),
                    ),
                    onProtectionToggled = {},
                    onThresholdChanged = {},
                    onActivateDeviceAdmin = {},
                    onDeactivateDeviceAdmin = { deactivateCalled = true },
                    onRetentionDaysSelected = {},
                    onLocationToggled = {},
                    onRequestLocationPermission = {},
                    onCameraToggled = {},
                    onRequestCameraPermission = {},
                    onAlarmToggled = {},
                    onSelectAlarmSound = {},
                    onTestAlarm = {},
                    onOpenChannelSettings = {},
                    onRequestNotificationPermission = {},
                    onTelegramToggled = {},
                    onTelegramConfigSaved = { _, _ -> },
                    onDetectTelegramChatId = {},
                    onTestTelegram = {},
                    onDeleteAllConfirmed = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Nonaktifkan Device Admin (Siapkan Uninstall)")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithText("Nonaktifkan Device Administrator?").assertIsDisplayed()
        composeTestRule.onNodeWithText("uninstall", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Nonaktifkan").performClick()

        assertTrue(deactivateCalled)
    }

    @Test
    fun `Hapus Semua Data warns about Device Admin deactivation and invokes onDeleteAllConfirmed when confirmed`() {
        var deleteAllCalled = false

        composeTestRule.setContent {
            XGuardTheme {
                SettingsScreen(
                    state = SettingsUiState(),
                    onProtectionToggled = {},
                    onThresholdChanged = {},
                    onActivateDeviceAdmin = {},
                    onDeactivateDeviceAdmin = {},
                    onRetentionDaysSelected = {},
                    onLocationToggled = {},
                    onRequestLocationPermission = {},
                    onCameraToggled = {},
                    onRequestCameraPermission = {},
                    onAlarmToggled = {},
                    onSelectAlarmSound = {},
                    onTestAlarm = {},
                    onOpenChannelSettings = {},
                    onRequestNotificationPermission = {},
                    onTelegramToggled = {},
                    onTelegramConfigSaved = { _, _ -> },
                    onDetectTelegramChatId = {},
                    onTestTelegram = {},
                    onDeleteAllConfirmed = { deleteAllCalled = true },
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Hapus Semua Data").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Hapus Semua Data?").assertIsDisplayed()
        composeTestRule.onNodeWithText("Device Administrator juga akan dinonaktifkan", substring = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Batal").performClick()
        assertFalse(deleteAllCalled)

        composeTestRule.onNodeWithText("Hapus Semua Data").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Ya, Hapus Semua").performClick()
        assertTrue(deleteAllCalled)
    }

    @Test
    fun `alerts controls invoke sound picker test alarm channel settings and notification permission callbacks`() {
        var soundClicked = false
        var testAlarmClicked = false
        var channelSettingsClicked = false
        var requestPermissionClicked = false

        composeTestRule.setContent {
            XGuardTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        alarmEnabled = true,
                        readiness = DeviceReadiness(
                            isDeviceAdminSupported = true,
                            isDeviceAdminActive = true,
                            isLockScreenSecure = true,
                            canPostNotifications = false,
                        ),
                    ),
                    onProtectionToggled = {},
                    onThresholdChanged = {},
                    onActivateDeviceAdmin = {},
                    onDeactivateDeviceAdmin = {},
                    onRetentionDaysSelected = {},
                    onLocationToggled = {},
                    onRequestLocationPermission = {},
                    onCameraToggled = {},
                    onRequestCameraPermission = {},
                    onAlarmToggled = {},
                    onSelectAlarmSound = { soundClicked = true },
                    onTestAlarm = { testAlarmClicked = true },
                    onOpenChannelSettings = { channelSettingsClicked = true },
                    onRequestNotificationPermission = { requestPermissionClicked = true },
                    onTelegramToggled = {},
                    onTelegramConfigSaved = { _, _ -> },
                    onDetectTelegramChatId = {},
                    onTestTelegram = {},
                    onDeleteAllConfirmed = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Nada Alarm").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Pilih Nada Kustom dari Perangkat…").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Uji Alarm").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Pengaturan Saluran Notifikasi").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Izinkan Notifikasi").performScrollTo().performClick()

        assertTrue(soundClicked)
        assertTrue(testAlarmClicked)
        assertTrue(channelSettingsClicked)
        assertTrue(requestPermissionClicked)
    }

    @Test
    fun `intent builders construct RingtonePicker and ChannelNotificationSettings intents`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val ringtoneIntent = createRingtonePickerIntent(
            currentSoundUri = "content://settings/system/notification_sound",
            pickerTitle = "Pilih Nada",
        )
        assertEquals(RingtoneManager.ACTION_RINGTONE_PICKER, ringtoneIntent.action)
        assertEquals(
            "content://settings/system/notification_sound",
            IntentCompat.getParcelableExtra(
                ringtoneIntent,
                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                Uri::class.java,
            )?.toString(),
        )

        val channelIntent = createChannelNotificationSettingsIntent(
            context = context,
            channelId = "xguard_security_alarm_v2",
        )
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, channelIntent.action)
        assertEquals(context.packageName, channelIntent.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals("xguard_security_alarm_v2", channelIntent.getStringExtra(Settings.EXTRA_CHANNEL_ID))

        val defaultNotificationUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val defaultRingtoneIntent = createRingtonePickerIntent(
            currentSoundUri = null,
            pickerTitle = "Pilih Nada",
        )
        assertTrue(defaultRingtoneIntent.getBooleanExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false))
        assertTrue(defaultRingtoneIntent.getBooleanExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false))
        assertEquals(
            defaultNotificationUri,
            IntentCompat.getParcelableExtra(
                defaultRingtoneIntent,
                RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                Uri::class.java,
            ),
        )
        assertEquals(
            defaultNotificationUri,
            IntentCompat.getParcelableExtra(
                defaultRingtoneIntent,
                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                Uri::class.java,
            ),
        )

        val silentRingtoneIntent = createRingtonePickerIntent(
            currentSoundUri = SecuritySettings.SILENT_SOUND_URI,
            pickerTitle = "Pilih Nada",
        )
        assertTrue(silentRingtoneIntent.hasExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI))
        assertNull(
            IntentCompat.getParcelableExtra(
                silentRingtoneIntent,
                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                Uri::class.java,
            ),
        )
    }

    @Test
    fun `renders silent alarm sound label when alarmSoundUri is SILENT_SOUND_URI`() {
        composeTestRule.setContent {
            XGuardTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        alarmSoundUri = SecuritySettings.SILENT_SOUND_URI,
                    ),
                    onProtectionToggled = {},
                    onThresholdChanged = {},
                    onActivateDeviceAdmin = {},
                    onDeactivateDeviceAdmin = {},
                    onRetentionDaysSelected = {},
                    onLocationToggled = {},
                    onRequestLocationPermission = {},
                    onCameraToggled = {},
                    onRequestCameraPermission = {},
                    onAlarmToggled = {},
                    onSelectAlarmSound = {},
                    onTestAlarm = {},
                    onOpenChannelSettings = {},
                    onRequestNotificationPermission = {},
                    onTelegramToggled = {},
                    onTelegramConfigSaved = { _, _ -> },
                    onDetectTelegramChatId = {},
                    onTestTelegram = {},
                    onDeleteAllConfirmed = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Hening (tanpa suara)")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `location row displays permission status and Izinkan button when enabled without permission`() {
        var toggledTo: Boolean? = null
        var requestPermissionCalled = false

        composeTestRule.setContent {
            XGuardTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        locationEnabled = true,
                        hasAnyLocationPermission = false,
                        hasFineLocationPermission = false,
                    ),
                    onProtectionToggled = {},
                    onThresholdChanged = {},
                    onActivateDeviceAdmin = {},
                    onDeactivateDeviceAdmin = {},
                    onRetentionDaysSelected = {},
                    onLocationToggled = { toggledTo = it },
                    onRequestLocationPermission = { requestPermissionCalled = true },
                    onCameraToggled = {},
                    onRequestCameraPermission = {},
                    onAlarmToggled = {},
                    onSelectAlarmSound = {},
                    onTestAlarm = {},
                    onOpenChannelSettings = {},
                    onRequestNotificationPermission = {},
                    onTelegramToggled = {},
                    onTelegramConfigSaved = { _, _ -> },
                    onDetectTelegramChatId = {},
                    onTestTelegram = {},
                    onDeleteAllConfirmed = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Rekam Lokasi Kejadian").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Izin lokasi belum diberikan").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Izinkan").performScrollTo().performClick()
        assertTrue(requestPermissionCalled)

        composeTestRule.onNodeWithText("Rekam Lokasi Kejadian").performScrollTo().performClick()
        assertEquals(false, toggledTo)
    }

    @Test
    fun `location row displays precise and approximate permission labels without Izinkan button`() {
        composeTestRule.setContent {
            XGuardTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        locationEnabled = true,
                        hasAnyLocationPermission = true,
                        hasFineLocationPermission = true,
                    ),
                    onProtectionToggled = {},
                    onThresholdChanged = {},
                    onActivateDeviceAdmin = {},
                    onDeactivateDeviceAdmin = {},
                    onRetentionDaysSelected = {},
                    onLocationToggled = {},
                    onRequestLocationPermission = {},
                    onCameraToggled = {},
                    onRequestCameraPermission = {},
                    onAlarmToggled = {},
                    onSelectAlarmSound = {},
                    onTestAlarm = {},
                    onOpenChannelSettings = {},
                    onRequestNotificationPermission = {},
                    onTelegramToggled = {},
                    onTelegramConfigSaved = { _, _ -> },
                    onDetectTelegramChatId = {},
                    onTestTelegram = {},
                    onDeleteAllConfirmed = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Izin lokasi diberikan (presisi)")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Izinkan").assertDoesNotExist()
    }

    @Test
    fun `location row displays approximate permission label when coarse granted`() {
        composeTestRule.setContent {
            XGuardTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        locationEnabled = true,
                        hasAnyLocationPermission = true,
                        hasFineLocationPermission = false,
                    ),
                    onProtectionToggled = {},
                    onThresholdChanged = {},
                    onActivateDeviceAdmin = {},
                    onDeactivateDeviceAdmin = {},
                    onRetentionDaysSelected = {},
                    onLocationToggled = {},
                    onRequestLocationPermission = {},
                    onCameraToggled = {},
                    onRequestCameraPermission = {},
                    onAlarmToggled = {},
                    onSelectAlarmSound = {},
                    onTestAlarm = {},
                    onOpenChannelSettings = {},
                    onRequestNotificationPermission = {},
                    onTelegramToggled = {},
                    onTelegramConfigSaved = { _, _ -> },
                    onDetectTelegramChatId = {},
                    onTestTelegram = {},
                    onDeleteAllConfirmed = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Izin lokasi diberikan (perkiraan)")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `camera row displays denied with Izinkan button, granted, and front unavailable states`() {
        var toggledTo: Boolean? = null
        var requestCameraPermissionCalled = false
        val uiState = mutableStateOf(
            SettingsUiState(
                cameraEnabled = true,
                hasCameraPermission = false,
                hasFrontCamera = true,
            ),
        )

        composeTestRule.setContent {
            XGuardTheme {
                SettingsScreen(
                    state = uiState.value,
                    onProtectionToggled = {},
                    onThresholdChanged = {},
                    onActivateDeviceAdmin = {},
                    onDeactivateDeviceAdmin = {},
                    onRetentionDaysSelected = {},
                    onLocationToggled = {},
                    onRequestLocationPermission = {},
                    onCameraToggled = { toggledTo = it },
                    onRequestCameraPermission = { requestCameraPermissionCalled = true },
                    onAlarmToggled = {},
                    onSelectAlarmSound = {},
                    onTestAlarm = {},
                    onOpenChannelSettings = {},
                    onRequestNotificationPermission = {},
                    onTelegramToggled = {},
                    onTelegramConfigSaved = { _, _ -> },
                    onDetectTelegramChatId = {},
                    onTestTelegram = {},
                    onDeleteAllConfirmed = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Izin kamera belum diberikan").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Izinkan").performScrollTo().performClick()
        assertTrue(requestCameraPermissionCalled)
        composeTestRule.onNodeWithText("Ambil Foto Kamera").performScrollTo().performClick()
        assertEquals(false, toggledTo)

        composeTestRule.runOnUiThread {
            uiState.value = uiState.value.copy(hasCameraPermission = true, hasFrontCamera = true)
        }
        composeTestRule.onNodeWithText("Izin kamera diberikan").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Izinkan").assertDoesNotExist()

        composeTestRule.runOnUiThread {
            uiState.value = uiState.value.copy(hasCameraPermission = false, hasFrontCamera = false)
        }
        composeTestRule.onNodeWithText("Kamera depan tidak tersedia di perangkat ini")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Izinkan").assertDoesNotExist()
    }

    @Test
    fun `telegram settings display toggle, Belum dikonfigurasi, privacy disclosure, and config dialog`() {
        var telegramToggled: Boolean? = null
        val savedConfigs = mutableListOf<Pair<String?, String?>>()

        composeTestRule.setContent {
            XGuardTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        telegramEnabled = false,
                        telegramBotToken = null,
                        telegramChatId = null,
                    ),
                    onProtectionToggled = {},
                    onThresholdChanged = {},
                    onActivateDeviceAdmin = {},
                    onDeactivateDeviceAdmin = {},
                    onRetentionDaysSelected = {},
                    onLocationToggled = {},
                    onRequestLocationPermission = {},
                    onCameraToggled = {},
                    onRequestCameraPermission = {},
                    onAlarmToggled = {},
                    onSelectAlarmSound = {},
                    onTestAlarm = {},
                    onOpenChannelSettings = {},
                    onRequestNotificationPermission = {},
                    onTelegramToggled = { telegramToggled = it },
                    onTelegramConfigSaved = { token, chatId -> savedConfigs.add(token to chatId) },
                    onDetectTelegramChatId = {},
                    onTestTelegram = {},
                    onDeleteAllConfirmed = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Aktifkan Alert Telegram Otomatis").performScrollTo().performClick()
        assertEquals(true, telegramToggled)

        composeTestRule.onNodeWithText(
            "Token bot dienkripsi dengan Android Keystore dan hanya dikirim langsung ke Telegram Bot API saat alert aktif.",
        ).performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithText("Uji Kirim Telegram").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithText("Belum dikonfigurasi").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Konfigurasi Bot Telegram").performScrollTo().performClick()

        composeTestRule.onNodeWithText("Simpan").assertIsDisplayed()
        composeTestRule.onNodeWithText("Token Bot Telegram").performTextReplacement("123:BOT_SECRET")
        composeTestRule.onNodeWithText("Chat ID Telegram").performTextReplacement("-10012345")
        composeTestRule.onNodeWithText("Simpan").performClick()
        assertEquals(listOf("123:BOT_SECRET" to "-10012345"), savedConfigs)

        composeTestRule.onNodeWithText("Konfigurasi Bot Telegram").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Token Bot Telegram").performTextReplacement("   ")
        composeTestRule.onNodeWithText("Chat ID Telegram").performTextReplacement("   ")
        composeTestRule.onNodeWithText("Simpan").performClick()
        assertEquals(listOf("123:BOT_SECRET" to "-10012345", null to null), savedConfigs)
    }

    @Test
    fun `telegram dialog supports token visibility toggle, auto-detect Chat ID, and Uji Kirim Telegram feedback`() {
        val detectedTokens = mutableListOf<String>()
        var testTelegramClicked = false
        val uiState = mutableStateOf(
            SettingsUiState(
                telegramEnabled = true,
                telegramBotToken = "123:HIDDEN_TOKEN",
                telegramChatId = "-100444",
            ),
        )

        composeTestRule.setContent {
            XGuardTheme {
                SettingsScreen(
                    state = uiState.value,
                    onProtectionToggled = {},
                    onThresholdChanged = {},
                    onActivateDeviceAdmin = {},
                    onDeactivateDeviceAdmin = {},
                    onRetentionDaysSelected = {},
                    onLocationToggled = {},
                    onRequestLocationPermission = {},
                    onCameraToggled = {},
                    onRequestCameraPermission = {},
                    onAlarmToggled = {},
                    onSelectAlarmSound = {},
                    onTestAlarm = {},
                    onOpenChannelSettings = {},
                    onRequestNotificationPermission = {},
                    onTelegramToggled = {},
                    onTelegramConfigSaved = { _, _ -> },
                    onDetectTelegramChatId = { token -> detectedTokens.add(token) },
                    onTestTelegram = { testTelegramClicked = true },
                    onDeleteAllConfirmed = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Bot terhubung • Chat ID: -100444")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("123:HIDDEN_TOKEN").assertDoesNotExist()

        composeTestRule.onNodeWithText("Uji Kirim Telegram")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertTrue(testTelegramClicked)

        composeTestRule.runOnUiThread {
            uiState.value = uiState.value.copy(feedback = SettingsFeedback.TEST_TELEGRAM_SENT)
        }
        composeTestRule.onNodeWithText("Uji kirim Telegram berhasil").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithText("Konfigurasi Bot Telegram").performScrollTo().performClick()
        composeTestRule.onNodeWithContentDescription("Tampilkan token bot").performClick()
        composeTestRule.onNodeWithContentDescription("Sembunyikan token bot").assertIsDisplayed()
        composeTestRule.onNodeWithText("123:HIDDEN_TOKEN").assertIsDisplayed()

        composeTestRule.onNodeWithText("Deteksi Chat ID Otomatis").performClick()
        assertEquals(listOf("123:HIDDEN_TOKEN"), detectedTokens)

        composeTestRule.runOnUiThread {
            uiState.value = uiState.value.copy(
                telegramDetectError = "Kirim /start ke bot Telegram Anda terlebih dahulu",
            )
        }
        composeTestRule.onNodeWithText("Kirim /start ke bot Telegram Anda terlebih dahulu").assertIsDisplayed()

        composeTestRule.runOnUiThread {
            uiState.value = uiState.value.copy(
                telegramDetectError = null,
                detectedTelegramChatId = "987654321",
            )
        }
        composeTestRule.onNodeWithText("987654321").assertIsDisplayed()
        composeTestRule.onNodeWithText("Batal").performClick()
    }
}
