package com.riderapp.app.feature.destination.data

import com.riderapp.app.feature.location.GeoPoint
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Polyline decode safety (brick 8 §6). The format is provider-neutral, so it
 * lives and is tested in commonMain. Every failure path asserts a *static*
 * message: the encoded string IS the route geometry and must never leak.
 */
class PolylineCodecTest {
    @Test
    fun `decodes the documented Google example`() {
        // The canonical sample from Google's Encoded Polyline Algorithm
        // documentation — three points, so it also satisfies the route minimum.
        val points = PolylineCodec.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")

        assertEquals(3, points.size, "documented sample decodes to three points")
        assertClose(38.5, points[0].latitude)
        assertClose(-120.2, points[0].longitude)
        assertClose(40.7, points[1].latitude)
        assertClose(-120.95, points[1].longitude)
        assertClose(43.252, points[2].latitude)
        assertClose(-126.453, points[2].longitude)
    }

    @Test
    fun `empty input is rejected`() {
        val error = assertFailsWith<PolylineDecodeException> { PolylineCodec.decode("") }
        assertStaticMessage(error)
    }

    @Test
    fun `truncated input is rejected not partially decoded`() {
        // Valid first point, then a continuation byte with nothing after it.
        val error =
            assertFailsWith<PolylineDecodeException> { PolylineCodec.decode("_p~iF~ps|U_ulLnnqC_") }
        assertStaticMessage(error)
    }

    @Test
    fun `single-point polyline is rejected as not a route`() {
        // One coordinate pair: a line needs a start and an end.
        val error = assertFailsWith<PolylineDecodeException> { PolylineCodec.decode("_p~iF~ps|U") }
        assertStaticMessage(error)
    }

    @Test
    fun `invalid character is rejected`() {
        // '!' (33) is below the format's 63..126 printable window.
        val error = assertFailsWith<PolylineDecodeException> { PolylineCodec.decode("!!") }
        assertStaticMessage(error)
    }

    @Test
    fun `out-of-range latitude is rejected at the GeoPoint boundary`() {
        // Built from raw e5 deltas (not a GeoPoint, which would refuse to be
        // constructed at all) so the codec itself must reject the payload.
        val builder = StringBuilder()
        writeCoordinate(0, builder)
        writeCoordinate(0, builder)
        writeCoordinate(9_500_000, builder) // 95.0° latitude — past the ±90 limit
        writeCoordinate(0, builder)
        val error = assertFailsWith<PolylineDecodeException> { PolylineCodec.decode(builder.toString()) }
        assertStaticMessage(error)
    }

    @Test
    fun `point budget is enforced`() {
        // Two valid points, but a budget that only allows one: the guard fires
        // rather than exhausting memory on a hostile payload.
        val encoded = encode(listOf(GeoPoint(1.0, 2.0), GeoPoint(3.0, 4.0), GeoPoint(5.0, 6.0)))
        val error = assertFailsWith<PolylineDecodeException> { PolylineCodec.decode(encoded, maxPoints = 2) }
        assertStaticMessage(error)
    }

    @Test
    fun `budget below the route minimum is rejected up front`() {
        val error = assertFailsWith<PolylineDecodeException> { PolylineCodec.decode("abcd", maxPoints = 1) }
        assertStaticMessage(error)
    }

    @Test
    fun `round trip preserves coordinates within codec precision`() {
        val original = listOf(GeoPoint(51.5074, -0.1278), GeoPoint(48.8566, 2.3522))
        val decoded = PolylineCodec.decode(encode(original))

        assertEquals(2, decoded.size)
        original.zip(decoded).forEach { (expected, actual) ->
            // The format stores 1e-5 degrees; assert within that quantum.
            assertClose(expected.latitude, actual.latitude, tolerance = 1e-5)
            assertClose(expected.longitude, actual.longitude, tolerance = 1e-5)
        }
    }

    /** A decode failure must never carry the payload in its message (D-019). */
    private fun assertStaticMessage(error: Exception) {
        val message = error.message.orEmpty()
        assertTrue(message.isNotBlank(), "decode failures must still explain themselves")
        // No encoded run, no coordinate pair, no decimal coordinate may appear.
        assertTrue(
            !message.contains("|") && !message.contains("_") && !message.contains("."),
            "decode failure message must be static and payload-free, was: $message",
        )
    }

    private fun assertClose(
        expected: Double,
        actual: Double,
        tolerance: Double = 1e-4,
    ) {
        assertTrue(
            abs(expected - actual) <= tolerance,
            "expected $expected but was $actual (tolerance $tolerance)",
        )
    }

    /** Minimal reference encoder so tests can build well-formed inputs. */
    private fun encode(points: List<GeoPoint>): String {
        val builder = StringBuilder()
        var prevLat = 0
        var prevLng = 0
        points.forEach { point ->
            val lat = (point.latitude * 100_000.0).roundToLong().toInt()
            val lng = (point.longitude * 100_000.0).roundToLong().toInt()
            writeCoordinate(lat - prevLat, builder)
            writeCoordinate(lng - prevLng, builder)
            prevLat = lat
            prevLng = lng
        }
        return builder.toString()
    }

    private fun writeCoordinate(
        value: Int,
        builder: StringBuilder,
    ) {
        var v = if (value < 0) (value shl 1).inv() else value shl 1
        while (v >= 0x20) {
            builder.append(((0x20 or (v and 0x1f)) + 63).toChar())
            v = v ushr 5
        }
        builder.append((v + 63).toChar())
    }
}
