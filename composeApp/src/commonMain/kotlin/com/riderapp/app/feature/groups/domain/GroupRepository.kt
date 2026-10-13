package com.riderapp.app.feature.groups.domain

import com.riderapp.app.core.common.Data
import kotlinx.datetime.Instant

/**
 * Domain contract for group and membership operations.
 * Implementation lives in the data layer (Firestore-backed); no storage SDK
 * types appear in this interface.
 *
 * Read methods return [Data] so the UI can label cached (possibly stale)
 * results honestly. Write methods return plain results — a write that
 * completes is true state, never a guess.
 */
interface GroupRepository {
    /**
     * Creates a group and its owner membership in one atomic batch.
     * Fails with [GroupError.NotAuthenticated] when [ownerUid] is not the
     * signed-in user (the storage rules are the real authority either way).
     */
    suspend fun createGroup(
        name: String,
        ownerUid: String,
        ownerDisplayName: String?,
    ): Result<RiderGroup>

    /**
     * All groups the given user is a member of, sorted by name, with the
     * viewer's role and a member count derived from the membership query
     * (never a stored counter, so it cannot drift).
     */
    suspend fun listMyGroups(uid: String): Result<Data<List<MyGroup>>>

    /**
     * One group with its full member list and the viewer's role.
     * Fails with [GroupError.GroupNotFound] when the group is missing and
     * [GroupError.NotAuthorized] when the viewer is not a member.
     */
    suspend fun getGroupDetails(
        groupId: String,
        uid: String,
    ): Result<Data<GroupDetails>>

    /** Removes the caller's own membership. Owners are rejected by storage rules. */
    suspend fun leaveGroup(
        groupId: String,
        uid: String,
    ): Result<Unit>
}

/**
 * Domain contract for invitation-code operations.
 *
 * Codes are single-use: redemption atomically marks the invitation ACCEPTED
 * and creates the membership. Storage rules enforce both halves of that batch
 * (see firestore.rules), so no client can redeem twice or join without a code.
 */
interface InvitationRepository {
    /**
     * Creates a single-use code for a group the caller owns. The group name
     * snapshot is read from storage, never trusted from the caller.
     */
    suspend fun createInvitation(
        groupId: String,
        invitedByUid: String,
        invitedByName: String?,
        expiresAt: Instant,
    ): Result<GroupInvitation>

    /** The group's newest still-redeemable pending code, or null when there is none. */
    suspend fun findActiveInvitation(groupId: String): Result<Data<GroupInvitation?>>

    /** Reads one invitation by code (the preview step before joining). */
    suspend fun getInvitation(code: String): Result<Data<GroupInvitation>>

    /**
     * Redeems a code: marks it ACCEPTED and creates the caller's membership in
     * one transaction, then returns the joined group.
     */
    suspend fun redeemInvitation(
        code: String,
        uid: String,
        displayName: String?,
    ): Result<RiderGroup>

    /** Cancels a still-pending code (group owner only). */
    suspend fun revokeInvitation(code: String): Result<Unit>
}
