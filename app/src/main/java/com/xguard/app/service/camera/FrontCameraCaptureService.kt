package com.xguard.app.service.camera

interface FrontCameraCaptureService {
    suspend fun captureFrontPhoto(eventId: String, timestamp: Long): CameraCaptureResult
}
