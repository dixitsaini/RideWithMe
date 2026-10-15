package com.riderapp.app.feature.liveLocation.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import com.riderapp.app.feature.liveLocation.domain.LiveLocationError
import com.riderapp.app.feature.liveLocation.domain.SharedRiderLocation
import com.riderapp.app.feature.location.GeoPoint
import java.io.IOException
import java.util.concurrent.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Brick 7 android host tests: explicit map encoding for the
 * `activeRides/{groupId}/locations/{uid}` schema, strict decoding of
 * corrupted documents, and privacy-safe error mapping. Pure JVM — no
 * Android runtime, no Firestore connection.
 */
class LiveLocationFirestoreMapsTest {
    private val location =
        SharedRiderLocation(
            uid = "rider-uid",
            point = GeoPoint(latitude = 40.7128, longitude = -74.0060),
            accuracyMeters = 8.5f,
            updatedAtMillis = 1_700_000_000_500L,
            rideStartedAtMillis = 1_700_000_000_000L,
        )

    /** The full on-disk document: encoder output + server-set `updatedAt`. */
    private fun fullDocument(): Map<String, Any?> =
        LiveLocationFirestoreMaps.locationToMap(location) +
            ("updatedAt" to Timestamp(location.updatedAtMillis / 1_000, ((location.updatedAtMillis % 1_000) * 1_000_000).toInt()))

    // --- round trips -----------------------------------------------------------

    @Test
    fun locationRoundTripsThroughItsMap() {
        val back = LiveLocationFirestoreMaps.locationFromMap(location.uid, fullDocument())
        assertEquals(location, back)
    }

    @Test
    fun encoderEmitsExactlyTheRulesValidatedKeySet() {
        val map = LiveLocationFirestoreMaps.locationToMap(location)
        // Rules require `keys().hasOnly(uid, latitude, longitude, accuracyMeters,
        // updatedAt, rideStartedAt)` — the encoder may not invent extra keys,
        // and updatedAt is added by the repository as serverTimestamp.
        assertEquals(setOf("uid", "latitude", "longitude", "accuracyMeters", "rideStartedAt"), map.keys)
        assertTrue(map["latitude"] is Double)
        assertTrue(map["longitude"] is Double)
        assertTrue(map["accuracyMeters"] is Double)
        assertTrue(map["rideStartedAt"] is Timestamp)
        assertTrue(map["updatedAt"] == null, "updatedAt must be written as serverTimestamp by the repository")
    }

    @Test
    fun roundTripPreservesMillisecondTimestamps() {
        val back = LiveLocationFirestoreMaps.locationFromMap(location.uid, fullDocument())
        assertEquals(location.updatedAtMillis, back.updatedAtMillis)
        assertEquals(location.rideStartedAtMillis, back.rideStartedAtMillis)
    }

    @Test
    fun accuracySurvivesAsFloat() {
        val back = LiveLocationFirestoreMaps.locationFromMap(location.uid, fullDocument())
        assertEquals(8.5f, back.accuracyMeters)
    }

    // --- strict decoding -------------------------------------------------------

    @Test
    fun decodingMissingRequiredFieldsThrowsInsteadOfDefaulting() {
        val doc = fullDocument()
        assertFailsWith<IllegalStateException> { LiveLocationFirestoreMaps.locationFromMap(location.uid, doc - "latitude") }
        assertFailsWith<IllegalStateException> { LiveLocationFirestoreMaps.locationFromMap(location.uid, doc - "updatedAt") }
        assertFailsWith<IllegalStateException> { LiveLocationFirestoreMaps.locationFromMap(location.uid, doc - "rideStartedAt") }
        assertFailsWith<IllegalStateException> { LiveLocationFirestoreMaps.locationFromMap(location.uid, doc - "accuracyMeters") }
    }

    @Test
    fun decodingWrongTypedFieldsThrows() {
        val badLat = fullDocument() + ("latitude" to "40.7")
        assertFailsWith<IllegalStateException> { LiveLocationFirestoreMaps.locationFromMap(location.uid, badLat) }
        val badTime = fullDocument() + ("updatedAt" to "yesterday")
        assertFailsWith<IllegalStateException> { LiveLocationFirestoreMaps.locationFromMap(location.uid, badTime) }
        val badAccuracy = fullDocument() + ("accuracyMeters" to "8.5")
        assertFailsWith<IllegalStateException> { LiveLocationFirestoreMaps.locationFromMap(location.uid, badAccuracy) }
    }

