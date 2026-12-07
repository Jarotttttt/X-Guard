package com.xguard.app.domain.model

enum class ProtectionIssue {
    DEVICE_ADMIN_UNSUPPORTED,
    DEVICE_ADMIN_INACTIVE,
    LOCK_SCREEN_NOT_SECURE,
    NOTIFICATION_PERMISSION_DENIED,
}

sealed interface ProtectionState {
    data object Disabled : ProtectionState
    data object Armed : ProtectionState
    data class AttentionRequired(val issues: List<ProtectionIssue>) : ProtectionState
}
