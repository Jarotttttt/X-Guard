package com.xguard.app.service.admin

import android.Manifest
import android.app.Application
import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Process
import com.xguard.app.R
import org.xmlpull.v1.XmlPullParser
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xguard.app.core.common.Clock
import com.xguard.app.core.common.DispatchersProvider
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.HandleFailedAuthAttemptUseCase
import com.xguard.app.domain.usecase.HandleSucceededAuthUseCase
import com.xguard.app.service.alarm.SecurityAlarmService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = XGuardDeviceAdminReceiverTest.TestContainerApplication::class)
class XGuardDeviceAdminReceiverTest {

    private lateinit var app: TestContainerApplication
    private lateinit var receiver: XGuardDeviceAdminReceiver

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.resetTestHarness()
        receiver = XGuardDeviceAdminReceiver()
    }

    @After
    fun tearDown() {
        app.disposeTestHarness()
    }

    @Test
    fun `onPasswordFailed runs HandleFailedAuthAttemptUseCase via goAsync and finishes PendingResult`() {
        app.settingsRepo.current = SecuritySettings(
            protectionEnabled = true,
            attemptThreshold = 1,
            alarmEnabled = true,
        )
        app.adminController.failedAttempts = 1
        val intent = Intent(DeviceAdminReceiver.ACTION_PASSWORD_FAILED).apply {
            @Suppress("DEPRECATION")
            putExtra(Intent.EXTRA_USER, Process.myUserHandle())
        }

        dispatchViaBroadcast(receiver, intent)

        assertTrue(shadowOf(receiver).wentAsync())
        val pendingResult = shadowOf(receiver).originalPendingResult
        assertNotNull(pendingResult)
        assertFalse(shadowOf(pendingResult).future.isDone)

        app.testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(shadowOf(pendingResult).future.isDone)
        assertEquals(1, app.intrusionRepo.insertedEvents.size)
        assertEquals(AlarmStatus.TRIGGERED, app.intrusionRepo.storedEvents.values.single().alarmStatus)
        assertEquals(1, app.alarmService.triggerCalls.size)
    }

    @Test
    fun `onPasswordSucceeded runs HandleSucceededAuthUseCase via goAsync and finishes PendingResult`() {
        app.settingsRepo.current = SecuritySettings(
            protectionEnabled = true,
            sessionFailedAttempts = 2,
            sessionStartedAt = 1_000L,
        )
        val intent = Intent(DeviceAdminReceiver.ACTION_PASSWORD_SUCCEEDED)

        dispatchViaBroadcast(receiver, intent)

        assertTrue(shadowOf(receiver).wentAsync())
        val pendingResult = shadowOf(receiver).originalPendingResult
        assertNotNull(pendingResult)
        assertFalse(shadowOf(pendingResult).future.isDone)

        app.testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(shadowOf(pendingResult).future.isDone)
        assertEquals(listOf(1_000L to 10_000L), app.intrusionRepo.markUnlockedCalls)
        assertEquals(0, app.settingsRepo.current.sessionFailedAttempts)
        assertEquals(10_000L, app.settingsRepo.current.lastAuthSuccessAt)
    }

    @Test
    fun `direct 3-arg UserHandle callbacks also delegate and complete cleanly`() {
        app.settingsRepo.current = SecuritySettings(
            protectionEnabled = true,
            attemptThreshold = 1,
            alarmEnabled = true,
        )
        app.adminController.failedAttempts = 1

        receiver.onPasswordFailed(
            app,
            Intent(DeviceAdminReceiver.ACTION_PASSWORD_FAILED),
            Process.myUserHandle(),
        )
        app.testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, app.intrusionRepo.insertedEvents.size)

        receiver.onPasswordSucceeded(
            app,
            Intent(DeviceAdminReceiver.ACTION_PASSWORD_SUCCEEDED),
            Process.myUserHandle(),
        )
        app.testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(0, app.settingsRepo.current.sessionFailedAttempts)
        assertEquals(1, app.intrusionRepo.markUnlockedCalls.size)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `onPasswordFailed and onPasswordSucceeded enforce timeouts and always finish PendingResult`() {
        app.settingsRepo.delayMillis = 15_000L
        app.settingsRepo.current = SecuritySettings(
            protectionEnabled = true,
            attemptThreshold = 1,
        )

        val failReceiver = XGuardDeviceAdminReceiver()
        dispatchViaBroadcast(failReceiver, Intent(DeviceAdminReceiver.ACTION_PASSWORD_FAILED))
        val failPending = shadowOf(failReceiver).originalPendingResult
        assertNotNull(failPending)
        app.testDispatcher.scheduler.advanceTimeBy(8_999L)
        app.testDispatcher.scheduler.runCurrent()
        assertFalse(shadowOf(failPending).future.isDone)

        app.testDispatcher.scheduler.advanceTimeBy(1L)
        app.testDispatcher.scheduler.runCurrent()
        assertTrue(shadowOf(failPending).future.isDone)

        val successReceiver = XGuardDeviceAdminReceiver()
        dispatchViaBroadcast(successReceiver, Intent(DeviceAdminReceiver.ACTION_PASSWORD_SUCCEEDED))
        val successPending = shadowOf(successReceiver).originalPendingResult
        assertNotNull(successPending)
        app.testDispatcher.scheduler.advanceTimeBy(4_999L)
        app.testDispatcher.scheduler.runCurrent()
        assertFalse(shadowOf(successPending).future.isDone)

        app.testDispatcher.scheduler.advanceTimeBy(1L)
        app.testDispatcher.scheduler.runCurrent()
        assertTrue(shadowOf(successPending).future.isDone)
    }

    @Test
    fun `onPasswordFailed still finishes PendingResult when use case throws unexpected error`() {
        app.settingsRepo.throwError = IllegalStateException("Unexpected failure")

        dispatchViaBroadcast(receiver, Intent(DeviceAdminReceiver.ACTION_PASSWORD_FAILED))
        val pendingResult = shadowOf(receiver).originalPendingResult
        assertNotNull(pendingResult)
        app.testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(shadowOf(pendingResult).future.isDone)
    }

    @Test
    fun `serializes concurrent onPasswordFailed and immediate onPasswordSucceeded so unlocked timestamp and session reset stay consistent`() {
        app.settingsRepo.current = SecuritySettings(
            protectionEnabled = true,
            attemptThreshold = 1,
            alarmEnabled = true,
        )
        app.adminController.failedAttempts = 1
        app.intrusionRepo.insertDelayMillis = 200L

        val failReceiver = XGuardDeviceAdminReceiver()
        val successReceiver = XGuardDeviceAdminReceiver()
        dispatchViaBroadcast(failReceiver, Intent(DeviceAdminReceiver.ACTION_PASSWORD_FAILED))
        dispatchViaBroadcast(successReceiver, Intent(DeviceAdminReceiver.ACTION_PASSWORD_SUCCEEDED))

        val failPending = shadowOf(failReceiver).originalPendingResult
        val successPending = shadowOf(successReceiver).originalPendingResult
        assertNotNull(failPending)
        assertNotNull(successPending)

        app.testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(shadowOf(failPending).future.isDone)
        assertTrue(shadowOf(successPending).future.isDone)
        assertEquals(0, app.settingsRepo.current.sessionFailedAttempts)
        assertEquals(null, app.settingsRepo.current.sessionStartedAt)
        val persistedEvent = app.intrusionRepo.storedEvents.values.single()
        assertNotNull(persistedEvent.unlockedAfterTimestamp)
        assertEquals(AlarmStatus.TRIGGERED, persistedEvent.alarmStatus)
    }

    @Test
    fun `serializes concurrent onPasswordFailed broadcasts on dpmCount 0 fallback without losing increments`() {
        app.settingsRepo.current = SecuritySettings(
            protectionEnabled = true,
            attemptThreshold = 3,
            sessionFailedAttempts = 0,
        )
        app.adminController.failedAttempts = 0
        app.settingsRepo.recordDelayMillis = 100L

        val firstReceiver = XGuardDeviceAdminReceiver()
        val secondReceiver = XGuardDeviceAdminReceiver()
        dispatchViaBroadcast(firstReceiver, Intent(DeviceAdminReceiver.ACTION_PASSWORD_FAILED))
        dispatchViaBroadcast(secondReceiver, Intent(DeviceAdminReceiver.ACTION_PASSWORD_FAILED))

        val firstPending = shadowOf(firstReceiver).originalPendingResult
        val secondPending = shadowOf(secondReceiver).originalPendingResult
        assertNotNull(firstPending)
        assertNotNull(secondPending)

        app.testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(shadowOf(firstPending).future.isDone)
        assertTrue(shadowOf(secondPending).future.isDone)
        assertEquals(listOf(1, 2), app.settingsRepo.recordedAttemptCounts)
        assertEquals(2, app.settingsRepo.current.sessionFailedAttempts)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `queued waiter waiting on mutex still honors its PendingResult timeout`() {
        app.settingsRepo.delayMillis = 15_000L
        app.settingsRepo.current = SecuritySettings(
            protectionEnabled = true,
            attemptThreshold = 1,
        )

        val failReceiver = XGuardDeviceAdminReceiver()
        val successReceiver = XGuardDeviceAdminReceiver()
        dispatchViaBroadcast(failReceiver, Intent(DeviceAdminReceiver.ACTION_PASSWORD_FAILED))
        dispatchViaBroadcast(successReceiver, Intent(DeviceAdminReceiver.ACTION_PASSWORD_SUCCEEDED))

        val failPending = shadowOf(failReceiver).originalPendingResult
        val successPending = shadowOf(successReceiver).originalPendingResult
        assertNotNull(failPending)
        assertNotNull(successPending)

        app.testDispatcher.scheduler.advanceTimeBy(4_999L)
        app.testDispatcher.scheduler.runCurrent()
        assertFalse(shadowOf(successPending).future.isDone)
        assertFalse(shadowOf(failPending).future.isDone)

        app.testDispatcher.scheduler.advanceTimeBy(1L)
        app.testDispatcher.scheduler.runCurrent()
        assertTrue(shadowOf(successPending).future.isDone)
        assertFalse(shadowOf(failPending).future.isDone)

        app.testDispatcher.scheduler.advanceTimeBy(3_999L)
        app.testDispatcher.scheduler.runCurrent()
        assertFalse(shadowOf(failPending).future.isDone)

        app.testDispatcher.scheduler.advanceTimeBy(1L)
        app.testDispatcher.scheduler.runCurrent()
        assertTrue(shadowOf(failPending).future.isDone)
    }

    @Test
    fun `returns cleanly without goAsync when applicationContext is not XGuardContainerProvider`() {
        val plainApp = Application()
        val nonProviderContext = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = plainApp
        }

        receiver.onReceive(
            nonProviderContext,
            Intent(DeviceAdminReceiver.ACTION_PASSWORD_FAILED),
        )

        assertFalse(shadowOf(receiver).wentAsync())
    }

    @Test
    fun `onDisabled preserves protectionEnabled in settings`() {
        app.settingsRepo.current = SecuritySettings(protectionEnabled = true)

        receiver.onReceive(
            app,
            Intent(DeviceAdminReceiver.ACTION_DEVICE_ADMIN_DISABLED),
        )
        app.testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(app.settingsRepo.current.protectionEnabled)
        assertFalse(shadowOf(receiver).wentAsync())
    }

    @Test
    fun `manifest registers XGuardDeviceAdminReceiver with BIND_DEVICE_ADMIN and watch-login only`() {
        val componentName = ComponentName(app, XGuardDeviceAdminReceiver::class.java)
        val receiverInfo = app.packageManager.getReceiverInfo(
            componentName,
            PackageManager.GET_META_DATA,
        )

        assertEquals(Manifest.permission.BIND_DEVICE_ADMIN, receiverInfo.permission)
        assertTrue(receiverInfo.exported)
        assertFalse(receiverInfo.directBootAware)
        assertNotNull(receiverInfo.metaData)
        assertTrue(receiverInfo.metaData.containsKey(DeviceAdminReceiver.DEVICE_ADMIN_META_DATA))

        val resolveInfos = app.packageManager.queryBroadcastReceivers(
            Intent(DeviceAdminReceiver.ACTION_DEVICE_ADMIN_ENABLED),
            PackageManager.GET_RESOLVED_FILTER,
        )
        assertTrue(
            resolveInfos.any {
                it.activityInfo.name == XGuardDeviceAdminReceiver::class.java.name
            },
        )

        val policyTags = mutableListOf<String>()
        app.resources.getXml(R.xml.device_admin_policies).use { parser ->
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG && parser.name !in setOf("device-admin", "uses-policies")) {
                    policyTags.add(parser.name)
                }
                eventType = parser.next()
            }
        }
        assertEquals(listOf("watch-login"), policyTags)
    }

    private fun dispatchViaBroadcast(targetReceiver: XGuardDeviceAdminReceiver, intent: Intent) {
        val filter = IntentFilter(intent.action)
        ContextCompat.registerReceiver(app, targetReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        try {
            app.sendBroadcast(intent)
            ShadowLooper.idleMainLooper()
        } finally {
            app.unregisterReceiver(targetReceiver)
        }
    }

    class TestContainerApplication : Application(), XGuardContainerProvider {
        lateinit var testDispatcher: TestDispatcher
            private set
        override lateinit var applicationScope: CoroutineScope
            private set
        override lateinit var dispatchers: DispatchersProvider
            private set
        lateinit var settingsRepo: StubSettingsRepository
            private set
        lateinit var intrusionRepo: StubIntrusionRepository
            private set
        lateinit var adminController: StubDeviceAdminController
            private set
        lateinit var alarmService: StubSecurityAlarmService
            private set
        override lateinit var handleFailedAuthAttemptUseCase: HandleFailedAuthAttemptUseCase
            private set
        override lateinit var handleSucceededAuthUseCase: HandleSucceededAuthUseCase
            private set

        fun resetTestHarness() {
            testDispatcher = StandardTestDispatcher()
            applicationScope = CoroutineScope(SupervisorJob() + testDispatcher)
            dispatchers = object : DispatchersProvider {
                override val io: CoroutineDispatcher get() = testDispatcher
                override val default: CoroutineDispatcher get() = testDispatcher
                override val main: CoroutineDispatcher get() = testDispatcher
            }
            settingsRepo = StubSettingsRepository()
            intrusionRepo = StubIntrusionRepository()
            adminController = StubDeviceAdminController()
            alarmService = StubSecurityAlarmService()
            val clock = object : Clock {
                override fun nowMillis(): Long = 10_000L
            }
            handleFailedAuthAttemptUseCase = HandleFailedAuthAttemptUseCase(
                settingsRepository = settingsRepo,
                intrusionRepository = intrusionRepo,
                adminController = adminController,
                notificationPermissionChecker = NotificationPermissionChecker { true },
                securityAlarmService = alarmService,
                clock = clock,
            )
            handleSucceededAuthUseCase = HandleSucceededAuthUseCase(
                settingsRepository = settingsRepo,
                intrusionRepository = intrusionRepo,
                clock = clock,
            )
        }

        fun disposeTestHarness() {
            if (::applicationScope.isInitialized) {
                applicationScope.cancel()
            }
        }
    }

    class StubSettingsRepository : SettingsRepository {
        var current: SecuritySettings = SecuritySettings()
        var delayMillis: Long = 0L
        var recordDelayMillis: Long = 0L
        var throwError: Throwable? = null
        val recordedAttemptCounts = mutableListOf<Int>()
        private val state = MutableStateFlow(current)

        override val settings: Flow<SecuritySettings> = state

        override suspend fun getCurrentSettings(): Result<SecuritySettings> {
            throwError?.let { throw it }
            if (delayMillis > 0L) {
                delay(delayMillis)
            }
            return Result.success(current)
        }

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
            if (recordDelayMillis > 0L) {
                delay(recordDelayMillis)
            }
            recordedAttemptCounts.add(attemptCount)
            current = current.copy(
                sessionFailedAttempts = attemptCount,
                sessionStartedAt = current.sessionStartedAt ?: timestamp,
            )
            state.value = current
            return Result.success(Unit)
        }

        override suspend fun clearFailedSession(succeededAt: Long): Result<Unit> {
            current = current.copy(
                sessionFailedAttempts = 0,
                sessionStartedAt = null,
                lastAuthSuccessAt = succeededAt,
            )
            state.value = current
            return Result.success(Unit)
        }

        override suspend fun resetAll(): Result<Unit> = Result.success(Unit)
    }

    class StubIntrusionRepository : IntrusionRepository {
        var insertDelayMillis: Long = 0L
        val insertedEvents = mutableListOf<IntrusionEvent>()
        val storedEvents = linkedMapOf<String, IntrusionEvent>()
        val markUnlockedCalls = mutableListOf<Pair<Long, Long>>()

        override fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>> =
            MutableStateFlow(emptyList())

        override fun observeEventCount(): Flow<Int> = MutableStateFlow(storedEvents.size)
        override fun observeLatestEvent(): Flow<IntrusionEvent?> = MutableStateFlow(null)
        override fun observeEventById(id: String): Flow<IntrusionEvent?> = MutableStateFlow(storedEvents[id])

        override suspend fun insertEvent(event: IntrusionEvent): Result<Unit> {
            if (insertDelayMillis > 0L) {
                delay(insertDelayMillis)
            }
            insertedEvents.add(event)
            storedEvents[event.id] = event
            return Result.success(Unit)
        }

        override suspend fun updateAlarmStatus(id: String, alarmStatus: AlarmStatus): Result<Unit> {
            storedEvents[id]?.let { existing ->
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
            storedEvents[id]?.let { existing ->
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

        override suspend fun updateTelegramStatus(
            id: String,
            status: com.xguard.app.domain.model.TelegramAlertStatus,
        ): Result<Unit> {
            storedEvents[id]?.let { existing ->
                storedEvents[id] = existing.copy(telegramStatus = status)
            }
            return Result.success(Unit)
        }

        override suspend fun updatePhoto(
            id: String,
            photoPath: String?,
            photoStatus: PhotoStatus,
        ): Result<Unit> {
            storedEvents[id]?.let { existing ->
                storedEvents[id] = existing.copy(photoPath = photoPath, photoStatus = photoStatus)
            }
            return Result.success(Unit)
        }

        override suspend fun insertEvidenceFile(evidenceFile: EvidenceFile): Result<Unit> =
            Result.success(Unit)

        override suspend fun markSessionEventsUnlocked(sinceTimestamp: Long, unlockedAt: Long): Result<Unit> {
            markUnlockedCalls.add(sinceTimestamp to unlockedAt)
            storedEvents.entries.forEach { (id, event) ->
                if (event.timestamp >= sinceTimestamp && event.unlockedAfterTimestamp == null) {
                    storedEvents[id] = event.copy(unlockedAfterTimestamp = unlockedAt)
                }
            }
            return Result.success(Unit)
        }

        override suspend fun getEvidenceFilesForEvent(eventId: String): Result<List<EvidenceFile>> =
            Result.success(emptyList())

        override suspend fun deleteEvent(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int> = Result.success(0)
        override suspend fun deleteAllEvents(): Result<Unit> = Result.success(Unit)
    }

    class StubDeviceAdminController : DeviceAdminController {
        var failedAttempts: Int = 0
        override fun isDeviceAdminSupported(): Boolean = true
        override fun isDeviceAdminActive(): Boolean = true
        override fun isLockScreenSecure(): Boolean = true
        override fun getCurrentFailedPasswordAttempts(): Int = failedAttempts
        override fun createActivateAdminIntent(explanation: CharSequence): Intent = Intent()
        override fun removeActiveAdmin(): Boolean = true
    }

    class StubSecurityAlarmService : SecurityAlarmService {
        val triggerCalls = mutableListOf<Triple<String, Int, SecuritySettings>>()
        override fun triggerSecurityAlarm(
            eventId: String,
            failedAttempts: Int,
            settings: SecuritySettings,
        ): Result<Unit> {
            triggerCalls.add(Triple(eventId, failedAttempts, settings))
            return Result.success(Unit)
        }

        override fun triggerTestAlarm(settings: SecuritySettings): Result<Unit> = Result.success(Unit)
        override fun cancelAllAlarms() = Unit
    }
}
