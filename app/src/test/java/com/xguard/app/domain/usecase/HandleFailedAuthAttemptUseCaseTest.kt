package com.xguard.app.domain.usecase

import android.content.Intent
import com.xguard.app.core.common.Clock
import com.xguard.app.core.common.DataError
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.SecuritySettings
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandleFailedAuthAttemptUseCaseTest {

    @Test
    fun `ignores attempt completely when protectionEnabled is false`() = runTest {
        val settingsRepo = FakeSettingsRepository(
            initialSettings = SecuritySettings(
                protectionEnabled = false,
                attemptThreshold = 1,
                alarmEnabled = true,
            ),
        )
        val intrusionRepo = FakeIntrusionRepository()
        val adminController = FakeDeviceAdminController(failedAttempts = 5)
        val alarmService = FakeSecurityAlarmService()
        val useCase = HandleFailedAuthAttemptUseCase(
            settingsRepository = settingsRepo,
            intrusionRepository = intrusionRepo,
            adminController = adminController,
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = alarmService,
            clock = FakeClock(10_000L),
        )

        val result = useCase()

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
        assertEquals(0, adminController.failedAttemptsCalls)
        assertTrue(settingsRepo.recordCalls.isEmpty())
        assertTrue(intrusionRepo.insertedEvents.isEmpty())
        assertTrue(alarmService.triggerCalls.isEmpty())
    }

    @Test
    fun `records session count and sessionStartedAt without inserting event when below threshold`() = runTest {
        val settingsRepo = FakeSettingsRepository(
            initialSettings = SecuritySettings(
                protectionEnabled = true,
                attemptThreshold = 3,
                sessionFailedAttempts = 0,
                sessionStartedAt = null,
            ),
        )
        val intrusionRepo = FakeIntrusionRepository()
        val adminController = FakeDeviceAdminController(failedAttempts = 1)
        val alarmService = FakeSecurityAlarmService()
        val clock = FakeClock(1_000L)
        val useCase = HandleFailedAuthAttemptUseCase(
            settingsRepository = settingsRepo,
            intrusionRepository = intrusionRepo,
            adminController = adminController,
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = alarmService,
            clock = clock,
        )

        val firstResult = useCase()
        assertTrue(firstResult.isSuccess)
        assertNull(firstResult.getOrNull())
        assertEquals(listOf(1 to 1_000L), settingsRepo.recordCalls)
        assertEquals(1, settingsRepo.current.sessionFailedAttempts)
        assertEquals(1_000L, settingsRepo.current.sessionStartedAt)

        adminController.failedAttempts = 2
        clock.now = 2_500L
        val secondResult = useCase()
        assertTrue(secondResult.isSuccess)
        assertNull(secondResult.getOrNull())
        assertEquals(listOf(1 to 1_000L, 2 to 2_500L), settingsRepo.recordCalls)
        assertEquals(2, settingsRepo.current.sessionFailedAttempts)
        assertEquals(1_000L, settingsRepo.current.sessionStartedAt)
        assertTrue(intrusionRepo.insertedEvents.isEmpty())
        assertTrue(alarmService.triggerCalls.isEmpty())
    }

    @Test
    fun `inserts event write-first and triggers alarm updating AlarmStatus to TRIGGERED when threshold reached`() =
        runTest {
            val operationLog = mutableListOf<String>()
            val initialSettings = SecuritySettings(
                protectionEnabled = true,
                attemptThreshold = 3,
                alarmEnabled = true,
                alarmSoundUri = "content://alarm/sound",
                alarmChannelVersion = 2,
                sessionFailedAttempts = 2,
                sessionStartedAt = 1_000L,
            )
            val settingsRepo = FakeSettingsRepository(initialSettings, operationLog)
            val intrusionRepo = FakeIntrusionRepository(operationLog)
            val adminController = FakeDeviceAdminController(failedAttempts = 3)
            val alarmService = FakeSecurityAlarmService(operationLog = operationLog)
            val useCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = settingsRepo,
                intrusionRepository = intrusionRepo,
                adminController = adminController,
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = alarmService,
                clock = FakeClock(3_500L),
                idGenerator = { "evt-write-first-1" },
            )

            val result = useCase()

            assertTrue(result.isSuccess)
            val returnedEvent = result.getOrNull()
            assertNotNull(returnedEvent)
            assertEquals("evt-write-first-1", returnedEvent?.id)
            assertEquals(3_500L, returnedEvent?.timestamp)
            assertEquals(3, returnedEvent?.failedAttempts)
            assertNull(returnedEvent?.unlockedAfterTimestamp)
            assertNull(returnedEvent?.latitude)
            assertNull(returnedEvent?.longitude)
            assertNull(returnedEvent?.locationAccuracy)
            assertNull(returnedEvent?.locationTimestamp)
            assertNull(returnedEvent?.locationSource)
            assertNull(returnedEvent?.photoPath)
            assertEquals(PhotoStatus.NOT_ENABLED, returnedEvent?.photoStatus)
            assertEquals(AlarmStatus.TRIGGERED, returnedEvent?.alarmStatus)
            assertEquals(TelegramAlertStatus.NOT_CONFIGURED, returnedEvent?.telegramStatus)

            assertEquals(
                listOf(
                    "recordSessionFailedAttempt(3, 3500)",
                    "insertEvent(evt-write-first-1, FAILED)",
                    "triggerSecurityAlarm(evt-write-first-1, 3)",
                    "updateAlarmStatus(evt-write-first-1, TRIGGERED)",
                ),
                operationLog,
            )
            assertEquals(AlarmStatus.FAILED, intrusionRepo.insertedEvents.single().alarmStatus)
            assertEquals(AlarmStatus.TRIGGERED, intrusionRepo.storedEvents["evt-write-first-1"]?.alarmStatus)
            assertEquals(
                Triple("evt-write-first-1", 3, initialSettings),
                alarmService.triggerCalls.single(),
            )
        }

    @Test
    fun `falls back to sessionFailedAttempts + 1 when DevicePolicyManager returns 0 or throws SecurityException`() =
        runTest {
            val zeroDpmSettingsRepo = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    protectionEnabled = true,
                    attemptThreshold = 3,
                    alarmEnabled = true,
                    sessionFailedAttempts = 2,
                    sessionStartedAt = 1_000L,
                ),
            )
            val zeroDpmIntrusionRepo = FakeIntrusionRepository()
            val zeroDpmAlarmService = FakeSecurityAlarmService()
            val zeroDpmUseCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = zeroDpmSettingsRepo,
                intrusionRepository = zeroDpmIntrusionRepo,
                adminController = FakeDeviceAdminController(failedAttempts = 0),
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = zeroDpmAlarmService,
                clock = FakeClock(4_000L),
                idGenerator = { "evt-fallback-zero" },
            )

            val zeroResult = zeroDpmUseCase()
            assertTrue(zeroResult.isSuccess)
            assertEquals(3, zeroResult.getOrNull()?.failedAttempts)
            assertEquals(3, zeroDpmSettingsRepo.current.sessionFailedAttempts)
            assertEquals(1, zeroDpmAlarmService.triggerCalls.size)

            val throwingSettingsRepo = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    protectionEnabled = true,
                    attemptThreshold = 3,
                    alarmEnabled = true,
                    sessionFailedAttempts = 2,
                    sessionStartedAt = 1_000L,
                ),
            )
            val throwingIntrusionRepo = FakeIntrusionRepository()
            val throwingAlarmService = FakeSecurityAlarmService()
            val throwingUseCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = throwingSettingsRepo,
                intrusionRepository = throwingIntrusionRepo,
                adminController = FakeDeviceAdminController(
                    onGetFailedAttempts = { throw SecurityException("Admin inactive") },
                ),
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = throwingAlarmService,
                clock = FakeClock(5_000L),
                idGenerator = { "evt-fallback-sec" },
            )

            val throwingResult = throwingUseCase()
            assertTrue(throwingResult.isSuccess)
            assertEquals(3, throwingResult.getOrNull()?.failedAttempts)
            assertEquals(3, throwingSettingsRepo.current.sessionFailedAttempts)
            assertEquals(1, throwingAlarmService.triggerCalls.size)
        }

    @Test
    fun `still persists event with AlarmStatus DISABLED when alarmEnabled is false`() = runTest {
        val settingsRepo = FakeSettingsRepository(
            initialSettings = SecuritySettings(
                protectionEnabled = true,
                attemptThreshold = 3,
                alarmEnabled = false,
                sessionFailedAttempts = 2,
                sessionStartedAt = 1_000L,
            ),
        )
        val intrusionRepo = FakeIntrusionRepository()
        val alarmService = FakeSecurityAlarmService()
        val useCase = HandleFailedAuthAttemptUseCase(
            settingsRepository = settingsRepo,
            intrusionRepository = intrusionRepo,
            adminController = FakeDeviceAdminController(failedAttempts = 3),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = alarmService,
            clock = FakeClock(6_000L),
            idGenerator = { "evt-disabled" },
        )

        val result = useCase()

        assertTrue(result.isSuccess)
        val event = result.getOrNull()
        assertEquals(AlarmStatus.DISABLED, event?.alarmStatus)
        assertEquals(AlarmStatus.DISABLED, intrusionRepo.storedEvents["evt-disabled"]?.alarmStatus)
        assertTrue(alarmService.triggerCalls.isEmpty())
        assertTrue(intrusionRepo.updateStatusCalls.isEmpty())
    }

    @Test
    fun `still persists event with AlarmStatus PERMISSION_DENIED when notification permission is missing`() =
        runTest {
            val settingsRepo = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    protectionEnabled = true,
                    attemptThreshold = 3,
                    alarmEnabled = true,
                    sessionFailedAttempts = 2,
                    sessionStartedAt = 1_000L,
                ),
            )
            val intrusionRepo = FakeIntrusionRepository()
            val alarmService = FakeSecurityAlarmService()
            val useCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = settingsRepo,
                intrusionRepository = intrusionRepo,
                adminController = FakeDeviceAdminController(failedAttempts = 3),
                notificationPermissionChecker = NotificationPermissionChecker { false },
                securityAlarmService = alarmService,
                clock = FakeClock(7_000L),
                idGenerator = { "evt-denied" },
            )

            val result = useCase()

            assertTrue(result.isSuccess)
            val event = result.getOrNull()
            assertEquals(AlarmStatus.PERMISSION_DENIED, event?.alarmStatus)
            assertEquals(AlarmStatus.PERMISSION_DENIED, intrusionRepo.storedEvents["evt-denied"]?.alarmStatus)
            assertTrue(alarmService.triggerCalls.isEmpty())
            assertTrue(intrusionRepo.updateStatusCalls.isEmpty())
        }

    @Test
    fun `still persists event with AlarmStatus FAILED when SecurityAlarmService fails`() = runTest {
        val failureResultRepo = FakeIntrusionRepository()
        val failureUseCase = HandleFailedAuthAttemptUseCase(
            settingsRepository = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    protectionEnabled = true,
                    attemptThreshold = 3,
                    alarmEnabled = true,
                    sessionFailedAttempts = 2,
                    sessionStartedAt = 1_000L,
                ),
            ),
            intrusionRepository = failureResultRepo,
            adminController = FakeDeviceAdminController(failedAttempts = 3),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = FakeSecurityAlarmService(
                triggerResult = Result.failure(DataError.PermissionDenied("android.permission.POST_NOTIFICATIONS")),
            ),
            clock = FakeClock(8_000L),
            idGenerator = { "evt-alarm-failure" },
        )

        val failureResult = failureUseCase()
        assertTrue(failureResult.isSuccess)
        assertEquals(AlarmStatus.FAILED, failureResult.getOrNull()?.alarmStatus)
        assertEquals(AlarmStatus.FAILED, failureResultRepo.storedEvents["evt-alarm-failure"]?.alarmStatus)
        assertTrue(failureResultRepo.updateStatusCalls.isEmpty())

        val throwingRepo = FakeIntrusionRepository()
        val throwingUseCase = HandleFailedAuthAttemptUseCase(
            settingsRepository = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    protectionEnabled = true,
                    attemptThreshold = 3,
                    alarmEnabled = true,
                    sessionFailedAttempts = 2,
                    sessionStartedAt = 1_000L,
                ),
            ),
            intrusionRepository = throwingRepo,
            adminController = FakeDeviceAdminController(failedAttempts = 3),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = FakeSecurityAlarmService(
                onTrigger = { throw SecurityException("Blocked") },
            ),
            clock = FakeClock(9_000L),
            idGenerator = { "evt-alarm-throws" },
        )

        val throwingResult = throwingUseCase()
        assertTrue(throwingResult.isSuccess)
        assertEquals(AlarmStatus.FAILED, throwingResult.getOrNull()?.alarmStatus)
        assertEquals(AlarmStatus.FAILED, throwingRepo.storedEvents["evt-alarm-throws"]?.alarmStatus)
        assertTrue(throwingRepo.updateStatusCalls.isEmpty())
    }

    @Test
    fun `continues persisting new event for attempts above threshold while preserving sessionStartedAt`() =
        runTest {
            val settingsRepo = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    protectionEnabled = true,
                    attemptThreshold = 3,
                    alarmEnabled = true,
                    sessionFailedAttempts = 3,
                    sessionStartedAt = 1_000L,
                ),
            )
            val intrusionRepo = FakeIntrusionRepository()
            val alarmService = FakeSecurityAlarmService()
            val useCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = settingsRepo,
                intrusionRepository = intrusionRepo,
                adminController = FakeDeviceAdminController(failedAttempts = 4),
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = alarmService,
                clock = FakeClock(4_500L),
                idGenerator = { "evt-above-threshold" },
            )

            val result = useCase()

            assertTrue(result.isSuccess)
            val event = result.getOrNull()
            assertEquals("evt-above-threshold", event?.id)
            assertEquals(4, event?.failedAttempts)
            assertEquals(AlarmStatus.TRIGGERED, event?.alarmStatus)
            assertEquals(4, settingsRepo.current.sessionFailedAttempts)
            assertEquals(1_000L, settingsRepo.current.sessionStartedAt)
            assertEquals(1, alarmService.triggerCalls.size)
        }

    @Test
    fun `propagates local error and rethrows CancellationException`() = runTest {
        val dbError = DataError.Local(message = "Room insert failed")
        val alarmService = FakeSecurityAlarmService()
        val failingInsertUseCase = HandleFailedAuthAttemptUseCase(
            settingsRepository = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    protectionEnabled = true,
                    attemptThreshold = 1,
                    alarmEnabled = true,
                ),
            ),
            intrusionRepository = FakeIntrusionRepository(
                insertResult = Result.failure(dbError),
            ),
            adminController = FakeDeviceAdminController(failedAttempts = 1),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = alarmService,
            clock = FakeClock(1_000L),
        )

        val failedResult = failingInsertUseCase()
        assertTrue(failedResult.isFailure)
        assertEquals(dbError, failedResult.exceptionOrNull())
        assertTrue(alarmService.triggerCalls.isEmpty())

        val cancellingUseCase = HandleFailedAuthAttemptUseCase(
            settingsRepository = FakeSettingsRepository(
                onGetCurrentSettings = { throw CancellationException("cancelled") },
            ),
            intrusionRepository = FakeIntrusionRepository(),
            adminController = FakeDeviceAdminController(),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = FakeSecurityAlarmService(),
            clock = FakeClock(1_000L),
        )

        var rethrown = false
        try {
            cancellingUseCase()
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
    }

    @Test
    fun `sets initial telegramStatus to PENDING and schedules alert only when telegramEnabled and credentials are non-blank`() =
        runTest {
            data class Scenario(
                val enabled: Boolean,
                val token: String?,
                val chatId: String?,
                val expectedStatus: TelegramAlertStatus,
                val shouldSchedule: Boolean,
            )
            val scenarios = listOf(
                Scenario(true, "123:ABC", "999", TelegramAlertStatus.PENDING, true),
                Scenario(true, "   ", "999", TelegramAlertStatus.NOT_CONFIGURED, false),
                Scenario(true, null, "999", TelegramAlertStatus.NOT_CONFIGURED, false),
                Scenario(true, "123:ABC", "  ", TelegramAlertStatus.NOT_CONFIGURED, false),
                Scenario(true, "123:ABC", null, TelegramAlertStatus.NOT_CONFIGURED, false),
                Scenario(false, "123:ABC", "999", TelegramAlertStatus.NOT_CONFIGURED, false),
            )

            scenarios.forEachIndexed { index, scenario ->
                val intrusionRepo = FakeIntrusionRepository()
                val scheduledIds = mutableListOf<String>()
                val useCase = HandleFailedAuthAttemptUseCase(
                    settingsRepository = FakeSettingsRepository(
                        initialSettings = SecuritySettings(
                            protectionEnabled = true,
                            attemptThreshold = 1,
                            alarmEnabled = false,
                            telegramEnabled = scenario.enabled,
                            telegramBotToken = scenario.token,
                            telegramChatId = scenario.chatId,
                        ),
                    ),
                    intrusionRepository = intrusionRepo,
                    adminController = FakeDeviceAdminController(failedAttempts = 1),
                    notificationPermissionChecker = NotificationPermissionChecker { true },
                    securityAlarmService = FakeSecurityAlarmService(),
                    clock = FakeClock(1_000L),
                    idGenerator = { "evt-telegram-$index" },
                    telegramAlertEnqueuer = TelegramAlertEnqueuer { scheduledIds.add(it) },
                )

                val result = useCase()

                assertTrue(result.isSuccess)
                assertEquals(scenario.expectedStatus, intrusionRepo.insertedEvents.single().telegramStatus)
                assertEquals(scenario.expectedStatus, result.getOrNull()?.telegramStatus)
                val expectedScheduled = if (scenario.shouldSchedule) listOf("evt-telegram-$index") else emptyList()
                assertEquals(expectedScheduled, scheduledIds)
            }
        }

    @Test
    fun `does not query location checker or service when locationEnabled is false`() = runTest {
        val locationPermissionChecker = FakeLocationPermissionChecker(anyPermission = true)
        val locationCaptureService = FakeLocationCaptureService(
            snapshot = LocationSnapshot(-6.2, 106.8, 10f, 1_000L, LocationSnapshot.SOURCE_FUSED_LAST_KNOWN),
        )
        val intrusionRepo = FakeIntrusionRepository()
        val useCase = HandleFailedAuthAttemptUseCase(
            settingsRepository = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    protectionEnabled = true,
                    attemptThreshold = 1,
                    locationEnabled = false,
                ),
            ),
            intrusionRepository = intrusionRepo,
            adminController = FakeDeviceAdminController(failedAttempts = 1),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = FakeSecurityAlarmService(),
            locationPermissionChecker = locationPermissionChecker,
            locationCaptureService = locationCaptureService,
            clock = FakeClock(2_000L),
            idGenerator = { "evt-loc-disabled" },
        )

        val result = useCase()

        assertTrue(result.isSuccess)
        assertEquals(0, locationPermissionChecker.anyChecks)
        assertEquals(0, locationCaptureService.calls)
        assertTrue(intrusionRepo.updateLocationCalls.isEmpty())
    }

    @Test
    fun `captures and persists location write-first while keeping alarm intact when locationEnabled is true`() =
        runTest {
            val operationLog = mutableListOf<String>()
            val intrusionRepo = FakeIntrusionRepository(operationLog = operationLog)
            val alarmService = FakeSecurityAlarmService(operationLog = operationLog)
            val snapshot = LocationSnapshot(
                latitude = -6.2088,
                longitude = 106.8456,
                accuracy = 15.0f,
                timestamp = 3_400L,
                source = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
            )
            val useCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = FakeSettingsRepository(
                    initialSettings = SecuritySettings(
                        protectionEnabled = true,
                        attemptThreshold = 1,
                        alarmEnabled = true,
                        locationEnabled = true,
                        telegramEnabled = true,
                        telegramBotToken = "123:ABC",
                        telegramChatId = "999",
                    ),
                    operationLog = operationLog,
                ),
                intrusionRepository = intrusionRepo,
                adminController = FakeDeviceAdminController(failedAttempts = 1),
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = alarmService,
                locationPermissionChecker = FakeLocationPermissionChecker(anyPermission = true),
                locationCaptureService = FakeLocationCaptureService(snapshot = snapshot),
                clock = FakeClock(3_500L),
                idGenerator = { "evt-loc-ok" },
            )

            val result = useCase()

            assertTrue(result.isSuccess)
            val event = result.getOrNull()
            assertNotNull(event)
            assertEquals(-6.2088, event?.latitude ?: 0.0, 0.0001)
            assertEquals(106.8456, event?.longitude ?: 0.0, 0.0001)
            assertEquals(15.0f, event?.locationAccuracy ?: 0f, 0.001f)
            assertEquals(3_400L, event?.locationTimestamp)
            assertEquals(LocationSnapshot.SOURCE_FUSED_LAST_KNOWN, event?.locationSource)
            assertEquals(AlarmStatus.TRIGGERED, event?.alarmStatus)
            assertEquals(TelegramAlertStatus.PENDING, event?.telegramStatus)

            val stored = intrusionRepo.storedEvents["evt-loc-ok"]
            assertEquals(-6.2088, stored?.latitude ?: 0.0, 0.0001)
            assertEquals(LocationSnapshot.SOURCE_FUSED_LAST_KNOWN, stored?.locationSource)
            assertEquals(AlarmStatus.TRIGGERED, stored?.alarmStatus)

            assertNull(intrusionRepo.insertedEvents.single().locationSource)
            assertTrue(
                operationLog.indexOf("insertEvent(evt-loc-ok, FAILED)") <
                    operationLog.indexOf("updateLocation(evt-loc-ok, Fused Last Known)"),
            )
            assertTrue(
                operationLog.indexOf("insertEvent(evt-loc-ok, FAILED)") <
                    operationLog.indexOf("triggerSecurityAlarm(evt-loc-ok, 1)"),
            )
        }

    @Test
    fun `persists Permission Denied source when location permission is missing while keeping alarm intact`() =
        runTest {
            val intrusionRepo = FakeIntrusionRepository()
            val alarmService = FakeSecurityAlarmService()
            val locationCaptureService = FakeLocationCaptureService(
                snapshot = LocationSnapshot(-6.2, 106.8, 10f, 1_000L, LocationSnapshot.SOURCE_FUSED_LAST_KNOWN),
            )
            val useCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = FakeSettingsRepository(
                    initialSettings = SecuritySettings(
                        protectionEnabled = true,
                        attemptThreshold = 1,
                        alarmEnabled = true,
                        locationEnabled = true,
                    ),
                ),
                intrusionRepository = intrusionRepo,
                adminController = FakeDeviceAdminController(failedAttempts = 1),
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = alarmService,
                locationPermissionChecker = FakeLocationPermissionChecker(anyPermission = false),
                locationCaptureService = locationCaptureService,
                clock = FakeClock(4_000L),
                idGenerator = { "evt-loc-denied" },
            )

            val result = useCase()

            assertTrue(result.isSuccess)
            val event = result.getOrNull()
            assertEquals(LocationSnapshot.SOURCE_PERMISSION_DENIED, event?.locationSource)
            assertNull(event?.latitude)
            assertNull(event?.longitude)
            assertNull(event?.locationAccuracy)
            assertNull(event?.locationTimestamp)
            assertEquals(AlarmStatus.TRIGGERED, event?.alarmStatus)
            assertEquals(0, locationCaptureService.calls)
            assertEquals(1, alarmService.triggerCalls.size)
            assertEquals(
                LocationSnapshot.SOURCE_PERMISSION_DENIED,
                intrusionRepo.storedEvents["evt-loc-denied"]?.locationSource,
            )
        }

    @Test
    fun `persists Unavailable source when location returns null times out or throws while keeping alarm intact`() =
        runTest {
            val nullServiceRepo = FakeIntrusionRepository()
            val nullServiceAlarm = FakeSecurityAlarmService()
            val nullUseCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = FakeSettingsRepository(
                    initialSettings = SecuritySettings(
                        protectionEnabled = true,
                        attemptThreshold = 1,
                        alarmEnabled = true,
                        locationEnabled = true,
                    ),
                ),
                intrusionRepository = nullServiceRepo,
                adminController = FakeDeviceAdminController(failedAttempts = 1),
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = nullServiceAlarm,
                locationPermissionChecker = FakeLocationPermissionChecker(anyPermission = true),
                locationCaptureService = FakeLocationCaptureService(snapshot = null),
                clock = FakeClock(5_000L),
                idGenerator = { "evt-loc-null" },
            )

            val nullResult = nullUseCase()
            assertTrue(nullResult.isSuccess)
            assertEquals(LocationSnapshot.SOURCE_UNAVAILABLE, nullResult.getOrNull()?.locationSource)
            assertEquals(AlarmStatus.TRIGGERED, nullResult.getOrNull()?.alarmStatus)
            assertEquals(1, nullServiceAlarm.triggerCalls.size)

            val timeoutRepo = FakeIntrusionRepository()
            val timeoutAlarm = FakeSecurityAlarmService()
            val timeoutUseCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = FakeSettingsRepository(
                    initialSettings = SecuritySettings(
                        protectionEnabled = true,
                        attemptThreshold = 1,
                        alarmEnabled = true,
                        locationEnabled = true,
                    ),
                ),
                intrusionRepository = timeoutRepo,
                adminController = FakeDeviceAdminController(failedAttempts = 1),
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = timeoutAlarm,
                locationPermissionChecker = FakeLocationPermissionChecker(anyPermission = true),
                locationCaptureService = FakeLocationCaptureService(
                    onCapture = {
                        delay(5_000L)
                        LocationSnapshot(-6.2, 106.8, 10f, 5_000L, LocationSnapshot.SOURCE_FUSED_LAST_KNOWN)
                    },
                ),
                clock = FakeClock(5_000L),
                idGenerator = { "evt-loc-timeout" },
            )

            val timeoutResult = timeoutUseCase()
            assertTrue(timeoutResult.isSuccess)
            assertEquals(LocationSnapshot.SOURCE_UNAVAILABLE, timeoutResult.getOrNull()?.locationSource)
            assertEquals(AlarmStatus.TRIGGERED, timeoutResult.getOrNull()?.alarmStatus)
            assertEquals(1, timeoutAlarm.triggerCalls.size)

            val throwingRepo = FakeIntrusionRepository()
            val throwingAlarm = FakeSecurityAlarmService()
            val throwingUseCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = FakeSettingsRepository(
                    initialSettings = SecuritySettings(
                        protectionEnabled = true,
                        attemptThreshold = 1,
                        alarmEnabled = true,
                        locationEnabled = true,
                    ),
                ),
                intrusionRepository = throwingRepo,
                adminController = FakeDeviceAdminController(failedAttempts = 1),
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = throwingAlarm,
                locationPermissionChecker = FakeLocationPermissionChecker(anyPermission = true),
                locationCaptureService = FakeLocationCaptureService(
                    onCapture = { throw SecurityException("Location revoked") },
                ),
                clock = FakeClock(5_000L),
                idGenerator = { "evt-loc-throws" },
            )

            val throwingResult = throwingUseCase()
            assertTrue(throwingResult.isSuccess)
            assertEquals(LocationSnapshot.SOURCE_UNAVAILABLE, throwingResult.getOrNull()?.locationSource)
            assertEquals(AlarmStatus.TRIGGERED, throwingResult.getOrNull()?.alarmStatus)
            assertEquals(1, throwingAlarm.triggerCalls.size)
        }

    @Test
    fun `still captures location when alarmEnabled is false`() = runTest {
        val intrusionRepo = FakeIntrusionRepository()
        val alarmService = FakeSecurityAlarmService()
        val snapshot = LocationSnapshot(-6.2, 106.8, 12f, 6_000L, "LocationManager (gps)")
        val useCase = HandleFailedAuthAttemptUseCase(
            settingsRepository = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    protectionEnabled = true,
                    attemptThreshold = 1,
                    alarmEnabled = false,
                    locationEnabled = true,
                ),
            ),
            intrusionRepository = intrusionRepo,
            adminController = FakeDeviceAdminController(failedAttempts = 1),
            notificationPermissionChecker = NotificationPermissionChecker { false },
            securityAlarmService = alarmService,
            locationPermissionChecker = FakeLocationPermissionChecker(anyPermission = true),
            locationCaptureService = FakeLocationCaptureService(snapshot = snapshot),
            clock = FakeClock(6_500L),
            idGenerator = { "evt-loc-no-alarm" },
        )

        val result = useCase()

        assertTrue(result.isSuccess)
        val event = result.getOrNull()
        assertEquals(AlarmStatus.DISABLED, event?.alarmStatus)
        assertEquals(-6.2, event?.latitude ?: 0.0, 0.0001)
        assertEquals("LocationManager (gps)", event?.locationSource)
        assertTrue(alarmService.triggerCalls.isEmpty())
    }

    @Test
    fun `keeps alarm intact when updateLocation fails and rethrows CancellationException from location`() =
        runTest {
            val failingUpdateRepo = FakeIntrusionRepository(
                updateLocationResult = Result.failure(DataError.Local(message = "updateLocation failed")),
            )
            val alarmService = FakeSecurityAlarmService()
            val snapshot = LocationSnapshot(-6.2, 106.8, 10f, 7_000L, LocationSnapshot.SOURCE_FUSED_LAST_KNOWN)
            val useCaseWithFailingUpdate = HandleFailedAuthAttemptUseCase(
                settingsRepository = FakeSettingsRepository(
                    initialSettings = SecuritySettings(
                        protectionEnabled = true,
                        attemptThreshold = 1,
                        alarmEnabled = true,
                        locationEnabled = true,
                    ),
                ),
                intrusionRepository = failingUpdateRepo,
                adminController = FakeDeviceAdminController(failedAttempts = 1),
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = alarmService,
                locationPermissionChecker = FakeLocationPermissionChecker(anyPermission = true),
                locationCaptureService = FakeLocationCaptureService(snapshot = snapshot),
                clock = FakeClock(7_000L),
                idGenerator = { "evt-loc-update-fail" },
            )

            val result = useCaseWithFailingUpdate()
            assertTrue(result.isSuccess)
            assertEquals(AlarmStatus.TRIGGERED, result.getOrNull()?.alarmStatus)
            assertNull(result.getOrNull()?.locationSource)
            assertEquals(1, alarmService.triggerCalls.size)

            val cancellingUseCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = FakeSettingsRepository(
                    initialSettings = SecuritySettings(
                        protectionEnabled = true,
                        attemptThreshold = 1,
                        alarmEnabled = false,
                        locationEnabled = true,
                    ),
                ),
                intrusionRepository = FakeIntrusionRepository(),
                adminController = FakeDeviceAdminController(failedAttempts = 1),
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = FakeSecurityAlarmService(),
                locationPermissionChecker = FakeLocationPermissionChecker(anyPermission = true),
                locationCaptureService = FakeLocationCaptureService(
                    onCapture = { throw CancellationException("location cancelled") },
                ),
                clock = FakeClock(7_500L),
            )

            var rethrown = false
            try {
                cancellingUseCase()
            } catch (_: CancellationException) {
                rethrown = true
            }
            assertTrue(rethrown)
        }

    @Test
    fun `bounds location capture timeout to 3000ms`() = runTest {
        val intrusionRepo = FakeIntrusionRepository()
        val alarmService = FakeSecurityAlarmService()
        val useCase = HandleFailedAuthAttemptUseCase(
            settingsRepository = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    protectionEnabled = true,
                    attemptThreshold = 1,
                    alarmEnabled = true,
                    locationEnabled = true,
                ),
            ),
            intrusionRepository = intrusionRepo,
            adminController = FakeDeviceAdminController(failedAttempts = 1),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = alarmService,
            locationPermissionChecker = FakeLocationPermissionChecker(anyPermission = true),
            locationCaptureService = FakeLocationCaptureService(
                onCapture = {
                    delay(3_100L)
                    LocationSnapshot(-6.2, 106.8, 10f, 5_000L, LocationSnapshot.SOURCE_FUSED_LAST_KNOWN)
                },
            ),
            clock = FakeClock(5_000L),
            idGenerator = { "evt-loc-1500" },
        )

        val result = useCase()

        assertTrue(result.isSuccess)
        assertEquals(LocationSnapshot.SOURCE_UNAVAILABLE, result.getOrNull()?.locationSource)
        assertEquals(AlarmStatus.TRIGGERED, result.getOrNull()?.alarmStatus)
    }

    @Test
    fun `does not invoke camera checker or capture service when cameraEnabled is false`() = runTest {
        val cameraChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = true)
        val cameraService = FakeFrontCameraCaptureService(
            result = CameraCaptureResult.Captured("/tmp/ignored.jpg", 123L),
        )
        val intrusionRepo = FakeIntrusionRepository()
        val useCase = HandleFailedAuthAttemptUseCase(
            settingsRepository = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    protectionEnabled = true,
                    attemptThreshold = 1,
                    cameraEnabled = false,
                ),
            ),
            intrusionRepository = intrusionRepo,
            adminController = FakeDeviceAdminController(failedAttempts = 1),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = FakeSecurityAlarmService(),
            cameraPermissionChecker = cameraChecker,
            frontCameraCaptureService = cameraService,
            clock = FakeClock(2_000L),
            idGenerator = { "evt-cam-disabled" },
        )

        val result = useCase()

        assertTrue(result.isSuccess)
        val event = result.getOrNull()
        assertEquals(PhotoStatus.NOT_ENABLED, event?.photoStatus)
        assertNull(event?.photoPath)
        assertEquals(0, cameraChecker.permissionChecks)
        assertEquals(0, cameraChecker.frontCameraChecks)
        assertEquals(0, cameraService.calls)
        assertTrue(intrusionRepo.updatePhotoCalls.isEmpty())
        assertTrue(intrusionRepo.insertedEvidenceFiles.isEmpty())
    }

    @Test
    fun `executes full pipeline in exact order when location camera alarm and telegram are enabled`() =
        runTest {
            val operationLog = mutableListOf<String>()
            val intrusionRepo = FakeIntrusionRepository(operationLog = operationLog)
            val alarmService = FakeSecurityAlarmService(operationLog = operationLog)
            val enqueuedAlerts = mutableListOf<String>()
            val snapshot = LocationSnapshot(
                latitude = -6.2088,
                longitude = 106.8456,
                accuracy = 12f,
                timestamp = 8_900L,
                source = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
            )
            val cameraService = FakeFrontCameraCaptureService(
                result = CameraCaptureResult.Captured(
                    filePath = "/data/user/0/com.xguard.app/files/evidence/photos/event_evt-full_9000.jpg",
                    fileSize = 4_096L,
                    mimeType = "image/jpeg",
                ),
                operationLog = operationLog,
            )
            val useCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = FakeSettingsRepository(
                    initialSettings = SecuritySettings(
                        protectionEnabled = true,
                        attemptThreshold = 1,
                        alarmEnabled = true,
                        locationEnabled = true,
                        cameraEnabled = true,
                        telegramEnabled = true,
                        telegramBotToken = "123:ABC",
                        telegramChatId = "999",
                    ),
                    operationLog = operationLog,
                ),
                intrusionRepository = intrusionRepo,
                adminController = FakeDeviceAdminController(failedAttempts = 1),
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = alarmService,
                locationPermissionChecker = FakeLocationPermissionChecker(anyPermission = true),
                locationCaptureService = FakeLocationCaptureService(snapshot = snapshot),
                cameraPermissionChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = true),
                frontCameraCaptureService = cameraService,
                telegramAlertEnqueuer = TelegramAlertEnqueuer { eventId ->
                    operationLog.add("enqueueTelegramAlert($eventId)")
                    enqueuedAlerts.add(eventId)
                },
                clock = FakeClock(9_000L),
                idGenerator = { "evt-full" },
            )

            val result = useCase()

            assertTrue(result.isSuccess)
            val event = result.getOrNull()
            assertNotNull(event)
            assertEquals(PhotoStatus.UNAVAILABLE, intrusionRepo.insertedEvents.single().photoStatus)
            assertEquals(TelegramAlertStatus.PENDING, intrusionRepo.insertedEvents.single().telegramStatus)
            assertEquals(
                "/data/user/0/com.xguard.app/files/evidence/photos/event_evt-full_9000.jpg",
                event?.photoPath,
            )
            assertEquals(PhotoStatus.CAPTURED, event?.photoStatus)
            assertEquals(AlarmStatus.TRIGGERED, event?.alarmStatus)
            assertEquals(TelegramAlertStatus.PENDING, event?.telegramStatus)
            assertEquals(listOf("evt-full"), enqueuedAlerts)

            val evidenceFile = intrusionRepo.insertedEvidenceFiles.single()
            assertTrue(evidenceFile.id.isNotBlank())
            assertEquals("evt-full", evidenceFile.eventId)
            assertEquals(
                "/data/user/0/com.xguard.app/files/evidence/photos/event_evt-full_9000.jpg",
                evidenceFile.filePath,
            )
            assertEquals("image/jpeg", evidenceFile.mimeType)
            assertEquals(4_096L, evidenceFile.fileSize)
            assertEquals(9_000L, evidenceFile.createdAt)

            assertEquals(
                listOf(
                    "recordSessionFailedAttempt(1, 9000)",
                    "insertEvent(evt-full, FAILED)",
                    "updateLocation(evt-full, Fused Last Known)",
                    "captureFrontPhoto(evt-full, 9000)",
                    "insertEvidenceFile(evt-full, 4096)",
                    "updatePhoto(evt-full, CAPTURED)",
                    "triggerSecurityAlarm(evt-full, 1)",
                    "updateAlarmStatus(evt-full, TRIGGERED)",
                    "enqueueTelegramAlert(evt-full)",
                ),
                operationLog,
            )
        }

    @Test
    fun `updates photo UNAVAILABLE without invoking capture when camera permission or front lens missing and still alerts`() =
        runTest {
            val cases = listOf(
                false to true,
                true to false,
            )
            cases.forEachIndexed { idx, (hasPermission, hasFrontCamera) ->
                val intrusionRepo = FakeIntrusionRepository()
                val alarmService = FakeSecurityAlarmService()
                val cameraService = FakeFrontCameraCaptureService(
                    result = CameraCaptureResult.Captured("/tmp/should_not_run.jpg", 10L),
                )
                val enqueuedAlerts = mutableListOf<String>()
                val useCase = HandleFailedAuthAttemptUseCase(
                    settingsRepository = FakeSettingsRepository(
                        initialSettings = SecuritySettings(
                            protectionEnabled = true,
                            attemptThreshold = 1,
                            alarmEnabled = true,
                            cameraEnabled = true,
                            telegramEnabled = true,
                            telegramBotToken = "123:ABC",
                            telegramChatId = "999",
                        ),
                    ),
                    intrusionRepository = intrusionRepo,
                    adminController = FakeDeviceAdminController(failedAttempts = 1),
                    notificationPermissionChecker = NotificationPermissionChecker { true },
                    securityAlarmService = alarmService,
                    cameraPermissionChecker = FakeCameraPermissionChecker(hasPermission, hasFrontCamera),
                    frontCameraCaptureService = cameraService,
                    telegramAlertEnqueuer = TelegramAlertEnqueuer { enqueuedAlerts.add(it) },
                    clock = FakeClock(10_000L),
                    idGenerator = { "evt-cam-precheck-$idx" },
                )

                val result = useCase()

                assertTrue(result.isSuccess)
                val event = result.getOrNull()
                assertEquals(PhotoStatus.UNAVAILABLE, event?.photoStatus)
                assertNull(event?.photoPath)
                assertEquals(0, cameraService.calls)
                assertTrue(intrusionRepo.insertedEvidenceFiles.isEmpty())
                assertEquals(AlarmStatus.TRIGGERED, event?.alarmStatus)
                assertEquals(listOf("evt-cam-precheck-$idx"), enqueuedAlerts)
            }
        }

    @Test
    fun `maps camera service outcomes PermissionDenied Unavailable Failed Timeout and Exception while still alarming and alerting`() =
        runTest {
            data class CameraOutcomeCase(
                val id: String,
                val capture: suspend (String, Long) -> CameraCaptureResult,
                val expectedPhotoStatus: PhotoStatus,
            )
            val cases = listOf(
                CameraOutcomeCase(
                    id = "evt-cam-denied",
                    capture = { _, _ -> CameraCaptureResult.PermissionDenied },
                    expectedPhotoStatus = PhotoStatus.UNAVAILABLE,
                ),
                CameraOutcomeCase(
                    id = "evt-cam-unavail",
                    capture = { _, _ -> CameraCaptureResult.Unavailable("Kamera sedang dipakai") },
                    expectedPhotoStatus = PhotoStatus.UNAVAILABLE,
                ),
                CameraOutcomeCase(
                    id = "evt-cam-failed",
                    capture = { _, _ -> CameraCaptureResult.Failed("Error") },
                    expectedPhotoStatus = PhotoStatus.FAILED,
                ),
                CameraOutcomeCase(
                    id = "evt-cam-timeout",
                    capture = { _, _ ->
                        delay(4_500L)
                        CameraCaptureResult.Captured("/tmp/late.jpg", 10L)
                    },
                    expectedPhotoStatus = PhotoStatus.FAILED,
                ),
                CameraOutcomeCase(
                    id = "evt-cam-throws",
                    capture = { _, _ -> throw IllegalStateException("CameraX crashed") },
                    expectedPhotoStatus = PhotoStatus.FAILED,
                ),
            )

            cases.forEach { testCase ->
                val intrusionRepo = FakeIntrusionRepository()
                val alarmService = FakeSecurityAlarmService()
                val enqueuedAlerts = mutableListOf<String>()
                val useCase = HandleFailedAuthAttemptUseCase(
                    settingsRepository = FakeSettingsRepository(
                        initialSettings = SecuritySettings(
                            protectionEnabled = true,
                            attemptThreshold = 1,
                            alarmEnabled = true,
                            cameraEnabled = true,
                            telegramEnabled = true,
                            telegramBotToken = "123:ABC",
                            telegramChatId = "999",
                        ),
                    ),
                    intrusionRepository = intrusionRepo,
                    adminController = FakeDeviceAdminController(failedAttempts = 1),
                    notificationPermissionChecker = NotificationPermissionChecker { true },
                    securityAlarmService = alarmService,
                    cameraPermissionChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = true),
                    frontCameraCaptureService = FakeFrontCameraCaptureService(onCapture = testCase.capture),
                    telegramAlertEnqueuer = TelegramAlertEnqueuer { enqueuedAlerts.add(it) },
                    clock = FakeClock(11_000L),
                    idGenerator = { testCase.id },
                )

                val result = useCase()

                assertTrue(result.isSuccess)
                val event = result.getOrNull()
                assertEquals(testCase.expectedPhotoStatus, event?.photoStatus)
                assertNull(event?.photoPath)
                assertEquals(testCase.expectedPhotoStatus, intrusionRepo.storedEvents[testCase.id]?.photoStatus)
                assertTrue(intrusionRepo.insertedEvidenceFiles.isEmpty())
                assertEquals(AlarmStatus.TRIGGERED, event?.alarmStatus)
                assertEquals(listOf(testCase.id), enqueuedAlerts)
            }
        }

    @Test
    fun `rethrows CancellationException from frontCameraCaptureService`() = runTest {
        val useCase = HandleFailedAuthAttemptUseCase(
            settingsRepository = FakeSettingsRepository(
                initialSettings = SecuritySettings(
                    protectionEnabled = true,
                    attemptThreshold = 1,
                    alarmEnabled = false,
                    cameraEnabled = true,
                ),
            ),
            intrusionRepository = FakeIntrusionRepository(),
            adminController = FakeDeviceAdminController(failedAttempts = 1),
            notificationPermissionChecker = NotificationPermissionChecker { true },
            securityAlarmService = FakeSecurityAlarmService(),
            cameraPermissionChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = true),
            frontCameraCaptureService = FakeFrontCameraCaptureService(
                onCapture = { _, _ -> throw CancellationException("camera cancelled") },
            ),
            clock = FakeClock(12_000L),
        )

        var rethrown = false
        try {
            useCase()
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
    }

    private class FakeClock(var now: Long) : Clock {
        override fun nowMillis(): Long = now
    }

    private class FakeSettingsRepository(
        initialSettings: SecuritySettings = SecuritySettings(),
        private val operationLog: MutableList<String>? = null,
        private val onGetCurrentSettings: (suspend () -> Result<SecuritySettings>)? = null,
    ) : SettingsRepository {
        var current: SecuritySettings = initialSettings
            private set
        val recordCalls = mutableListOf<Pair<Int, Long>>()
        private val state = MutableStateFlow(initialSettings)

        override val settings: Flow<SecuritySettings> = state

        override suspend fun getCurrentSettings(): Result<SecuritySettings> =
            onGetCurrentSettings?.invoke() ?: Result.success(current)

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

        override suspend fun recordSessionFailedAttempt(attemptCount: Int, timestamp: Long): Result<Unit> {
            operationLog?.add("recordSessionFailedAttempt($attemptCount, $timestamp)")
            recordCalls.add(attemptCount to timestamp)
            current = current.copy(
                sessionFailedAttempts = attemptCount,
                sessionStartedAt = current.sessionStartedAt ?: timestamp,
            )
            state.value = current
            return Result.success(Unit)
        }

        override suspend fun clearFailedSession(succeededAt: Long): Result<Unit> = Result.success(Unit)
        override suspend fun resetAll(): Result<Unit> = Result.success(Unit)
    }

    private class FakeIntrusionRepository(
        private val operationLog: MutableList<String>? = null,
        private val insertResult: Result<Unit> = Result.success(Unit),
        private val updateLocationResult: Result<Unit> = Result.success(Unit),
    ) : IntrusionRepository {
        val insertedEvents = mutableListOf<IntrusionEvent>()
        val updateStatusCalls = mutableListOf<Pair<String, AlarmStatus>>()
        val updateLocationCalls = mutableListOf<String>()
        val updatePhotoCalls = mutableListOf<Triple<String, String?, PhotoStatus>>()
        val insertedEvidenceFiles = mutableListOf<EvidenceFile>()
        val storedEvents = linkedMapOf<String, IntrusionEvent>()

        override fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>> =
            MutableStateFlow(emptyList())

        override fun observeEventCount(): Flow<Int> = MutableStateFlow(storedEvents.size)
        override fun observeLatestEvent(): Flow<IntrusionEvent?> = MutableStateFlow(null)
        override fun observeEventById(id: String): Flow<IntrusionEvent?> = MutableStateFlow(storedEvents[id])

        override suspend fun insertEvent(event: IntrusionEvent): Result<Unit> {
            operationLog?.add("insertEvent(${event.id}, ${event.alarmStatus})")
            if (insertResult.isFailure) {
                return insertResult
            }
            insertedEvents.add(event)
            storedEvents[event.id] = event
            return Result.success(Unit)
        }

        override suspend fun updateAlarmStatus(id: String, alarmStatus: AlarmStatus): Result<Unit> {
            operationLog?.add("updateAlarmStatus($id, $alarmStatus)")
            updateStatusCalls.add(id to alarmStatus)
            val existing = storedEvents[id]
            if (existing != null) {
                storedEvents[id] = existing.copy(alarmStatus = alarmStatus)
            }
            return Result.success(Unit)
        }

        override suspend fun updateLocation(
            id: String,
            latitude: Double?,
            longitude: Double?,
            accuracy: Float?,
            locationTimestamp: Long?,
            locationSource: String?,
        ): Result<Unit> {
            operationLog?.add("updateLocation($id, $locationSource)")
            updateLocationCalls.add(id)
            if (updateLocationResult.isFailure) {
                return updateLocationResult
            }
            val existing = storedEvents[id]
            if (existing != null) {
                storedEvents[id] = existing.copy(
                    latitude = latitude,
                    longitude = longitude,
                    locationAccuracy = accuracy,
                    locationTimestamp = locationTimestamp,
                    locationSource = locationSource,
                )
            }
            return Result.success(Unit)
        }

        override suspend fun updateTelegramStatus(id: String, status: TelegramAlertStatus): Result<Unit> {
            operationLog?.add("updateTelegramStatus($id, $status)")
            val existing = storedEvents[id]
            if (existing != null) {
                storedEvents[id] = existing.copy(telegramStatus = status)
            }
            return Result.success(Unit)
        }

        override suspend fun updatePhoto(
            id: String,
            photoPath: String?,
            photoStatus: PhotoStatus,
        ): Result<Unit> {
            operationLog?.add("updatePhoto($id, $photoStatus)")
            updatePhotoCalls.add(Triple(id, photoPath, photoStatus))
            val existing = storedEvents[id]
            if (existing != null) {
                storedEvents[id] = existing.copy(photoPath = photoPath, photoStatus = photoStatus)
            }
            return Result.success(Unit)
        }

        override suspend fun insertEvidenceFile(evidenceFile: EvidenceFile): Result<Unit> {
            operationLog?.add("insertEvidenceFile(${evidenceFile.eventId}, ${evidenceFile.fileSize})")
            insertedEvidenceFiles.add(evidenceFile)
            return Result.success(Unit)
        }

        override suspend fun markSessionEventsUnlocked(sinceTimestamp: Long, unlockedAt: Long): Result<Unit> =
            Result.success(Unit)

        override suspend fun getEvidenceFilesForEvent(eventId: String): Result<List<EvidenceFile>> =
            Result.success(emptyList())

        override suspend fun deleteEvent(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int> = Result.success(0)
        override suspend fun deleteAllEvents(): Result<Unit> = Result.success(Unit)
    }

    private class FakeDeviceAdminController(
        var failedAttempts: Int = 0,
        private val onGetFailedAttempts: (() -> Int)? = null,
    ) : DeviceAdminController {
        var failedAttemptsCalls = 0

        override fun isDeviceAdminSupported(): Boolean = true
        override fun isDeviceAdminActive(): Boolean = true
        override fun isLockScreenSecure(): Boolean = true

        override fun getCurrentFailedPasswordAttempts(): Int {
            failedAttemptsCalls++
            return onGetFailedAttempts?.invoke() ?: failedAttempts
        }

        override fun createActivateAdminIntent(explanation: CharSequence): Intent = Intent()
        override fun removeActiveAdmin(): Boolean = true
    }

    private class FakeSecurityAlarmService(
        private val triggerResult: Result<Unit> = Result.success(Unit),
        private val onTrigger: (() -> Result<Unit>)? = null,
        private val operationLog: MutableList<String>? = null,
    ) : SecurityAlarmService {
        val triggerCalls = mutableListOf<Triple<String, Int, SecuritySettings>>()

        override fun triggerSecurityAlarm(
            eventId: String,
            failedAttempts: Int,
            settings: SecuritySettings,
        ): Result<Unit> {
            operationLog?.add("triggerSecurityAlarm($eventId, $failedAttempts)")
            triggerCalls.add(Triple(eventId, failedAttempts, settings))
            return onTrigger?.invoke() ?: triggerResult
        }

        override fun triggerTestAlarm(settings: SecuritySettings): Result<Unit> = Result.success(Unit)
        override fun cancelAllAlarms() = Unit
    }

    private class FakeLocationPermissionChecker(
        private val anyPermission: Boolean,
        private val finePermission: Boolean = anyPermission,
    ) : LocationPermissionChecker {
        var anyChecks = 0

        override fun hasAnyLocationPermission(): Boolean {
            anyChecks++
            return anyPermission
        }

        override fun hasFineLocationPermission(): Boolean = finePermission
    }

    private class FakeLocationCaptureService(
        private val snapshot: LocationSnapshot? = null,
        private val onCapture: (suspend () -> LocationSnapshot?)? = null,
    ) : LocationCaptureService {
        var calls = 0

        override suspend fun getLastKnownLocation(): LocationSnapshot? {
            calls++
            return onCapture?.invoke() ?: snapshot
        }
    }

    private class FakeCameraPermissionChecker(
        private val hasPermission: Boolean,
        private val hasFrontCamera: Boolean,
    ) : CameraPermissionChecker {
        var permissionChecks = 0
        var frontCameraChecks = 0

        override fun hasCameraPermission(): Boolean {
            permissionChecks++
            return hasPermission
        }

        override fun hasFrontCamera(): Boolean {
            frontCameraChecks++
            return hasFrontCamera
        }
    }

    private class FakeFrontCameraCaptureService(
        private val result: CameraCaptureResult = CameraCaptureResult.Unavailable("No camera"),
        private val onCapture: (suspend (String, Long) -> CameraCaptureResult)? = null,
        private val operationLog: MutableList<String>? = null,
    ) : FrontCameraCaptureService {
        var calls = 0

        override suspend fun captureFrontPhoto(eventId: String, timestamp: Long): CameraCaptureResult {
            calls++
            operationLog?.add("captureFrontPhoto($eventId, $timestamp)")
            return onCapture?.invoke(eventId, timestamp) ?: result
        }
    }
}
