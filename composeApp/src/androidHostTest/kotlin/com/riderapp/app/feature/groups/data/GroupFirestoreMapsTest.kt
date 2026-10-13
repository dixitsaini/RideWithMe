package com.riderapp.app.feature.groups.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import com.riderapp.app.feature.groups.domain.GroupError
import com.riderapp.app.feature.groups.domain.GroupInvitation
import com.riderapp.app.feature.groups.domain.GroupMember
import com.riderapp.app.feature.groups.domain.InvitationStatus
import com.riderapp.app.feature.groups.domain.MembershipRole
import com.riderapp.app.feature.groups.domain.RiderGroup
import kotlinx.datetime.Instant
import java.io.IOException
import java.util.concurrent.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Brick 5 android host tests: explicit map encoding for the Firestore schema,
 * strict decoding of corrupted documents, and privacy-safe error mapping.
 * Pure JVM — no Android runtime, no Firestore connection.
 */
class GroupFirestoreMapsTest {
    private val t0 = Instant.fromEpochSeconds(1_700_000_000, 123_456_789)
    private val t1 = Instant.fromEpochMilliseconds(1_000L)

    private val group = RiderGroup("g1", "Morning Ride", "owner-uid", t1)
    private val member =
        GroupMember(
            groupId = "g1",
            uid = "member-uid",
            role = MembershipRole.MEMBER,
            displayName = "Sam",
            joinedAt = t0,
            joinedViaCode = "0123456789AB",
        )
    private val invitation =
        GroupInvitation(
            code = "0123456789AB",
            groupId = "g1",
            groupName = "Morning Ride",
            invitedByUid = "owner-uid",
            invitedByName = "Owner",
            status = InvitationStatus.PENDING,
            createdAt = t0,
            expiresAt = t1,
            redeemedBy = null,
        )

    // --- membership doc id -----------------------------------------------------

    @Test
    fun membershipDocIdIsGroupThenUid() {
        // Group ids are Firestore auto-ids and Firebase Auth UIDs is alphanumeric:
        // neither contains '_', so the first '_' always separates the two parts.
        val docId = GroupFirestoreMaps.memberDocId("g1", "abcXYZ123")
        assertEquals("g1_abcXYZ123", docId)
        assertEquals("g1", docId.substringBefore("_"))
        assertEquals("abcXYZ123", docId.substringAfter("_"))
    }

    // --- round trips -----------------------------------------------------------

    @Test
    fun groupRoundTripsThroughItsMap() {
        val map = GroupFirestoreMaps.groupToMap(group)
        assertEquals(setOf("name", "ownerUid", "createdAt"), map.keys)
        // The document id, not a stored field, is authoritative for the id.
        assertTrue(map.none { it.key == "id" })
        val back = GroupFirestoreMaps.groupFromMap("g1", map)
        assertEquals(group, back)
    }

    @Test
    fun groupRoundTripPreservesNanosecondPrecision() {
        val original = group.copy(createdAt = t0)
        val back = GroupFirestoreMaps.groupFromMap("g1", GroupFirestoreMaps.groupToMap(original))
        assertEquals(t0, back.createdAt)
        assertEquals(123_456_789, back.createdAt.nanosecondsOfSecond)
    }

    @Test
    fun memberRoundTripsThroughItsMap() {
        val map = GroupFirestoreMaps.memberToMap(member)
        assertEquals(
            setOf("groupId", "uid", "role", "displayName", "joinedAt", "joinedViaCode"),
            map.keys,
        )
        assertEquals("MEMBER", map["role"])
        val back = GroupFirestoreMaps.memberFromMap(map)
        assertEquals(member, back)
    }

    @Test
    fun memberRoundTripKeepsNullOptionals() {
        val owner =
            GroupMember(
                groupId = "g1",
                uid = "owner-uid",
                role = MembershipRole.OWNER,
                displayName = null,
                joinedAt = t1,
                joinedViaCode = null,
            )
        val map = GroupFirestoreMaps.memberToMap(owner)
        assertNull(map["displayName"])
        assertNull(map["joinedViaCode"])
        assertEquals(owner, GroupFirestoreMaps.memberFromMap(map))
    }

    @Test
    fun invitationRoundTripsThroughItsMap() {
        val map = GroupFirestoreMaps.invitationToMap(invitation)
        assertEquals(
            setOf(
                "groupId",
                "groupName",
                "invitedByUid",
                "invitedByName",
                "status",
                "createdAt",
                "expiresAt",
                "redeemedBy",
            ),
            map.keys,
        )
        assertEquals("PENDING", map["status"])
        // The code is the document id and is never stored as a field.
        assertTrue(map.none { it.key == "code" })
        assertEquals(invitation, GroupFirestoreMaps.invitationFromMap("0123456789AB", map))
    }

    @Test
    fun acceptedInvitationRoundTripsTheRedeemer() {
        val accepted = invitation.copy(status = InvitationStatus.ACCEPTED, redeemedBy = "joiner-uid")
        val back = GroupFirestoreMaps.invitationFromMap("0123456789AB", GroupFirestoreMaps.invitationToMap(accepted))
        assertEquals(InvitationStatus.ACCEPTED, back.status)
        assertEquals("joiner-uid", back.redeemedBy)
    }

    // --- strict decoding -------------------------------------------------------

