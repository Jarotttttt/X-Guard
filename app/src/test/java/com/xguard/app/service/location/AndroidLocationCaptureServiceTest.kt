package com.xguard.app.service.location

import android.app.Application
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("DEPRECATION")
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AndroidLocationCaptureServiceTest {

    private lateinit var app: Application
    private lateinit var locationManager: LocationManager

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        locationManager = app.getSystemService(LocationManager::class.java)
    }

    @Test
    fun `returns null immediately without querying Fused or LocationManager when permission is missing`() =
        runTest {
            var fusedCalled = false
            shadowOf(locationManager).setLastKnownLocation(
                LocationManager.GPS_PROVIDER,
                createLocation(LocationManager.GPS_PROVIDER, -6.2, 106.8, time = 1_000L),
            )
            val service = AndroidLocationCaptureService(
                context = app,
                permissionChecker = FakePermissionChecker(any = false, fine = false),
                fusedLocationTaskProvider = {
                    fusedCalled = true
                    Tasks.forResult(createLocation("fused", -6.1, 106.9, time = 2_000L))
                },
                locationManager = locationManager,
            )

            val snapshot = service.getLastKnownLocation()

            assertNull(snapshot)
            assertFalse(fusedCalled)
        }

    @Test
    fun `returns Fused last known location when available without falling back to LocationManager`() =
        runTest {
            val fusedLocation = createLocation(
                provider = "fused",
                lat = -6.2088,
                lon = 106.8456,
                time = 5_000L,
                accuracy = 14.5f,
            )
            val service = AndroidLocationCaptureService(
                context = app,
                permissionChecker = FakePermissionChecker(any = true, fine = true),
                fusedLocationTaskProvider = { Tasks.forResult(fusedLocation) },
                locationManager = null,
            )

            val snapshot = service.getLastKnownLocation()

            assertNotNull(snapshot)
            assertEquals(-6.2088, snapshot!!.latitude, 0.0001)
            assertEquals(106.8456, snapshot.longitude, 0.0001)
            assertEquals(14.5f, snapshot.accuracy)
            assertEquals(5_000L, snapshot.timestamp)
            assertEquals(LocationSnapshot.SOURCE_FUSED_LAST_KNOWN, snapshot.source)
        }

    @Test
    fun `sets accuracy to null when Location has no accuracy`() = runTest {
        val locationWithoutAccuracy = createLocation(
            provider = "fused",
            lat = -7.2575,
            lon = 112.7521,
            time = 6_000L,
            accuracy = null,
        )
        val service = AndroidLocationCaptureService(
            context = app,
            permissionChecker = FakePermissionChecker(any = true, fine = false),
            fusedLocationTaskProvider = { Tasks.forResult(locationWithoutAccuracy) },
            locationManager = locationManager,
        )

        val snapshot = service.getLastKnownLocation()

        assertNotNull(snapshot)
        assertNull(snapshot?.accuracy)
    }

    @Test
    fun `falls back to LocationManager picking newest provider when Fused returns null`() = runTest {
        shadowOf(locationManager).setLastKnownLocation(
            LocationManager.GPS_PROVIDER,
            createLocation(LocationManager.GPS_PROVIDER, -6.1, 106.1, time = 2_000L, accuracy = 8f),
        )
        shadowOf(locationManager).setLastKnownLocation(
            LocationManager.NETWORK_PROVIDER,
            createLocation(LocationManager.NETWORK_PROVIDER, -6.2, 106.2, time = 9_000L, accuracy = 30f),
        )
        shadowOf(locationManager).setLastKnownLocation(
            LocationManager.PASSIVE_PROVIDER,
            createLocation(LocationManager.PASSIVE_PROVIDER, -6.3, 106.3, time = 4_000L, accuracy = 50f),
        )

        val service = AndroidLocationCaptureService(
            context = app,
            permissionChecker = FakePermissionChecker(any = true, fine = true),
            fusedLocationTaskProvider = { Tasks.forResult(null) },
            locationManager = locationManager,
        )

        val snapshot = service.getLastKnownLocation()

        assertNotNull(snapshot)
        assertEquals(-6.2, snapshot!!.latitude, 0.0001)
        assertEquals(106.2, snapshot.longitude, 0.0001)
        assertEquals(30f, snapshot.accuracy)
        assertEquals(9_000L, snapshot.timestamp)
        assertEquals("LocationManager (network)", snapshot.source)
    }

    @Test
    fun `falls back to LocationManager when Fused fails with Exception or SecurityException`() = runTest {
        shadowOf(locationManager).setLastKnownLocation(
            LocationManager.PASSIVE_PROVIDER,
            createLocation(LocationManager.PASSIVE_PROVIDER, -6.9, 107.6, time = 7_500L, accuracy = 25f),
        )

        val exceptionTaskService = AndroidLocationCaptureService(
            context = app,
            permissionChecker = FakePermissionChecker(any = true, fine = true),
            fusedLocationTaskProvider = { Tasks.forException<Location?>(IllegalStateException("Play services unavailable")) },
            locationManager = locationManager,
        )

        val fromFailedTask = exceptionTaskService.getLastKnownLocation()
        assertEquals("LocationManager (passive)", fromFailedTask?.source)
        assertEquals(-6.9, fromFailedTask?.latitude ?: 0.0, 0.0001)

        val throwingProviderService = AndroidLocationCaptureService(
            context = app,
            permissionChecker = FakePermissionChecker(any = true, fine = true),
            fusedLocationTaskProvider = { throw SecurityException("Fused denied") },
            locationManager = locationManager,
        )

        val fromThrowingProvider = throwingProviderService.getLastKnownLocation()
        assertEquals("LocationManager (passive)", fromThrowingProvider?.source)
    }

    @Test
    fun `falls back to LocationManager when Fused times out after 2 seconds or is canceled`() = runTest {
        shadowOf(locationManager).setLastKnownLocation(
            LocationManager.GPS_PROVIDER,
            createLocation(LocationManager.GPS_PROVIDER, -6.5, 106.5, time = 8_000L, accuracy = 5f),
        )

        val neverCompletingSource = TaskCompletionSource<Location?>()
        val timeoutService = AndroidLocationCaptureService(
            context = app,
            permissionChecker = FakePermissionChecker(any = true, fine = true),
            fusedLocationTaskProvider = { neverCompletingSource.task },
            locationManager = locationManager,
        )

        val fromTimeout = timeoutService.getLastKnownLocation()
        assertNotNull(fromTimeout)
        assertEquals(2_000L, currentTime)
        assertEquals("LocationManager (gps)", fromTimeout?.source)
        assertEquals(-6.5, fromTimeout?.latitude ?: 0.0, 0.0001)

        val canceledTask = Tasks.forCanceled<Location?>()
        val canceledService = AndroidLocationCaptureService(
            context = app,
            permissionChecker = FakePermissionChecker(any = true, fine = true),
            fusedLocationTaskProvider = { canceledTask },
            locationManager = locationManager,
        )

        val fromCanceled = canceledService.getLastKnownLocation()
        assertEquals("LocationManager (gps)", fromCanceled?.source)
    }

    @Test
    fun `returns null when Fused and all LocationManager providers have no location`() = runTest {
        val service = AndroidLocationCaptureService(
            context = app,
            permissionChecker = FakePermissionChecker(any = true, fine = true),
            fusedLocationTaskProvider = { Tasks.forResult(null) },
            locationManager = locationManager,
        )

        assertNull(service.getLastKnownLocation())
    }

    @Test
    fun `falls back to Fused getCurrentLocation when Fused lastLocation is null`() = runTest {
        val freshLocation = createLocation(
            provider = "fused",
            lat = -6.1751,
            lon = 106.8650,
            time = 12_000L,
            accuracy = 18.0f,
        )
        val service = AndroidLocationCaptureService(
            context = app,
            permissionChecker = FakePermissionChecker(any = true, fine = true),
            fusedLocationTaskProvider = { Tasks.forResult(null) },
            fusedCurrentLocationTaskProvider = { Tasks.forResult(freshLocation) },
            locationManager = locationManager,
        )

        val snapshot = service.getLastKnownLocation()

        assertNotNull(snapshot)
        assertEquals(-6.1751, snapshot!!.latitude, 0.0001)
        assertEquals(106.8650, snapshot.longitude, 0.0001)
        assertEquals(18.0f, snapshot.accuracy)
        assertEquals(12_000L, snapshot.timestamp)
        assertEquals(LocationSnapshot.SOURCE_FUSED_CURRENT, snapshot.source)
    }

    @Test
    fun `rethrows CancellationException when caller coroutine is cancelled`() = runTest {
        val pendingSource = TaskCompletionSource<Location?>()
        val service = AndroidLocationCaptureService(
            context = app,
            permissionChecker = FakePermissionChecker(any = true, fine = true),
            fusedLocationTaskProvider = { pendingSource.task },
            locationManager = locationManager,
        )

        var caughtCancellation = false
        val job = launch {
            try {
                service.getLastKnownLocation()
            } catch (_: CancellationException) {
                caughtCancellation = true
            }
        }
        runCurrent()
        job.cancel()
        advanceUntilIdle()

        assertTrue(caughtCancellation)

        val throwingCancelService = AndroidLocationCaptureService(
            context = app,
            permissionChecker = FakePermissionChecker(any = true, fine = true),
            fusedLocationTaskProvider = { throw CancellationException("direct cancel") },
            locationManager = locationManager,
        )
        var directRethrown = false
        try {
            throwingCancelService.getLastKnownLocation()
        } catch (_: CancellationException) {
            directRethrown = true
        }
        assertTrue(directRethrown)
    }

    private fun createLocation(
        provider: String,
        lat: Double,
        lon: Double,
        time: Long,
        accuracy: Float? = 10f,
    ): Location = Location(provider).apply {
        latitude = lat
        longitude = lon
        this.time = time
        if (accuracy != null) {
            this.accuracy = accuracy
        }
    }

    private class FakePermissionChecker(
        private val any: Boolean,
        private val fine: Boolean,
    ) : LocationPermissionChecker {
        override fun hasAnyLocationPermission(): Boolean = any
        override fun hasFineLocationPermission(): Boolean = fine
    }
}
