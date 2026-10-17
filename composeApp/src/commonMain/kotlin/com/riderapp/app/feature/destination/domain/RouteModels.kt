package com.riderapp.app.feature.destination.domain

import com.riderapp.app.feature.location.GeoPoint

// Provider-independent route-calculation models (brick 8, blueprint 02 §5
// `RoutingProvider`). Google Routes types (`Route`, protobuf Duration,
// `LatLng`, JSON payloads) must never appear here — they stay inside the
// Android provider adapter, alongside the polyline decoder.
//
// Privacy invariant (D-019/D-037 extended): route geometry and origin/
// destination addresses are personal travel data. Every model embedding a
// coordinate or free text overrides toString().

/**
 * Supported routing modes, provider-independent. The label is what the UI
 * shows — it is deliberately generic so a driving route is never presented as
 * a motorcycle-specific route (the provider calculated this mode, nothing
 * more is implied).
 */
enum class TravelMode(
    /** Honest, glanceable label for the mode actually requested. */
    val label: String,
) {
    /** Private motor vehicle. */
    Drive("Driving"),

    /** Motorised two-wheelers (the provider's own two-wheeler mode). */
    TwoWheeler("Two-wheeler"),

    Walking("Walking"),

    Bicycle("Bicycling"),
}

/**
 * One end of a route request: a display name plus a real point. The name comes
 * from the user's selection or from "My current location" — never fabricated.
 */
data class RoutePoint(
    val name: String,
    val point: GeoPoint,
) {
    init {
        require(name.isNotBlank()) { "route point name must not be blank" }
    }

    override fun toString(): String = "RoutePoint(name=<redacted>, point=$point)"
}

/** A route the provider actually calculated for one origin/destination/mode. */
data class RouteOption(
    /** Stable id within one calculation (provider order). */
    val id: String,
    /** Real route geometry, decoded and coordinate-validated by the data layer. */
    val points: List<GeoPoint>,
    /** Provider-reported distance; null only when the provider did not return one. */
    val distanceMeters: Long?,
    /** Provider-reported duration in seconds; null only when not returned. */
    val durationSeconds: Long?,
    val travelMode: TravelMode,
    /**
     * Turn-by-turn steps, when the provider returned them (brick 9). Empty
     * when the calculation used the preview-only field mask — a route with no
     * steps still previews and still navigates, just without maneuver
     * guidance. Steps are never invented client-side.
     */
    val steps: List<RouteStep> = emptyList(),
) {
    init {
        require(id.isNotBlank()) { "route option id must not be blank" }
        require(points.size >= MINIMUM_POINTS) { "route geometry must contain at least $MINIMUM_POINTS points" }
        if (distanceMeters != null) require(distanceMeters >= 0) { "distance must not be negative" }
        if (durationSeconds != null) require(durationSeconds >= 0) { "duration must not be negative" }
    }

    override fun toString(): String =
        "RouteOption(id=$id, points=${points.size}x GeoPoint(<redacted>), " +
            "distanceMeters=$distanceMeters, durationSeconds=$durationSeconds, travelMode=$travelMode, " +
            "steps=${steps.size})"

    companion object {
        /** A route line needs a start and an end; a single point is not a route. */
        const val MINIMUM_POINTS: Int = 2
    }
}

/**
 * One provider step of a route (turn-by-turn), part of the route data the
 * provider returned (brick 9). Only populated when the calculation requested
 * the navigation field mask; a route without steps navigates with
 * distance-only guidance.
 */
data class RouteStep(
    /** Stable id within one route ("step-0", "step-1", …). */
    val id: String,
    /** Provider instruction text, or null when the provider returned none. */
    val instruction: String?,
    /**
     * Normalized maneuver class. [RouteManeuver.Unknown] means the provider
     * returned a maneuver this app does not map — callers show the raw
     * instruction text (if any) rather than guessing an icon.
     */
    val maneuver: RouteManeuver,
    /** Step length in meters; null when the provider did not return one. */
    val distanceMeters: Long?,
    /** Step geometry (decoded + coordinate-validated). Empty when absent. */
    val points: List<GeoPoint>,
) {
    init {
        require(id.isNotBlank()) { "step id must not be blank" }
    }

    override fun toString(): String =
        "RouteStep(id=$id, instruction=${instruction?.length ?: 0} chars, " +
            "maneuver=$maneuver, distanceMeters=$distanceMeters, points=${points.size}x GeoPoint(<redacted>))"
}

/**
 * Provider-independent maneuver classes. The set is the subset this app can
 * render meaningfully; anything else maps to [Unknown] rather than being
 * guessed into a near-miss icon (blueprint: never fabricate).
 */
