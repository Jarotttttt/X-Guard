package com.xguard.app.domain.usecase

import com.xguard.app.core.common.Clock
import com.xguard.app.core.common.suspendRunCatching
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.CameraCaptureMode
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.service.admin.DeviceAdminController
import com.xguard.app.service.alarm.SecurityAlarmService
import com.xguard.app.service.camera.CameraCaptureResult
import com.xguard.app.service.camera.CameraPermissionChecker
import com.xguard.app.service.camera.FrontCameraCaptureService
import com.xguard.app.service.location.LocationCaptureService
import com.xguard.app.service.location.LocationPermissionChecker
import com.xguard.app.service.location.LocationSnapshot
import com.xguard.app.worker.telegram.TelegramAlertEnqueuer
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
    private val cameraPermissionChecker: CameraPermissionChecker = DefaultDisabledCameraPermissionChecker,
    private val frontCameraCaptureService: FrontCameraCaptureService = DefaultNoOpFrontCameraCaptureService,
    private val telegramAlertEnqueuer: TelegramAlertEnqueuer = DefaultNoOpTelegramAlertEnqueuer,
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
            -1
        }

        // Ignore duplicate OEM broadcasts for the same attempt counter (e.g. Android/XOS sending
        // multiple ACTION_PASSWORD_FAILED callbacks for a single failed unlock).
        if (dpmCount > 0 && dpmCount <= settings.sessionFailedAttempts) {
            return@suspendRunCatching null
        }

        // If the device is already unlocked and DPM has reset to 0, ignore any stale/trailing
        // failed broadcast instead of fabricating a phantom (sessionFailedAttempts + 1) event.
        if (dpmCount == 0 && !adminController.isDeviceLocked()) {
            return@suspendRunCatching null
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
        val initialPhotoStatus = if (settings.cameraEnabled) {
            PhotoStatus.UNAVAILABLE
        } else {
            PhotoStatus.NOT_ENABLED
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
            photoStatus = initialPhotoStatus,
            alarmStatus = initialAlarmStatus,
            telegramStatus = initialTelegramStatus,
        )

        // 1. Write-first Room insert so evidence exists even if subsequent capture steps abort.
        intrusionRepository.insertEvent(event).getOrThrow()

        // 2. Trigger local security alarm immediately so there is zero delay waiting on GPS/Camera.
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

        // 3. Location (bounded 3,000 ms).
        if (settings.locationEnabled) {
            event = captureAndUpdateLocation(event)
        }

        // 4. Camera capture (front, back, or both depending on cameraCaptureMode).
        if (settings.cameraEnabled) {
            event = captureAndUpdatePhotos(
                event = event,
                capturedAt = now,
                mode = settings.cameraCaptureMode,
            )
        }

        // 5. Automatic Telegram alert enqueue via WorkManager.
        if (initialTelegramStatus == TelegramAlertStatus.PENDING) {
            try {
                telegramAlertEnqueuer.enqueueAlert(event.id)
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

    private suspend fun captureAndUpdatePhotos(
        event: IntrusionEvent,
        capturedAt: Long,
        mode: CameraCaptureMode,
    ): IntrusionEvent {
        if (!cameraPermissionChecker.hasCameraPermission()) {
            val updated = safeUpdatePhoto(
                eventId = event.id,
                photoPath = null,
                photoStatus = PhotoStatus.UNAVAILABLE,
            )
            return if (updated) {
                event.copy(photoPath = null, photoStatus = PhotoStatus.UNAVAILABLE)
            } else {
                event
            }
        }

        val perCameraTimeout = if (mode == CameraCaptureMode.BOTH) {
            DUAL_CAMERA_PER_LENS_TIMEOUT_MILLIS
        } else {
            CAMERA_CAPTURE_TIMEOUT_MILLIS
        }

        val results = mutableListOf<CameraCaptureResult>()

        if (mode == CameraCaptureMode.FRONT || mode == CameraCaptureMode.BOTH) {
            if (cameraPermissionChecker.hasFrontCamera()) {
                val frontResult = try {
                    withTimeoutOrNull(perCameraTimeout) {
                        frontCameraCaptureService.captureFrontPhoto(
                            eventId = event.id,
                            timestamp = capturedAt,
                        )
                    }
                } catch (cancellationException: CancellationException) {
                    throw cancellationException
                } catch (_: Throwable) {
                    null
                }
                results.add(frontResult ?: CameraCaptureResult.Failed("Waktu pengambilan foto depan habis"))
            } else {
                results.add(CameraCaptureResult.Unavailable("Kamera depan tidak tersedia"))
            }
        }

        if (mode == CameraCaptureMode.BACK || mode == CameraCaptureMode.BOTH) {
            if (cameraPermissionChecker.hasBackCamera()) {
                val backResult = try {
                    withTimeoutOrNull(perCameraTimeout) {
                        frontCameraCaptureService.captureBackPhoto(
                            eventId = event.id,
                            timestamp = capturedAt,
                        )
                    }
                } catch (cancellationException: CancellationException) {
                    throw cancellationException
                } catch (_: Throwable) {
                    null
                }
                results.add(backResult ?: CameraCaptureResult.Failed("Waktu pengambilan foto belakang habis"))
            } else {
                results.add(CameraCaptureResult.Unavailable("Kamera belakang tidak tersedia"))
            }
        }

        val capturedPhotos = results.filterIsInstance<CameraCaptureResult.Captured>()
        if (capturedPhotos.isNotEmpty()) {
            capturedPhotos.forEach { captured ->
                safeInsertEvidenceFile(
                    EvidenceFile(
                        id = UUID.randomUUID().toString(),
                        eventId = event.id,
                        filePath = captured.filePath,
                        mimeType = captured.mimeType,
                        fileSize = captured.fileSize,
                        createdAt = capturedAt,
                    ),
                )
            }
            val primaryPath = capturedPhotos.first().filePath
            val updated = safeUpdatePhoto(
                eventId = event.id,
                photoPath = primaryPath,
                photoStatus = PhotoStatus.CAPTURED,
            )
            return if (updated) {
                event.copy(
                    photoPath = primaryPath,
                    photoStatus = PhotoStatus.CAPTURED,
                )
            } else {
                event
            }
        }

        val finalStatus = if (results.any { it is CameraCaptureResult.Failed }) {
            PhotoStatus.FAILED
        } else {
            PhotoStatus.UNAVAILABLE
        }
        val updated = safeUpdatePhoto(
            eventId = event.id,
            photoPath = null,
            photoStatus = finalStatus,
        )
        return if (updated) {
            event.copy(photoPath = null, photoStatus = finalStatus)
        } else {
            event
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

    private suspend fun safeUpdatePhoto(
        eventId: String,
        photoPath: String?,
        photoStatus: PhotoStatus,
    ): Boolean = try {
        intrusionRepository.updatePhoto(
            id = eventId,
            photoPath = photoPath,
            photoStatus = photoStatus,
        ).isSuccess
    } catch (cancellationException: CancellationException) {
        throw cancellationException
    } catch (_: Throwable) {
        false
    }

    private suspend fun safeInsertEvidenceFile(evidenceFile: EvidenceFile): Boolean = try {
        intrusionRepository.insertEvidenceFile(evidenceFile).isSuccess
    } catch (cancellationException: CancellationException) {
        throw cancellationException
    } catch (_: Throwable) {
        false
    }

    private companion object {
        const val LOCATION_CAPTURE_TIMEOUT_MILLIS = 3_000L
        const val CAMERA_CAPTURE_TIMEOUT_MILLIS = 4_000L
        const val DUAL_CAMERA_PER_LENS_TIMEOUT_MILLIS = 3_000L

        val DefaultDisabledLocationPermissionChecker = object : LocationPermissionChecker {
            override fun hasAnyLocationPermission(): Boolean = false
            override fun hasFineLocationPermission(): Boolean = false
        }

        val DefaultNoOpLocationCaptureService = object : LocationCaptureService {
            override suspend fun getLastKnownLocation(): LocationSnapshot? = null
        }

        val DefaultDisabledCameraPermissionChecker = object : CameraPermissionChecker {
            override fun hasCameraPermission(): Boolean = false
            override fun hasFrontCamera(): Boolean = false
        }

        val DefaultNoOpFrontCameraCaptureService = object : FrontCameraCaptureService {
            override suspend fun captureFrontPhoto(eventId: String, timestamp: Long): CameraCaptureResult =
                CameraCaptureResult.Unavailable("Kamera tidak dikonfigurasi")
        }

        val DefaultNoOpTelegramAlertEnqueuer = TelegramAlertEnqueuer { }
    }
}
