package com.riderapp.app.feature.groups.data

import com.google.firebase.firestore.FirebaseFirestore
import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.common.Data
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.groups.domain.GroupError
import com.riderapp.app.feature.groups.domain.GroupInvitation
import com.riderapp.app.feature.groups.domain.GroupMember
import com.riderapp.app.feature.groups.domain.GroupPolicy
import com.riderapp.app.feature.groups.domain.InvitationCodes
import com.riderapp.app.feature.groups.domain.InvitationRepository
import com.riderapp.app.feature.groups.domain.InvitationStatus
import com.riderapp.app.feature.groups.domain.MembershipRole
import com.riderapp.app.feature.groups.domain.RiderGroup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.datetime.Instant

/**
 * Firestore-backed [InvitationRepository] (brick 5).
 *
 * Redemption and revocation run inside [FirebaseFirestore.runTransaction] so
 * the client re-reads authoritative state immediately before writing; the
 * security rules perform the same checks again as part of the atomic batch
 * (invitation ACCEPTED ⇔ membership created, same request). A replayed code
 * fails both layers: the transaction sees a non-PENDING invitation, and the
 * rules would deny the batch because `getAfter(membership)` alone cannot
 * accompany an already-ACCEPTED invitation.
 *
 * The invitation code itself is never logged (it is the read credential for
 * the document — D-015).
 */
