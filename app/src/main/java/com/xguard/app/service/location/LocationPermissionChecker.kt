package com.xguard.app.service.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

interface LocationPermissionChecker {
    fun hasAnyLocationPermission(): Boolean
    fun hasFineLocationPermission(): Boolean
    fun hasBackgroundLocationPermission(): Boolean = true
}

class AndroidLocationPermissionChecker(
    context: Context,
) : LocationPermissionChecker {

    private val appContext: Context = context.applicationContext ?: context

    override fun hasAnyLocationPermission(): Boolean =
        hasFineLocationPermission() || hasCoarseLocationPermission()

    override fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    override fun hasBackgroundLocationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            hasAnyLocationPermission()
        }

    private fun hasCoarseLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
}
