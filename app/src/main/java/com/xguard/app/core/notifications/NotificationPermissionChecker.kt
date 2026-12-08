package com.xguard.app.core.notifications

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

fun interface NotificationPermissionChecker {
    fun canPostNotifications(): Boolean
}

class AndroidNotificationPermissionChecker(
    context: Context,
) : NotificationPermissionChecker {

    private val appContext: Context = context.applicationContext ?: context

    override fun canPostNotifications(): Boolean {
        val hasRuntimePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return hasRuntimePermission && NotificationManagerCompat.from(appContext).areNotificationsEnabled()
    }
}
