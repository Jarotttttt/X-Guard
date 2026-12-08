package com.xguard.app.service.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationSnapshotTest {

    @Test
    fun `constants match P1 specification`() {
        assertEquals(15 * 60 * 1_000L, LocationSnapshot.STALE_THRESHOLD_MILLIS)
        assertEquals("Fused Last Known", LocationSnapshot.SOURCE_FUSED_LAST_KNOWN)
        assertEquals("Unavailable", LocationSnapshot.SOURCE_UNAVAILABLE)
        assertEquals("Permission Denied", LocationSnapshot.SOURCE_PERMISSION_DENIED)
    }

    @Test
    fun `isStale returns false within threshold and true when older than threshold`() {
        val snapshot = LocationSnapshot(
            latitude = -6.2088,
            longitude = 106.8456,
            accuracy = 10f,
            timestamp = 1_000_000L,
            source = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
        )

        assertFalse(snapshot.isStale(referenceTimestamp = 1_000_000L))
        assertFalse(snapshot.isStale(referenceTimestamp = 1_000_000L + LocationSnapshot.STALE_THRESHOLD_MILLIS))
        assertTrue(snapshot.isStale(referenceTimestamp = 1_000_000L + LocationSnapshot.STALE_THRESHOLD_MILLIS + 1L))
        assertTrue(snapshot.isStale(referenceTimestamp = 1_005_001L, maxAgeMillis = 5_000L))
        assertFalse(snapshot.isStale(referenceTimestamp = 1_005_000L, maxAgeMillis = 5_000L))
    }
}
