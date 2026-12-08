package com.xguard.app.domain.usecase

import com.xguard.app.core.common.DataError
import com.xguard.app.core.common.suspendRunCatching
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.service.alarm.SecurityAlarmService

class TestSecurityAlarmUseCase(
    private val settingsRepository: SettingsRepository,
    private val notificationPermissionChecker: NotificationPermissionChecker,
    private val securityAlarmService: SecurityAlarmService,
) {
    suspend operator fun invoke(): Result<Unit> = suspendRunCatching {
        if (!notificationPermissionChecker.canPostNotifications()) {
            throw DataError.PermissionDenied(permission = POST_NOTIFICATIONS_PERMISSION)
        }
        val settings = settingsRepository.getCurrentSettings().getOrThrow()
        securityAlarmService.triggerTestAlarm(settings).getOrThrow()
    }

    private companion object {
        const val POST_NOTIFICATIONS_PERMISSION = "android.permission.POST_NOTIFICATIONS"
    }
}
