package com.riderapp.app.feature.location.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.Task
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationError
import com.riderapp.app.feature.location.LocationFix
import com.riderapp.app.feature.location.LocationPrecision
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationResult
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.PermissionStatus
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Real Android location adapter over Google Play services fused location
 * (D-018, play-services-location 21.4.0).
 *
 * Behavior contract:
 * - On-demand single fixes only; never registers update listeners, so no
 *   continuous tracking and no implicit ride/navigation state (brick 2 §4).
 * - [currentFix] has a hard timeout and reports [LocationError.Timeout];
 *   Play-services failures (e.g. missing Play services) map to
 *   [LocationError.ProviderFailure] with the exception *class name only*.
 * - [lastKnownFix] returns the platform's cached fix marked
 *   [FixRecency.LastKnown] with its original timestamp — never as current.
 * - Coordinates never reach logs: only typed errors and class names.
 */
class AndroidLocationProvider(
    private val context: Context,
    private val permissionRequester: AndroidPermissionRequester,
) : LocationProvider {
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(context) }
    private val locationManager by lazy { context.getSystemService(LocationManager::class.java) }

    override suspend fun permissionStatus(): PermissionStatus = computePermissionStatus()

    override suspend fun requestForegroundPermission(): PermissionStatus = permissionRequester.request()

    override suspend fun servicesStatus(): LocationServicesStatus =
        AndroidLocationMappers.mapServicesEnabled(
            isLocationEnabled =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) locationManager.isLocationEnabled else null,
            gpsEnabled = providerEnabled(LocationManager.GPS_PROVIDER),
            networkEnabled = providerEnabled(LocationManager.NETWORK_PROVIDER),
        )

    override suspend fun currentFix(): LocationResult {
        permissionGuard()?.let { return it }
        if (servicesStatus() == LocationServicesStatus.Disabled) {
            return LocationResult.Failure(LocationError.ServicesDisabled)
        }
        val task =
            try {
                fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            } catch (e: SecurityException) {
                // Permission revoked between check and call.
                return LocationResult.Failure(LocationError.PermissionDenied)
            }
        val location =
            try {
                withTimeoutOrNull(CURRENT_FIX_TIMEOUT_MILLIS) { task.await() }
            } catch (e: SecurityException) {
                return LocationResult.Failure(LocationError.PermissionDenied)
            } catch (e: Exception) {
                return LocationResult.Failure(LocationError.ProviderFailure(e::class.simpleName ?: "provider error"))
            }
        if (location != null) {
            return LocationResult.Success(location.toFix(FixRecency.Current))
        }
        // Distinguish "task resolved with no fix" from "we stopped waiting".
        return if (task.isComplete) {
            LocationResult.Failure(LocationError.NoFixAvailable)
        } else {
            LocationResult.Failure(LocationError.Timeout)
        }
    }

    override suspend fun lastKnownFix(): LocationResult {
        permissionGuard()?.let { return it }
        val location =
            try {
                fused.lastLocation.await()
            } catch (e: SecurityException) {
                return LocationResult.Failure(LocationError.PermissionDenied)
            } catch (e: Exception) {
                return LocationResult.Failure(LocationError.ProviderFailure(e::class.simpleName ?: "provider error"))
            }
        return if (location != null) {
            LocationResult.Success(location.toFix(FixRecency.LastKnown))
        } else {
            LocationResult.Failure(LocationError.NoFixAvailable)
        }
    }

    private fun permissionGuard(): LocationResult.Failure? =
        when (computePermissionStatus()) {
            PermissionStatus.Denied, PermissionStatus.NotRequested -> {
                LocationResult.Failure(LocationError.PermissionDenied)
            }

            PermissionStatus.DeniedForever -> {
                LocationResult.Failure(LocationError.PermissionDeniedForever)
            }

            else -> {
                null
            }
        }

    private fun computePermissionStatus(): PermissionStatus {
        val fine =
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        val coarse =
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        return when {
            fine -> PermissionStatus.Granted(LocationPrecision.Precise)
            coarse -> PermissionStatus.Granted(LocationPrecision.Approximate)
            permissionRequester.hasRequestedBefore() -> PermissionStatus.Denied
            else -> PermissionStatus.NotRequested
        }
    }

    private fun providerEnabled(name: String): Boolean =
        try {
            locationManager.isProviderEnabled(name)
        } catch (e: IllegalArgumentException) {
            false
        }

    private fun android.location.Location.toFix(recency: FixRecency): LocationFix =
        LocationFix(
            point = GeoPoint(latitude = latitude, longitude = longitude),
            accuracyMeters = accuracy,
            timestampMillis = time,
            source = AndroidLocationMappers.mapProviderName(provider),
            recency = recency,
        )

    private suspend fun <T> Task<T>.await(): T =
        suspendCancellableCoroutine { continuation ->
            addOnSuccessListener { value -> continuation.resume(value) }
            addOnFailureListener { error -> continuation.resumeWithException(error) }
        }

    companion object {
        /** Hard cap for one on-demand current-fix request (brick 2 §4 timeouts). */
        const val CURRENT_FIX_TIMEOUT_MILLIS = 10_000L
    }
}
