package com.riderapp.app.feature.destination.data

import com.riderapp.app.feature.destination.domain.DestinationError
import com.riderapp.app.feature.destination.domain.DestinationQuery
import com.riderapp.app.feature.destination.domain.DestinationSearchRepository
import com.riderapp.app.feature.destination.domain.DestinationSuggestion
import com.riderapp.app.feature.destination.domain.RouteError
import com.riderapp.app.feature.destination.domain.RouteOption
import com.riderapp.app.feature.destination.domain.RouteProvider
import com.riderapp.app.feature.destination.domain.RouteRequest
import com.riderapp.app.feature.destination.domain.SelectedDestination
import com.riderapp.app.feature.destination.domain.TravelMode

/**
 * Explicit "not implemented on this platform yet" destination search
 * (brick 8 desktop/iOS). Returns typed unavailable failures for every call —
 * never a hardcoded destination list, never a fallback sample place.
 */
class UnavailableDestinationSearchRepository(
    private val reason: String,
) : DestinationSearchRepository {
    override suspend fun search(query: DestinationQuery): Result<List<DestinationSuggestion>> =
        Result.failure(DestinationError.PlatformUnavailable(reason))

    override suspend fun resolve(suggestion: DestinationSuggestion): Result<SelectedDestination> =
        Result.failure(DestinationError.PlatformUnavailable(reason))

    override fun endSession() = Unit
}

/**
 * Explicit "not implemented on this platform yet" route calculation
 * (brick 8 desktop/iOS). Never returns fabricated geometry, distance, or ETA.
 */
class UnavailableRouteProvider(
    private val reason: String,
) : RouteProvider {
    override val supportedTravelModes: Set<TravelMode> = emptySet()

    override suspend fun calculateRoute(request: RouteRequest): Result<List<RouteOption>> =
        Result.failure(RouteError.PlatformUnavailable(reason))
}
