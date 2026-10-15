package com.riderapp.app.feature.ride.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import com.riderapp.app.feature.ride.domain.ActiveRide
import com.riderapp.app.feature.ride.domain.RideError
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
 * Brick 6 android host tests: explicit map encoding for the
 * `activeRides/{groupId}` schema, strict decoding of corrupted documents,
 * and privacy-safe error mapping. Pure JVM — no Android runtime, no
 * Firestore connection.
 */
class RideFirestoreMapsTest {
    private val t0 = Instant.fromEpochSeconds(1_700_000_000, 123_456_789)
    private val ride =
        ActiveRide(
            groupId = "g1",
            startedBy = "starter-uid",
            startedByName = "Sam",
            startedAt = t0,
        )

    // --- round trips -------------------------------------------------------------

    @Test
    fun rideRoundTripsThroughItsMap() {
        val map = RideFirestoreMaps.rideToMap(ride)
        assertEquals(setOf("groupId", "startedBy", "startedByName", "startedAt"), map.keys)
        // The document id, not a stored field, is authoritative for the group id.
        assertTrue(map.none { it.key == "id" })
        val back = RideFirestoreMaps.rideFromMap("g1", map)
        assertEquals(ride, back)
    }

    @Test
    fun rideRoundTripPreservesNanosecondPrecision() {
        val back = RideFirestoreMaps.rideFromMap("g1", RideFirestoreMaps.rideToMap(ride))
        assertEquals(t0, back.startedAt)
        assertEquals(123_456_789, back.startedAt.nanosecondsOfSecond)
    }

    @Test
    fun rideRoundTripKeepsNullDisplayName() {
        val unnamed = ride.copy(startedByName = null)
        val map = RideFirestoreMaps.rideToMap(unnamed)
        assertNull(map["startedByName"])
        assertEquals(unnamed, RideFirestoreMaps.rideFromMap("g1", map))
    }

    // --- strict decoding ---------------------------------------------------------

    @Test
    fun decodingMissingRequiredFieldsThrowsInsteadOfDefaulting() {
        val map = RideFirestoreMaps.rideToMap(ride)
        assertFailsWith<IllegalStateException> { RideFirestoreMaps.rideFromMap("g1", map - "startedBy") }
        assertFailsWith<IllegalStateException> { RideFirestoreMaps.rideFromMap("g1", map - "startedAt") }
    }

    @Test
    fun decodingWrongTypedFieldsThrows() {
        val badStarter = RideFirestoreMaps.rideToMap(ride) + ("startedBy" to 42L)
        assertFailsWith<IllegalStateException> { RideFirestoreMaps.rideFromMap("g1", badStarter) }
        val badTime = RideFirestoreMaps.rideToMap(ride) + ("startedAt" to "yesterday")
        assertFailsWith<IllegalStateException> { RideFirestoreMaps.rideFromMap("g1", badTime) }
    }

    @Test
    fun documentIdIsAuthoritativeForTheGroupId() {
        // A stored groupId that disagrees with the path is not consulted:
        // the decoder takes the id parameter, never data["groupId"].
        val map = RideFirestoreMaps.rideToMap(ride) + ("groupId" to "other")
        val back = RideFirestoreMaps.rideFromMap("g1", map)
        assertEquals("g1", back.groupId)
    }

    // --- error mapping ---------------------------------------------------------

    private fun firestoreException(
        message: String,
        code: FirebaseFirestoreException.Code,
    ): FirebaseFirestoreException = FirebaseFirestoreException(message, code)

    @Test
    fun permissionDeniedMapsToNotAuthorizedWithOnlyTheCodeName() {
        val error =
            RideFirestoreMaps.mapFirestoreException(
                firestoreException("Permission denied", FirebaseFirestoreException.Code.PERMISSION_DENIED),
            )
        assertIs<RideError.NotAuthorized>(error)
        assertEquals("PERMISSION_DENIED", error.debugDetails)
    }

    @Test
    fun unauthenticatedMapsToNotAuthenticated() {
        val error =
            RideFirestoreMaps.mapFirestoreException(
                firestoreException("No user", FirebaseFirestoreException.Code.UNAUTHENTICATED),
            )
        assertIs<RideError.NotAuthenticated>(error)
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
            val error = RideFirestoreMaps.mapFirestoreException(firestoreException("transient", code))
            assertIs<RideError.NetworkError>(error, "code $code must map to NetworkError")
            assertEquals(code.name, error.debugDetails)
        }
    }

    @Test
    fun nonFirestoreFailuresMapByClass() {
        val network = RideFirestoreMaps.mapFirestoreException(IOException("connection reset"))
        assertIs<RideError.NetworkError>(network)
        assertEquals("IOException", network.debugDetails)

        val unknown = RideFirestoreMaps.mapFirestoreException(IllegalStateException("boom"))
        assertIs<RideError.Unknown>(unknown)
        assertEquals("IllegalStateException", unknown.debugDetails)
    }

    @Test
    fun cancellationIsRethrownNeverSwallowed() {
        assertFailsWith<CancellationException> {
            RideFirestoreMaps.mapFirestoreException(CancellationException("cancelled"))
        }
    }

    @Test
    fun documentPathsInMessagesNeverReachDebugDetails() {
        // D-015/D-037: Firestore messages embed document paths; only the
        // code/class name may be carried over.
        val error =
            RideFirestoreMaps.mapFirestoreException(
                firestoreException("No document to update: activeRides/gsecret123", FirebaseFirestoreException.Code.NOT_FOUND),
            )
        assertIs<RideError.Unknown>(error)
        assertTrue(!error.debugDetails!!.contains("gsecret123"), "debugDetails must not carry the path")
        assertTrue(!error.message!!.contains("gsecret123"), "user message must not carry the path")
        assertTrue(!error.toString().contains("gsecret123"), "toString must not carry the path")
        assertEquals("NOT_FOUND", error.debugDetails)
    }

    @Test
    fun nonFirestoreMessagesNeverReachDebugDetailsEither() {
        val error = RideFirestoreMaps.mapFirestoreException(IOException("failed for activeRides/gsecret123"))
        assertIs<RideError.NetworkError>(error)
        assertEquals("IOException", error.debugDetails)
        assertTrue(!error.toString().contains("gsecret123"))
    }

    // --- encoder value checks --------------------------------------------------

    @Test
    fun encodersEmitPrimitivesAndTimestampsOnly() {
        val map = RideFirestoreMaps.rideToMap(ride)
        assertTrue(map["startedAt"] is Timestamp)
        assertTrue(map["groupId"] is String)
        assertTrue(map["startedBy"] is String)
        assertTrue(map["startedByName"] is String || map["startedByName"] == null)
    }

    @Test
    fun exactSchemaHasNoStatusField() {
        // ADR-013: existence is the active state — no mutable status field.
        val map = RideFirestoreMaps.rideToMap(ride)
        assertTrue(map.none { it.key == "status" })
        assertTrue(map.none { it.key == "endedAt" })
        assertEquals(4, map.size)
    }
}
