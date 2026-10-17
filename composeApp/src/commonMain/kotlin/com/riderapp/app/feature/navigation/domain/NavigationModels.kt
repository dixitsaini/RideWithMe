package com.riderapp.app.feature.navigation.domain

import com.riderapp.app.feature.destination.domain.RouteManeuver
import com.riderapp.app.feature.destination.domain.RoutePoint
import com.riderapp.app.feature.destination.domain.RoutePreview
import com.riderapp.app.feature.destination.domain.RouteStep
import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.GeoPoint

// Provider-independent navigation-session models (brick 9, blueprint 02 §5).
// Google Routes types (`Route`, `Maneuver`, protobuf Duration) never appear
// here — they stay inside the Android provider adapter (brick 8 boundary).
// Route/step shapes live in the destination domain (the provider contract
// owns them); this package owns the session lifecycle, guidance and blockers.
//
// Domain separation (blueprint 04 / D-044): a navigation session is NOT an
// active ride and NOT a recorded trip. Opening the map, the destination
// planner, the route preview or the trip history creates none of the three.
// Only an explicit Start Navigation action (exactly once) creates a session;
// only an explicit End (or a real arrival the user confirms) finalizes a
// recorded trip.
//
// Privacy invariant (D-019/D-037): every model embedding a coordinate or a
// free-text place name overrides toString() with redactions. Guidance text
// the provider supplied is personal travel data too.

/**
 * Lifecycle of one navigation session. A session is created by
 * [StartNavigation] and ends in exactly one terminal phase — it is never
 * silently revived and never resurrected by Back/close/cancel.
 *
 * - [Preparing]: the session was accepted but no usable fix has been
 *   projected onto the route yet (permission, services, or first fix still
 *   outstanding). No distance/ETA claims are made in this phase.
 * - [Navigating]: a fix has been projected onto the route; guidance is real.
 * - [Paused]: the user paused. Fixes are still consumed for progress but are
 *   NOT recorded into the trip (blueprint: pause excludes time and samples).
 * - [Arrived]: the projected remaining distance fell below the arrival
 *   radius. The trip is not finalized until the user confirms End.
 * - [Cancelled]: the user cancelled navigation. The in-progress trip
 *   recording is discarded (never presented as a completed trip) and any
 *   active ride is left untouched (blueprint: cancel navigation ≠ end ride).
 * - [Ended]: the user confirmed End. The trip is finalized and persisted
 *   locally (D-044: local-only storage, never uploaded).
 */
enum class NavigationPhase {
    Preparing,
    Navigating,
    Paused,
    Arrived,
    Cancelled,
    Ended,
}

/** Terminal phases end a session for good. */
val NavigationPhase.isTerminal: Boolean
    get() = this == NavigationPhase.Cancelled || this == NavigationPhase.Ended

/** Why the session cannot currently produce guidance. Typed, log-safe. */
sealed interface NavigationBlocker {
    /** Foreground location permission is not granted yet. */
    data object PermissionRequired : NavigationBlocker

    /** Permission was denied permanently; only system Settings can recover. */
    data object PermissionBlocked : NavigationBlocker

    /** Device location services are off. */
    data object ServicesDisabled : NavigationBlocker

    /** This platform build ships no location implementation. */
    data class PlatformUnavailable(
        val reason: String,
    ) : NavigationBlocker

    /** The stream is alive but no usable fix has arrived yet. */
    data object WaitingForFix : NavigationBlocker

    /** The last operation failed at a typed boundary; safe to retry. */
    data class ProviderError(
        val reason: String,
    ) : NavigationBlocker
}

/**
 * Real-time guidance derived from the projected fix and the current step.
 * Every field is either real or null — a missing value is shown as "—", never
 * estimated from invented speed or fake traffic.
 */
data class NavigationGuidance(
    /** Current step, or null when the route carries no step data. */
    val step: RouteStep?,
    /** Meters left along the route to the end of [step]; null without steps. */
    val distanceToStepEndMeters: Double?,
    /** Meters left along the route to the destination. Real once projected. */
    val remainingDistanceMeters: Double?,
    /**
     * Remaining time in seconds, honestly derived from the provider's
     * duration and the fraction of the route left (see
     * [RouteProgress.estimatedRemainingSeconds]). Null when the provider did
     * not return a duration or no projection exists yet.
     */
    val estimatedRemainingSeconds: Long?,
    /** Perpendicular offset from the route polyline at the last projection. */
    val offRouteMeters: Double?,
) {
    override fun toString(): String =
        "NavigationGuidance(step=${step?.id}, distanceToStepEndMeters=$distanceToStepEndMeters, " +
            "remainingDistanceMeters=$remainingDistanceMeters, " +
            "estimatedRemainingSeconds=$estimatedRemainingSeconds, offRouteMeters=$offRouteMeters)"
}

