package com.xguard.app.service.alarm

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xguard.app.core.common.DataError
import com.xguard.app.core.notifications.NotificationChannelManager
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.SecuritySettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AndroidSecurityAlarmServiceTest {

    private lateinit var app: Application
    private lateinit var notificationManager: NotificationManager
    private lateinit var channelManager: NotificationChannelManager
    private lateinit var alarmService: AndroidSecurityAlarmService

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        notificationManager = app.getSystemService(NotificationManager::class.java)
        channelManager = NotificationChannelManager(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(notificationManager).setNotificationsEnabled(true)
        alarmService = AndroidSecurityAlarmService(
            context = app,
            channelManager = channelManager,
        )
    }

    @Test
    fun `triggerSecurityAlarm posts private notification on versioned channel with MainActivity deep-link`() {
        val settings = SecuritySettings(
            alarmChannelVersion = 2,
            alarmSoundUri = "content://settings/system/notification_sound",
        )

        val result = alarmService.triggerSecurityAlarm(
            eventId = "evt-123",
            failedAttempts = 4,
            settings = settings,
        )

        assertTrue(result.isSuccess)
        assertNotNull(notificationManager.getNotificationChannel("xguard_security_alarm_v2"))

        val posted = shadowOf(notificationManager).allNotifications
        assertEquals(1, posted.size)
        val notification = posted.single()
        assertEquals("xguard_security_alarm_v2", notification.channelId)
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertNotNull(notification.publicVersion)
        assertEquals(
            "Peringatan Keamanan X-Guard",
            notification.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )
        val body = notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertTrue(body.contains("4 percobaan autentikasi gagal"))

        val contentIntent = notification.contentIntent
        assertNotNull(contentIntent)
        val savedIntent = shadowOf(contentIntent).savedIntent
        assertEquals(
            ComponentName(app, "com.xguard.app.MainActivity"),
            savedIntent.component,
        )
        assertEquals("evt-123", savedIntent.getStringExtra(SecurityAlarmService.EXTRA_EVENT_ID))
        val expectedFlags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        assertEquals(expectedFlags, savedIntent.flags and expectedFlags)
    }

    @Test
    fun `triggerTestAlarm posts notification with id 9001 and Indonesian test title`() {
        val result = alarmService.triggerTestAlarm(SecuritySettings(alarmChannelVersion = 1))

        assertTrue(result.isSuccess)
        val notification = shadowOf(notificationManager)
            .getNotification(SecurityAlarmService.TEST_ALARM_NOTIFICATION_ID)
        assertNotNull(notification)
        assertEquals(9001, SecurityAlarmService.TEST_ALARM_NOTIFICATION_ID)
        assertEquals(
            "Uji Alarm Keamanan X-Guard",
            notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertEquals(
            "Peringatan Keamanan X-Guard",
            notification.publicVersion?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )
    }

    @Test
    fun `triggerSecurityAlarm and triggerTestAlarm return PermissionDenied when denied or SecurityException thrown`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val deniedSecurityResult = alarmService.triggerSecurityAlarm(
            eventId = "evt-1",
            failedAttempts = 3,
            settings = SecuritySettings(),
        )
        assertTrue(deniedSecurityResult.isFailure)
        assertTrue(deniedSecurityResult.exceptionOrNull() is DataError.PermissionDenied)

        val deniedTestResult = alarmService.triggerTestAlarm(SecuritySettings())
        assertTrue(deniedTestResult.isFailure)
        assertTrue(deniedTestResult.exceptionOrNull() is DataError.PermissionDenied)

        val throwingService = AndroidSecurityAlarmService(
            context = app,
            channelManager = channelManager,
            permissionChecker = NotificationPermissionChecker { true },
            notificationPoster = { _, _ -> throw SecurityException("Blocked by system") },
        )
        val exceptionResult = throwingService.triggerSecurityAlarm(
            eventId = "evt-2",
            failedAttempts = 3,
            settings = SecuritySettings(),
        )
        assertTrue(exceptionResult.isFailure)
        assertTrue(exceptionResult.exceptionOrNull() is DataError.PermissionDenied)
    }

    @Test
    fun `cancelAllAlarms removes active security and test notifications`() {
        alarmService.triggerSecurityAlarm("evt-1", 3, SecuritySettings()).getOrThrow()
        alarmService.triggerTestAlarm(SecuritySettings()).getOrThrow()
        assertEquals(2, shadowOf(notificationManager).allNotifications.size)

        alarmService.cancelAllAlarms()

        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
    }
}
