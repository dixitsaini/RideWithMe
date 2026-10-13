package com.riderapp.app.feature.groups.data

import com.google.firebase.firestore.FirebaseFirestore
import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.common.Data
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.groups.domain.GroupDetails
import com.riderapp.app.feature.groups.domain.GroupError
import com.riderapp.app.feature.groups.domain.GroupMember
import com.riderapp.app.feature.groups.domain.GroupRepository
import com.riderapp.app.feature.groups.domain.MembershipRole
import com.riderapp.app.feature.groups.domain.MyGroup
import com.riderapp.app.feature.groups.domain.RiderGroup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.datetime.Instant

/**
 * Firestore-backed [GroupRepository] (brick 5). Isolated in androidMain — no
 * Firebase types leak into commonMain.
 *
 * Reads may be served from the offline cache; the resulting [Data.fromCache]
 * flag is propagated so the UI can label stale data honestly. Writes complete
 * only when Firestore acknowledges them — offline writes stay queued and the
 * screen stays busy rather than reporting a success that has not happened.
 *
 * Member counts are always derived from the `members` query — never a stored
 * counter — so they cannot drift and no write path can update them.
 */
internal class FirebaseGroupRepository(
    private val firestore: FirebaseFirestore,
    private val clock: AppClock,
    private val logger: AppLogger,
) : GroupRepository {
    override suspend fun createGroup(
        name: String,
        ownerUid: String,
        ownerDisplayName: String?,
    ): Result<RiderGroup> =
        runCatching {
            val now = Instant.fromEpochMilliseconds(clock.nowMillis())
            val groupRef = firestore.collection(GROUPS).document()
            val group =
                RiderGroup(
                    id = groupRef.id,
                    name = name,
                    ownerUid = ownerUid,
                    createdAt = now,
                )
            val ownerMembership =
                GroupMember(
                    groupId = group.id,
                    uid = ownerUid,
                    role = MembershipRole.OWNER,
                    displayName = ownerDisplayName,
                    joinedAt = now,
                    joinedViaCode = null,
                )
            val memberRef = firestore.collection(MEMBERS).document(GroupFirestoreMaps.memberDocId(group.id, ownerUid))
            val batch = firestore.batch()
            batch.set(groupRef, GroupFirestoreMaps.groupToMap(group))
            batch.set(memberRef, GroupFirestoreMaps.memberToMap(ownerMembership))
            batch.commit().await()
            logger.info("Group created", mapOf("groupId" to group.id, "uid" to ownerUid))
            group
        }.mapFailure()

    override suspend fun listMyGroups(uid: String): Result<Data<List<MyGroup>>> =
        runCatching {
            // Q1: my memberships — list rule provable from the uid filter alone.
            val myMembers =
                firestore
                    .collection(MEMBERS)
                    .whereEqualTo("uid", uid)
                    .get()
                    .await()
            if (myMembers.isEmpty) {
                return@runCatching Data(emptyList(), myMembers.metadata.isFromCache)
            }
            val membershipById =
                myMembers.documents.associate { doc ->
                    val member = GroupFirestoreMaps.memberFromMap(doc.data ?: emptyMap())
                    member.groupId to member
                }
            val groupIds = membershipById.keys.toList()

            // Individual group reads in parallel (the SDK has no getAll;
            // membership is already proven for each id by Q1).
            val reads =
                coroutineScope {
                    groupIds
                        .map { id ->
                            async {
                                val snap =
                                    firestore
                                        .collection(GROUPS)
                                        .document(id)
                                        .get()
                                        .await()
                                GroupRead(
                                    groupId = id,
                                    group =
                                        if (snap.exists()) {
                                            GroupFirestoreMaps.groupFromMap(snap.id, snap.data ?: emptyMap())
                                        } else {
                                            null
                                        },
                                    fromCache = snap.metadata.isFromCache,
                                )
                            }
                        }.awaitAll()
                }
            val groupsById =
                reads
                    .mapNotNull { read -> read.group?.let { read.groupId to it } }
                    .toMap()

            // Q2: member counts for those groups (whereIn, chunks of 30 — no
            // composite index: single-field filter only).
            val counts = mutableMapOf<String, Int>()
            var fromCache = myMembers.metadata.isFromCache || reads.any { it.fromCache }
            for (chunk in groupIds.chunked(WHERE_IN_LIMIT)) {
                val membersOfGroups =
                    firestore
                        .collection(MEMBERS)
                        .whereIn("groupId", chunk)
                        .get()
                        .await()
                fromCache = fromCache || membersOfGroups.metadata.isFromCache
                for (doc in membersOfGroups.documents) {
                    val groupId = doc.getString("groupId") ?: continue
                    counts[groupId] = (counts[groupId] ?: 0) + 1
                }
            }

            val result =
                groupsById
                    .mapNotNull { (groupId, group) ->
                        val membership = membershipById[groupId] ?: return@mapNotNull null
                        MyGroup(
                            group = group,
                            myRole = membership.role,
                            memberCount = counts[groupId] ?: 1,
                        )
                    }.sortedBy { it.group.name.lowercase() }
            Data(result, fromCache)
        }.mapFailure()

    override suspend fun getGroupDetails(
        groupId: String,
        uid: String,
    ): Result<Data<GroupDetails>> =
        runCatching {
            val groupSnap =
                firestore
                    .collection(GROUPS)
                    .document(groupId)
                    .get()
                    .await()
            if (!groupSnap.exists()) {
                throw GroupError.GroupNotFound(debugDetails = "group document missing")
            }
            val group = GroupFirestoreMaps.groupFromMap(groupSnap.id, groupSnap.data ?: emptyMap())
            val membersSnap =
                firestore
                    .collection(MEMBERS)
                    .whereEqualTo("groupId", groupId)
                    .get()
                    .await()
            val members = membersSnap.documents.map { GroupFirestoreMaps.memberFromMap(it.data ?: emptyMap()) }
            val myRole =
                members.firstOrNull { it.uid == uid }?.role
                    ?: throw GroupError.NotAuthorized(debugDetails = "caller has no membership document")
            Data(
                GroupDetails(group = group, members = members, myRole = myRole),
                fromCache = groupSnap.metadata.isFromCache || membersSnap.metadata.isFromCache,
            )
        }.mapFailure()

    override suspend fun leaveGroup(
        groupId: String,
        uid: String,
    ): Result<Unit> =
        runCatching {
            val memberRef =
                firestore
                    .collection(MEMBERS)
                    .document(GroupFirestoreMaps.memberDocId(groupId, uid))
            // Delete of a document that no longer exists is denied by rules
            // (resource must be readable), so reaching this point means the
            // membership was real when Firestore evaluated it.
            memberRef.delete().await()
            logger.info("Left group", mapOf("groupId" to groupId, "uid" to uid))
        }.mapFailure()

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
                if (mapped is GroupError.Unknown || mapped is GroupError.NetworkError) {
                    logger.warn("Group storage operation failed", mapOf("error" to (mapped::class.simpleName ?: "unknown")))
                }
                Result.failure(mapped)
            },
        )

    private data class GroupRead(
        val groupId: String,
        val group: RiderGroup?,
        val fromCache: Boolean,
    )

    private companion object {
        const val GROUPS = "groups"
        const val MEMBERS = "members"
        const val WHERE_IN_LIMIT = 30
    }
}
