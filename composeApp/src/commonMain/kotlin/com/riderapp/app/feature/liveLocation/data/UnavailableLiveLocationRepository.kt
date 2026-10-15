package com.riderapp.app.feature.liveLocation.data

import com.riderapp.app.core.common.Data
import com.riderapp.app.feature.liveLocation.domain.LiveLocationError
import com.riderapp.app.feature.liveLocation.domain.LiveLocationRepository
import com.riderapp.app.feature.liveLocation.domain.SharedRiderLocation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Default reason used when no platform-specific message is supplied (tests).
 * Platform composition roots pass their own message — see the
 * `*LIVE_LOCATION_UNAVAILABLE_REASON` constants in `InitKoin.desktop.kt` /
 * `InitKoin.ios.kt`.
 */
internal const val LIVE_LOCATION_UNAVAILABLE_REASON =
    "Live location sharing is not available on this platform in this build."

/**
 * Honest "not implemented on this platform yet" [LiveLocationRepository].
 *
 * Lives in commonMain alongside [com.riderapp.app.feature.ride.data.UnavailableRideRepository]
 * so shared tests can bind the contract on every target; the Android
 * composition root binds the real Firestore implementation instead
 * (brick 7). Every operation fails with the reason — never a fake
 * location, never a fake success.
 */
internal class UnavailableLiveLocationRepository(
    private val reason: String = LIVE_LOCATION_UNAVAILABLE_REASON,
) : LiveLocationRepository {
    override suspend fun publish(
        groupId: String,
        location: SharedRiderLocation,
    ): Result<Unit> = Result.failure(LiveLocationError.PlatformUnavailable(reason))

    override fun observe(
        groupId: String,
        rideStartedAtMillis: Long,
    ): Flow<Result<Data<List<SharedRiderLocation>>>> =
        flow {
            emit(Result.failure(LiveLocationError.PlatformUnavailable(reason)))
        }

    override suspend fun stopSharing(groupId: String): Result<Unit> = Result.failure(LiveLocationError.PlatformUnavailable(reason))
}