internal class FirebaseInvitationRepository(
    private val firestore: FirebaseFirestore,
    private val clock: AppClock,
    private val logger: AppLogger,
    private val randomSource: SecureRandomSource,
) : InvitationRepository {
    override suspend fun createInvitation(
        groupId: String,
        invitedByUid: String,
        invitedByName: String?,
        expiresAt: Instant,
    ): Result<GroupInvitation> =
        runCatching {
            // Authoritative group name: the invitee cannot read the group doc,
            // so the snapshot must come from storage, not from the caller.
            val groupSnap =
                firestore
                    .collection(GROUPS)
                    .document(groupId)
                    .get()
                    .await()
            if (!groupSnap.exists()) {
                throw GroupError.GroupNotFound(debugDetails = "group document missing at invite creation")
            }
            val groupName =
                groupSnap.getString("name")
                    ?: throw GroupError.Unknown(debugDetails = "group document has no name field")

            val code = InvitationCodes.generate { bytes -> randomSource.fill(bytes) }
            val invitation =
                GroupInvitation(
                    code = code,
                    groupId = groupId,
                    groupName = groupName,
                    invitedByUid = invitedByUid,
                    invitedByName = invitedByName,
                    status = InvitationStatus.PENDING,
                    createdAt = Instant.fromEpochMilliseconds(clock.nowMillis()),
                    expiresAt = expiresAt,
                    redeemedBy = null,
                )
            firestore
                .collection(INVITATIONS)
                .document(code)
                .set(GroupFirestoreMaps.invitationToMap(invitation))
                .await()
            // The code is a credential: log only the group it belongs to.
            logger.info("Invitation created", mapOf("groupId" to groupId, "uid" to invitedByUid))
            invitation
        }.mapFailure()

    override suspend fun findActiveInvitation(groupId: String): Result<Data<GroupInvitation?>> =
        runCatching {
            val snap =
                firestore
                    .collection(INVITATIONS)
                    .whereEqualTo("groupId", groupId)
                    .whereEqualTo("status", InvitationStatus.PENDING.name)
                    .limit(ACTIVE_LOOKUP_LIMIT)
                    .get()
                    .await()
            val now = Instant.fromEpochMilliseconds(clock.nowMillis())
            // Equality-only filters: no composite index. Expiry is derived
            // client-side here; the rules enforce it authoritatively later.
            val newest =
                snap.documents
                    .map { GroupFirestoreMaps.invitationFromMap(it.id, it.data ?: emptyMap()) }
                    .filter { it.isRedeemableAt(now) }
                    .maxByOrNull { it.createdAt }
            Data(newest, snap.metadata.isFromCache)
        }.mapFailure()

    override suspend fun getInvitation(code: String): Result<Data<GroupInvitation>> =
        runCatching {
            val snap =
                firestore
                    .collection(INVITATIONS)
                    .document(code)
                    .get()
                    .await()
            if (!snap.exists()) {
                throw GroupError.InvitationNotFound(debugDetails = "no invitation document for that code")
            }
            Data(
                GroupFirestoreMaps.invitationFromMap(snap.id, snap.data ?: emptyMap()),
                snap.metadata.isFromCache,
            )
        }.mapFailure()

    override suspend fun redeemInvitation(
        code: String,
        uid: String,
        displayName: String?,
    ): Result<RiderGroup> =
        runCatching {
            val invitationRef = firestore.collection(INVITATIONS).document(code)

            // Read the invitation first to learn its group (immutable), then
            // pre-check membership as a QUERY — never a direct get: a missing
            // member doc must surface as "not a member", not as a rule denial.
            val previewSnap = invitationRef.get().await()
            if (!previewSnap.exists()) {
                throw GroupError.InvitationNotFound(debugDetails = "no invitation document for that code")
            }
            val groupId =
                previewSnap.getString("groupId")
                    ?: throw GroupError.Unknown(debugDetails = "invitation document has no groupId")
            val existingMembership =
                firestore
                    .collection(MEMBERS)
                    .whereEqualTo("groupId", groupId)
                    .whereEqualTo("uid", uid)
                    .limit(1)
                    .get()
                    .await()
            val alreadyMember = !existingMembership.isEmpty

            val outcome =
                firestore
                    .runTransaction { tx ->
                        val invitationSnap = tx.get(invitationRef)
                        if (!invitationSnap.exists()) {
                            return@runTransaction RedeemOutcome.NotFound
                        }
                        val invitation = GroupFirestoreMaps.invitationFromMap(invitationSnap.id, invitationSnap.data ?: emptyMap())
                        val failure =
                            GroupPolicy.redemptionFailure(
                                invitation = invitation,
                                now = Instant.fromEpochMilliseconds(clock.nowMillis()),
                                isAlreadyMember = alreadyMember,
                            )
                        if (failure != null) {
                            return@runTransaction RedeemOutcome.Rejected(failure)
                        }
                        val membership =
                            GroupMember(
                                groupId = invitation.groupId,
                                uid = uid,
                                role = MembershipRole.MEMBER,
                                displayName = displayName,
                                joinedAt = Instant.fromEpochMilliseconds(clock.nowMillis()),
                                joinedViaCode = invitation.code,
                            )
                        val memberRef =
                            firestore
                                .collection(MEMBERS)
                                .document(GroupFirestoreMaps.memberDocId(invitation.groupId, uid))
                        // Atomic pair: rules require ACCEPTED ⇔ membership in one request.
                        tx.update(
                            invitationRef,
                            mapOf(
                                "status" to InvitationStatus.ACCEPTED.name,
                                "redeemedBy" to uid,
                            ),
                        )
                        tx.set(memberRef, GroupFirestoreMaps.memberToMap(membership))
                        RedeemOutcome.Ok(invitation)
                    }.await()

            when (outcome) {
                RedeemOutcome.NotFound -> {
                    throw GroupError.InvitationNotFound(debugDetails = "invitation vanished before redemption")
                }

                is RedeemOutcome.Rejected -> {
                    throw outcome.error
                }

                is RedeemOutcome.Ok -> {
                    // Membership now exists, so the group document is readable.
                    val groupSnap =
                        firestore
                            .collection(GROUPS)
                            .document(outcome.invitation.groupId)
                            .get()
                            .await()
                    if (!groupSnap.exists()) {
                        throw GroupError.GroupNotFound(debugDetails = "group missing after redemption")
                    }
                    logger.info(
                        "Invitation redeemed",
                        mapOf(
                            "groupId" to outcome.invitation.groupId,
                            "uid" to uid,
                        ),
                    )
                    GroupFirestoreMaps.groupFromMap(groupSnap.id, groupSnap.data ?: emptyMap())
                }
            }
        }.mapFailure()

    override suspend fun revokeInvitation(code: String): Result<Unit> =
        runCatching {
            val invitationRef = firestore.collection(INVITATIONS).document(code)
            val outcome =
                firestore
                    .runTransaction { tx ->
                        val snap = tx.get(invitationRef)
                        if (!snap.exists()) {
                            return@runTransaction RevokeOutcome.NotFound
                        }
                        val invitation = GroupFirestoreMaps.invitationFromMap(snap.id, snap.data ?: emptyMap())
                        when (invitation.status) {
                            InvitationStatus.PENDING -> {
                                tx.update(invitationRef, mapOf("status" to InvitationStatus.REVOKED.name))
                                RevokeOutcome.Ok
                            }

                            InvitationStatus.ACCEPTED -> {
                                RevokeOutcome.Rejected(GroupError.InvitationAlreadyUsed(debugDetails = "invitation already redeemed"))
                            }

                            InvitationStatus.REVOKED -> {
                                RevokeOutcome.Rejected(GroupError.InvitationRevoked(debugDetails = "invitation already revoked"))
                            }
                        }
                    }.await()
            when (outcome) {
                RevokeOutcome.NotFound -> {
                    throw GroupError.InvitationNotFound(debugDetails = "no invitation document for that code")
                }

                is RevokeOutcome.Rejected -> {
                    throw outcome.error
                }

                RevokeOutcome.Ok -> {
                    logger.info("Invitation revoked", emptyMap())
                    Unit
                }
            }
        }.mapFailure()

    private sealed interface RedeemOutcome {
        data object NotFound : RedeemOutcome

        data class Rejected(
            val error: GroupError,
        ) : RedeemOutcome

        data class Ok(
            val invitation: GroupInvitation,
        ) : RedeemOutcome
    }

    private sealed interface RevokeOutcome {
        data object NotFound : RevokeOutcome

        data class Rejected(
            val error: GroupError,
        ) : RevokeOutcome

        data object Ok : RevokeOutcome
    }

    private fun <T> Result<T>.mapFailure(): Result<T> =
        fold(
            onSuccess = { Result.success(it) },
            onFailure = { error ->
                if (error is CancellationException) {
                    throw error
                }
                val mapped =
                    when (error) {
                        is GroupError -> error
                        else -> GroupFirestoreMaps.mapFirestoreException(error)
                    }
                logger.warn(
                    "Invitation storage operation failed",
                    mapOf("error" to (mapped::class.simpleName ?: "unknown")),
                )
                Result.failure(mapped)
            },
        )

    private companion object {
        const val GROUPS = "groups"
        const val MEMBERS = "members"
        const val INVITATIONS = "invitations"
        const val ACTIVE_LOOKUP_LIMIT = 5L
    }
}
