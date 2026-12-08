package com.xguard.app.service.admin

import android.content.Intent

interface DeviceAdminController {
    fun isDeviceAdminSupported(): Boolean
    fun isDeviceAdminActive(): Boolean
    fun isLockScreenSecure(): Boolean
    fun isDeviceLocked(): Boolean = true
    fun getCurrentFailedPasswordAttempts(): Int
    fun createActivateAdminIntent(explanation: CharSequence): Intent
    fun removeActiveAdmin(): Boolean
}
