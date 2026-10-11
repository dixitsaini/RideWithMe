package com.riderapp.app.feature.location.platform

import com.riderapp.app.feature.location.FixSource
import com.riderapp.app.feature.location.LocationPrecision
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.PermissionStatus

/**
 * Pure mapping functions from Android values to the provider-independent
 * location contract. Extracted as plain functions so android host tests can
 * exercise the adapter's decision logic without an Android runtime, a
 * device, or Play services (D-018; tested in AndroidLocationMappersTest).
 */
object AndroidLocationMappers {
    /**
     * Maps a [androidx.activity.result.ActivityResultContracts.RequestMultiplePermissions]
     * result to [PermissionStatus].
     *
     * DeniedForever heuristic (standard Android practice): after a request has
     * been made before AND the system says no rationale should be shown, the
     * user chose "don't ask again" or the system auto-denied — only Settings
     * can change it. First denial keeps the rationale (Denied, askable again).
     */
    fun mapPermissionResult(
        fineGranted: Boolean,
        coarseGranted: Boolean,
        shouldShowRationale: Boolean,
        requestedBefore: Boolean,
    ): PermissionStatus =
        when {
            fineGranted -> PermissionStatus.Granted(LocationPrecision.Precise)
            coarseGranted -> PermissionStatus.Granted(LocationPrecision.Approximate)
            requestedBefore && !shouldShowRationale -> PermissionStatus.DeniedForever
            else -> PermissionStatus.Denied
        }

    /**
     * Device-services state. On API 28+ [isLocationEnabled] is authoritative;
     * below it, any enabled provider counts as enabled.
     */
    fun mapServicesEnabled(
        isLocationEnabled: Boolean?,
        gpsEnabled: Boolean,
        networkEnabled: Boolean,
    ): LocationServicesStatus =
        when {
            isLocationEnabled != null -> {
                if (isLocationEnabled) LocationServicesStatus.Enabled else LocationServicesStatus.Disabled
            }

            gpsEnabled || networkEnabled -> {
                LocationServicesStatus.Enabled
            }

            else -> {
                LocationServicesStatus.Disabled
            }
        }

    /** Maps Android provider names to contract sources without leaking vendor strings to the UI. */
    fun mapProviderName(provider: String?): FixSource =
        when (provider) {
            "gps" -> FixSource.Gps
            "network" -> FixSource.Network
            "fused" -> FixSource.Fused
            null -> FixSource.Unknown
            else -> FixSource.Other
        }
}
