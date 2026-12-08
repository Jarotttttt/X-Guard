package com.xguard.app.service.camera

sealed interface CameraCaptureResult {
    data class Captured(
        val filePath: String,
        val fileSize: Long,
        val mimeType: String = "image/jpeg",
    ) : CameraCaptureResult

    data object PermissionDenied : CameraCaptureResult
    data class Unavailable(val reason: String) : CameraCaptureResult
    data class Failed(val reason: String) : CameraCaptureResult
}
