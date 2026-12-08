package com.xguard.app.domain.usecase

import android.content.Intent
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.ProtectionIssue
import com.xguard.app.domain.model.ProtectionState
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.service.admin.DeviceAdminController
import org.junit.Assert.assertEquals
import org.junit.Test

class ResolveProtectionStateUseCaseTest {

    @Test
    fun `returns Disabled when protectionEnabled is false regardless of failing checks`() {
        val useCase = ResolveProtectionStateUseCase(
            adminController = FakeDeviceAdminController(
                supported = false,
                active = false,
                lockScreenSecure = false,
            ),
            notificationPermissionChecker = FakeNotificationPermissionChecker(allowed = false),
        )

        val state = useCase(SecuritySettings(protectionEnabled = false, alarmEnabled = true))

        assertEquals(ProtectionState.Disabled, state)
    }

    @Test
    fun `returns Armed when protectionEnabled is true and all checks pass`() {
        val useCase = ResolveProtectionStateUseCase(
            adminController = FakeDeviceAdminController(
                supported = true,
                active = true,
                lockScreenSecure = true,
            ),
            notificationPermissionChecker = FakeNotificationPermissionChecker(allowed = true),
        )

        val state = useCase(SecuritySettings(protectionEnabled = true, alarmEnabled = true))

        assertEquals(ProtectionState.Armed, state)
    }

    @Test
    fun `returns Armed when alarmEnabled is false and notification permission is denied`() {
        val useCase = ResolveProtectionStateUseCase(
            adminController = FakeDeviceAdminController(
                supported = true,
                active = true,
                lockScreenSecure = true,
            ),
            notificationPermissionChecker = FakeNotificationPermissionChecker(allowed = false),
        )

        val state = useCase(SecuritySettings(protectionEnabled = true, alarmEnabled = false))

        assertEquals(ProtectionState.Armed, state)
    }

    @Test
    fun `returns AttentionRequired with all issues in priority order when alarmEnabled is true`() {
        val useCase = ResolveProtectionStateUseCase(
            adminController = FakeDeviceAdminController(
                supported = false,
                active = false,
                lockScreenSecure = false,
            ),
            notificationPermissionChecker = FakeNotificationPermissionChecker(allowed = false),
        )

        val state = useCase(SecuritySettings(protectionEnabled = true, alarmEnabled = true))

        assertEquals(
            ProtectionState.AttentionRequired(
                issues = listOf(
                    ProtectionIssue.DEVICE_ADMIN_UNSUPPORTED,
                    ProtectionIssue.DEVICE_ADMIN_INACTIVE,
                    ProtectionIssue.LOCK_SCREEN_NOT_SECURE,
                    ProtectionIssue.NOTIFICATION_PERMISSION_DENIED,
                ),
            ),
            state,
        )
    }

    @Test
    fun `returns AttentionRequired with only failing issues in priority order`() {
        val useCase = ResolveProtectionStateUseCase(
            adminController = FakeDeviceAdminController(
                supported = true,
                active = false,
                lockScreenSecure = true,
            ),
            notificationPermissionChecker = FakeNotificationPermissionChecker(allowed = false),
        )

        val state = useCase(SecuritySettings(protectionEnabled = true, alarmEnabled = true))

        assertEquals(
            ProtectionState.AttentionRequired(
                issues = listOf(
                    ProtectionIssue.DEVICE_ADMIN_INACTIVE,
                    ProtectionIssue.NOTIFICATION_PERMISSION_DENIED,
                ),
            ),
            state,
        )
    }

    private class FakeDeviceAdminController(
        private val supported: Boolean,
        private val active: Boolean,
        private val lockScreenSecure: Boolean,
    ) : DeviceAdminController {
        override fun isDeviceAdminSupported(): Boolean = supported
        override fun isDeviceAdminActive(): Boolean = active
        override fun isLockScreenSecure(): Boolean = lockScreenSecure
        override fun getCurrentFailedPasswordAttempts(): Int = 0
        override fun createActivateAdminIntent(explanation: CharSequence): Intent =
            error("Unused in ResolveProtectionStateUseCaseTest")
        override fun removeActiveAdmin(): Boolean = false
    }

    private class FakeNotificationPermissionChecker(
        private val allowed: Boolean,
    ) : NotificationPermissionChecker {
        override fun canPostNotifications(): Boolean = allowed
    }
}
