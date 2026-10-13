package com.riderapp.app.feature.groups.domain

import kotlinx.datetime.Instant

/** Maximum accepted group name length (characters, after trimming). */
const val GROUP_NAME_MAX_LENGTH: Int = 50

/**
 * A riding group. The document is immutable apart from nothing at all in this
 * brick: group rename/dissolve are deliberately unsupported (see ADR-012), and
 * member counts are never stored — they are derived from the membership query
 * so they can never drift.
 */
data class RiderGroup(
    val id: String,
    val name: String,
    val ownerUid: String,
    val createdAt: Instant,
)

/**
 * The single owner of a group (its creator). Everyone else is a member.
 * Roles are written once at membership creation and never mutated, which is
 * what lets the security rules keep them trustworthy.
 */
enum class MembershipRole {
    OWNER,
    MEMBER,
    ;

    /** Owners create invitation codes; members cannot. */
    val canInvite: Boolean
        get() = this == OWNER

    /**
     * Members may leave. The owner may not (there is no ownership transfer in
     * this brick, and leaving would orphan the group) — see [GroupError.OwnerCannotLeave].
     */
    val canLeave: Boolean
        get() = this == MEMBER
}

/**
 * One user's membership in one group. The document exists in Firestore if and
 * only if the membership exists — existence *is* membership.
 *
 * [joinedViaCode] records which invitation admitted this member (null for the
 * owner who created the group). The security rules read it back to couple
 * invitation redemption and membership creation into a single atomic batch.
 */
data class GroupMember(
    val groupId: String,
    val uid: String,
    val role: MembershipRole,
    val displayName: String?,
    val joinedAt: Instant,
    val joinedViaCode: String?,
)

/** A group as seen by its current member: group metadata plus my role. */
data class MyGroup(
    val group: RiderGroup,
    val myRole: MembershipRole,
    val memberCount: Int,
)

/** Group detail payload: the group, its members, and the viewer's role. */
data class GroupDetails(
    val group: RiderGroup,
    val members: List<GroupMember>,
    val myRole: MembershipRole,
) {
    val memberCount: Int
        get() = members.size
}

/** Persisted invitation lifecycle. Expiry is derived, never written. */
enum class InvitationStatus {
    /** Created and not yet redeemed or revoked. */
    PENDING,

    /** Redeemed exactly once; the code can never be used again. */
    ACCEPTED,

    /** Cancelled by the group owner before redemption. */
    REVOKED,
}

/**
 * Invitation state as the UI must show it: [InvitationStatus.PENDING] codes
 * whose deadline has passed are *displayed* as [EXPIRED] without a write —
 * the authoritative expiry check happens in the security rules at redemption.
 */
enum class InvitationDisplayStatus {
    PENDING,
    EXPIRED,
    ACCEPTED,
    REVOKED,
}

/**
 * A single-use invitation code. The code is also the Firestore document ID, so
 * reading it requires knowing the code (an unguessable 12-character value from
 * a 32-character alphabet ≈ 60 bits) — see [InvitationCodes].
 */
data class GroupInvitation(
    val code: String,
    val groupId: String,
    /** Group name snapshot taken at creation: the invitee cannot read the group document yet. */
    val groupName: String,
    val invitedByUid: String,
    val invitedByName: String?,
    val status: InvitationStatus,
    val createdAt: Instant,
    val expiresAt: Instant,
    /** UID that redeemed the code, once accepted. */
    val redeemedBy: String?,
) {
    fun isExpiredAt(now: Instant): Boolean = status == InvitationStatus.PENDING && now >= expiresAt

    /** True only while the code can still be redeemed by anyone. */
    fun isRedeemableAt(now: Instant): Boolean = status == InvitationStatus.PENDING && now < expiresAt

    fun displayStatusAt(now: Instant): InvitationDisplayStatus =
        when (status) {
            InvitationStatus.PENDING -> if (isExpiredAt(now)) InvitationDisplayStatus.EXPIRED else InvitationDisplayStatus.PENDING
            InvitationStatus.ACCEPTED -> InvitationDisplayStatus.ACCEPTED
            InvitationStatus.REVOKED -> InvitationDisplayStatus.REVOKED
        }
}

