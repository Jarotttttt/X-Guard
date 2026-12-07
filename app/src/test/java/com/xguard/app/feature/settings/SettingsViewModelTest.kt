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
import com.xguard.app.core.notifications.NotificationChannelManager
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.DeleteAllDataUseCase
import com.xguard.app.domain.usecase.RunRetentionCleanupUseCase
import com.xguard.app.domain.usecase.TestSecurityAlarmUseCase
import com.xguard.app.service.admin.DeviceAdminController
import com.xguard.app.service.alarm.SecurityAlarmService
import com.xguard.app.testing.MainDispatcherRule
import com.xguard.app.worker.maintenance.RetentionScheduler
import com.xguard.app.worker.maintenance.XGuardWorkerFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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

    private fun createViewModel(
        settingsRepository: FakeSettingsRepository = FakeSettingsRepository(),
        intrusionRepository: FakeIntrusionRepository = FakeIntrusionRepository(),
        adminController: FakeDeviceAdminController = FakeDeviceAdminController(),
        alarmService: FakeSecurityAlarmService = FakeSecurityAlarmService(),
        permissionChecker: NotificationPermissionChecker = NotificationPermissionChecker { true },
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
            notificationChannelManager = channelManager,
            retentionScheduler = RetentionScheduler(workManager),
            deviceAdminController = adminController,
            notificationPermissionChecker = permissionChecker,
        )
    }

    private class FakeSettingsRepository(
        initialSettings: SecuritySettings = SecuritySettings(),
    ) : SettingsRepository {
        var current: SecuritySettings = initialSettings
        var resetAllCalled: Boolean = false
        private val flow = MutableStateFlow(initialSettings)
        override val settings: Flow<SecuritySettings> = flow

        override suspend fun getCurrentSettings(): Result<SecuritySettings> = Result.success(current)
        override suspend fun setOnboardingCompleted(completed: Boolean): Result<Unit> = Result.success(Unit)

        override suspend fun setProtectionEnabled(enabled: Boolean): Result<Unit> {
            current = current.copy(protectionEnabled = enabled)
            flow.value = current
            return Result.success(Unit)
        }

        override suspend fun setAttemptThreshold(threshold: Int): Result<Unit> {
            current = current.copy(attemptThreshold = SecuritySettings.normalizeThreshold(threshold))
            flow.value = current
            return Result.success(Unit)
        }

        override suspend fun setAlarmEnabled(enabled: Boolean): Result<Unit> {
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
            current = current.copy(retentionDays = SecuritySettings.normalizeRetentionDays(days))
            flow.value = current
            return Result.success(Unit)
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
