package com.riderapp.app.feature.trips.data

import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripError
import com.riderapp.app.feature.trips.domain.TripOutcome
import com.riderapp.app.feature.trips.domain.TripSample
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Brick 9: manual JSON codec for the local trip store. No kotlinx-serialization
 * compiler plugin — the codec uses only runtime JSON primitives. Every decode
 * failure must be [TripError.CorruptData] with a static message (no payload leak).
 */
class TripJsonCodecTest {
    private fun sampleTrip(
        id: String = "1000-0",
        path: List<TripSample> =
            listOf(
                TripSample(point = GeoPoint(0.0, 0.0), timestampMillis = 1_000L, accuracyMeters = 5f),
                TripSample(point = GeoPoint(0.0, 0.0009), timestampMillis = 2_000L, accuracyMeters = 5f),
            ),
        plannedDistanceMeters: Long? = 200L,
        plannedDurationSeconds: Long? = 60L,
    ) = RecordedTrip(
        id = id,
        originName = "Origin A",
        destinationName = "Destination B",
        travelMode = TravelMode.Drive,
        outcome = TripOutcome.Completed,
        startedAtMillis = 1_000L,
        endedAtMillis = 5_000L,
        durationSeconds = 4L,
        distanceMeters = 100.0,
        path = path,
        plannedDistanceMeters = plannedDistanceMeters,
        plannedDurationSeconds = plannedDurationSeconds,
    )

    // --- round-trip ------------------------------------------------------------

    @Test
    fun `encode then decode round-trips every field`() {
        val trip = sampleTrip()
        val decoded = TripJsonCodec.decode(TripJsonCodec.encode(trip))
        assertEquals(trip, decoded)
    }

    @Test
    fun `round-trip preserves null planned fields`() {
        val trip = sampleTrip(plannedDistanceMeters = null, plannedDurationSeconds = null)
        val decoded = TripJsonCodec.decode(TripJsonCodec.encode(trip))
        assertEquals(null, decoded.plannedDistanceMeters)
        assertEquals(null, decoded.plannedDurationSeconds)
    }

    @Test
    fun `round-trip preserves an empty path`() {
        val trip = sampleTrip(path = emptyList())
        val decoded = TripJsonCodec.decode(TripJsonCodec.encode(trip))
        assertTrue(decoded.path.isEmpty())
    }

    @Test
    fun `round-trip preserves the Interrupted outcome`() {
        val trip = sampleTrip().copy(outcome = TripOutcome.Interrupted)
        assertEquals(TripOutcome.Interrupted, TripJsonCodec.decode(TripJsonCodec.encode(trip)).outcome)
    }

    @Test
    fun `round-trip preserves every travel mode`() {
        TravelMode.entries.forEach { mode ->
            val trip = sampleTrip().copy(travelMode = mode)
            assertEquals(mode, TripJsonCodec.decode(TripJsonCodec.encode(trip)).travelMode)
        }
    }

    // --- brick 10: additive displayName / archived fields --------------------

    @Test
    fun `round-trip preserves a renamed display name`() {
        val trip = sampleTrip().copy(displayName = "Weekend ride")
        val decoded = TripJsonCodec.decode(TripJsonCodec.encode(trip))
        assertEquals("Weekend ride", decoded.displayName)
        assertEquals(trip, decoded)
    }

    @Test
    fun `round-trip preserves the archived flag`() {
        val trip = sampleTrip().copy(archived = true)
        assertEquals(trip, TripJsonCodec.decode(TripJsonCodec.encode(trip)))
    }

