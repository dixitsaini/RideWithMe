package com.riderapp.app.feature.liveLocation.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationError
import com.riderapp.app.feature.location.LocationFix
import com.riderapp.app.feature.location.LocationResult
import com.riderapp.app.feature.location.LocationStreamProvider
import com.riderapp.app.feature.location.platform.AndroidLocationMappers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import com.google.android.gms.location.LocationResult as FusedLocationResult

/**
 * Real Android continuous location stream over Play services fused
 * location (brick 7, D-042).
 *
 * Behavior contract (foreground-only):
 * - Registers a fused location-request listener only while the returned
 *   [Flow] is being collected; [awaitClose] removes the listener, so
 *   cancellation (ViewModel scope / lifecycle ON_STOP) stops tracking.
 *   No foreground service, no `ACCESS_BACKGROUND_LOCATION`, no silent
 *   collection when nothing collects.
 * - [LocationRequest] interval 5 s / smallest displacement 20 m mirrors
 *   the [com.riderapp.app.feature.liveLocation.domain.LiveLocationPolicy]
 *   floors; the policy above this seam still gates publishes (heartbeat,
 *   rate limit) — this class only feeds fixes.
 * - Permission is checked before registering and on each callback; a
 *   mid-stream revocation emits a final
 *   [LocationResult.Failure(LocationError.PermissionDenied)] then closes.
 * - Coordinates never reach logs.
 */
class AndroidLocationStreamProvider(
    private val context: Context,
) : LocationStreamProvider {
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(context) }

    override fun fixStream(): Flow<LocationResult> =
        callbackFlow {
            if (!hasForegroundLocationPermission()) {
                trySend(LocationResult.Failure(LocationError.PermissionDenied))
                close()
                return@callbackFlow
            }

            val request =
                LocationRequest
                    .Builder(Priority.PRIORITY_HIGH_ACCURACY, PUBLICATION_INTERVAL_MS)
                    .setMinUpdateIntervalMillis(FASTEST_INTERVAL_MS)
                    .setMinUpdateDistanceMeters(MOVEMENT_THRESHOLD_METERS)
                    .build()

            val callback =
                object : LocationCallback() {
                    override fun onLocationResult(result: FusedLocationResult) {
                        if (!hasForegroundLocationPermission()) {
                            trySend(LocationResult.Failure(LocationError.PermissionDenied))
                            close()
                            return
                        }
                        val location = result.lastLocation ?: return
                        trySend(
                            LocationResult.Success(
                                LocationFix(
                                    point = GeoPoint(latitude = location.latitude, longitude = location.longitude),
                                    accuracyMeters = location.accuracy,
                                    timestampMillis = location.time,
                                    source = AndroidLocationMappers.mapProviderName(location.provider),
                                    recency = FixRecency.Current,
                                ),
                            ),
                        )
                    }
                }

            try {
                fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
            } catch (e: SecurityException) {
                // Permission revoked between check and call.
                trySend(LocationResult.Failure(LocationError.PermissionDenied))
                close()
                return@callbackFlow
            }

            awaitClose {
                fused.removeLocationUpdates(callback)
            }
        }

    private fun hasForegroundLocationPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private companion object {
        /** Mirrors [com.riderapp.app.feature.liveLocation.domain.LiveLocationPolicy.MIN_UPDATE_INTERVAL_MS]. */
        const val PUBLICATION_INTERVAL_MS = 5_000L

        /** Fastest the platform may deliver; the policy still rate-limits publishes. */
        const val FASTEST_INTERVAL_MS = 2_500L

        /** Mirrors [com.riderapp.app.feature.liveLocation.domain.LiveLocationPolicy.MOVEMENT_THRESHOLD_METERS]. */
        const val MOVEMENT_THRESHOLD_METERS = 20f
    }
}