    @Test
    fun decodingMissingRequiredFieldsThrowsInsteadOfDefaulting() {
        val map = GroupFirestoreMaps.groupToMap(group)
        assertFailsWith<IllegalStateException> { GroupFirestoreMaps.groupFromMap("g1", map - "name") }
        assertFailsWith<IllegalStateException> { GroupFirestoreMaps.groupFromMap("g1", map - "createdAt") }
        assertFailsWith<IllegalStateException> {
            GroupFirestoreMaps.memberFromMap(GroupFirestoreMaps.memberToMap(member) - "role")
        }
        assertFailsWith<IllegalStateException> {
            GroupFirestoreMaps.memberFromMap(GroupFirestoreMaps.memberToMap(member) - "joinedAt")
        }
        assertFailsWith<IllegalStateException> {
            GroupFirestoreMaps.invitationFromMap(
                "0123456789AB",
                GroupFirestoreMaps.invitationToMap(invitation) - "expiresAt",
            )
        }
    }

    @Test
    fun decodingWrongTypedFieldsThrows() {
        val map = GroupFirestoreMaps.groupToMap(group) + ("name" to 42L)
        assertFailsWith<IllegalStateException> { GroupFirestoreMaps.groupFromMap("g1", map) }
        val badRole = GroupFirestoreMaps.memberToMap(member) + ("role" to "ADMIN")
        assertFailsWith<IllegalStateException> { GroupFirestoreMaps.memberFromMap(badRole) }
        val badStatus = GroupFirestoreMaps.invitationToMap(invitation) + ("status" to "EXPIRED")
        assertFailsWith<IllegalStateException> { GroupFirestoreMaps.invitationFromMap("0123456789AB", badStatus) }
    }

    // --- error mapping ---------------------------------------------------------

    private fun firestoreException(
        message: String,
        code: FirebaseFirestoreException.Code,
    ): FirebaseFirestoreException = FirebaseFirestoreException(message, code)

    @Test
    fun permissionDeniedMapsToNotAuthorizedWithOnlyTheCodeName() {
        val error =
            GroupFirestoreMaps.mapFirestoreException(
                firestoreException("Permission denied", FirebaseFirestoreException.Code.PERMISSION_DENIED),
            )
        assertIs<GroupError.NotAuthorized>(error)
        assertEquals("PERMISSION_DENIED", error.debugDetails)
    }

    @Test
    fun unauthenticatedMapsToNotAuthenticated() {
        val error =
            GroupFirestoreMaps.mapFirestoreException(
                firestoreException("No user", FirebaseFirestoreException.Code.UNAUTHENTICATED),
            )
        assertIs<GroupError.NotAuthenticated>(error)
        assertEquals("UNAUTHENTICATED", error.debugDetails)
    }

    @Test
    fun transientStorageCodesMapToNetworkError() {
        for (code in listOf(
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
            FirebaseFirestoreException.Code.ABORTED,
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
        )) {
            val error = GroupFirestoreMaps.mapFirestoreException(firestoreException("transient", code))
            assertIs<GroupError.NetworkError>(error, "code $code must map to NetworkError")
            assertEquals(code.name, error.debugDetails)
        }
    }

    @Test
    fun nonFirestoreFailuresMapByClass() {
        val network = GroupFirestoreMaps.mapFirestoreException(IOException("connection reset"))
        assertIs<GroupError.NetworkError>(network)
        assertEquals("IOException", network.debugDetails)

        val unknown = GroupFirestoreMaps.mapFirestoreException(IllegalStateException("boom"))
        assertIs<GroupError.Unknown>(unknown)
        assertEquals("IllegalStateException", unknown.debugDetails)
    }

    @Test
    fun cancellationIsRethrownNeverSwallowed() {
        assertFailsWith<CancellationException> {
            GroupFirestoreMaps.mapFirestoreException(CancellationException("cancelled"))
        }
    }

    @Test
    fun invitationCodesInMessagesNeverReachDebugDetails() {
        // D-015: a NOT_FOUND message for an invitation embeds its secret code,
        // because the code IS the document path.
        val secret = "SECRET0CODEXYZ"
        val error =
            GroupFirestoreMaps.mapFirestoreException(
                firestoreException("No document to update: invitations/$secret", FirebaseFirestoreException.Code.NOT_FOUND),
            )
        assertIs<GroupError.Unknown>(error)
        assertTrue(!error.debugDetails!!.contains(secret), "debugDetails must not carry the path")
        assertTrue(!error.message!!.contains(secret), "user message must not carry the path")
        assertTrue(!error.toString().contains(secret), "toString must not carry the path")
        assertEquals("NOT_FOUND", error.debugDetails)
    }

    @Test
    fun nonFirestoreMessagesNeverReachDebugDetailsEither() {
        val error = GroupFirestoreMaps.mapFirestoreException(IOException("failed for invitations/SECRET0CODEXYZ"))
        assertIs<GroupError.NetworkError>(error)
        assertEquals("IOException", error.debugDetails)
        assertTrue(!error.toString().contains("SECRET0CODEXYZ"))
    }

    // --- encoder value checks --------------------------------------------------

    @Test
    fun encodersEmitPrimitivesAndTimestampsOnly() {
        val groupMap = GroupFirestoreMaps.groupToMap(group)
        assertTrue(groupMap["createdAt"] is Timestamp)
        assertTrue(groupMap["name"] is String)
        assertTrue(groupMap["ownerUid"] is String)

        val memberMap = GroupFirestoreMaps.memberToMap(member)
        assertTrue(memberMap["joinedAt"] is Timestamp)
        assertTrue(memberMap["role"] is String)
        assertTrue(memberMap["displayName"] is String || memberMap["displayName"] == null)

        val invitationMap = GroupFirestoreMaps.invitationToMap(invitation)
        assertTrue(invitationMap["createdAt"] is Timestamp)
        assertTrue(invitationMap["expiresAt"] is Timestamp)
        assertTrue(invitationMap["redeemedBy"] == null || invitationMap["redeemedBy"] is String)
    }
}
