package com.riderapp.app.feature.destination.platform

import com.google.android.gms.common.api.ApiException
import com.google.android.gms.tasks.Task
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest
import com.google.android.libraries.places.api.net.PlacesClient
import com.riderapp.app.feature.destination.data.PlaceDetailsDto
import com.riderapp.app.feature.destination.data.PlacePredictionDto
import com.riderapp.app.feature.destination.data.PlacesGateway
import com.riderapp.app.feature.destination.data.PlacesGatewayException
import com.riderapp.app.feature.destination.data.PlacesGatewayStatus
import com.riderapp.app.feature.destination.data.PlacesSessionHandle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Real Places SDK adapter behind the [PlacesGateway] seam (brick 8).
 *
 * Session handling (Places SDK billing model): one [AutocompleteSessionToken]
 * per typing phase, reused for every keystroke and passed again on the
 * place-details call that resolves the user's pick. The repository owns *when*
 * a session ends; this class only carries the SDK token with it.
 *
 * Privacy (D-019/D-021): nothing here logs the query, the prediction text, the
 * place id or the resolved coordinates. The SDK key is read by the platform
 * support object and is never referenced here.
 *
 * Status mapping is by numeric code on purpose: the SDK surfaces a mix of
 * `CommonStatusCodes` and Places-specific values, and a code we do not
 * recognise must degrade to Unknown (retryable) rather than be guessed at.
 */
internal class AndroidPlacesGateway(
    private val client: PlacesClient,
) : PlacesGateway {
    override fun newSession(): PlacesSessionHandle = PlacesSession(AutocompleteSessionToken.newInstance())

    override suspend fun autocomplete(
        query: String,
        session: PlacesSessionHandle,
    ): List<PlacePredictionDto> {
        val token = (session as PlacesSession).token
        val request =
            FindAutocompletePredictionsRequest
                .builder()
                .setSessionToken(token)
                .setQuery(query)
                .build()
        return asGatewayResult { client.findAutocompletePredictions(request).await() }
            .autocompletePredictions
            .map { prediction ->
                PlacePredictionDto(
                    placeId = prediction.placeId,
                    primaryText = prediction.getPrimaryText(null)?.toString().orEmpty(),
                    secondaryText = prediction.getSecondaryText(null)?.toString().orEmpty(),
                )
            }
    }

    override suspend fun fetchPlace(
        placeId: String,
        session: PlacesSessionHandle,
    ): PlaceDetailsDto {
        val token = (session as PlacesSession).token
        val request =
            FetchPlaceRequest
                .builder(
                    placeId,
                    listOf(
                        Place.Field.DISPLAY_NAME,
                        Place.Field.FORMATTED_ADDRESS,
                        Place.Field.LOCATION,
                    ),
                ).setSessionToken(token)
                .build()
        val place = asGatewayResult { client.fetchPlace(request).await() }.place
        return PlaceDetailsDto(
            placeId = placeId,
            name = place.displayName.orEmpty(),
            formattedAddress = place.formattedAddress.orEmpty(),
            latitude = place.location?.latitude,
            longitude = place.location?.longitude,
        )
    }

    private suspend fun <T> asGatewayResult(block: suspend () -> T): T =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            throw PlacesGatewayException(status = e.statusCode.toGatewayStatus(), cause = e)
        } catch (e: Exception) {
            throw PlacesGatewayException(status = PlacesGatewayStatus.Unknown, cause = e)
        }

    private fun Int.toGatewayStatus(): PlacesGatewayStatus =
        when (this) {
            CODE_NETWORK_ERROR -> PlacesGatewayStatus.Network

            CODE_TIMEOUT -> PlacesGatewayStatus.Timeout

            CODE_QUOTA_EXCEEDED -> PlacesGatewayStatus.QuotaExceeded

            // Google's `DEVELOPER_ERROR`: a bad/restricted key, a disabled
            // Places API, or a bad request shape — all build configuration,
            // none of them the user's typing.
            CODE_DEVELOPER_ERROR -> PlacesGatewayStatus.Configuration

            // The SDK was never initialised: a build wiring bug, not a user error.
            CODE_API_NOT_CONNECTED -> PlacesGatewayStatus.NotConfigured

            CODE_CANCELED -> PlacesGatewayStatus.Cancelled

            else -> PlacesGatewayStatus.Unknown
        }

    private class PlacesSession(
        val token: AutocompleteSessionToken,
    ) : PlacesSessionHandle

    companion object {
        // CommonStatusCodes values the Places SDK reuses. Kept as numbers so a
        // dependency bump cannot break the mapping at compile time; an
        // unrecognised code degrades to Unknown (honest retryable failure)
        // rather than being guessed into the wrong bucket.
        private const val CODE_NETWORK_ERROR = 7
        private const val CODE_DEVELOPER_ERROR = 10
        private const val CODE_TIMEOUT = 15
        private const val CODE_CANCELED = 16
        private const val CODE_API_NOT_CONNECTED = 17
        private const val CODE_QUOTA_EXCEEDED = 429
    }
}

/** Suspends on a Play Services [Task] without pulling in a coroutines adapter dependency. */
internal suspend fun <T> Task<T>.await(): T =
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { result -> continuation.resume(result) }
        addOnFailureListener { error -> continuation.resumeWithException(error) }
    }
