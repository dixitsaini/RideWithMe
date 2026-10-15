package com.riderapp.app.feature.ride.domain

import kotlinx.datetime.Instant

/**
 * Maximum accepted group-id length for a ride operation. Firestore
 * auto-ids are 20 characters; the bound only rejects pathological input
 * before any storage call (storage rules are the authority either way).
 */
const val RIDE_GROUP_ID_MAX_LENGTH: Int = 128

/**
 * The one active ride of a riding group. Its Firestore document at
 * `activeRides/{groupId}` exists if and only if the ride is active —
 * existence *is* the active state (ADR-013). There is no mutable `status`
 * field and no ended-ride record in this brick; ending deletes the
 * document, and the absence of the document is authoritative.
 *
 * [startedBy] is the authenticated UID of whichever current group member
 * started the ride. [startedByName] is that user's display name at start
 * time, or null when the auth profile had none — never fabricated.
 */
data class ActiveRide(
    val groupId: String,
    val startedBy: String,
    val startedByName: String?,
    val startedAt: Instant,
)

/**
 * Outcome of a start request. [created] distinguishes a freshly created
 * ride from a previously existing one so the UI can tell an idempotent
 * retry ("a ride was already running — continuing it") apart from a real
 * first start, instead of claiming a success that did not happen.
 */
data class RideStartResult(
    val ride: ActiveRide,
    val created: Boolean,
)

/**
 * Ride lifecycle failures mapped from storage and pre-checks. Extends
 * Exception so repositories can return them through Kotlin's
 * [Result.failure] (same convention as brick 4's
 * [com.riderapp.app.feature.auth.domain.AuthError] and brick 5's
 * GroupError). [toUserMessage] is the only thing the UI may show;
 * [debugDetails] never is.
 */
sealed class RideError(
    message: String,
    open val debugDetails: String? = null,
    override val cause: Throwable? = null,
) : Exception(message, cause) {
    /** No authenticated user — rides require a signed-in account. */
    class NotAuthenticated(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : RideError("Not signed in", debugDetails, cause)

    /** Group id blank, over-long, or containing a path separator. */
    class InvalidGroupId(
        override val debugDetails: String? = null,
    ) : RideError("Invalid group id", debugDetails, null)

    /** Storage denied the operation (not a member of that group). */
    class NotAuthorized(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : RideError("Not authorized", debugDetails, cause)

    class NetworkError(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : RideError("Network error", debugDetails, cause)

    /** Rides have no implementation on this platform/target in this build. */
    class PlatformUnavailable(
        val reason: String,
        override val debugDetails: String? = null,
    ) : RideError("Rides unavailable", debugDetails, null)

    class Unknown(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : RideError("Unknown error", debugDetails, cause)

    /** Short, safe-to-display message. No codes, no UIDs, no payloads. */
    fun toUserMessage(): String =
        when (this) {
            is NotAuthenticated -> "Sign in to start or end rides."
            is InvalidGroupId -> "That group doesn't look right. Open it from your groups list."
            is NotAuthorized -> "You don't have access to this group's ride."
            is NetworkError -> "Can't reach the network. Check your connection and try again."
            is PlatformUnavailable -> reason
            is Unknown -> "Something went wrong. Please try again."
        }

    override fun toString(): String = "${this::class.simpleName}: ${toUserMessage()}"
}