/**
 * Group/membership/invitation failures mapped from storage and policy checks.
 * Extends Exception so repositories can return them through Kotlin's
 * [Result.failure] (same convention as brick 4's [com.riderapp.app.feature.auth.domain.AuthError]).
 * [toUserMessage] is the only thing the UI may show; [debugDetails] never is.
 */
sealed class GroupError(
    message: String,
    open val debugDetails: String? = null,
    override val cause: Throwable? = null,
) : Exception(message, cause) {
    /** No authenticated user — groups require a signed-in account. */
    class NotAuthenticated(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : GroupError("Not signed in", debugDetails, cause)

    /** Group name empty or longer than [GROUP_NAME_MAX_LENGTH]. */
    class InvalidGroupName(
        override val debugDetails: String? = null,
    ) : GroupError("Invalid group name", debugDetails, null)

    /** Entered code is not a syntactically valid invitation code. */
    class InvalidInvitationCode(
        override val debugDetails: String? = null,
    ) : GroupError("Invalid invitation code", debugDetails, null)

    class GroupNotFound(
        override val debugDetails: String? = null,
    ) : GroupError("Group not found", debugDetails, null)

    /** Storage denied the operation (not a member, not the owner, or signed out). */
    class NotAuthorized(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : GroupError("Not authorized", debugDetails, cause)

    class InvitationNotFound(
        override val debugDetails: String? = null,
    ) : GroupError("Invitation not found", debugDetails, null)

    class InvitationExpired(
        override val debugDetails: String? = null,
    ) : GroupError("Invitation expired", debugDetails, null)

    class InvitationAlreadyUsed(
        override val debugDetails: String? = null,
    ) : GroupError("Invitation already used", debugDetails, null)

    class InvitationRevoked(
        override val debugDetails: String? = null,
    ) : GroupError("Invitation revoked", debugDetails, null)

    class AlreadyMember(
        override val debugDetails: String? = null,
    ) : GroupError("Already a member", debugDetails, null)

    class OwnerCannotLeave(
        override val debugDetails: String? = null,
    ) : GroupError("Owner cannot leave", debugDetails, null)

    class NetworkError(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : GroupError("Network error", debugDetails, cause)

    /** Groups have no implementation on this platform/target in this build. */
    class PlatformUnavailable(
        val reason: String,
        override val debugDetails: String? = null,
    ) : GroupError("Groups unavailable", debugDetails, null)

    class Unknown(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : GroupError("Unknown error", debugDetails, cause)

    /** Short, safe-to-display message. No codes, no UIDs, no payloads. */
    fun toUserMessage(): String =
        when (this) {
            is NotAuthenticated -> "Sign in to create or join groups."
            is InvalidGroupName -> "Group names must be 1 to $GROUP_NAME_MAX_LENGTH characters."
            is InvalidInvitationCode -> "That invitation code doesn't look right. Check it and try again."
            is GroupNotFound -> "That group no longer exists."
            is NotAuthorized -> "You don't have access to this group."
            is InvitationNotFound -> "We couldn't find that invitation. Check the code and try again."
            is InvitationExpired -> "That invitation has expired. Ask the owner for a new one."
            is InvitationAlreadyUsed -> "That invitation has already been used."
            is InvitationRevoked -> "That invitation was cancelled. Ask the owner for a new one."
            is AlreadyMember -> "You're already in this group."
            is OwnerCannotLeave -> "The group owner can't leave. Ownership transfer is planned for a later update."
            is NetworkError -> "Can't reach the network. Check your connection and try again."
            is PlatformUnavailable -> reason
            is Unknown -> "Something went wrong. Please try again."
        }

    override fun toString(): String = "${this::class.simpleName}: ${toUserMessage()}"
}
