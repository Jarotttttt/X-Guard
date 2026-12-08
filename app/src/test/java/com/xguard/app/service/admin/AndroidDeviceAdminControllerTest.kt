package com.xguard.app.service.admin

import android.app.Application
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AndroidDeviceAdminControllerTest {

    private lateinit var app: Application
    private lateinit var dpm: DevicePolicyManager
    private lateinit var keyguardManager: KeyguardManager
    private lateinit var controller: AndroidDeviceAdminController
    private lateinit var expectedAdminComponent: ComponentName

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        dpm = app.getSystemService(DevicePolicyManager::class.java)
        keyguardManager = app.getSystemService(KeyguardManager::class.java)
        expectedAdminComponent = ComponentName(
            app,
            "com.xguard.app.service.admin.XGuardDeviceAdminReceiver",
        )
        controller = AndroidDeviceAdminController(app)
    }

    @Test
    fun `createActivateAdminIntent targets ACTION_ADD_DEVICE_ADMIN with XGuardDeviceAdminReceiver component`() {
        val explanation = "Aktifkan pemantauan percobaan autentikasi gagal."

        val intent = controller.createActivateAdminIntent(explanation)

        assertEquals(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN, intent.action)
        @Suppress("DEPRECATION")
        val component = intent.getParcelableExtra<ComponentName>(DevicePolicyManager.EXTRA_DEVICE_ADMIN)
        assertEquals(expectedAdminComponent, component)
        assertEquals(
            explanation,
            intent.getCharSequenceExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION),
        )
    }

    @Test
    fun `isDeviceAdminSupported reflects PackageManager FEATURE_DEVICE_ADMIN`() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN, false)
        assertFalse(controller.isDeviceAdminSupported())

        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN, true)
        assertTrue(controller.isDeviceAdminSupported())
    }

    @Test
    fun `isDeviceAdminActive and removeActiveAdmin handle inactive and active states`() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN, true)
        assertFalse(controller.isDeviceAdminActive())
        assertFalse(controller.removeActiveAdmin())

        shadowOf(dpm).setActiveAdmin(expectedAdminComponent)
        assertTrue(controller.isDeviceAdminActive())

        assertTrue(controller.removeActiveAdmin())
        assertFalse(controller.isDeviceAdminActive())
    }

    @Test
    fun `isLockScreenSecure reflects KeyguardManager isDeviceSecure`() {
        shadowOf(keyguardManager).setIsDeviceSecure(false)
        assertFalse(controller.isLockScreenSecure())

        shadowOf(keyguardManager).setIsDeviceSecure(true)
        assertTrue(controller.isLockScreenSecure())
    }

    @Test
    fun `getCurrentFailedPasswordAttempts catches SecurityException and returns 0`() {
        val throwingController = AndroidDeviceAdminController(
            context = app,
            adminComponent = expectedAdminComponent,
            failedPasswordAttemptsReader = { throw SecurityException("No active admin") },
        )

        assertEquals(0, throwingController.getCurrentFailedPasswordAttempts())
    }
}
