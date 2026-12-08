package com.xguard.app.service.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

interface CameraPermissionChecker {
    fun hasCameraPermission(): Boolean
    fun hasFrontCamera(): Boolean
    fun hasBackCamera(): Boolean = true
}

class AndroidCameraPermissionChecker(
    context: Context,
) : CameraPermissionChecker {

    private val appContext: Context = context.applicationContext ?: context

    override fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED

    override fun hasFrontCamera(): Boolean =
        appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)

    override fun hasBackCamera(): Boolean =
        appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
}
