package com.xguard.app.domain.usecase

import com.xguard.app.core.common.Clock
import com.xguard.app.core.common.suspendRunCatching
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.service.admin.DeviceAdminController
import com.xguard.app.service.alarm.SecurityAlarmService
import com.xguard.app.service.location.LocationCaptureService
import com.xguard.app.service.location.LocationPermissionChecker
import com.xguard.app.service.location.LocationSnapshot
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

class HandleFailedAuthAttemptUseCase(
    private val settingsRepository: SettingsRepository,
    private val intrusionRepository: IntrusionRepository,
    private val adminController: DeviceAdminController,
    private val notificationPermissionChecker: NotificationPermissionChecker,
    private val securityAlarmService: SecurityAlarmService,
    private val clock: Clock,
    private val locationPermissionChecker: LocationPermissionChecker = DefaultDisabledLocationPermissionChecker,
    private val locationCaptureService: LocationCaptureService = DefaultNoOpLocationCaptureService,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val scheduleTelegramAlert: (String) -> Unit = {},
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
        val initialTelegramStatus =
            if (settings.telegramEnabled &&
                !settings.telegramBotToken.isNullOrBlank() &&
                !settings.telegramChatId.isNullOrBlank()
            ) {
                TelegramAlertStatus.PENDING
            } else {
                TelegramAlertStatus.NOT_CONFIGURED
            }

        var event = IntrusionEvent(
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
            telegramStatus = initialTelegramStatus,
        )

        // Write-first: persist event before attempting alarm delivery or location capture so evidence is never lost.
        intrusionRepository.insertEvent(event).getOrThrow()

        if (settings.alarmEnabled && canPostNotifications) {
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
                event = event.copy(alarmStatus = AlarmStatus.TRIGGERED)
            }
        }

        if (settings.locationEnabled) {
            event = captureAndUpdateLocation(event)
        }

        if (initialTelegramStatus == TelegramAlertStatus.PENDING) {
            try {
                scheduleTelegramAlert(event.id)
            } catch (cancellationException: CancellationException) {
                throw cancellationException
            } catch (_: Throwable) {
                // Local intrusion event is already persisted; worker delivery failure does not drop evidence.
            }
        }

        event
    }

    private suspend fun captureAndUpdateLocation(event: IntrusionEvent): IntrusionEvent {
        if (!locationPermissionChecker.hasAnyLocationPermission()) {
            val updated = safeUpdateLocation(
                eventId = event.id,
                latitude = null,
                longitude = null,
                accuracy = null,
                locationTimestamp = null,
                locationSource = LocationSnapshot.SOURCE_PERMISSION_DENIED,
            )
            return if (updated) {
                event.copy(locationSource = LocationSnapshot.SOURCE_PERMISSION_DENIED)
            } else {
                event
            }
        }

        val snapshot = try {
            withTimeoutOrNull(LOCATION_CAPTURE_TIMEOUT_MILLIS) {
                locationCaptureService.getLastKnownLocation()
            }
        } catch (cancellationException: CancellationException) {
            throw cancellationException
        } catch (_: Throwable) {
            null
        }

        return if (snapshot != null) {
            val updated = safeUpdateLocation(
                eventId = event.id,
                latitude = snapshot.latitude,
                longitude = snapshot.longitude,
                accuracy = snapshot.accuracy,
                locationTimestamp = snapshot.timestamp,
                locationSource = snapshot.source,
            )
            if (updated) {
                event.copy(
                    latitude = snapshot.latitude,
                    longitude = snapshot.longitude,
                    locationAccuracy = snapshot.accuracy,
                    locationTimestamp = snapshot.timestamp,
                    locationSource = snapshot.source,
                )
            } else {
                event
            }
        } else {
            val updated = safeUpdateLocation(
                eventId = event.id,
                latitude = null,
                longitude = null,
                accuracy = null,
                locationTimestamp = null,
                locationSource = LocationSnapshot.SOURCE_UNAVAILABLE,
            )
            if (updated) {
                event.copy(locationSource = LocationSnapshot.SOURCE_UNAVAILABLE)
            } else {
                event
            }
        }
    }

    private suspend fun safeUpdateLocation(
        eventId: String,
        latitude: Double?,
        longitude: Double?,
        accuracy: Float?,
        locationTimestamp: Long?,
        locationSource: String?,
    ): Boolean = try {
        intrusionRepository.updateLocation(
            id = eventId,
            latitude = latitude,
            longitude = longitude,
            accuracy = accuracy,
            locationTimestamp = locationTimestamp,
            locationSource = locationSource,
        ).isSuccess
    } catch (cancellationException: CancellationException) {
        throw cancellationException
    } catch (_: Throwable) {
        false
    }

    private companion object {
        const val LOCATION_CAPTURE_TIMEOUT_MILLIS = 2_000L

        val DefaultDisabledLocationPermissionChecker = object : LocationPermissionChecker {
            override fun hasAnyLocationPermission(): Boolean = false
            override fun hasFineLocationPermission(): Boolean = false
        }

        val DefaultNoOpLocationCaptureService = object : LocationCaptureService {
            override suspend fun getLastKnownLocation(): LocationSnapshot? = null
        }
    }
}