/**
 * Live trip-recording counters surfaced during navigation (blueprint: the
 * user sees the distance and time actually travelled so far). All values are
 * computed from real recorded samples only.
 */
data class TripProgress(
    /** Geodesic distance of recorded samples so far, meters. */
    val distanceMeters: Double,
    /** Pause-aware elapsed time so far, seconds (paused time excluded). */
    val elapsedSeconds: Long,
    /** Number of samples accepted into the recording. */
    val sampleCount: Int,
    /** True while the session phase is [NavigationPhase.Paused]. */
    val paused: Boolean,
) {
    init {
        require(distanceMeters >= 0) { "distance must not be negative" }
        require(elapsedSeconds >= 0) { "elapsed time must not be negative" }
        require(sampleCount >= 0) { "sample count must not be negative" }
    }

    override fun toString(): String =
        "TripProgress(distanceMeters=$distanceMeters, elapsedSeconds=$elapsedSeconds, " +
            "sampleCount=$sampleCount, paused=$paused)"
}

/**
 * One live navigation session. Immutable value; the session orchestrator
 * produces new instances as fixes arrive.
 *
 * [preview] is the route the user actually selected in the destination
 * planner — the session never recalculates behind the user's back and never
 * swaps the route silently. Off-route is surfaced as guidance; a genuine
 * re-route requires a new explicit action.
 */
data class NavigationSessionState(
    val phase: NavigationPhase,
    val preview: RoutePreview,
    val guidance: NavigationGuidance? = null,
    val trip: TripProgress = TripProgress(distanceMeters = 0.0, elapsedSeconds = 0, sampleCount = 0, paused = false),
    /** Current blocker, non-null exactly while guidance cannot be produced. */
    val blocker: NavigationBlocker? = null,
    /** Set once the session is [NavigationPhase.Arrived] or later. */
    val arrived: Boolean = false,
    /**
     * One-shot user-facing banner (safe to log). Cleared by the UI after it
     * is shown; the session never re-raises it.
     */
    val message: String? = null,
) {
    /** The route actually being navigated (the user's selected option). */
    val routePoints: List<GeoPoint> get() = preview.selected.points

    val travelMode: TravelMode get() = preview.travelMode

    val origin: RoutePoint get() = preview.origin

    val destination: RoutePoint get() = preview.destination

    override fun toString(): String =
        "NavigationSessionState(phase=$phase, guidance=$guidance, trip=$trip, " +
            "blocker=$blocker, arrived=$arrived, message=${message?.length ?: 0} chars)"
}

/**
 * Entry point for a new session: the preview the user confirmed plus the
 * explicit action that creates it. Nothing else in the app constructs this —
 * which is exactly how "opening a route preview never starts navigation"
 * is enforced.
 */
data class StartNavigation(
    val preview: RoutePreview,
) {
    override fun toString(): String = "StartNavigation(preview=$preview)"
}

/** Typed navigation-session failures. No coordinates, no payloads. */
sealed class NavigationError(
    message: String,
    open val debugDetails: String? = null,
    override val cause: Throwable? = null,
) : Exception(message, cause) {
    /** Blank/invalid session input (e.g. a preview with no geometry). */
    class InvalidSession(
        override val debugDetails: String? = null,
    ) : NavigationError("Invalid navigation session", debugDetails, null)

    /** A session is already active; a second one is never started. */
    class AlreadyActive(
        override val debugDetails: String? = null,
    ) : NavigationError("A navigation session is already active", debugDetails, null)

    /** No session exists where one was required (end/pause on idle). */
    class NoActiveSession(
        override val debugDetails: String? = null,
    ) : NavigationError("No navigation session is active", debugDetails, null)

    /** Location contract could not produce fixes (typed cause carried). */
    class LocationUnavailable(
        val reason: String,
        override val debugDetails: String? = null,
    ) : NavigationError("Location is unavailable for navigation", debugDetails, null)

    /** Trip persistence failed (local storage). The session still ends. */
    class TripPersistenceFailed(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : NavigationError("The trip could not be saved on this device", debugDetails, cause)

    class Unknown(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : NavigationError("Navigation failed", debugDetails, cause)

    /** Short, safe-to-display message. No coordinates, no payloads, no codes. */
    fun toUserMessage(): String =
        when (this) {
            is InvalidSession -> "This route can't be navigated. Pick a route again."
            is AlreadyActive -> "Navigation is already running."
            is NoActiveSession -> "There is no navigation to continue."
            is LocationUnavailable -> reason
            is TripPersistenceFailed -> "Navigation ended, but the trip couldn't be saved on this device."
            is Unknown -> "Something went wrong. Please try again."
        }

    override fun toString(): String = "${this::class.simpleName}: ${toUserMessage()}"
}
