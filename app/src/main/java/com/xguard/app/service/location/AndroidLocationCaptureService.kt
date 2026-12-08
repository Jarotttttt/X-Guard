package com.xguard.app.service.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import com.google.android.gms.location.LocationServices
import com.google.android.gms.tasks.Task
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

class AndroidLocationCaptureService(
    context: Context,
    private val permissionChecker: LocationPermissionChecker =
        AndroidLocationPermissionChecker(context),
    private val fusedLocationTaskProvider: (() -> Task<Location?>)? = null,
    private val locationManager: LocationManager? =
        (context.applicationContext ?: context).getSystemService(LocationManager::class.java),
) : LocationCaptureService {

    private val appContext: Context = context.applicationContext ?: context

    override suspend fun getLastKnownLocation(): LocationSnapshot? {
        if (!permissionChecker.hasAnyLocationPermission()) {
            return null
        }
        return tryFusedLastKnownLocation() ?: queryLocationManagerFallback()
    }

    @SuppressLint("MissingPermission")
    private suspend fun tryFusedLastKnownLocation(): LocationSnapshot? = try {
        withTimeoutOrNull(FUSED_TIMEOUT_MILLIS) {
            val location = suspendCancellableCoroutine<Location?> { continuation ->
                val task = fusedLocationTaskProvider?.invoke()
                    ?: LocationServices.getFusedLocationProviderClient(appContext).lastLocation
                task.addOnCompleteListener(DIRECT_EXECUTOR) { completedTask ->
                    if (!continuation.isActive) {
                        return@addOnCompleteListener
                    }
                    when {
                        completedTask.isCanceled -> continuation.resume(null)
                        completedTask.isSuccessful -> continuation.resume(completedTask.result)
                        else -> continuation.resumeWithException(
                            completedTask.exception ?: IllegalStateException("Fused lastLocation failed"),
                        )
                    }
                }
            }
            location?.toSnapshot(source = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN)
        }
    } catch (cancellationException: CancellationException) {
        throw cancellationException
    } catch (_: SecurityException) {
        null
    } catch (_: Exception) {
        null
    }

    @SuppressLint("MissingPermission")
    private fun queryLocationManagerFallback(): LocationSnapshot? {
        val manager = locationManager ?: return null
        val bestMatch = FALLBACK_PROVIDERS
            .mapNotNull { provider ->
                val location = try {
                    manager.getLastKnownLocation(provider)
                } catch (cancellationException: CancellationException) {
                    throw cancellationException
                } catch (_: SecurityException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                } catch (_: Exception) {
                    null
                }
                location?.let { provider to it }
            }
            .maxByOrNull { (_, location) -> location.time }
            ?: return null

        val (provider, location) = bestMatch
        return location.toSnapshot(source = "LocationManager ($provider)")
    }

    private fun Location.toSnapshot(source: String): LocationSnapshot = LocationSnapshot(
        latitude = latitude,
        longitude = longitude,
        accuracy = if (hasAccuracy()) accuracy else null,
        timestamp = time,
        source = source,
    )

    private companion object {
        const val FUSED_TIMEOUT_MILLIS = 2_000L
        val DIRECT_EXECUTOR = Executor { command -> command.run() }
        val FALLBACK_PROVIDERS = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )
    }
}
