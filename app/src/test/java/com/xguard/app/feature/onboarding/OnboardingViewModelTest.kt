package com.xguard.app.feature.onboarding

import app.cash.turbine.test
import com.xguard.app.core.common.DataError
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.TestSecurityAlarmUseCase
import com.xguard.app.service.admin.DeviceAdminController
import com.xguard.app.service.alarm.SecurityAlarmService
import com.xguard.app.testing.MainDispatcherRule
import android.content.Intent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    @Test
    fun `consent is required before advancing past step 1`() = runTest(mainRule.dispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            val initial = awaitItem()
            assertEquals(OnboardingStep.PRIVACY_AND_DISCLOSURE, initial.currentStep)
            assertFalse(initial.consentAccepted)

            viewModel.onNextStep()
            advanceUntilIdle()
            expectNoEvents()
            assertEquals(OnboardingStep.PRIVACY_AND_DISCLOSURE, viewModel.uiState.value.currentStep)

            viewModel.onConsentChanged(true)
            val consented = awaitItem()
            assertTrue(consented.consentAccepted)

            viewModel.onNextStep()
            val stepTwo = awaitItem()
            assertEquals(OnboardingStep.DEVICE_ADMIN, stepTwo.currentStep)

            viewModel.onPreviousStep()
            val backToStepOne = awaitItem()
            assertEquals(OnboardingStep.PRIVACY_AND_DISCLOSURE, backToStepOne.currentStep)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `completeOnboarding with enableProtection true writes settings and emits NavigateToDashboard`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository()
            val viewModel = createViewModel(settingsRepository = settingsRepo)

            viewModel.effects.test {
                viewModel.completeOnboarding(enableProtection = true)
                advanceUntilIdle()

                assertEquals(OnboardingEffect.NavigateToDashboard, awaitItem())
                assertTrue(settingsRepo.current.protectionEnabled)
                assertTrue(settingsRepo.current.onboardingCompleted)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `completeOnboarding with enableProtection false keeps protection disabled and navigates`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                initialSettings = SecuritySettings(protectionEnabled = true),
            )
            val viewModel = createViewModel(settingsRepository = settingsRepo)

            viewModel.effects.test {
                viewModel.completeOnboarding(enableProtection = false)
                advanceUntilIdle()

                assertEquals(OnboardingEffect.NavigateToDashboard, awaitItem())
                assertFalse(settingsRepo.current.protectionEnabled)
                assertTrue(settingsRepo.current.onboardingCompleted)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `refreshReadiness updates readiness state when controllers change`() =
        runTest(mainRule.dispatcher) {
            val adminController = FakeDeviceAdminController(
                supported = true,
                active = false,
                lockScreenSecure = true,
            )
            var notificationAllowed = false
            val viewModel = createViewModel(
                adminController = adminController,
                permissionChecker = NotificationPermissionChecker { notificationAllowed },
            )

            viewModel.uiState.test {
                val initial = awaitItem()
                assertFalse(initial.readiness.isDeviceAdminActive)
                assertFalse(initial.readiness.canPostNotifications)

                adminController.active = true
                notificationAllowed = true
                viewModel.refreshReadiness()

                val updated = awaitItem()
                assertTrue(updated.readiness.isDeviceAdminActive)
                assertTrue(updated.readiness.isLockScreenSecure)
                assertTrue(updated.readiness.canPostNotifications)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onTestAlarm records success or permission-required feedback`() =
        runTest(mainRule.dispatcher) {
            var notificationAllowed = false
            val alarmService = FakeSecurityAlarmService()
            val viewModel = createViewModel(
                permissionChecker = NotificationPermissionChecker { notificationAllowed },
                alarmService = alarmService,
            )

            viewModel.uiState.test {
                assertEquals(OnboardingFeedback.NONE, awaitItem().feedback)

                viewModel.onTestAlarm()
                advanceUntilIdle()
                val deniedState = expectMostRecentItem()
                assertEquals(OnboardingFeedback.NOTIFICATION_PERMISSION_REQUIRED, deniedState.feedback)
                assertEquals(0, alarmService.testAlarmCalls)

                notificationAllowed = true
                viewModel.onTestAlarm()
                advanceUntilIdle()
                val sentState = expectMostRecentItem()
                assertEquals(OnboardingFeedback.TEST_ALARM_SENT, sentState.feedback)
                assertEquals(1, alarmService.testAlarmCalls)

                cancelAndIgnoreRemainingEvents()
            }
        }

    private fun createViewModel(
        settingsRepository: FakeSettingsRepository = FakeSettingsRepository(),
        adminController: FakeDeviceAdminController = FakeDeviceAdminController(),
        permissionChecker: NotificationPermissionChecker = NotificationPermissionChecker { true },
        alarmService: FakeSecurityAlarmService = FakeSecurityAlarmService(),
    ): OnboardingViewModel {
        val testAlarmUseCase = TestSecurityAlarmUseCase(
            settingsRepository = settingsRepository,
            notificationPermissionChecker = permissionChecker,
            securityAlarmService = alarmService,
        )
        return OnboardingViewModel(
            settingsRepository = settingsRepository,
            deviceAdminController = adminController,
            notificationPermissionChecker = permissionChecker,
            testSecurityAlarmUseCase = testAlarmUseCase,
        )
    }

    private class FakeSettingsRepository(
        initialSettings: SecuritySettings = SecuritySettings(),
    ) : SettingsRepository {
        var current: SecuritySettings = initialSettings
        private val flow = MutableStateFlow(initialSettings)

        override val settings: Flow<SecuritySettings> = flow

        override suspend fun getCurrentSettings(): Result<SecuritySettings> = Result.success(current)

        override suspend fun setOnboardingCompleted(completed: Boolean): Result<Unit> {
            current = current.copy(onboardingCompleted = completed)
            flow.value = current
            return Result.success(Unit)
        }

        override suspend fun setProtectionEnabled(enabled: Boolean): Result<Unit> {
            current = current.copy(protectionEnabled = enabled)
            flow.value = current
            return Result.success(Unit)
        }

        override suspend fun setAttemptThreshold(threshold: Int): Result<Unit> = Result.success(Unit)
        override suspend fun setAlarmEnabled(enabled: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun updateAlarmSound(soundUri: String?): Result<Int> = Result.success(1)
        override suspend fun setRetentionDays(days: Int): Result<Unit> = Result.success(Unit)
        override suspend fun setLocationEnabled(enabled: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun setCameraEnabled(enabled: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun setTelegramEnabled(enabled: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun setTelegramConfig(botToken: String?, chatId: String?): Result<Unit> =
            Result.success(Unit)
        override suspend fun recordSessionFailedAttempt(attemptCount: Int, timestamp: Long): Result<Unit> =
            Result.success(Unit)
        override suspend fun clearFailedSession(succeededAt: Long): Result<Unit> = Result.success(Unit)
        override suspend fun resetAll(): Result<Unit> = Result.success(Unit)
    }

    private class FakeDeviceAdminController(
        var supported: Boolean = true,
        var active: Boolean = true,
        var lockScreenSecure: Boolean = true,
    ) : DeviceAdminController {
        override fun isDeviceAdminSupported(): Boolean = supported
        override fun isDeviceAdminActive(): Boolean = active
        override fun isLockScreenSecure(): Boolean = lockScreenSecure
        override fun getCurrentFailedPasswordAttempts(): Int = 0
        override fun createActivateAdminIntent(explanation: CharSequence): Intent = Intent()
        override fun removeActiveAdmin(): Boolean = true
    }

    private class FakeSecurityAlarmService : SecurityAlarmService {
        var testAlarmCalls: Int = 0

        override fun triggerSecurityAlarm(
            eventId: String,
            failedAttempts: Int,
            settings: SecuritySettings,
        ): Result<Unit> = Result.success(Unit)

        override fun triggerTestAlarm(settings: SecuritySettings): Result<Unit> {
            testAlarmCalls++
            return Result.success(Unit)
        }

        override fun cancelAllAlarms() = Unit
    }
}
