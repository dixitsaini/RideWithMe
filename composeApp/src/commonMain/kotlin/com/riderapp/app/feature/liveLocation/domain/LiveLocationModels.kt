package com.riderapp.app.feature.liveLocation.domain

import com.riderapp.app.feature.location.GeoPoint
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One member's latest published location for a specific ride generation
 * (brick 7, ADR/D-042). The Firestore document at
 * `activeRides/{groupId}/locations/{uid}` holds exactly this shape —
 * latest-value-only, no history. `toString` inherits the coordinate
 * redaction from [GeoPoint] (D-019).
 */
data class SharedRiderLocation(
    /** Authenticated UID of the member this location belongs to. */
    val uid: String,
    val point: GeoPoint,
    /** Horizontal accuracy radius in meters (platform-reported). */
    val accuracyMeters: Float,
    /** Wall-clock time the fix was taken (epoch millis). */
    val updatedAtMillis: Long,
    /**
     * `startedAt` of the active ride this fix belongs to. Rules enforce it
     * equals the current ride's generation, so a previous ride's documents
     * are invisible to a current ride's query.
     */
    val rideStartedAtMillis: Long,
)

/**
 * How old a shared location is relative to "now". Freshness is always
 * paired with a text label in the UI (D-013) — a colored dot alone never
 * communicates state.
 */
enum class LocationFreshness {
    /** [LiveLocationPolicy.FRESH_WINDOW_MS] old or younger. */
    Fresh,

    /** Older than Fresh but within [LiveLocationPolicy.STALE_WINDOW_MS]. */
    Stale,

    /** Older than Stale; members may still see the pin, labeled expired. */
    Expired,
}

/**
 * Freshness of [updatedAtMillis] as of [nowMillis]. Pure — deterministic
 * under a fixed clock (AppClock injection).
 */
fun freshnessAt(
    updatedAtMillis: Long,
    nowMillis: Long,
): LocationFreshness {
    val age = nowMillis - updatedAtMillis
    return when {
        age <= LiveLocationPolicy.FRESH_WINDOW_MS -> LocationFreshness.Fresh
        age <= LiveLocationPolicy.STALE_WINDOW_MS -> LocationFreshness.Stale
        else -> LocationFreshness.Expired
    }
}

/**
 * Great-circle distance in meters between two points (haversine, mean
 * earth radius). Pure; used by [LiveLocationPolicy] and map UI to decide
 * movement-based publishes and to label pin separation. Inputs are already
 * range-validated by [GeoPoint]'s init block.
 */
fun distanceMeters(
    a: GeoPoint,
    b: GeoPoint,
): Double {
    val earthRadiusMeters = 6_371_000.0
    val dLat = degreesToRadians(b.latitude - a.latitude)
    val dLon = degreesToRadians(b.longitude - a.longitude)
    val latA = degreesToRadians(a.latitude)
    val latB = degreesToRadians(b.latitude)
    val h =
        sin(dLat / 2) * sin(dLat / 2) +
            cos(latA) * cos(latB) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * earthRadiusMeters * atan2(sqrt(h), sqrt(1 - h))
}

private const val PI = 3.141592653589793

private fun degreesToRadians(degrees: Double): Double = degrees * PI / 180.0

/**
 * Live-location failures mapped from pre-checks, the platform location
 * stream, and storage. Extends Exception so repositories return them
 * through Kotlin's [Result.failure] (same convention as bricks 4–6).
 * [toUserMessage] is the only thing the UI may show; [debugDetails] never is.
 */
sealed class LiveLocationError(
    message: String,
    open val debugDetails: String? = null,
    override val cause: Throwable? = null,
) : Exception(message, cause) {
    /** No authenticated user. */
    class NotAuthenticated(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : LiveLocationError("Not signed in", debugDetails, cause)

    /** Group id blank, over-long, or containing a path separator. */
    class InvalidGroupId(
        override val debugDetails: String? = null,
    ) : LiveLocationError("Invalid group id", debugDetails, null)

    /** Caller is not a current member of the group (rules denied). */
    class NotAuthorized(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : LiveLocationError("Not authorized", debugDetails, cause)

    /** Foreground location permission not granted (foreground-only, D-042). */
    class PermissionDenied(
        override val debugDetails: String? = null,
    ) : LiveLocationError("Location permission not granted", debugDetails, null)

    /** Device location services are off. */
    class ServicesDisabled(
        override val debugDetails: String? = null,
    ) : LiveLocationError("Location services are off", debugDetails, null)

    class NetworkError(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : LiveLocationError("Network error", debugDetails, cause)

    /** The underlying location provider failed (e.g. Play services missing). */
    class ProviderFailure(
        val reason: String,
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : LiveLocationError("Location unavailable", debugDetails, cause)

    /** Live location has no implementation on this platform in this build. */
    class PlatformUnavailable(
        val reason: String,
        override val debugDetails: String? = null,
    ) : LiveLocationError("Live location unavailable", debugDetails, null)

    class Unknown(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : LiveLocationError("Unknown error", debugDetails, cause)

    /** Short, safe-to-display message. No codes, no UIDs, no coordinates. */
    fun toUserMessage(): String =
        when (this) {
            is NotAuthenticated -> "Sign in to share your location."
            is InvalidGroupId -> "That group doesn't look right. Open it from your groups list."
            is NotAuthorized -> "You don't have access to this group's live map."
            is PermissionDenied -> "Allow location access to share your position with the group."
            is ServicesDisabled -> "Turn on location services to share your position."
            is NetworkError -> "Can't reach the network. Check your connection and try again."
            is ProviderFailure -> "Location isn't available right now. Try again."
            is PlatformUnavailable -> reason
            is Unknown -> "Something went wrong. Please try again."
        }

    override fun toString(): String = "${this::class.simpleName}: ${toUserMessage()}"
}
