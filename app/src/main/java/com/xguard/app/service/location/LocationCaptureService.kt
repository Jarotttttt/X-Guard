package com.xguard.app.service.location

interface LocationCaptureService {
    suspend fun getLastKnownLocation(): LocationSnapshot?
}
