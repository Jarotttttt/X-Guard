package com.xguard.app.service.location

data class LocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float?,
    val timestamp: Long,
    val source: String,
) {
    fun isStale(referenceTimestamp: Long, maxAgeMillis: Long = STALE_THRESHOLD_MILLIS): Boolean =
        (referenceTimestamp - timestamp) > maxAgeMillis

    companion object {
        const val STALE_THRESHOLD_MILLIS: Long = 15 * 60 * 1_000L
        const val SOURCE_FUSED_LAST_KNOWN: String = "Fused Last Known"
        const val SOURCE_FUSED_CURRENT: String = "Fused Current"
        const val SOURCE_UNAVAILABLE: String = "Unavailable"
        const val SOURCE_PERMISSION_DENIED: String = "Permission Denied"
    }
}
