package com.xguard.app.core.common

sealed class DataError(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {

    class Local(
        cause: Throwable? = null,
        message: String = cause?.message ?: "Local data operation failed",
    ) : DataError(message = message, cause = cause)

    class PermissionDenied(
        val permission: String,
        message: String = "Permission denied: $permission",
    ) : DataError(message = message)

    class UnsupportedDevice(
        val reason: String,
        message: String = "Unsupported device: $reason",
    ) : DataError(message = message)
}
