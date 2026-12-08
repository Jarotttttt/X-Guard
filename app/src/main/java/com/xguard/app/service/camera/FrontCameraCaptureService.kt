package com.xguard.app.service.camera

interface FrontCameraCaptureService {
    suspend fun captureFrontPhoto(eventId: String, timestamp: Long): CameraCaptureResult
    suspend fun captureBackPhoto(eventId: String, timestamp: Long): CameraCaptureResult =
        CameraCaptureResult.Unavailable("Kamera belakang tidak dikonfigurasi")
}