    @Test
    fun documentIdIsAuthoritativeForTheUid() {
        // The decoder takes the id parameter, never data["uid"] — a stored
        // field that disagrees with the path cannot smuggle another member's
        // identity into the model (rules already enforce path == data.uid).
        val doc = fullDocument() + ("uid" to "someone-else")
        val back = LiveLocationFirestoreMaps.locationFromMap(location.uid, doc)
        assertEquals(location.uid, back.uid)
    }

    // --- error mapping ---------------------------------------------------------

    private fun firestoreException(
        message: String,
        code: FirebaseFirestoreException.Code,
    ): FirebaseFirestoreException = FirebaseFirestoreException(message, code)

    @Test
    fun permissionDeniedMapsToNotAuthorizedWithOnlyTheCodeName() {
        val error =
            LiveLocationFirestoreMaps.mapFirestoreException(
                firestoreException("Permission denied", FirebaseFirestoreException.Code.PERMISSION_DENIED),
            )
        assertIs<LiveLocationError.NotAuthorized>(error)
        assertEquals("PERMISSION_DENIED", error.debugDetails)
    }

    @Test
    fun unauthenticatedMapsToNotAuthenticated() {
        val error =
            LiveLocationFirestoreMaps.mapFirestoreException(
                firestoreException("No user", FirebaseFirestoreException.Code.UNAUTHENTICATED),
            )
        assertIs<LiveLocationError.NotAuthenticated>(error)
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
            val error = LiveLocationFirestoreMaps.mapFirestoreException(firestoreException("transient", code))
            assertIs<LiveLocationError.NetworkError>(error, "code $code must map to NetworkError")
            assertEquals(code.name, error.debugDetails)
        }
    }

    @Test
    fun nonFirestoreFailuresMapByClass() {
        val network = LiveLocationFirestoreMaps.mapFirestoreException(IOException("connection reset"))
        assertIs<LiveLocationError.NetworkError>(network)
        assertEquals("IOException", network.debugDetails)

        val unknown = LiveLocationFirestoreMaps.mapFirestoreException(IllegalStateException("boom"))
        assertIs<LiveLocationError.Unknown>(unknown)
        assertEquals("IllegalStateException", unknown.debugDetails)
    }

    @Test
    fun cancellationIsRethrownNeverSwallowed() {
        assertFailsWith<CancellationException> {
            LiveLocationFirestoreMaps.mapFirestoreException(CancellationException("cancelled"))
        }
    }

    @Test
    fun documentPathsInMessagesNeverReachDebugDetails() {
        // D-015/D-037: Firestore messages embed document paths; only the
        // code/class name may be carried over.
        val error =
            LiveLocationFirestoreMaps.mapFirestoreException(
                firestoreException(
                    "No document to update: activeRides/gsecret123/locations/rider-uid",
                    FirebaseFirestoreException.Code.NOT_FOUND,
                ),
            )
        assertIs<LiveLocationError.Unknown>(error)
        assertTrue(!error.debugDetails!!.contains("gsecret123"), "debugDetails must not carry the path")
        assertTrue(!error.message!!.contains("gsecret123"), "user message must not carry the path")
        assertTrue(!error.toString().contains("gsecret123"), "toString must not carry the path")
        assertTrue(!error.debugDetails!!.contains("rider-uid"), "debugDetails must not carry the uid")
        assertEquals("NOT_FOUND", error.debugDetails)
    }

    @Test
    fun nonFirestoreMessagesNeverReachDebugDetailsEither() {
        val error = LiveLocationFirestoreMaps.mapFirestoreException(IOException("failed for activeRides/gsecret123"))
        assertIs<LiveLocationError.NetworkError>(error)
        assertEquals("IOException", error.debugDetails)
        assertTrue(!error.toString().contains("gsecret123"))
    }

    // --- model privacy ---------------------------------------------------------

    @Test
    fun sharedRiderLocationToStringRedactsCoordinates() {
        // D-019: GeoPoint.toString is "<redacted>" and SharedRiderLocation
        // inherits it — no coordinate may leak through logging of the model.
        val text = location.toString()
        assertTrue(!text.contains("40.7128"))
        assertTrue(!text.contains("-74.006"))
        assertTrue(text.contains("<redacted>"))
    }
}
