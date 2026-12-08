package com.xguard.app.domain.usecase

import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.ProtectionIssue
import com.xguard.app.domain.model.ProtectionState
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.service.admin.DeviceAdminController

class ResolveProtectionStateUseCase(
    private val adminController: DeviceAdminController,
    private val notificationPermissionChecker: NotificationPermissionChecker,
) {
    operator fun invoke(settings: SecuritySettings): ProtectionState {
        if (!settings.protectionEnabled) {
            return ProtectionState.Disabled
        }

        val issues = buildList {
            if (!adminController.isDeviceAdminSupported()) {
                add(ProtectionIssue.DEVICE_ADMIN_UNSUPPORTED)
            }
            if (!adminController.isDeviceAdminActive()) {
                add(ProtectionIssue.DEVICE_ADMIN_INACTIVE)
            }
            if (!adminController.isLockScreenSecure()) {
                add(ProtectionIssue.LOCK_SCREEN_NOT_SECURE)
            }
            if (settings.alarmEnabled && !notificationPermissionChecker.canPostNotifications()) {
                add(ProtectionIssue.NOTIFICATION_PERMISSION_DENIED)
            }
        }

        return if (issues.isEmpty()) {
            ProtectionState.Armed
        } else {
            ProtectionState.AttentionRequired(issues)
        }
    }
}