    @Test
    fun `a payload without the brick-10 keys still decodes as an untouched trip`() {
        // A v=1 payload as brick 9 wrote it (no displayName, no archived).
        val legacy =
            """
            {"v":1,"id":"1000-0","originName":"Origin A","destinationName":"Destination B",
             "travelMode":"Drive","outcome":"Completed","startedAtMillis":1000,
             "endedAtMillis":5000,"durationSeconds":4,"distanceMeters":100.0,
             "plannedDistanceMeters":200,"plannedDurationSeconds":60,
             "path":[{"lat":0.0,"lng":0.0,"t":1000,"acc":5.0},
                     {"lat":0.0,"lng":0.0009,"t":2000,"acc":5.0}]}
            """.trimIndent().replace("\n", "")
        val decoded = TripJsonCodec.decode(legacy)
        assertNull(decoded.displayName)
        assertFalse(decoded.archived)
        assertEquals("Origin A", decoded.originName)
        assertEquals(2, decoded.path.size)
    }

    @Test
    fun `a blank stored displayName reads back as null, not corrupt data`() {
        val payload =
            TripJsonCodec
                .encode(
                    sampleTrip().copy(displayName = "Weekend ride"),
                ).replace("\"displayName\":\"Weekend ride\"", "\"displayName\":\"   \"")
        val decoded = TripJsonCodec.decode(payload)
        assertNull(decoded.displayName, "a blank label falls back to origin/destination, it never fails the whole read")
    }

    // --- corrupt data ------------------------------------------------------------

    @Test
    fun `non-JSON text is corrupt data`() {
        assertFailsWith<TripError.CorruptData> { TripJsonCodec.decode("not json at all") }
    }

    @Test
    fun `a JSON array is not a trip object`() {
        assertFailsWith<TripError.CorruptData> { TripJsonCodec.decode("[1,2,3]") }
    }

    @Test
    fun `an unsupported schema version is corrupt data`() {
        val payload = TripJsonCodec.encode(sampleTrip()).replace("\"v\":1", "\"v\":99")
        assertFailsWith<TripError.CorruptData> { TripJsonCodec.decode(payload) }
    }

    @Test
    fun `a missing required field is corrupt data`() {
        val payload = TripJsonCodec.encode(sampleTrip()).replace("\"id\":\"1000-0\",", "")
        assertFailsWith<TripError.CorruptData> { TripJsonCodec.decode(payload) }
    }

    @Test
    fun `an unknown travel mode is corrupt data`() {
        val payload = TripJsonCodec.encode(sampleTrip()).replace("\"Drive\"", "\"Teleport\"")
        assertFailsWith<TripError.CorruptData> { TripJsonCodec.decode(payload) }
    }

    @Test
    fun `an unknown outcome is corrupt data`() {
        val payload = TripJsonCodec.encode(sampleTrip()).replace("\"Completed\"", "\"Exploded\"")
        assertFailsWith<TripError.CorruptData> { TripJsonCodec.decode(payload) }
    }

    @Test
    fun `a sample with an out-of-range latitude is corrupt data`() {
        val payload = TripJsonCodec.encode(sampleTrip()).replace("\"lat\":0.0", "\"lat\":999.0")
        assertFailsWith<TripError.CorruptData> { TripJsonCodec.decode(payload) }
    }

    @Test
    fun `a negative distance is corrupt data`() {
        val payload = TripJsonCodec.encode(sampleTrip()).replace("\"distanceMeters\":100.0", "\"distanceMeters\":-1.0")
        assertFailsWith<TripError.CorruptData> { TripJsonCodec.decode(payload) }
    }

    // --- privacy --------------------------------------------------------------------

    @Test
    fun `decode failure messages never contain the raw payload`() {
        val secretPayload = "{\"secret\":\"my-home-address\"}"
        val error = assertFailsWith<TripError.CorruptData> { TripJsonCodec.decode(secretPayload) }
        assertFalse(error.message!!.contains("my-home-address"), "message must not leak the payload")
        assertFalse((error.debugDetails ?: "").contains("my-home-address"), "debugDetails must not leak the payload")
    }

    @Test
    fun `CorruptData user message is safe to display`() {
        val msg = TripError.CorruptData().toUserMessage()
        assertTrue(msg.isNotBlank())
        assertFalse(msg.contains("secret"), "user message must be a fixed string")
    }
}
