package com.xguard.app.domain.usecase

import com.xguard.app.core.common.DataError
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.service.alarm.SecurityAlarmService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TestSecurityAlarmUseCaseTest {

    @Test
    fun `returns failure with DataError PermissionDenied when canPostNotifications is false`() = runTest {
        val alarmService = FakeSecurityAlarmService()
        val useCase = TestSecurityAlarmUseCase(
            settingsRepository = FakeSettingsRepository(),
            notificationPermissionChecker = NotificationPermissionChecker { false },
            securityAlarmService = alarmService,
        )

        val result = useCase()

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is DataError.PermissionDenied)
        assertNull(alarmService.lastTestAlarmSettings)
    }

    @Test
    fun `returns success and invokes triggerTestAlarm with current settings when allowed`() = runTest {
        val expectedSettings = SecuritySettings(
            alarmChannelVersion = 4,
            alarmSoundUri = "content://media/internal/audio/media/9",
        )
        val alarmService = FakeSecurityAlarmService()
        val useCase = TestSecurityAlarmUseCase(
            settingsRepository = FakeSettingsRepository(
                currentSettingsResult = Result.success(expectedSettings),
            ),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = alarmService,
        )

        val result = useCase()

        assertTrue(result.isSuccess)
        assertEquals(expectedSettings, alarmService.lastTestAlarmSettings)
        assertEquals(1, alarmService.testAlarmCalls)
    }

    @Test
    fun `propagates failure when getCurrentSettings or triggerTestAlarm fails`() = runTest {
        val localError = DataError.Local(message = "settings unavailable")
        val failedSettingsUseCase = TestSecurityAlarmUseCase(
            settingsRepository = FakeSettingsRepository(
                currentSettingsResult = Result.failure(localError),
            ),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = FakeSecurityAlarmService(),
        )
        val settingsResult = failedSettingsUseCase()
        assertTrue(settingsResult.isFailure)
        assertEquals(localError, settingsResult.exceptionOrNull())

        val alarmError = DataError.PermissionDenied(permission = "android.permission.POST_NOTIFICATIONS")
        val failedAlarmUseCase = TestSecurityAlarmUseCase(
            settingsRepository = FakeSettingsRepository(),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = FakeSecurityAlarmService(
                testAlarmResult = Result.failure(alarmError),
            ),
        )
        val alarmResult = failedAlarmUseCase()
        assertTrue(alarmResult.isFailure)
        assertEquals(alarmError, alarmResult.exceptionOrNull())
    }

    @Test
    fun `rethrows CancellationException without wrapping`() = runTest {
        val useCase = TestSecurityAlarmUseCase(
            settingsRepository = FakeSettingsRepository(
                onGetCurrentSettings = { throw CancellationException("cancelled") },
            ),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = FakeSecurityAlarmService(),
        )

        var rethrown = false
        try {
            useCase()
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
    }

    private class FakeSettingsRepository(
        private val currentSettingsResult: Result<SecuritySettings> = Result.success(SecuritySettings()),
        private val onGetCurrentSettings: (suspend () -> Result<SecuritySettings>)? = null,
    ) : SettingsRepository {
        private val state = MutableStateFlow(currentSettingsResult.getOrDefault(SecuritySettings()))
        override val settings: Flow<SecuritySettings> = state

        override suspend fun getCurrentSettings(): Result<SecuritySettings> =
            onGetCurrentSettings?.invoke() ?: currentSettingsResult

        override suspend fun setOnboardingCompleted(completed: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun setProtectionEnabled(enabled: Boolean): Result<Unit> = Result.success(Unit)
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

    private class FakeSecurityAlarmService(
        private val testAlarmResult: Result<Unit> = Result.success(Unit),
    ) : SecurityAlarmService {
        var testAlarmCalls = 0
        var lastTestAlarmSettings: SecuritySettings? = null

        override fun triggerSecurityAlarm(
            eventId: String,
            failedAttempts: Int,
            settings: SecuritySettings,
        ): Result<Unit> = Result.success(Unit)

        override fun triggerTestAlarm(settings: SecuritySettings): Result<Unit> {
            testAlarmCalls++
            lastTestAlarmSettings = settings
            return testAlarmResult
        }

        override fun cancelAllAlarms() = Unit
    }
}
