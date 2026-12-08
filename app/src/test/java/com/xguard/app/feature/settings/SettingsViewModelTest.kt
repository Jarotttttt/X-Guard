package com.xguard.app.feature.settings

import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import app.cash.turbine.test
import com.xguard.app.core.common.Clock
import com.xguard.app.core.common.DataError
import com.xguard.app.core.notifications.NotificationChannelManager
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.DeleteAllDataUseCase
import com.xguard.app.domain.usecase.DetectTelegramChatIdUseCase
import com.xguard.app.domain.usecase.RunRetentionCleanupUseCase
import com.xguard.app.domain.usecase.TestSecurityAlarmUseCase
import com.xguard.app.domain.usecase.TestTelegramAlertUseCase
import com.xguard.app.service.admin.DeviceAdminController
import com.xguard.app.service.alarm.SecurityAlarmService
import com.xguard.app.service.camera.CameraPermissionChecker
import com.xguard.app.service.location.LocationPermissionChecker
import com.xguard.app.service.telegram.TelegramBotApiClient
import com.xguard.app.testing.MainDispatcherRule
import com.xguard.app.worker.maintenance.RetentionScheduler
import com.xguard.app.worker.maintenance.XGuardWorkerFactory
import java.io.File
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class SettingsViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private lateinit var app: Application
    private lateinit var notificationManager: NotificationManager
    private lateinit var workManager: WorkManager

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        notificationManager = app.getSystemService(NotificationManager::class.java)
    }

    @Test
    fun `lowering retentionDays from 90 to 7 persists value and triggers RetentionScheduler immediate cleanup`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(onboardingCompleted = true, retentionDays = 90),
            )
            val intrusionRepo = FakeIntrusionRepository()
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                intrusionRepository = intrusionRepo,
            )

            viewModel.onRetentionDaysSelected(7)
            advanceUntilIdle()

            assertEquals(7, settingsRepo.current.retentionDays)
            val immediateInfos = workManager
                .getWorkInfosForUniqueWork(RetentionScheduler.IMMEDIATE_WORK_NAME)
                .get()
            assertEquals(1, immediateInfos.size)
            assertEquals(WorkInfo.State.SUCCEEDED, immediateInfos.single().state)
        }

    @Test
    fun `raising retentionDays from 7 to 30 persists value without triggering immediate cleanup`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(onboardingCompleted = true, retentionDays = 7),
            )
            val viewModel = createViewModel(settingsRepository = settingsRepo)

            viewModel.onRetentionDaysSelected(30)
            advanceUntilIdle()

            assertEquals(30, settingsRepo.current.retentionDays)
            val immediateInfos = workManager
                .getWorkInfosForUniqueWork(RetentionScheduler.IMMEDIATE_WORK_NAME)
                .get()
            assertTrue(immediateInfos.isEmpty())
        }

    @Test
    fun `onAlarmSoundSelected updates settingsRepository and rotates NotificationChannelManager channels`() =
        runTest(mainRule.dispatcher) {
            val channelManager = NotificationChannelManager(app)
            channelManager.ensureChannel(version = 1, soundUri = null)

            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(
                    onboardingCompleted = true,
                    alarmChannelVersion = 1,
                    alarmSoundUri = null,
                ),
            )
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                channelManager = channelManager,
            )

            val newSoundUri = "content://settings/system/notification_sound"
            viewModel.onAlarmSoundSelected(newSoundUri)
            advanceUntilIdle()

            assertEquals(newSoundUri, settingsRepo.current.alarmSoundUri)
            assertEquals(2, settingsRepo.current.alarmChannelVersion)
            assertNull(notificationManager.getNotificationChannel("xguard_security_alarm_v1"))
            val channelV2 = notificationManager.getNotificationChannel("xguard_security_alarm_v2")
            assertNotNull(channelV2)
            assertEquals(newSoundUri, channelV2.sound?.toString())
        }

    @Test
    fun `onDeactivateDeviceAdmin removes active admin and refreshes readiness`() =
        runTest(mainRule.dispatcher) {
            val adminController = FakeDeviceAdminController(active = true)
            val viewModel = createViewModel(adminController = adminController)

            viewModel.uiState.test {
                advanceUntilIdle()
                assertTrue(expectMostRecentItem().readiness.isDeviceAdminActive)

                viewModel.onDeactivateDeviceAdmin()
                advanceUntilIdle()

                val updated = expectMostRecentItem()
                assertEquals(1, adminController.removeCalls)
                assertFalse(updated.readiness.isDeviceAdminActive)
                assertEquals(SettingsFeedback.ADMIN_DEACTIVATED, updated.feedback)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onDeleteAllConfirmed invokes DeleteAllDataUseCase and emits NavigateToOnboarding`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(
                    onboardingCompleted = true,
                    protectionEnabled = true,
                    attemptThreshold = 6,
                ),
            )
            val intrusionRepo = FakeIntrusionRepository()
            val adminController = FakeDeviceAdminController(active = true)
            val alarmService = FakeSecurityAlarmService()
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                intrusionRepository = intrusionRepo,
                adminController = adminController,
                alarmService = alarmService,
            )

            viewModel.effects.test {
                viewModel.onDeleteAllConfirmed()
                advanceUntilIdle()

                assertEquals(SettingsEffect.NavigateToOnboarding, awaitItem())
                assertTrue(intrusionRepo.deleteAllCalled)
                assertTrue(settingsRepo.resetAllCalled)
                assertEquals(1, alarmService.cancelAllCalls)
                assertEquals(1, adminController.removeCalls)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `updates protection threshold alarm toggle and test alarm feedback`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(
                    onboardingCompleted = true,
                    protectionEnabled = false,
                    attemptThreshold = 3,
                    alarmEnabled = true,
                ),
            )
            val alarmService = FakeSecurityAlarmService()
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                alarmService = alarmService,
                permissionChecker = NotificationPermissionChecker { true },
            )

            viewModel.uiState.test {
                advanceUntilIdle()
                viewModel.onProtectionToggled(true)
                viewModel.onThresholdChanged(15)
                viewModel.onAlarmToggled(false)
                viewModel.onTestAlarm()
                advanceUntilIdle()

                val state = expectMostRecentItem()
                assertTrue(state.protectionEnabled)
                assertEquals(10, state.attemptThreshold)
                assertFalse(state.alarmEnabled)
                assertEquals(1, alarmService.testAlarmCalls)
                assertEquals(SettingsFeedback.TEST_ALARM_SENT, state.feedback)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `catches upstream DataError Local on settings flow and emits SAVE_FAILED without crashing`() =
        runTest(mainRule.dispatcher) {
            val failingRepo = FakeSettingsRepository(
                settingsFlowOverride = flow {
                    throw DataError.Local(message = "datastore read failed")
                },
            )
            val viewModel = createViewModel(settingsRepository = failingRepo)

            viewModel.uiState.test {
                advanceUntilIdle()
                val state = expectMostRecentItem()
                assertEquals(SettingsFeedback.SAVE_FAILED, state.feedback)
                cancelAndIgnoreRemainingEvents()
            }

            viewModel.effects.test {
                viewModel.onActivateDeviceAdmin()
                assertEquals(SettingsEffect.RequestDeviceAdminActivation, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `clears stale SAVE_FAILED banner after subsequent successful preference updates`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(onboardingCompleted = true, retentionDays = 30),
            )
            val viewModel = createViewModel(settingsRepository = settingsRepo)

            viewModel.uiState.test {
                advanceUntilIdle()

                settingsRepo.failNextWrite = true
                viewModel.onProtectionToggled(true)
                advanceUntilIdle()
                assertEquals(SettingsFeedback.SAVE_FAILED, expectMostRecentItem().feedback)

                viewModel.onProtectionToggled(true)
                advanceUntilIdle()
                assertEquals(SettingsFeedback.NONE, expectMostRecentItem().feedback)

                settingsRepo.failNextWrite = true
                viewModel.onThresholdChanged(5)
                advanceUntilIdle()
                assertEquals(SettingsFeedback.SAVE_FAILED, expectMostRecentItem().feedback)

                viewModel.onThresholdChanged(5)
                advanceUntilIdle()
                assertEquals(SettingsFeedback.NONE, expectMostRecentItem().feedback)

                settingsRepo.failNextWrite = true
                viewModel.onRetentionDaysSelected(7)
                advanceUntilIdle()
                assertEquals(SettingsFeedback.SAVE_FAILED, expectMostRecentItem().feedback)

                viewModel.onRetentionDaysSelected(7)
                advanceUntilIdle()
                assertEquals(SettingsFeedback.NONE, expectMostRecentItem().feedback)

                settingsRepo.failNextWrite = true
                viewModel.onAlarmToggled(false)
                advanceUntilIdle()
                assertEquals(SettingsFeedback.SAVE_FAILED, expectMostRecentItem().feedback)

                viewModel.onAlarmToggled(false)
                advanceUntilIdle()
                assertEquals(SettingsFeedback.NONE, expectMostRecentItem().feedback)

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `clears stale ADMIN_DEACTIVATED and NOTIFICATION_PERMISSION_REQUIRED banners when readiness recovers`() =
        runTest(mainRule.dispatcher) {
            val adminController = FakeDeviceAdminController(active = true)
            var canPostNotifications = false
            val viewModel = createViewModel(
                adminController = adminController,
                permissionChecker = NotificationPermissionChecker { canPostNotifications },
            )

            viewModel.uiState.test {
                advanceUntilIdle()

                viewModel.onDeactivateDeviceAdmin()
                advanceUntilIdle()
                assertEquals(SettingsFeedback.ADMIN_DEACTIVATED, expectMostRecentItem().feedback)

                viewModel.refreshReadiness()
                advanceUntilIdle()
                assertEquals(SettingsFeedback.ADMIN_DEACTIVATED, viewModel.uiState.value.feedback)

                adminController.active = true
                viewModel.refreshReadiness()
                advanceUntilIdle()
                val afterAdminRestored = expectMostRecentItem()
                assertTrue(afterAdminRestored.readiness.isDeviceAdminActive)
                assertEquals(SettingsFeedback.NONE, afterAdminRestored.feedback)

                viewModel.onTestAlarm()
                advanceUntilIdle()
                assertEquals(
                    SettingsFeedback.NOTIFICATION_PERMISSION_REQUIRED,
                    expectMostRecentItem().feedback,
                )

                viewModel.refreshReadiness()
                advanceUntilIdle()
                assertEquals(
                    SettingsFeedback.NOTIFICATION_PERMISSION_REQUIRED,
                    viewModel.uiState.value.feedback,
                )

                canPostNotifications = true
                viewModel.refreshReadiness()
                advanceUntilIdle()
                val afterNotificationGranted = expectMostRecentItem()
                assertTrue(afterNotificationGranted.readiness.canPostNotifications)
                assertEquals(SettingsFeedback.NONE, afterNotificationGranted.feedback)

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onLocationToggled true saves preference and emits RequestLocationPermission when permission missing`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(onboardingCompleted = true, locationEnabled = false),
            )
            val locationChecker = FakeLocationPermissionChecker(any = false, fine = false)
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                locationPermissionChecker = locationChecker,
            )

            viewModel.effects.test {
                viewModel.onLocationToggled(true)
                advanceUntilIdle()

                assertTrue(settingsRepo.current.locationEnabled)
                assertEquals(SettingsEffect.RequestLocationPermission, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onLocationToggled true saves preference without emitting RequestLocationPermission when permission granted`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(onboardingCompleted = true, locationEnabled = false),
            )
            val locationChecker = FakeLocationPermissionChecker(any = true, fine = false)
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                locationPermissionChecker = locationChecker,
            )

            viewModel.effects.test {
                viewModel.onLocationToggled(true)
                advanceUntilIdle()

                assertTrue(settingsRepo.current.locationEnabled)
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onLocationToggled false disables location without requesting permission`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(onboardingCompleted = true, locationEnabled = true),
            )
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                locationPermissionChecker = FakeLocationPermissionChecker(any = false, fine = false),
            )

            viewModel.effects.test {
                viewModel.onLocationToggled(false)
                advanceUntilIdle()

                assertFalse(settingsRepo.current.locationEnabled)
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onRequestLocationPermission emits RequestLocationPermission and refreshReadiness updates location permissions`() =
        runTest(mainRule.dispatcher) {
            val locationChecker = FakeLocationPermissionChecker(any = false, fine = false)
            val viewModel = createViewModel(locationPermissionChecker = locationChecker)

            viewModel.uiState.test {
                advanceUntilIdle()
                val initial = expectMostRecentItem()
                assertFalse(initial.hasAnyLocationPermission)
                assertFalse(initial.hasFineLocationPermission)

                locationChecker.any = true
                locationChecker.fine = false
                viewModel.refreshReadiness()
                advanceUntilIdle()
                val coarse = expectMostRecentItem()
                assertTrue(coarse.hasAnyLocationPermission)
                assertFalse(coarse.hasFineLocationPermission)

                locationChecker.fine = true
                viewModel.refreshReadiness()
                advanceUntilIdle()
                val fine = expectMostRecentItem()
                assertTrue(fine.hasAnyLocationPermission)
                assertTrue(fine.hasFineLocationPermission)

                cancelAndIgnoreRemainingEvents()
            }

            viewModel.effects.test {
                viewModel.onRequestLocationPermission()
                assertEquals(SettingsEffect.RequestLocationPermission, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onCameraToggled onTelegramToggled and onTelegramConfigSaved persist updates and clear blank config`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(
                    onboardingCompleted = true,
                    cameraEnabled = false,
                    telegramEnabled = false,
                    telegramBotToken = null,
                    telegramChatId = null,
                ),
            )
            val viewModel = createViewModel(settingsRepository = settingsRepo)

            viewModel.uiState.test {
                advanceUntilIdle()

                viewModel.onCameraToggled(true)
                viewModel.onTelegramToggled(true)
                advanceUntilIdle()
                val toggled = expectMostRecentItem()
                assertTrue(toggled.cameraEnabled)
                assertTrue(toggled.telegramEnabled)

                viewModel.onTelegramConfigSaved("  123:BOT_TOKEN  ", "  -100999  ")
                advanceUntilIdle()
                val configured = expectMostRecentItem()
                assertEquals("123:BOT_TOKEN", configured.telegramBotToken)
                assertEquals("-100999", configured.telegramChatId)
                assertEquals(SettingsFeedback.NONE, configured.feedback)

                viewModel.onTelegramConfigSaved("   ", "   ")
                advanceUntilIdle()
                val cleared = expectMostRecentItem()
                assertNull(cleared.telegramBotToken)
                assertNull(cleared.telegramChatId)
                assertEquals(SettingsFeedback.NONE, cleared.feedback)

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onCameraToggled true saves preference and emits RequestCameraPermission when permission missing`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(onboardingCompleted = true, cameraEnabled = false),
            )
            val cameraChecker = FakeCameraPermissionChecker(hasPermission = false, hasFront = true)
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                cameraPermissionChecker = cameraChecker,
            )

            viewModel.effects.test {
                viewModel.onCameraToggled(true)
                advanceUntilIdle()

                assertTrue(settingsRepo.current.cameraEnabled)
                assertEquals(SettingsEffect.RequestCameraPermission, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onCameraToggled true saves preference without emitting RequestCameraPermission when permission granted`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(onboardingCompleted = true, cameraEnabled = false),
            )
            val cameraChecker = FakeCameraPermissionChecker(hasPermission = true, hasFront = true)
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                cameraPermissionChecker = cameraChecker,
            )

            viewModel.effects.test {
                viewModel.onCameraToggled(true)
                advanceUntilIdle()

                assertTrue(settingsRepo.current.cameraEnabled)
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onCameraToggled false disables camera without requesting permission`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(onboardingCompleted = true, cameraEnabled = true),
            )
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                cameraPermissionChecker = FakeCameraPermissionChecker(hasPermission = false, hasFront = true),
            )

            viewModel.effects.test {
                viewModel.onCameraToggled(false)
                advanceUntilIdle()

                assertFalse(settingsRepo.current.cameraEnabled)
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onRequestCameraPermission emits RequestCameraPermission and refreshReadiness updates camera state`() =
        runTest(mainRule.dispatcher) {
            val cameraChecker = FakeCameraPermissionChecker(hasPermission = false, hasFront = false)
            val viewModel = createViewModel(cameraPermissionChecker = cameraChecker)

            viewModel.uiState.test {
                advanceUntilIdle()
                val initial = expectMostRecentItem()
                assertFalse(initial.hasCameraPermission)
                assertFalse(initial.hasFrontCamera)

                cameraChecker.hasFront = true
                cameraChecker.hasPermission = true
                viewModel.refreshReadiness()
                advanceUntilIdle()

                val updated = expectMostRecentItem()
                assertTrue(updated.hasFrontCamera)
                assertTrue(updated.hasCameraPermission)
                cancelAndIgnoreRemainingEvents()
            }

            viewModel.effects.test {
                viewModel.onRequestCameraPermission()
                assertEquals(SettingsEffect.RequestCameraPermission, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `detectTelegramChatId populates detectedTelegramChatId on success and clears on reset`() =
        runTest(mainRule.dispatcher) {
            val apiClient = FakeTelegramBotApiClient(detectResult = Result.success("-100888777"))
            val viewModel = createViewModel(telegramBotApiClient = apiClient)

            viewModel.uiState.test {
                advanceUntilIdle()

                viewModel.detectTelegramChatId("  123:TOKEN  ")
                advanceUntilIdle()

                val detectedState = expectMostRecentItem()
                assertFalse(detectedState.isDetectingTelegramChatId)
                assertEquals("-100888777", detectedState.detectedTelegramChatId)
                assertNull(detectedState.telegramDetectError)
                assertEquals(listOf("123:TOKEN"), apiClient.detectCalls)

                viewModel.onTelegramDialogOpenedOrDismissed()
                advanceUntilIdle()

                val resetState = expectMostRecentItem()
                assertNull(resetState.detectedTelegramChatId)
                assertNull(resetState.telegramDetectError)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `detectTelegramChatId sets sanitized inline error on failure without leaking bot token`() =
        runTest(mainRule.dispatcher) {
            val apiClient = FakeTelegramBotApiClient(
                detectResult = Result.failure(
                    IllegalStateException("Kirim /start ke bot Telegram Anda terlebih dahulu (999:SECRET_TOKEN)"),
                ),
            )
            val viewModel = createViewModel(telegramBotApiClient = apiClient)

            viewModel.uiState.test {
                advanceUntilIdle()

                viewModel.detectTelegramChatId("999:SECRET_TOKEN")
                advanceUntilIdle()

                val errorState = expectMostRecentItem()
                assertFalse(errorState.isDetectingTelegramChatId)
                assertNull(errorState.detectedTelegramChatId)
                val errorText = errorState.telegramDetectError
                assertNotNull(errorText)
                assertTrue(errorText!!.contains("Kirim /start ke bot Telegram Anda terlebih dahulu"))
                assertFalse(errorText.contains("999:SECRET_TOKEN"))
                assertTrue(errorText.contains("[REDACTED]"))
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onTestTelegram emits TEST_TELEGRAM_SENT on success and sanitized TELEGRAM_TEST_FAILED on failure`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(
                    onboardingCompleted = true,
                    telegramEnabled = true,
                    telegramBotToken = "555:SECRET_BOT",
                    telegramChatId = "-100222",
                ),
            )
            val apiClient = FakeTelegramBotApiClient(sendMessageResult = Result.success(Unit))
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                telegramBotApiClient = apiClient,
            )

            viewModel.uiState.test {
                advanceUntilIdle()

                viewModel.onTestTelegram()
                advanceUntilIdle()

                val sentState = expectMostRecentItem()
                assertFalse(sentState.isTestingTelegram)
                assertEquals(SettingsFeedback.TEST_TELEGRAM_SENT, sentState.feedback)
                assertNull(sentState.telegramTestErrorMessage)
                assertEquals(1, apiClient.sendMessageCalls.size)

                apiClient.sendMessageResult = Result.failure(
                    IOException("Timeout calling bot555:SECRET_BOT"),
                )
                viewModel.onTestTelegram()
                advanceUntilIdle()

                val failedState = expectMostRecentItem()
                assertFalse(failedState.isTestingTelegram)
                assertEquals(SettingsFeedback.TELEGRAM_TEST_FAILED, failedState.feedback)
                val errMsg = failedState.telegramTestErrorMessage
                assertNotNull(errMsg)
                assertFalse(errMsg!!.contains("555:SECRET_BOT"))
                assertTrue(errMsg.contains("[REDACTED]"))

                viewModel.onTelegramConfigSaved("555:SECRET_BOT", "-100333")
                advanceUntilIdle()
                val clearedState = expectMostRecentItem()
                assertEquals(SettingsFeedback.NONE, clearedState.feedback)
                assertNull(clearedState.telegramTestErrorMessage)

                cancelAndIgnoreRemainingEvents()
            }
        }

    private fun createViewModel(
        settingsRepository: FakeSettingsRepository = FakeSettingsRepository(),
        intrusionRepository: FakeIntrusionRepository = FakeIntrusionRepository(),
        adminController: FakeDeviceAdminController = FakeDeviceAdminController(),
        alarmService: FakeSecurityAlarmService = FakeSecurityAlarmService(),
        permissionChecker: NotificationPermissionChecker = NotificationPermissionChecker { true },
        locationPermissionChecker: LocationPermissionChecker = FakeLocationPermissionChecker(),
        cameraPermissionChecker: CameraPermissionChecker = FakeCameraPermissionChecker(),
        telegramBotApiClient: TelegramBotApiClient = FakeTelegramBotApiClient(),
        channelManager: NotificationChannelManager = NotificationChannelManager(app),
    ): SettingsViewModel {
        val cleanupUseCase = RunRetentionCleanupUseCase(
            settingsRepository = settingsRepository,
            intrusionRepository = intrusionRepository,
            clock = object : Clock {
                override fun nowMillis(): Long = 1_800_000_000_000L
            },
        )
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setTaskExecutor(SynchronousExecutor())
            .setWorkerFactory(XGuardWorkerFactory(cleanupUseCase))
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(app, config)
        workManager = WorkManager.getInstance(app)

        return SettingsViewModel(
            settingsRepository = settingsRepository,
            deleteAllDataUseCase = DeleteAllDataUseCase(
                intrusionRepository = intrusionRepository,
                settingsRepository = settingsRepository,
                securityAlarmService = alarmService,
                deviceAdminController = adminController,
            ),
            testSecurityAlarmUseCase = TestSecurityAlarmUseCase(
                settingsRepository = settingsRepository,
                notificationPermissionChecker = permissionChecker,
                securityAlarmService = alarmService,
            ),
            detectTelegramChatIdUseCase = DetectTelegramChatIdUseCase(apiClient = telegramBotApiClient),
            testTelegramAlertUseCase = TestTelegramAlertUseCase(apiClient = telegramBotApiClient),
            notificationChannelManager = channelManager,
            retentionScheduler = RetentionScheduler(workManager),
            deviceAdminController = adminController,
            notificationPermissionChecker = permissionChecker,
            locationPermissionChecker = locationPermissionChecker,
            cameraPermissionChecker = cameraPermissionChecker,
        )
    }

    private class FakeCameraPermissionChecker(
        var hasPermission: Boolean = false,
        var hasFront: Boolean = true,
    ) : CameraPermissionChecker {
        override fun hasCameraPermission(): Boolean = hasPermission
        override fun hasFrontCamera(): Boolean = hasFront
    }

    private class FakeTelegramBotApiClient(
        var sendMessageResult: Result<Unit> = Result.success(Unit),
        var detectResult: Result<String> = Result.success("123456"),
    ) : TelegramBotApiClient {
        val detectCalls = mutableListOf<String>()
        val sendMessageCalls = mutableListOf<Triple<String, String, String>>()

        override suspend fun sendMessage(botToken: String, chatId: String, text: String): Result<Unit> {
            sendMessageCalls.add(Triple(botToken, chatId, text))
            return sendMessageResult
        }

        override suspend fun sendPhoto(
            botToken: String,
            chatId: String,
            photoFile: File,
            caption: String,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun detectLatestChatId(botToken: String): Result<String> {
            detectCalls.add(botToken)
            return detectResult
        }
    }

    private class FakeLocationPermissionChecker(
        var any: Boolean = false,
        var fine: Boolean = false,
    ) : LocationPermissionChecker {
        override fun hasAnyLocationPermission(): Boolean = any
        override fun hasFineLocationPermission(): Boolean = fine
    }

    private class FakeSettingsRepository(
        initialSettings: SecuritySettings = SecuritySettings(),
        private val settingsFlowOverride: Flow<SecuritySettings>? = null,
    ) : SettingsRepository {
        var current: SecuritySettings = initialSettings
        var resetAllCalled: Boolean = false
        var failNextWrite: Boolean = false
        private val flow = MutableStateFlow(initialSettings)
        override val settings: Flow<SecuritySettings> = settingsFlowOverride ?: flow

        override suspend fun getCurrentSettings(): Result<SecuritySettings> = Result.success(current)
        override suspend fun setOnboardingCompleted(completed: Boolean): Result<Unit> = Result.success(Unit)

        override suspend fun setProtectionEnabled(enabled: Boolean): Result<Unit> {
            if (consumeWriteFailure()) return Result.failure(DataError.Local(message = "write failed"))
            current = current.copy(protectionEnabled = enabled)
            flow.value = current
            return Result.success(Unit)
        }

        override suspend fun setAttemptThreshold(threshold: Int): Result<Unit> {
            if (consumeWriteFailure()) return Result.failure(DataError.Local(message = "write failed"))
            current = current.copy(attemptThreshold = SecuritySettings.normalizeThreshold(threshold))
            flow.value = current
            return Result.success(Unit)
        }

        override suspend fun setAlarmEnabled(enabled: Boolean): Result<Unit> {
            if (consumeWriteFailure()) return Result.failure(DataError.Local(message = "write failed"))
            current = current.copy(alarmEnabled = enabled)
            flow.value = current
            return Result.success(Unit)
        }

        override suspend fun updateAlarmSound(soundUri: String?): Result<Int> {
            val newVersion = current.alarmChannelVersion + 1
            current = current.copy(
                alarmSoundUri = soundUri,
                alarmChannelVersion = newVersion,
            )
            flow.value = current
            return Result.success(newVersion)
        }

        override suspend fun setRetentionDays(days: Int): Result<Unit> {
            if (consumeWriteFailure()) return Result.failure(DataError.Local(message = "write failed"))
            current = current.copy(retentionDays = SecuritySettings.normalizeRetentionDays(days))
            flow.value = current
            return Result.success(Unit)
        }

        override suspend fun setLocationEnabled(enabled: Boolean): Result<Unit> {
            if (consumeWriteFailure()) return Result.failure(DataError.Local(message = "write failed"))
            current = current.copy(locationEnabled = enabled)
            flow.value = current
            return Result.success(Unit)
        }

        override suspend fun setCameraEnabled(enabled: Boolean): Result<Unit> {
            if (consumeWriteFailure()) return Result.failure(DataError.Local(message = "write failed"))
            current = current.copy(cameraEnabled = enabled)
            flow.value = current
            return Result.success(Unit)
        }

        override suspend fun setTelegramEnabled(enabled: Boolean): Result<Unit> {
            if (consumeWriteFailure()) return Result.failure(DataError.Local(message = "write failed"))
            current = current.copy(telegramEnabled = enabled)
            flow.value = current
            return Result.success(Unit)
        }

        override suspend fun setTelegramConfig(botToken: String?, chatId: String?): Result<Unit> {
            if (consumeWriteFailure()) return Result.failure(DataError.Local(message = "write failed"))
            current = current.copy(
                telegramBotToken = botToken?.trim()?.takeIf { it.isNotEmpty() },
                telegramChatId = chatId?.trim()?.takeIf { it.isNotEmpty() },
            )
            flow.value = current
            return Result.success(Unit)
        }

        private fun consumeWriteFailure(): Boolean {
            if (!failNextWrite) return false
            failNextWrite = false
            return true
        }

        override suspend fun recordSessionFailedAttempt(attemptCount: Int, timestamp: Long): Result<Unit> =
            Result.success(Unit)

        override suspend fun clearFailedSession(succeededAt: Long): Result<Unit> = Result.success(Unit)

        override suspend fun resetAll(): Result<Unit> {
            resetAllCalled = true
            current = SecuritySettings()
            flow.value = current
            return Result.success(Unit)
        }
    }

    private class FakeIntrusionRepository : IntrusionRepository {
        var deleteAllCalled: Boolean = false
        override fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>> =
            MutableStateFlow(emptyList())
        override fun observeEventCount(): Flow<Int> = MutableStateFlow(0)
        override fun observeLatestEvent(): Flow<IntrusionEvent?> = MutableStateFlow(null)
        override fun observeEventById(id: String): Flow<IntrusionEvent?> = MutableStateFlow(null)
        override suspend fun insertEvent(event: IntrusionEvent): Result<Unit> = Result.success(Unit)
        override suspend fun updateAlarmStatus(id: String, alarmStatus: AlarmStatus): Result<Unit> = Result.success(Unit)
        override suspend fun updateLocation(
            id: String,
            latitude: Double?,
            longitude: Double?,
            accuracy: Float?,
            locationTimestamp: Long?,
            locationSource: String?,
        ): Result<Unit> = Result.success(Unit)
        override suspend fun updateTelegramStatus(
            id: String,
            status: TelegramAlertStatus,
        ): Result<Unit> = Result.success(Unit)
        override suspend fun updatePhoto(
            id: String,
            photoPath: String?,
            photoStatus: PhotoStatus,
        ): Result<Unit> = Result.success(Unit)
        override suspend fun insertEvidenceFile(evidenceFile: EvidenceFile): Result<Unit> =
            Result.success(Unit)
        override suspend fun markSessionEventsUnlocked(sinceTimestamp: Long, unlockedAt: Long): Result<Unit> =
            Result.success(Unit)
        override suspend fun getEvidenceFilesForEvent(eventId: String): Result<List<EvidenceFile>> =
            Result.success(emptyList())
        override suspend fun deleteEvent(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int> = Result.success(0)
        override suspend fun deleteAllEvents(): Result<Unit> {
            deleteAllCalled = true
            return Result.success(Unit)
        }
    }

    private class FakeDeviceAdminController(
        var supported: Boolean = true,
        var active: Boolean = true,
        var lockScreenSecure: Boolean = true,
    ) : DeviceAdminController {
        var removeCalls: Int = 0
        override fun isDeviceAdminSupported(): Boolean = supported
        override fun isDeviceAdminActive(): Boolean = active
        override fun isLockScreenSecure(): Boolean = lockScreenSecure
        override fun getCurrentFailedPasswordAttempts(): Int = 0
        override fun createActivateAdminIntent(explanation: CharSequence): Intent = Intent()
        override fun removeActiveAdmin(): Boolean {
            removeCalls++
            val wasActive = active
            active = false
            return wasActive
        }
    }

    private class FakeSecurityAlarmService : SecurityAlarmService {
        var testAlarmCalls: Int = 0
        var cancelAllCalls: Int = 0
        override fun triggerSecurityAlarm(
            eventId: String,
            failedAttempts: Int,
            settings: SecuritySettings,
        ): Result<Unit> = Result.success(Unit)

        override fun triggerTestAlarm(settings: SecuritySettings): Result<Unit> {
            testAlarmCalls++
            return Result.success(Unit)
        }

        override fun cancelAllAlarms() {
            cancelAllCalls++
        }
    }
}
