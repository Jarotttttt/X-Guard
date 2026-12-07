package com.xguard.app.feature.dashboard

import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.ProtectionState
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.feature.permissions.DeviceReadiness

data class DashboardUiState(
    val protectionState: ProtectionState = ProtectionState.Disabled,
    val protectionEnabled: Boolean = false,
    val alarmEnabled: Boolean = true,
    val attemptThreshold: Int = SecuritySettings.DEFAULT_THRESHOLD,
    val totalEventCount: Int = 0,
    val latestEvent: IntrusionEvent? = null,
    val readiness: DeviceReadiness = DeviceReadiness(),
    val isUpdatingProtection: Boolean = false,
)