enum class RouteManeuver {
    Depart,
    Straight,
    TurnSlightLeft,
    TurnLeft,
    TurnSharpLeft,
    TurnSlightRight,
    TurnRight,
    TurnSharpRight,
    UTurnLeft,
    UTurnRight,
    Roundabout,
    Merge,
    Fork,
    Ramp,
    Ferry,
    Arrive,

    /** Provider returned a maneuver this app does not map. Never guessed. */
    Unknown,
}

/**
 * The temporary planning result shown by the route preview. This is NOT a
 * ride, NOT a navigation session, and NOT persisted anywhere.
 */
data class RoutePreview(
    val origin: RoutePoint,
    val destination: RoutePoint,
    val travelMode: TravelMode,
    /** Provider-returned alternatives first; index 0 is always the primary route. */
    val options: List<RouteOption>,
    val selectedIndex: Int,
) {
    init {
        require(options.isNotEmpty()) { "a preview must contain at least one route option" }
        require(selectedIndex in options.indices) { "selected index must reference an existing option" }
    }

    val selected: RouteOption get() = options[selectedIndex]

    override fun toString(): String =
        "RoutePreview(origin=${origin.name.length} chars, destination=${destination.name.length} chars, " +
            "travelMode=$travelMode, options=${options.size}, selectedIndex=$selectedIndex)"
}

/** The route request itself: real endpoints + the mode honestly requested. */
data class RouteRequest(
    val origin: RoutePoint,
    val destination: RoutePoint,
    val travelMode: TravelMode,
)

/**
 * Route-calculation failures mapped to recoverable, honest outcomes.
 * Same `Result.failure` convention as the other feature error hierarchies.
 */
sealed class RouteError(
    message: String,
    open val debugDetails: String? = null,
    override val cause: Throwable? = null,
) : Exception(message, cause) {
    /** Blank/invalid endpoints or an unsupported mode for this provider. */
    class InvalidRequest(
        override val debugDetails: String? = null,
    ) : RouteError("Invalid route request", debugDetails, null)

    /** The provider knows both endpoints but no route connects them. */
    class NoRouteFound(
        override val debugDetails: String? = null,
    ) : RouteError("No route found", debugDetails, null)

    /** No route key / restriction verification in this build — explicit setup state. */
    class NotConfigured(
        val reason: String,
        override val debugDetails: String? = null,
    ) : RouteError("Route provider not configured", debugDetails, null)

    /** This platform build ships no routing implementation. Never faked. */
    class PlatformUnavailable(
        val reason: String,
        override val debugDetails: String? = null,
    ) : RouteError("Routing unavailable on this platform", debugDetails, null)

    class NetworkError(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : RouteError("Network error", debugDetails, cause)

    /** The request timed out; nothing was received, nothing is shown. */
    class Timeout(
        override val debugDetails: String? = null,
    ) : RouteError("Route request timed out", debugDetails, null)

    /** Key rejected or restricted away from this endpoint: misconfiguration. */
    class ConfigurationError(
        override val debugDetails: String? = null,
    ) : RouteError("Route provider rejected the request", debugDetails, null)

    /** Quota exhausted or throttled. */
    class QuotaExceeded(
        override val debugDetails: String? = null,
    ) : RouteError("Routing quota exceeded", debugDetails, null)

    /** Payload unreadable or geometry malformed — rejected, never rendered. */
    class MalformedResponse(
        override val debugDetails: String? = null,
    ) : RouteError("Malformed route response", debugDetails, null)

    /** Request superseded by a newer destination/origin/mode; drop it silently. */
    class Cancelled(
        override val debugDetails: String? = null,
    ) : RouteError("Route request cancelled", debugDetails, null)

    class Unknown(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : RouteError("Route calculation failed", debugDetails, cause)

    /** Short, safe-to-display message. No coordinates, no payloads, no codes. */
    fun toUserMessage(): String =
        when (this) {
            is InvalidRequest -> "That starting point and destination can't be routed."
            is NoRouteFound -> "No route was found between those points. Try another origin or destination."
            is NotConfigured -> reason
            is PlatformUnavailable -> reason
            is NetworkError -> "Can't reach the network. Check your connection and try again."
            is Timeout -> "The route took too long to calculate. Try again."
            is ConfigurationError -> "Route calculation isn't set up correctly for this build."
            is QuotaExceeded -> "Route calculation is temporarily busy. Try again shortly."
            is MalformedResponse -> "The route came back in a form we couldn't read. Try again."
            is Cancelled -> "The route request was cancelled."
            is Unknown -> "Something went wrong. Please try again."
        }

    override fun toString(): String = "${this::class.simpleName}: ${toUserMessage()}"
}
