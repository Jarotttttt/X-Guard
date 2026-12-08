package com.xguard.app.service.location

import android.Manifest
import android.app.Application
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
class AndroidLocationPermissionCheckerTest {

    private lateinit var app: Application
    private lateinit var checker: AndroidLocationPermissionChecker

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        checker = AndroidLocationPermissionChecker(app)
    }

    @Test
    fun `returns false for both checks when coarse and fine permissions are denied`() {
        shadowOf(app).denyPermissions(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
        )

        assertFalse(checker.hasAnyLocationPermission())
        assertFalse(checker.hasFineLocationPermission())
    }

    @Test
    fun `returns true for hasAny and false for hasFine when only coarse permission is granted`() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)

        assertTrue(checker.hasAnyLocationPermission())
        assertFalse(checker.hasFineLocationPermission())
    }

    @Test
    fun `returns true for both checks when fine permission is granted`() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)

        assertTrue(checker.hasAnyLocationPermission())
        assertTrue(checker.hasFineLocationPermission())
    }
}
