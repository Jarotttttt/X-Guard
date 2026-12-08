package com.xguard.app.feature.onboarding

import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xguard.app.feature.permissions.DeviceReadiness
import com.xguard.app.ui.theme.XGuardTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class OnboardingScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `step 4 tapping Atur when lock screen is insecure invokes onOpenLockScreenSettings`() {
        var lockSettingsOpened = false

        composeTestRule.setContent {
            XGuardTheme {
                OnboardingScreen(
                    state = OnboardingUiState(
                        currentStep = OnboardingStep.READINESS_AND_ACTIVATION,
                        consentAccepted = true,
                        readiness = DeviceReadiness(
                            isDeviceAdminSupported = true,
                            isDeviceAdminActive = true,
                            isLockScreenSecure = false,
                            canPostNotifications = true,
                        ),
                    ),
                    onConsentChanged = {},
                    onNextStep = {},
                    onPreviousStep = {},
                    onRequestDeviceAdmin = {},
                    onRequestNotificationPermission = {},
                    onTestAlarm = {},
                    onRefreshReadiness = {},
                    onCompleteOnboarding = {},
                    onOpenLockScreenSettings = { lockSettingsOpened = true },
                )
            }
        }

        composeTestRule.onNodeWithText("Atur")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        assertTrue(lockSettingsOpened)
    }

    @Test
    fun `step 4 tapping Atur without custom callback launches system security settings`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val settingsComponent = ComponentName(
            "com.android.settings",
            "com.android.settings.SecuritySettings",
        )
        shadowOf(app.packageManager).apply {
            addActivityIfNotPresent(settingsComponent)
            addIntentFilterForActivity(
                settingsComponent,
                IntentFilter(Settings.ACTION_SECURITY_SETTINGS).apply {
                    addCategory(android.content.Intent.CATEGORY_DEFAULT)
                },
            )
        }

        composeTestRule.setContent {
            XGuardTheme {
                OnboardingScreen(
                    state = OnboardingUiState(
                        currentStep = OnboardingStep.READINESS_AND_ACTIVATION,
                        consentAccepted = true,
                        readiness = DeviceReadiness(
                            isDeviceAdminSupported = true,
                            isDeviceAdminActive = true,
                            isLockScreenSecure = false,
                            canPostNotifications = true,
                        ),
                    ),
                    onConsentChanged = {},
                    onNextStep = {},
                    onPreviousStep = {},
                    onRequestDeviceAdmin = {},
                    onRequestNotificationPermission = {},
                    onTestAlarm = {},
                    onRefreshReadiness = {},
                    onCompleteOnboarding = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Atur")
            .performScrollTo()
            .performClick()

        val startedIntent = shadowOf(app).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Settings.ACTION_SECURITY_SETTINGS, startedIntent.action)
    }

    @Test
    fun `step 4 tapping Aktifkan and Izinkan invoke admin and notification callbacks`() {
        var adminRequested = false
        var notificationRequested = false

        composeTestRule.setContent {
            XGuardTheme {
                OnboardingScreen(
                    state = OnboardingUiState(
                        currentStep = OnboardingStep.READINESS_AND_ACTIVATION,
                        consentAccepted = true,
                        readiness = DeviceReadiness(
                            isDeviceAdminSupported = true,
                            isDeviceAdminActive = false,
                            isLockScreenSecure = true,
                            canPostNotifications = false,
                        ),
                    ),
                    onConsentChanged = {},
                    onNextStep = {},
                    onPreviousStep = {},
                    onRequestDeviceAdmin = { adminRequested = true },
                    onRequestNotificationPermission = { notificationRequested = true },
                    onTestAlarm = {},
                    onRefreshReadiness = {},
                    onCompleteOnboarding = {},
                    onOpenLockScreenSettings = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Aktifkan")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithText("Izinkan")
            .performScrollTo()
            .performClick()

        assertTrue(adminRequested)
        assertTrue(notificationRequested)
    }

    @Test
    fun `step 1 disables Lanjut until consent checkbox is accepted`() {
        var consent = false

        composeTestRule.setContent {
            XGuardTheme {
                OnboardingScreen(
                    state = OnboardingUiState(
                        currentStep = OnboardingStep.PRIVACY_AND_DISCLOSURE,
                        consentAccepted = false,
                    ),
                    onConsentChanged = { consent = it },
                    onNextStep = {},
                    onPreviousStep = {},
                    onRequestDeviceAdmin = {},
                    onRequestNotificationPermission = {},
                    onTestAlarm = {},
                    onRefreshReadiness = {},
                    onCompleteOnboarding = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Lanjut").assertIsNotEnabled()
        composeTestRule.onNodeWithText(
            "Saya memahami batasan sistem di atas",
            substring = true,
        )
            .performScrollTo()
            .performClick()

        assertTrue(consent)
    }

    @Test
    fun `step 1 enables Lanjut when consentAccepted is true`() {
        composeTestRule.setContent {
            XGuardTheme {
                OnboardingScreen(
                    state = OnboardingUiState(
                        currentStep = OnboardingStep.PRIVACY_AND_DISCLOSURE,
                        consentAccepted = true,
                    ),
                    onConsentChanged = {},
                    onNextStep = {},
                    onPreviousStep = {},
                    onRequestDeviceAdmin = {},
                    onRequestNotificationPermission = {},
                    onTestAlarm = {},
                    onRefreshReadiness = {},
                    onCompleteOnboarding = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Lanjut").assertIsEnabled()
    }
}
