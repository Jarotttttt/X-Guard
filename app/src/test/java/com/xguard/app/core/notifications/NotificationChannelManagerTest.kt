package com.xguard.app.core.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xguard.app.domain.model.SecuritySettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NotificationChannelManagerTest {

    private lateinit var context: Context
    private lateinit var notificationManager: NotificationManager
    private lateinit var channelManager: NotificationChannelManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        notificationManager = context.getSystemService(NotificationManager::class.java)
        channelManager = NotificationChannelManager(context)
    }

    @Test
    fun `channelIdFor formats versioned channel identifier`() {
        assertEquals("xguard_security_alarm_v1", channelManager.channelIdFor(1))
        assertEquals("xguard_security_alarm_v7", channelManager.channelIdFor(7))
    }

    @Test
    fun `ensureChannel creates high-importance notification channel with private lockscreen visibility`() {
        val channelId = channelManager.ensureChannel(version = 1, soundUri = null)

        assertEquals("xguard_security_alarm_v1", channelId)
        val channel = notificationManager.getNotificationChannel("xguard_security_alarm_v1")
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertEquals(Notification.VISIBILITY_PRIVATE, channel.lockscreenVisibility)
        assertTrue(channel.shouldVibrate())
        assertEquals(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
            channel.sound,
        )
        assertEquals(AudioAttributes.USAGE_NOTIFICATION, channel.audioAttributes.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_SONIFICATION, channel.audioAttributes.contentType)
    }

    @Test
    fun `ensureChannel sets null channel sound when silent URI is selected`() {
        val channelId = channelManager.ensureChannel(
            version = 4,
            soundUri = SecuritySettings.SILENT_SOUND_URI,
        )

        assertEquals("xguard_security_alarm_v4", channelId)
        val channel = notificationManager.getNotificationChannel("xguard_security_alarm_v4")
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertNull(channel.sound)
        assertNull(channel.audioAttributes)
    }

    @Test
    fun `ensureChannel with new version and deletePreviousChannels creates v2 and removes v1`() {
        channelManager.ensureChannel(version = 1, soundUri = null)

        val customSound = "content://settings/system/notification_sound"
        val channelIdV2 = channelManager.ensureChannel(version = 2, soundUri = customSound)
        channelManager.deletePreviousChannels(currentVersion = 2)

        assertEquals("xguard_security_alarm_v2", channelIdV2)
        val channelV2 = notificationManager.getNotificationChannel("xguard_security_alarm_v2")
        assertNotNull(channelV2)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channelV2.importance)
        assertEquals(customSound, channelV2.sound?.toString())
        assertNull(notificationManager.getNotificationChannel("xguard_security_alarm_v1"))
    }

    @Test
    fun `deletePreviousChannels removes older alarm versions while keeping unrelated channels`() {
        val unrelatedChannel = NotificationChannel(
            "unrelated_status_channel",
            "Status",
            NotificationManager.IMPORTANCE_LOW,
        )
        notificationManager.createNotificationChannel(unrelatedChannel)
        channelManager.ensureChannel(version = 1, soundUri = null)
        channelManager.ensureChannel(version = 2, soundUri = null)
        channelManager.ensureChannel(version = 3, soundUri = null)

        channelManager.deletePreviousChannels(currentVersion = 3)

        assertNull(notificationManager.getNotificationChannel("xguard_security_alarm_v1"))
        assertNull(notificationManager.getNotificationChannel("xguard_security_alarm_v2"))
        assertNotNull(notificationManager.getNotificationChannel("xguard_security_alarm_v3"))
        assertNotNull(notificationManager.getNotificationChannel("unrelated_status_channel"))
    }
}
