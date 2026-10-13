package com.riderapp.app.feature.groups.domain

import kotlinx.datetime.Instant

/**
 * Pure group policy decisions, shared by the use cases (friendly pre-checks
 * before touching the network) and the storage layer (authoritative checks
 * inside the redemption transaction). Every branch is unit-tested on every
 * target; the Firestore layer only applies what this object decides.
 */
object GroupPolicy {
    /** Default invitation lifetime: 7 days from creation. */
    const val INVITATION_TTL_MILLIS: Long = 7L * 24 * 60 * 60 * 1000

    /** Only the group owner may mint invitation codes (storage rules re-check). */
    fun inviteFailure(role: MembershipRole): GroupError? =
        if (role.canInvite) {
            null
        } else {
            GroupError.NotAuthorized(debugDetails = "Only the group owner can create invitation codes")
        }

    /** The owner cannot leave: storage rules refuse to delete an OWNER membership. */
    fun leaveFailure(role: MembershipRole): GroupError? =
        if (role.canLeave) {
            null
        } else {
            GroupError.OwnerCannotLeave(debugDetails = "OWNER membership documents are not deletable")
        }

    /**
     * Why a redemption cannot proceed right now, or null when it can.
     *
     * Called with data freshly read inside the transaction that redeems the
     * code, so the result reflects the state the storage rules will also see —
     * a race is decided twice, identically, in one place the client controls
     * and one the server controls.
     */
    fun redemptionFailure(
        invitation: GroupInvitation?,
        now: Instant,
        isAlreadyMember: Boolean,
    ): GroupError? {
        if (invitation == null) {
            return GroupError.InvitationNotFound(debugDetails = "No invitation document for that code")
        }
        if (isAlreadyMember) {
            return GroupError.AlreadyMember(debugDetails = "Membership document already exists for this group")
        }
        return when (invitation.status) {
            InvitationStatus.ACCEPTED -> {
                GroupError.InvitationAlreadyUsed(debugDetails = "Invitation status is already ACCEPTED")
            }

            InvitationStatus.REVOKED -> {
                GroupError.InvitationRevoked(debugDetails = "Invitation status is REVOKED")
            }

            InvitationStatus.PENDING -> {
                if (now >= invitation.expiresAt) {
                    GroupError.InvitationExpired(debugDetails = "Invitation is past expiresAt")
                } else {
                    null
                }
            }
        }
    }
}
