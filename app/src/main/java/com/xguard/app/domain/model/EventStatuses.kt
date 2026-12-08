package com.xguard.app.domain.model

enum class PhotoStatus {
    NOT_ENABLED,
    UNAVAILABLE,
    CAPTURED,
    FAILED,
}

enum class AlarmStatus {
    TRIGGERED,
    DISABLED,
    PERMISSION_DENIED,
    FAILED,
}

enum class EmailStatus {
    NOT_CONFIGURED,
    PENDING,
    SENT,
    FAILED,
}
