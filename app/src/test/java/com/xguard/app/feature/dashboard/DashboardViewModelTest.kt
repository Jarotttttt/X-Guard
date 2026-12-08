package com.xguard.app.feature.dashboard

import android.content.Intent
import app.cash.turbine.test
import com.xguard.app.core.common.DataError
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.ProtectionIssue
import com.xguard.app.domain.model.ProtectionState
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.ResolveProtectionStateUseCase
import com.xguard.app.service.admin.DeviceAdminController
import com.xguard.app.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    @Test
    fun `combines settings event count latest event and readiness into DashboardUiState`() =
        runTest(mainRule.dispatcher) {
            val event = IntrusionEvent(
                id = "evt-42",
                timestamp = 1_765_100_000_000L,
                failedAttempts = 5,
                unlockedAfterTimestamp = 1_765_100_060_000L,
                alarmStatus = AlarmStatus.TRIGGERED,
                photoStatus = PhotoStatus.NOT_ENABLED,
                telegramStatus = TelegramAlertStatus.NOT_CONFIGURED,
            )
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(
                    onboardingCompleted = true,
                    protectionEnabled = true,
                    attemptThreshold = 5,
                    alarmEnabled = true,
                ),
            )
            val intrusionRepo = FakeIntrusionRepository(
                eventCount = 4,
                latestEvent = event,
            )
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                intrusionRepository = intrusionRepo,
            )

            viewModel.uiState.test {
                advanceUntilIdle()
                val state = expectMostRecentItem()
                assertEquals(ProtectionState.Armed, state.protectionState)
                assertTrue(state.protectionEnabled)
                assertEquals(5, state.attemptThreshold)
                assertEquals(4, state.totalEventCount)
                assertEquals(event, state.latestEvent)
                assertTrue(state.readiness.isDeviceAdminActive)
                assertTrue(state.readiness.isLockScreenSecure)
                assertTrue(state.readiness.canPostNotifications)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `refreshReadiness reflects revoked Device Admin as ProtectionState AttentionRequired`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(
                    onboardingCompleted = true,
                    protectionEnabled = true,
                    alarmEnabled = true,
                ),
            )
            val adminController = FakeDeviceAdminController(
                supported = true,
                active = true,
                lockScreenSecure = true,
            )
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                adminController = adminController,
            )

            viewModel.uiState.test {
                advanceUntilIdle()
                assertEquals(ProtectionState.Armed, expectMostRecentItem().protectionState)

                adminController.active = false
                viewModel.refreshReadiness()
                advanceUntilIdle()

                val updated = expectMostRecentItem()
                assertEquals(
                    ProtectionState.AttentionRequired(listOf(ProtectionIssue.DEVICE_ADMIN_INACTIVE)),
                    updated.protectionState,
                )
                assertFalse(updated.readiness.isDeviceAdminActive)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onToggleProtection persists protectionEnabled in SettingsRepository`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                SecuritySettings(onboardingCompleted = true, protectionEnabled = false),
            )
            val viewModel = createViewModel(settingsRepository = settingsRepo)

            viewModel.uiState.test {
                advanceUntilIdle()
                assertEquals(ProtectionState.Disabled, expectMostRecentItem().protectionState)

                viewModel.onToggleProtection(true)
                advanceUntilIdle()

                assertTrue(settingsRepo.current.protectionEnabled)
                assertEquals(ProtectionState.Armed, expectMostRecentItem().protectionState)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onFixIssue and onLatestEventClick emit corresponding navigation effects`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel()

            viewModel.effects.test {
                viewModel.onFixIssue(ProtectionIssue.DEVICE_ADMIN_INACTIVE)
                assertEquals(DashboardEffect.RequestDeviceAdminActivation, awaitItem())

                viewModel.onFixIssue(ProtectionIssue.LOCK_SCREEN_NOT_SECURE)
                assertEquals(DashboardEffect.OpenLockScreenSettings, awaitItem())

                viewModel.onFixIssue(ProtectionIssue.NOTIFICATION_PERMISSION_DENIED)
                assertEquals(DashboardEffect.RequestNotificationPermission, awaitItem())

                viewModel.onLatestEventClick("evt-99")
                assertEquals(DashboardEffect.NavigateToEventDetail("evt-99"), awaitItem())

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `catches upstream DataError Local without crashing viewModelScope`() =
        runTest(mainRule.dispatcher) {
            val settingsRepo = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    onboardingCompleted = true,
                    protectionEnabled = true,
                ),
            )
            val failingIntrusionRepo = FakeIntrusionRepository(
                eventCountFlowOverride = flow {
                    emit(2)
                    throw DataError.Local(message = "database corrupt")
                },
            )
            val adminController = FakeDeviceAdminController(active = true)
            val viewModel = createViewModel(
                settingsRepository = settingsRepo,
                intrusionRepository = failingIntrusionRepo,
                adminController = adminController,
            )

            viewModel.uiState.test {
                advanceUntilIdle()
                val fallback = expectMostRecentItem()
                assertEquals(ProtectionState.Disabled, fallback.protectionState)
                assertEquals(0, fallback.totalEventCount)
                assertTrue(fallback.readiness.isDeviceAdminActive)
                cancelAndIgnoreRemainingEvents()
            }

            viewModel.effects.test {
                viewModel.onLatestEventClick("evt-after-error")
                assertEquals(DashboardEffect.NavigateToEventDetail("evt-after-error"), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    private fun createViewModel(
        settingsRepository: FakeSettingsRepository = FakeSettingsRepository(),
        intrusionRepository: FakeIntrusionRepository = FakeIntrusionRepository(),
        adminController: FakeDeviceAdminController = FakeDeviceAdminController(),
        permissionChecker: NotificationPermissionChecker = NotificationPermissionChecker { true },
    ): DashboardViewModel {
        val resolveProtectionStateUseCase = ResolveProtectionStateUseCase(
            adminController = adminController,
            notificationPermissionChecker = permissionChecker,
        )
        return DashboardViewModel(
            settingsRepository = settingsRepository,
            intrusionRepository = intrusionRepository,
            resolveProtectionStateUseCase = resolveProtectionStateUseCase,
            deviceAdminController = adminController,
            notificationPermissionChecker = permissionChecker,
        )
    }

    private class FakeSettingsRepository(
        initialSettings: SecuritySettings = SecuritySettings(),
    ) : SettingsRepository {
        var current: SecuritySettings = initialSettings
        private val flow = MutableStateFlow(initialSettings)
        override val settings: Flow<SecuritySettings> = flow

        override suspend fun getCurrentSettings(): Result<SecuritySettings> = Result.success(current)
        override suspend fun setOnboardingCompleted(completed: Boolean): Result<Unit> = Result.success(Unit)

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

    private class FakeIntrusionRepository(
        eventCount: Int = 0,
        latestEvent: IntrusionEvent? = null,
        private val eventCountFlowOverride: Flow<Int>? = null,
    ) : IntrusionRepository {
        private val countFlow = MutableStateFlow(eventCount)
        private val latestFlow = MutableStateFlow(latestEvent)

        override fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>> =
            MutableStateFlow(emptyList())

        override fun observeEventCount(): Flow<Int> = eventCountFlowOverride ?: countFlow
        override fun observeLatestEvent(): Flow<IntrusionEvent?> = latestFlow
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
        override suspend fun deleteAllEvents(): Result<Unit> = Result.success(Unit)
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
}
