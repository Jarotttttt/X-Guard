package com.xguard.app.feature.dashboard

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.ProtectionIssue
import com.xguard.app.domain.model.ProtectionState
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.feature.permissions.DeviceReadiness
import com.xguard.app.ui.theme.XGuardTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class DashboardScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `renders Armed state and invokes onToggleProtection false when toggled`() {
        var toggledValue: Boolean? = null

        composeTestRule.setContent {
            XGuardTheme {
                DashboardScreen(
                    state = DashboardUiState(
                        protectionState = ProtectionState.Armed,
                        protectionEnabled = true,
                        alarmEnabled = true,
                        attemptThreshold = 3,
                        totalEventCount = 2,
                        readiness = DeviceReadiness(
                            isDeviceAdminSupported = true,
                            isDeviceAdminActive = true,
                            isLockScreenSecure = true,
                            canPostNotifications = true,
                        ),
                    ),
                    onToggleProtection = { toggledValue = it },
                    onFixIssue = {},
                    onLatestEventClick = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Perlindungan Aktif").assertIsDisplayed()
        composeTestRule.onNodeWithText("Nonaktifkan Perlindungan").performClick()
        assertEquals(false, toggledValue)
    }

    @Test
    fun `renders Disabled state and invokes onToggleProtection true when toggled`() {
        var toggledValue: Boolean? = null

        composeTestRule.setContent {
            XGuardTheme {
                DashboardScreen(
                    state = DashboardUiState(
                        protectionState = ProtectionState.Disabled,
                        protectionEnabled = false,
                        alarmEnabled = true,
                        attemptThreshold = 3,
                    ),
                    onToggleProtection = { toggledValue = it },
                    onFixIssue = {},
                    onLatestEventClick = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Perlindungan Nonaktif").assertIsDisplayed()
        composeTestRule.onNodeWithText("Aktifkan Perlindungan").performClick()
        assertEquals(true, toggledValue)
    }

    @Test
    fun `renders AttentionRequired state and invokes onFixIssue when action clicked`() {
        var fixedIssue: ProtectionIssue? = null

        composeTestRule.setContent {
            XGuardTheme {
                DashboardScreen(
                    state = DashboardUiState(
                        protectionState = ProtectionState.AttentionRequired(
                            issues = listOf(ProtectionIssue.DEVICE_ADMIN_INACTIVE),
                        ),
                        protectionEnabled = true,
                        alarmEnabled = true,
                        readiness = DeviceReadiness(
                            isDeviceAdminSupported = true,
                            isDeviceAdminActive = false,
                            isLockScreenSecure = true,
                            canPostNotifications = true,
                        ),
                    ),
                    onToggleProtection = {},
                    onFixIssue = { fixedIssue = it },
                    onLatestEventClick = {},
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Perlu Perhatian").assertIsDisplayed()
        composeTestRule.onNodeWithText("Perbaiki Device Admin").performClick()
        assertEquals(ProtectionIssue.DEVICE_ADMIN_INACTIVE, fixedIssue)
    }

    @Test
    fun `shows Break-in note when unlockedAfterTimestamp is present and invokes onLatestEventClick`() {
        var clickedEventId: String? = null
        val event = IntrusionEvent(
            id = "event-breakin-1",
            timestamp = 1_765_100_000_000L,
            failedAttempts = 4,
            unlockedAfterTimestamp = 1_765_100_120_000L,
            alarmStatus = AlarmStatus.TRIGGERED,
            photoStatus = PhotoStatus.NOT_ENABLED,
            telegramStatus = TelegramAlertStatus.NOT_CONFIGURED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                DashboardScreen(
                    state = DashboardUiState(
                        protectionState = ProtectionState.Armed,
                        protectionEnabled = true,
                        totalEventCount = 1,
                        latestEvent = event,
                        readiness = DeviceReadiness(
                            isDeviceAdminSupported = true,
                            isDeviceAdminActive = true,
                            isLockScreenSecure = true,
                            canPostNotifications = true,
                        ),
                    ),
                    onToggleProtection = {},
                    onFixIssue = {},
                    onLatestEventClick = { clickedEventId = it },
                    onRefreshReadiness = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Perangkat berhasil dibuka pukul", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        assertEquals("event-breakin-1", clickedEventId)
    }

    @Test
    fun `invokes onRefreshReadiness on resume and shows AFU 4-digit and non-biometric disclosures`() {
        var refreshCount = 0

        composeTestRule.setContent {
            XGuardTheme {
                DashboardScreen(
                    state = DashboardUiState(),
                    onToggleProtection = {},
                    onFixIssue = {},
                    onLatestEventClick = {},
                    onRefreshReadiness = { refreshCount++ },
                )
            }
        }

        assertTrue(refreshCount >= 1)
        composeTestRule.onNodeWithText(
            "Setelah restart, buka kunci HP 1x agar X-Guard aktif kembali.",
            substring = true,
        )
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("salah PIN/sandi/pola min. 4 digit/titik", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("sidik jari", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
    }
}
