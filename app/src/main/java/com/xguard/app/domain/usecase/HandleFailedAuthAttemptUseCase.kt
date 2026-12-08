package com.xguard.app.domain.usecase

import com.xguard.app.core.common.Clock
import com.xguard.app.core.common.suspendRunCatching
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EmailStatus
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.service.admin.DeviceAdminController
import com.xguard.app.service.alarm.SecurityAlarmService
import java.util.UUID
import kotlinx.coroutines.CancellationException

class HandleFailedAuthAttemptUseCase(
    private val settingsRepository: SettingsRepository,
    private val intrusionRepository: IntrusionRepository,
    private val adminController: DeviceAdminController,
    private val notificationPermissionChecker: NotificationPermissionChecker,
    private val securityAlarmService: SecurityAlarmService,
    private val clock: Clock,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(): Result<IntrusionEvent?> = suspendRunCatching {
        val settings = settingsRepository.getCurrentSettings().getOrThrow()
        if (!settings.protectionEnabled) {
            return@suspendRunCatching null
        }

        val dpmCount = try {
            adminController.getCurrentFailedPasswordAttempts()
        } catch (_: SecurityException) {
            0
        }
        val effectiveAttempts = if (dpmCount > 0) dpmCount else settings.sessionFailedAttempts + 1

        val now = clock.nowMillis()
        settingsRepository.recordSessionFailedAttempt(effectiveAttempts, now).getOrThrow()

        if (effectiveAttempts < settings.attemptThreshold) {
            return@suspendRunCatching null
        }

        val canPostNotifications = if (settings.alarmEnabled) {
            notificationPermissionChecker.canPostNotifications()
        } else {
            false
        }
        val initialAlarmStatus = when {
            !settings.alarmEnabled -> AlarmStatus.DISABLED
            !canPostNotifications -> AlarmStatus.PERMISSION_DENIED
            else -> AlarmStatus.FAILED
        }

        val event = IntrusionEvent(
            id = idGenerator(),
            timestamp = now,
            failedAttempts = effectiveAttempts,
            unlockedAfterTimestamp = null,
            latitude = null,
            longitude = null,
            locationAccuracy = null,
            locationTimestamp = null,
            locationSource = null,
            photoPath = null,
            photoStatus = PhotoStatus.NOT_ENABLED,
            alarmStatus = initialAlarmStatus,
            emailStatus = EmailStatus.NOT_CONFIGURED,
        )

        // Write-first: persist event before attempting alarm delivery so evidence is never lost.
        intrusionRepository.insertEvent(event).getOrThrow()

        if (!settings.alarmEnabled || !canPostNotifications) {
            return@suspendRunCatching event
        }

        val alarmTriggered = try {
            securityAlarmService.triggerSecurityAlarm(
                eventId = event.id,
                failedAttempts = effectiveAttempts,
                settings = settings,
            ).isSuccess
        } catch (cancellationException: CancellationException) {
            throw cancellationException
        } catch (_: Throwable) {
            false
        }

        if (alarmTriggered &&
            intrusionRepository.updateAlarmStatus(event.id, AlarmStatus.TRIGGERED).isSuccess
        ) {
            event.copy(alarmStatus = AlarmStatus.TRIGGERED)
        } else {
            event
        }
    }
}
