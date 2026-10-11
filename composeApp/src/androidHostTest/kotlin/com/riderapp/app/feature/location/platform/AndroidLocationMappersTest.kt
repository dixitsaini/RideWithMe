package com.riderapp.app.feature.location.platform

import com.riderapp.app.feature.location.FixSource
import com.riderapp.app.feature.location.LocationPrecision
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.PermissionStatus
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Android adapter decision logic (brick 2 §8): permission-result mapping,
 * services-state mapping, provider-name mapping. Pure functions — no device,
 * emulator, or Play services involved.
 */
class AndroidLocationMappersTest {
    @Test
    fun finePermissionWinsAsPrecise() {
        assertEquals(
            PermissionStatus.Granted(LocationPrecision.Precise),
            AndroidLocationMappers.mapPermissionResult(
                fineGranted = true,
                coarseGranted = true,
                shouldShowRationale = true,
                requestedBefore = false,
            ),
        )
    }

    @Test
    fun coarseOnlyIsApproximate() {
        assertEquals(
            PermissionStatus.Granted(LocationPrecision.Approximate),
            AndroidLocationMappers.mapPermissionResult(
                fineGranted = false,
                coarseGranted = true,
                shouldShowRationale = true,
                requestedBefore = false,
            ),
        )
    }

    @Test
    fun firstDenialStaysAskable() {
        assertEquals(
            PermissionStatus.Denied,
            AndroidLocationMappers.mapPermissionResult(
                fineGranted = false,
                coarseGranted = false,
                shouldShowRationale = true,
                requestedBefore = false,
            ),
        )
        assertEquals(
            PermissionStatus.Denied,
            AndroidLocationMappers.mapPermissionResult(
                fineGranted = false,
                coarseGranted = false,
                shouldShowRationale = true,
                requestedBefore = true,
            ),
        )
    }

    @Test
    fun repeatedDenialWithoutRationaleIsForever() {
        assertEquals(
            PermissionStatus.DeniedForever,
            AndroidLocationMappers.mapPermissionResult(
                fineGranted = false,
                coarseGranted = false,
                shouldShowRationale = false,
                requestedBefore = true,
            ),
        )
    }

    @Test
    fun api28LocationToggleIsAuthoritative() {
        assertEquals(
            LocationServicesStatus.Disabled,
            AndroidLocationMappers.mapServicesEnabled(isLocationEnabled = false, gpsEnabled = true, networkEnabled = true),
        )
        assertEquals(
            LocationServicesStatus.Enabled,
            AndroidLocationMappers.mapServicesEnabled(isLocationEnabled = true, gpsEnabled = false, networkEnabled = false),
        )
    }

    @Test
    fun preApi28AnyEnabledProviderCountsAsEnabled() {
        assertEquals(
            LocationServicesStatus.Enabled,
            AndroidLocationMappers.mapServicesEnabled(isLocationEnabled = null, gpsEnabled = false, networkEnabled = true),
        )
        assertEquals(
            LocationServicesStatus.Disabled,
            AndroidLocationMappers.mapServicesEnabled(isLocationEnabled = null, gpsEnabled = false, networkEnabled = false),
        )
    }

    @Test
    fun providerNamesMapToContractSources() {
        assertEquals(FixSource.Gps, AndroidLocationMappers.mapProviderName("gps"))
        assertEquals(FixSource.Network, AndroidLocationMappers.mapProviderName("network"))
        assertEquals(FixSource.Fused, AndroidLocationMappers.mapProviderName("fused"))
        assertEquals(FixSource.Unknown, AndroidLocationMappers.mapProviderName(null))
        assertEquals(FixSource.Other, AndroidLocationMappers.mapProviderName("passive"))
    }
}
