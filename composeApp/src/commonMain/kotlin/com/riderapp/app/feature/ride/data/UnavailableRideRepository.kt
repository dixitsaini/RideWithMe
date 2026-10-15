package com.riderapp.app.feature.ride.data

import com.riderapp.app.core.common.Data
import com.riderapp.app.feature.ride.domain.ActiveRide
import com.riderapp.app.feature.ride.domain.RideError
import com.riderapp.app.feature.ride.domain.RideRepository
import com.riderapp.app.feature.ride.domain.RideStartResult

/**
 * Default reason used when no platform-specific message is supplied (tests).
 * Platform composition roots pass their own message — see the
 * `*RIDE_UNAVAILABLE_REASON` constants in `InitKoin.desktop.kt` /
 * `InitKoin.ios.kt`.
 */
internal const val RIDE_UNAVAILABLE_REASON =
    "Rides are not available on this platform in this build."

/**
 * Honest "not implemented on this platform yet" [RideRepository].
 *
 * Lives in commonMain alongside [com.riderapp.app.feature.groups.data.UnavailableGroupRepository]
 * so shared tests can bind the contract on every target; the Android
 * composition root binds the real Firestore implementation instead
 * (brick 6). Every operation fails with the reason — never a fake ride,
 * never a fake success (D-007).
 */
internal class UnavailableRideRepository(
    private val reason: String = RIDE_UNAVAILABLE_REASON,
) : RideRepository {
    override suspend fun getActiveRide(groupId: String): Result<Data<ActiveRide?>> = Result.failure(RideError.PlatformUnavailable(reason))

    override suspend fun startRide(
        groupId: String,
        uid: String,
        startedByName: String?,
    ): Result<RideStartResult> = Result.failure(RideError.PlatformUnavailable(reason))

    override suspend fun endRide(groupId: String): Result<ActiveRide?> = Result.failure(RideError.PlatformUnavailable(reason))
}
