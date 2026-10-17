package com.riderapp.app.feature.destination.domain

import com.riderapp.app.feature.location.GeoPoint

// Provider-independent destination-search models (brick 8, blueprint 02 §5
// `PlaceSearchProvider`). Google Places types (`Place`, `AutocompletePrediction`,
// `LatLng`, session tokens, …) must never appear here — they stay inside the
// Android provider adapter.
//
// Privacy invariant (D-019, extended by brick 8): a destination is often a
// home/work address or another personal place. Every model that embeds free
// text or a coordinate overrides toString() so an accidental log of the model
// leaks nothing: no addresses, no names, no coordinates.

/** Smallest query the provider will be asked to autocomplete. */
const val DESTINATION_QUERY_MIN_LENGTH: Int = 3

/** Longest query accepted; anything longer is pathological, not useful. */
const val DESTINATION_QUERY_MAX_LENGTH: Int = 120

private val whitespaceRun = Regex("\\s+")

/**
 * Normalizes raw search input before it becomes a request:
 * trimmed, internal whitespace collapsed to single spaces, case preserved
 * (the provider is the authority on matching). Returns an empty string when
 * nothing usable remains. Normalization never invents content.
 */
fun normalizeDestinationQuery(raw: String): String = raw.trim().replace(whitespaceRun, " ")

/**
 * A validated, normalized destination search query.
 *
 * Use [DestinationQuery.from] — it is the only supported entry point, so every
 * query reaching a provider has already passed length normalization.
 */
data class DestinationQuery private constructor(
    val text: String,
) {
    companion object {
        /** Returns a normalized query, or null when it is out of the accepted length range. */
        fun from(raw: String): DestinationQuery? {
            val normalized = normalizeDestinationQuery(raw)
            if (normalized.length < DESTINATION_QUERY_MIN_LENGTH) return null
            if (normalized.length > DESTINATION_QUERY_MAX_LENGTH) return null
            return DestinationQuery(normalized)
        }
    }
}

/**
 * One autocomplete suggestion. Carries only display text plus the provider
 * reference needed to resolve real coordinates — never a fabricated point.
 */
data class DestinationSuggestion(
    /** Opaque provider reference (Places place ID); resolved only on selection. */
    val id: String,
    /** Headline text (name or first address line) as the provider formatted it. */
    val primaryText: String,
    /** Secondary text (locality/administrative lines) as formatted, may be blank. */
    val secondaryText: String = "",
) {
    init {
        require(id.isNotBlank()) { "suggestion id must not be blank" }
        require(primaryText.isNotBlank()) { "suggestion primary text must not be blank" }
    }

    /**
     * Redacted: the texts ARE the searched address (D-015/D-019 extension —
     * "address" is one of the sanitizer's sensitive keys, and a model toString
     * must be safe even if a logger forgets to sanitize).
     */
    override fun toString(): String = "DestinationSuggestion(id=$id, primary=<redacted>, secondary=<redacted>)"
}

/**
 * A resolved destination the user explicitly selected: its real coordinates
 * from the provider plus display text. [point] is provider-returned geography,
 * never estimated or defaulted.
 */
data class SelectedDestination(
    val id: String,
    val name: String,
    val address: String,
    val point: GeoPoint,
) {
    init {
        require(id.isNotBlank()) { "destination id must not be blank" }
        require(name.isNotBlank()) { "destination name must not be blank" }
    }

    override fun toString(): String = "SelectedDestination(id=$id, name=<redacted>, address=<redacted>, point=$point)"
}

/**
 * Destination-search failures mapped to recoverable, honest outcomes.
 * Extends Exception so repositories can return them through [Result.failure]
 * (same convention as `AuthError`, `GroupError`, `RideError`).
 * [toUserMessage] is the only thing the UI may show; [debugDetails] never is.
 */
sealed class DestinationError(
    message: String,
    open val debugDetails: String? = null,
    override val cause: Throwable? = null,
) : Exception(message, cause) {
    /** Query too short/empty, or otherwise unusable before any request. */
    class InvalidQuery(
        override val debugDetails: String? = null,
    ) : DestinationError("Invalid search query", debugDetails, null)

    /** The provider answered with zero matching places. A real, non-error state. */
    class NoResults(
        override val debugDetails: String? = null,
    ) : DestinationError("No matching places", debugDetails, null)

    /** The selected place exists but has no usable coordinates for routing. */
    class LocationUnavailable(
        override val debugDetails: String? = null,
    ) : DestinationError("Selected place has no coordinates", debugDetails, null)

    /** No Places key/configuration in this build — explicit setup state. */
    class NotConfigured(
        val reason: String,
        override val debugDetails: String? = null,
    ) : DestinationError("Search provider not configured", debugDetails, null)

    /** This platform build ships no search implementation. Never faked. */
    class PlatformUnavailable(
        val reason: String,
        override val debugDetails: String? = null,
    ) : DestinationError("Search unavailable on this platform", debugDetails, null)

    class NetworkError(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : DestinationError("Network error", debugDetails, cause)

    /** The provider did not answer in time; nothing was received, nothing is shown. */
    class Timeout(
        override val debugDetails: String? = null,
    ) : DestinationError("Search request timed out", debugDetails, null)

    /** Provider rejected the key (restriction/permission), i.e. misconfiguration. */
    class ConfigurationError(
        override val debugDetails: String? = null,
    ) : DestinationError("Search provider rejected the request", debugDetails, null)

    /** Quota exhausted or requests throttled — recoverable later, never silent. */
    class QuotaExceeded(
        override val debugDetails: String? = null,
    ) : DestinationError("Search quota exceeded", debugDetails, null)

    /** Provider returned a payload we refuse to interpret. */
    class MalformedResponse(
        override val debugDetails: String? = null,
    ) : DestinationError("Malformed provider response", debugDetails, null)

    /** Request was superseded/cancelled; the caller must drop it silently. */
    class Cancelled(
        override val debugDetails: String? = null,
    ) : DestinationError("Search cancelled", debugDetails, null)

    class Unknown(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : DestinationError("Search failed", debugDetails, cause)

    /** Short, safe-to-display message. No addresses, no payloads, no codes. */
    fun toUserMessage(): String =
        when (this) {
            is InvalidQuery -> "Type at least $DESTINATION_QUERY_MIN_LENGTH characters to search."
            is NoResults -> "No places match that search. Try a different name or address."
            is LocationUnavailable -> "That place has no location we can route to."
            is NotConfigured -> reason
            is PlatformUnavailable -> reason
            is NetworkError -> "Can't reach the network. Check your connection and try again."
            is Timeout -> "The search took too long. Try again."
            is ConfigurationError -> "Destination search isn't set up correctly for this build."
            is QuotaExceeded -> "Destination search is temporarily busy. Try again shortly."
            is MalformedResponse -> "Destination search returned something we couldn't read. Try again."
            is Cancelled -> "The search was cancelled."
            is Unknown -> "Something went wrong. Please try again."
        }

    override fun toString(): String = "${this::class.simpleName}: ${toUserMessage()}"
}
