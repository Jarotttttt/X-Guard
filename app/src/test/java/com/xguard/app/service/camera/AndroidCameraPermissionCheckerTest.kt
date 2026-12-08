package com.xguard.app.service.camera

import android.Manifest
import android.app.Application
import android.content.pm.FeatureInfo
import android.content.pm.PackageManager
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
class AndroidCameraPermissionCheckerTest {

    private lateinit var app: Application
    private lateinit var checker: AndroidCameraPermissionChecker

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        checker = AndroidCameraPermissionChecker(app)
    }

    @Test
    fun `hasCameraPermission reflects CAMERA runtime permission grant state`() {
        shadowOf(app).denyPermissions(Manifest.permission.CAMERA)
        assertFalse(checker.hasCameraPermission())

        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        assertTrue(checker.hasCameraPermission())
    }

    @Test
    fun `hasFrontCamera reflects FEATURE_CAMERA_FRONT system feature availability`() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_FRONT, false)
        assertFalse(checker.hasFrontCamera())

        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_FRONT, true)
        assertTrue(checker.hasFrontCamera())
    }

    @Test
    fun `manifest declares CAMERA permission and optional front camera without disallowed background or accessibility permissions`() {
        val packageInfo = app.packageManager.getPackageInfo(
            app.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_CONFIGURATIONS,
        )
        val permissions = packageInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(permissions.contains(Manifest.permission.CAMERA))
        assertFalse(permissions.contains("android.permission.ACCESS_BACKGROUND_LOCATION"))
        assertFalse(permissions.contains(Manifest.permission.BIND_ACCESSIBILITY_SERVICE))

        val frontFeature = packageInfo.reqFeatures
            ?.firstOrNull { it.name == PackageManager.FEATURE_CAMERA_FRONT }
        assertTrue(frontFeature != null)
        assertTrue((frontFeature!!.flags and FeatureInfo.FLAG_REQUIRED) == 0)
    }
}
