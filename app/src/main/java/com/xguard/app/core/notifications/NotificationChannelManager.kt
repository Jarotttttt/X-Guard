package com.xguard.app.core.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.net.toUri
import com.xguard.app.R
import com.xguard.app.domain.model.SecuritySettings

class NotificationChannelManager(
    context: Context,
) {
    private val appContext: Context = context.applicationContext ?: context

    private val notificationManager: NotificationManager?
        get() = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    fun channelIdFor(version: Int): String = "$CHANNEL_ID_PREFIX$version"

    fun ensureChannel(version: Int, soundUri: String?): String {
        val channelId = channelIdFor(version)
        val manager = notificationManager ?: return channelId

        val channel = NotificationChannel(
            channelId,
            appContext.getString(R.string.notification_channel_alarm_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = appContext.getString(R.string.notification_channel_alarm_description)
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            if (soundUri == SecuritySettings.SILENT_SOUND_URI) {
                setSound(null, null)
            } else {
                val resolvedSound = soundUri
                    ?.takeIf { it.isNotBlank() }
                    ?.toUri()
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                setSound(resolvedSound, audioAttributes)
            }
        }
        manager.createNotificationChannel(channel)
        return channelId
    }

    fun deletePreviousChannels(currentVersion: Int) {
        val manager = notificationManager ?: return
        manager.notificationChannels
            .orEmpty()
            .forEach { channel ->
                val id = channel.id
                if (id.startsWith(CHANNEL_ID_PREFIX)) {
                    val version = id.removePrefix(CHANNEL_ID_PREFIX).toIntOrNull()
                    if (version != null && version < currentVersion) {
                        manager.deleteNotificationChannel(id)
                    }
                }
            }
    }

    private companion object {
        const val CHANNEL_ID_PREFIX = "xguard_security_alarm_v"
    }
}
