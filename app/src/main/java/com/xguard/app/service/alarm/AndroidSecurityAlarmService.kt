package com.xguard.app.service.alarm

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.xguard.app.R
import com.xguard.app.core.common.DataError
import com.xguard.app.core.notifications.AndroidNotificationPermissionChecker
import com.xguard.app.core.notifications.NotificationChannelManager
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.SecuritySettings

class AndroidSecurityAlarmService(
    context: Context,
    private val channelManager: NotificationChannelManager,
    private val permissionChecker: NotificationPermissionChecker =
        AndroidNotificationPermissionChecker(context),
    private val notificationPoster: ((Int, Notification) -> Unit)? = null,
) : SecurityAlarmService {

    private val appContext: Context = context.applicationContext ?: context

    override fun triggerSecurityAlarm(
        eventId: String,
        failedAttempts: Int,
        settings: SecuritySettings,
    ): Result<Unit> {
        val channelId = channelManager.ensureChannel(
            version = settings.alarmChannelVersion,
            soundUri = settings.alarmSoundUri,
        )
        val body = appContext.resources.getQuantityString(
            R.plurals.notification_alarm_security_body,
            failedAttempts,
            failedAttempts,
        )
        val pendingIntent = createMainActivityPendingIntent(
            requestCode = eventId.hashCode(),
            eventId = eventId,
        )
        val notification = buildAlarmNotification(
            channelId = channelId,
            title = appContext.getString(R.string.notification_alarm_public_title),
            body = body,
            pendingIntent = pendingIntent,
        )
        return postNotification(
            notificationId = notificationIdForEvent(eventId),
            notification = notification,
        )
    }

    override fun triggerTestAlarm(settings: SecuritySettings): Result<Unit> {
        val channelId = channelManager.ensureChannel(
            version = settings.alarmChannelVersion,
            soundUri = settings.alarmSoundUri,
        )
        val body = appContext.getString(R.string.notification_alarm_test_body)
        val pendingIntent = createMainActivityPendingIntent(
            requestCode = SecurityAlarmService.TEST_ALARM_NOTIFICATION_ID,
            eventId = null,
        )
        val notification = buildAlarmNotification(
            channelId = channelId,
            title = appContext.getString(R.string.notification_alarm_test_title),
            body = body,
            pendingIntent = pendingIntent,
        )
        return postNotification(
            notificationId = SecurityAlarmService.TEST_ALARM_NOTIFICATION_ID,
            notification = notification,
        )
    }

    override fun cancelAllAlarms() {
        NotificationManagerCompat.from(appContext).cancelAll()
    }

    private fun buildAlarmNotification(
        channelId: String,
        title: String,
        body: String,
        pendingIntent: PendingIntent,
    ): Notification {
        val publicNotification = NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_xguard_notification)
            .setContentTitle(appContext.getString(R.string.notification_alarm_public_title))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        return NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_xguard_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
    }

    private fun createMainActivityPendingIntent(
        requestCode: Int,
        eventId: String?,
    ): PendingIntent {
        val intent = Intent().apply {
            setClassName(appContext, MAIN_ACTIVITY_CLASS_NAME)
            if (eventId != null) {
                putExtra(SecurityAlarmService.EXTRA_EVENT_ID, eventId)
            }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun postNotification(
        notificationId: Int,
        notification: Notification,
    ): Result<Unit> {
        if (!permissionChecker.canPostNotifications()) {
            return Result.failure(
                DataError.PermissionDenied(permission = POST_NOTIFICATIONS_PERMISSION),
            )
        }
        return try {
            if (notificationPoster != null) {
                notificationPoster.invoke(notificationId, notification)
            } else {
                notifySystem(notificationId, notification)
            }
            Result.success(Unit)
        } catch (securityException: SecurityException) {
            Result.failure(
                DataError.PermissionDenied(
                    permission = POST_NOTIFICATIONS_PERMISSION,
                    message = securityException.message
                        ?: "Permission denied: $POST_NOTIFICATIONS_PERMISSION",
                ),
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun notifySystem(notificationId: Int, notification: Notification) {
        NotificationManagerCompat.from(appContext).notify(notificationId, notification)
    }

    private fun notificationIdForEvent(eventId: String): Int {
        val candidate = eventId.hashCode() and NON_NEGATIVE_INT_MASK
        return if (candidate == SecurityAlarmService.TEST_ALARM_NOTIFICATION_ID) {
            candidate + 1
        } else {
            candidate
        }
    }

    private companion object {
        const val MAIN_ACTIVITY_CLASS_NAME = "com.xguard.app.MainActivity"
        const val POST_NOTIFICATIONS_PERMISSION = "android.permission.POST_NOTIFICATIONS"
        const val NON_NEGATIVE_INT_MASK = 0x7fffffff
    }
}
