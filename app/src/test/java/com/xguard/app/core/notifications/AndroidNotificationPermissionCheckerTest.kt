package com.xguard.app.core.notifications

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AndroidNotificationPermissionCheckerTest {

    private lateinit var app: Application
    private lateinit var checker: AndroidNotificationPermissionChecker

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        checker = AndroidNotificationPermissionChecker(app)
    }

    @Test
    fun `canPostNotifications returns false on API 34 when runtime permission is denied`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        assertFalse(checker.canPostNotifications())
    }

    @Test
    fun `canPostNotifications returns true on API 34 when permission is granted and notifications enabled`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(NotificationManager::class.java)
        shadowOf(nm).setNotificationsEnabled(true)

        assertTrue(checker.canPostNotifications())
    }

    @Test
    fun `canPostNotifications returns false when permission is granted but app notifications disabled`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(NotificationManager::class.java)
        shadowOf(nm).setNotificationsEnabled(false)

        assertFalse(checker.canPostNotifications())
    }

    @Test
    @Config(sdk = [31])
    fun `canPostNotifications checks system notification setting on pre-Tiramisu`() {
        val nm = app.getSystemService(NotificationManager::class.java)
        shadowOf(nm).setNotificationsEnabled(true)
        assertTrue(checker.canPostNotifications())

        shadowOf(nm).setNotificationsEnabled(false)
        assertFalse(checker.canPostNotifications())
    }
}
