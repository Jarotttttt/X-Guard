package com.xguard.app.service.admin

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

class AndroidDeviceAdminController(
    context: Context,
    private val adminComponent: ComponentName = ComponentName(
        context,
        DEVICE_ADMIN_RECEIVER_CLASS_NAME,
    ),
    private val failedPasswordAttemptsReader: (() -> Int)? = null,
) : DeviceAdminController {

    private val appContext: Context = context.applicationContext ?: context

    private val devicePolicyManager: DevicePolicyManager?
        get() = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager

    private val keyguardManager: KeyguardManager?
        get() = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager

    override fun isDeviceAdminSupported(): Boolean =
        devicePolicyManager != null &&
            appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN)

    override fun isDeviceAdminActive(): Boolean {
        if (!isDeviceAdminSupported()) {
            return false
        }
        return try {
            devicePolicyManager?.isAdminActive(adminComponent) == true
        } catch (_: SecurityException) {
            false
        }
    }

    override fun isLockScreenSecure(): Boolean = keyguardManager?.isDeviceSecure == true

    override fun isDeviceLocked(): Boolean = keyguardManager?.isDeviceLocked == true

    override fun getCurrentFailedPasswordAttempts(): Int = try {
        val count = failedPasswordAttemptsReader?.invoke()
            ?: devicePolicyManager?.currentFailedPasswordAttempts
            ?: 0
        count.coerceAtLeast(0)
    } catch (_: SecurityException) {
        0
    }

    override fun createActivateAdminIntent(explanation: CharSequence): Intent =
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, explanation)
        }

    override fun removeActiveAdmin(): Boolean {
        if (!isDeviceAdminActive()) {
            return false
        }
        val dpm = devicePolicyManager ?: return false
        return try {
            dpm.removeActiveAdmin(adminComponent)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private companion object {
        const val DEVICE_ADMIN_RECEIVER_CLASS_NAME =
            "com.xguard.app.service.admin.XGuardDeviceAdminReceiver"
    }
}
