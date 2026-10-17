package com.riderapp.app.feature.destination.data

/**
 * Seam over the Google Places SDK so the destination-search repository can be
 * unit-tested with a fake gateway (brick 8).
 *
 * The seam exists because the Places SDK is Android-only, needs a live API
 * key, and bills per call — none of which a JVM test may touch. Nothing on
 * this seam may log a query, place id, or returned text (D-019).
 */
interface PlacesGateway {
    /** Starts a new autocomplete session; one session spans typing + one resolve. */
    fun newSession(): PlacesSessionHandle

    /** Autocomplete for a non-blank query inside an open session. */
    suspend fun autocomplete(
        query: String,
        session: PlacesSessionHandle,
    ): List<PlacePredictionDto>

    /**
     * Resolves a provider reference into real coordinates and formatted text.
     * Concludes the session from the provider's point of view.
     */
    suspend fun fetchPlace(
        placeId: String,
        session: PlacesSessionHandle,
    ): PlaceDetailsDto
}

/** Opaque handle for one autocomplete session. Never serialised or logged. */
interface PlacesSessionHandle

/** One autocomplete prediction as the seam reports it. */
data class PlacePredictionDto(
    val placeId: String,
    val primaryText: String,
    val secondaryText: String,
)

/** Resolved place details. Null coordinates mean the provider gave no location. */
data class PlaceDetailsDto(
    val placeId: String,
    val name: String,
    val formattedAddress: String,
    val latitude: Double?,
    val longitude: Double?,
)

/**
 * Classified provider failure. The [status] carries the only information the
 * repository needs to choose a [com.riderapp.app.feature.destination.domain
 * .DestinationError]; no message or payload is attached, so nothing sensitive
 * can leak through an exception string (D-019).
 */
class PlacesGatewayException(
    val status: PlacesGatewayStatus,
    cause: Throwable? = null,
) : Exception("Places gateway failure", cause)

/**
 * Provider failure categories mapped from the Places SDK's status codes.
 * Numeric SDK constants stay inside the Google adapter; the repository logic
 * and its tests speak only this enum.
 */
enum class PlacesGatewayStatus {
    Network,
    Timeout,
    QuotaExceeded,

    /** The provider rejected the request as build/key misconfiguration. */
    Configuration,

    /** The key or API is disabled/absent, or the SDK was never initialised. */
    NotConfigured,
    InvalidArgument,
    NotFound,
    Cancelled,
    Unknown,
}
