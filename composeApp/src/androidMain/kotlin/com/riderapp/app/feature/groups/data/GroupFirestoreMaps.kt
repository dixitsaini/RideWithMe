package com.riderapp.app.feature.groups.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import com.riderapp.app.feature.groups.domain.GroupError
import com.riderapp.app.feature.groups.domain.GroupInvitation
import com.riderapp.app.feature.groups.domain.GroupMember
import com.riderapp.app.feature.groups.domain.InvitationStatus
import com.riderapp.app.feature.groups.domain.MembershipRole
import com.riderapp.app.feature.groups.domain.RiderGroup
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.Instant
import java.io.IOException

/**
 * Explicit map encoding for the brick-5 Firestore schema.
 *
 * Deliberately not POJO/POCO mapping: brick 4's `UserProfile` stores a
 * `kotlinx.datetime.Instant` in a Firestore field through reflection-based
 * serialization, which is runtime-unverified — this brick writes only
 * primitives and [Timestamp] values, so what the rules validate is exactly
 * what the SDK sends. (Documented as a brick-4 observation in ADR-012.)
 */
internal object GroupFirestoreMaps {
    /** Membership document id: Firestore auto-ids contain no `_`, so the split is unambiguous. */
    fun memberDocId(
        groupId: String,
        uid: String,
    ): String = "${groupId}_$uid"

    // --- encoders -------------------------------------------------------------

    fun groupToMap(group: RiderGroup): Map<String, Any?> =
        mapOf(
            "name" to group.name,
            "ownerUid" to group.ownerUid,
            "createdAt" to group.createdAt.toTimestamp(),
        )

    fun memberToMap(member: GroupMember): Map<String, Any?> =
        mapOf(
            "groupId" to member.groupId,
            "uid" to member.uid,
            "role" to member.role.name,
            "displayName" to member.displayName,
            "joinedAt" to member.joinedAt.toTimestamp(),
            "joinedViaCode" to member.joinedViaCode,
        )

    fun invitationToMap(invitation: GroupInvitation): Map<String, Any?> =
        mapOf(
            "groupId" to invitation.groupId,
            "groupName" to invitation.groupName,
            "invitedByUid" to invitation.invitedByUid,
            "invitedByName" to invitation.invitedByName,
            "status" to invitation.status.name,
            "createdAt" to invitation.createdAt.toTimestamp(),
            "expiresAt" to invitation.expiresAt.toTimestamp(),
            "redeemedBy" to invitation.redeemedBy,
        )

    // --- decoders -------------------------------------------------------------

    /**
     * Decode a group document. The document id is authoritative (never a
     * stored `id` field that could disagree with the path). Missing required
     * fields throw — corrupted documents surface as an error, never as
     * silently defaulted data.
     */
    fun groupFromMap(
        id: String,
        data: Map<String, Any?>,
    ): RiderGroup =
        RiderGroup(
            id = id,
            name = requiredString(data, "name"),
            ownerUid = requiredString(data, "ownerUid"),
            createdAt = requiredTimestamp(data, "createdAt"),
        )

    fun memberFromMap(data: Map<String, Any?>): GroupMember =
        GroupMember(
            groupId = requiredString(data, "groupId"),
            uid = requiredString(data, "uid"),
            role = roleFrom(data["role"]),
            displayName = data["displayName"] as? String,
            joinedAt = requiredTimestamp(data, "joinedAt"),
            joinedViaCode = data["joinedViaCode"] as? String,
        )

    fun invitationFromMap(
        code: String,
        data: Map<String, Any?>,
    ): GroupInvitation =
        GroupInvitation(
            code = code,
            groupId = requiredString(data, "groupId"),
            groupName = requiredString(data, "groupName"),
            invitedByUid = requiredString(data, "invitedByUid"),
            invitedByName = data["invitedByName"] as? String,
            status = statusFrom(data["status"]),
            createdAt = requiredTimestamp(data, "createdAt"),
            expiresAt = requiredTimestamp(data, "expiresAt"),
            redeemedBy = data["redeemedBy"] as? String,
        )

    // --- error mapping --------------------------------------------------------

    /**
     * Storage failure → [GroupError]. Never copies `Throwable.message` into
     * [GroupError.debugDetails]: Firestore messages embed document paths, and
     * an invitation's path IS its secret code (D-015). Only enum/class names
     * are carried over.
     */
    fun mapFirestoreException(e: Throwable): GroupError {
        if (e is CancellationException) {
            throw e
        }
        val firestoreError = e as? FirebaseFirestoreException
        val codeName = firestoreError?.code?.name
        if (firestoreError == null) {
            return when (e) {
                is IOException -> GroupError.NetworkError(debugDetails = e::class.simpleName, cause = e)
                else -> GroupError.Unknown(debugDetails = e::class.simpleName ?: "unknown", cause = e)
            }
        }
        return when (firestoreError.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> GroupError.NotAuthorized(debugDetails = codeName, cause = e)

            FirebaseFirestoreException.Code.UNAUTHENTICATED -> GroupError.NotAuthenticated(debugDetails = codeName, cause = e)

            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
            FirebaseFirestoreException.Code.ABORTED,
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
            -> GroupError.NetworkError(debugDetails = codeName, cause = e)

            else -> GroupError.Unknown(debugDetails = codeName, cause = e)
        }
    }

    // --- internals ------------------------------------------------------------

    private fun Instant.toTimestamp(): Timestamp = Timestamp(epochSeconds, nanosecondsOfSecond)

    private fun requiredString(
        data: Map<String, Any?>,
        key: String,
    ): String = data[key] as? String ?: throw IllegalStateException("Missing required string field: $key")

    private fun requiredTimestamp(
        data: Map<String, Any?>,
        key: String,
    ): Instant {
        val timestamp = data[key] as? Timestamp ?: throw IllegalStateException("Missing required timestamp field: $key")
        return Instant.fromEpochSeconds(timestamp.seconds, timestamp.nanoseconds)
    }

    private fun roleFrom(value: Any?): MembershipRole =
        when (value) {
            MembershipRole.OWNER.name -> MembershipRole.OWNER
            MembershipRole.MEMBER.name -> MembershipRole.MEMBER
            else -> throw IllegalStateException("Missing or invalid role field")
        }

    private fun statusFrom(value: Any?): InvitationStatus =
        when (value) {
            InvitationStatus.PENDING.name -> InvitationStatus.PENDING
            InvitationStatus.ACCEPTED.name -> InvitationStatus.ACCEPTED
            InvitationStatus.REVOKED.name -> InvitationStatus.REVOKED
            else -> throw IllegalStateException("Missing or invalid status field")
        }
}
