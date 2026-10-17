package com.riderapp.app.feature.destination.data

import com.riderapp.app.feature.destination.domain.DestinationError
import com.riderapp.app.feature.destination.domain.DestinationQuery
import com.riderapp.app.feature.destination.domain.DestinationSearchRepository
import com.riderapp.app.feature.destination.domain.DestinationSuggestion
import com.riderapp.app.feature.destination.domain.SelectedDestination
import com.riderapp.app.feature.location.GeoPoint
import kotlinx.coroutines.CancellationException

/**
 * [DestinationSearchRepository] adapter over [PlacesGateway] (brick 8).
 *
 * Session contract (Places SDK billing + the domain interface): one
 * [PlacesSessionHandle] spans the whole typing phase of one search and is
 * abandoned when the user dismisses search ([endSession]). Selection ends the
 * typing session and starts a fresh one on the next search, so a session is
 * never reused across two resolves.
 *
 * Failure classification happens here so the SDK's numeric status codes never
 * leak into shared logic. Cancellation propagates untouched.
 */
class GooglePlacesDestinationSearch(
    private val gateway: PlacesGateway,
) : DestinationSearchRepository {
    /** Current typing-phase session, or null when none is open. */
    private var session: PlacesSessionHandle? = null

    override suspend fun search(query: DestinationQuery): Result<List<DestinationSuggestion>> =
        runCatching {
            val handle = session ?: gateway.newSession().also { session = it }
            gateway
                .autocomplete(query.text, handle)
                .map { prediction ->
                    DestinationSuggestion(
                        id = prediction.placeId,
                        primaryText = prediction.primaryText,
                        secondaryText = prediction.secondaryText,
                    )
                }
        }.mapFailure { it.toDestinationError() }

    override suspend fun resolve(suggestion: DestinationSuggestion): Result<SelectedDestination> =
        runCatching {
            // A resolve concludes the typing session from the provider's side;
            // if none is open (e.g. process restore) a fresh token still lets the
            // place details call succeed rather than inventing coordinates.
            val handle = session ?: gateway.newSession()
            val details = gateway.fetchPlace(suggestion.id, handle)
            val latitude = details.latitude
            val longitude = details.longitude
            if (latitude == null || longitude == null) {
                throw DestinationError.LocationUnavailable()
            }
            SelectedDestination(
                id = details.placeId,
                name = details.name,
                address = details.formattedAddress,
                point = GeoPoint(latitude = latitude, longitude = longitude),
            )
        }.mapFailure { it.toDestinationError() }.also { session = null }

    override fun endSession() {
        session = null
    }

    private fun Throwable.toDestinationError(): DestinationError =
        when (this) {
            is DestinationError -> this
            is PlacesGatewayException -> status.toDestinationError()
            else -> DestinationError.Unknown(cause = this)
        }

    private fun PlacesGatewayStatus.toDestinationError(): DestinationError =
        when (this) {
            PlacesGatewayStatus.Network -> {
                DestinationError.NetworkError()
            }

            PlacesGatewayStatus.Timeout -> {
                DestinationError.Timeout()
            }

            PlacesGatewayStatus.QuotaExceeded -> {
                DestinationError.QuotaExceeded()
            }

            PlacesGatewayStatus.Configuration -> {
                DestinationError.ConfigurationError()
            }

            PlacesGatewayStatus.NotConfigured -> {
                DestinationError.NotConfigured(
                    reason = "Destination search isn't set up in this build. Add a Places API key (see secrets.properties.example).",
                )
            }

            PlacesGatewayStatus.InvalidArgument -> {
                DestinationError.InvalidQuery()
            }

            PlacesGatewayStatus.NotFound -> {
                DestinationError.NoResults()
            }

            PlacesGatewayStatus.Cancelled -> {
                DestinationError.Cancelled()
            }

            PlacesGatewayStatus.Unknown -> {
                DestinationError.Unknown()
            }
        }

    /**
     * Maps a failed [Result] to a typed error while leaving cancellation
     * untouched (the domain contract requires it). Also guards against a
     * throwing [PlacesGateway] that cancels a coroutine.
     */
    private fun <T> Result<T>.mapFailure(transform: (Throwable) -> Throwable): Result<T> =
        fold(
            onSuccess = { Result.success(it) },
            onFailure = { throwable ->
                if (throwable is CancellationException) throw throwable
                Result.failure(transform(throwable))
            },
        )
}
