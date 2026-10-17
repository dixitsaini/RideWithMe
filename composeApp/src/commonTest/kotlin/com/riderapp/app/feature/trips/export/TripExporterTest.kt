package com.riderapp.app.feature.trips.export

import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripOutcome
import com.riderapp.app.feature.trips.domain.TripSample
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Brick 10 export contracts:
 * - The summary NEVER contains coordinates (privacy default, D-045).
 * - The GPX opt-in contains the real recorded path, timestamps, accuracy,
 *   and valid XML escaping / decimal formatting.
 * - Model toString() never carries the export body (D-019: a GPX body is a
 *   raw GPS trace).
 */
class TripExporterTest {
    private fun trip(
        displayName: String? = null,
        outcome: TripOutcome = TripOutcome.Completed,
        path: List<TripSample> =
            listOf(
                TripSample(point = GeoPoint(12.9738, 77.5962), timestampMillis = 1_760_600_000_000L, accuracyMeters = 5f),
                TripSample(point = GeoPoint(12.9801, 77.6082), timestampMillis = 1_760_600_100_000L, accuracyMeters = 7f),
            ),
        plannedDistanceMeters: Long? = 900L,
        plannedDurationSeconds: Long? = 300L,
    ) = RecordedTrip(
        id = "1760600000-1",
        originName = "Home & <Work>",
        destinationName = "Cafe O'Neil",
        travelMode = TravelMode.Walking,
        outcome = outcome,
        startedAtMillis = 1_760_600_000_000L,
        endedAtMillis = 1_760_600_200_000L,
        durationSeconds = 100L,
        distanceMeters = 612.5,
        path = path,
        plannedDistanceMeters = plannedDistanceMeters,
        plannedDurationSeconds = plannedDurationSeconds,
        displayName = displayName,
    )

    // --- summary: the privacy default ------------------------------------------

    @Test
    fun `summary contains no coordinates`() {
        val body = TripExporter.summary(trip()).body
        assertFalse(body.contains("12.9738"), "origin latitude must never appear in the summary")
        assertFalse(body.contains("77.5962"), "origin longitude must never appear in the summary")
        assertFalse(body.contains("12.9801"), "destination latitude must never appear in the summary")
        assertFalse(body.contains("77.6082"), "destination longitude must never appear in the summary")
    }

    @Test
    fun `summary is metadata-only and honestly formed`() {
        val content = TripExporter.summary(trip(displayName = "Evening walk"))
        val body = content.body
        assertEquals("text/plain", content.mimeType)
        assertEquals(TripExportFormat.Summary, content.format)
        assertFalse(content.containsPath, "the privacy default is the summary and it never embeds the path")
        assertTrue(content.fileName.startsWith("trip-1760600000-1-"), content.fileName)
        assertTrue(content.fileName.endsWith("-summary.txt"), content.fileName)
        assertTrue(body.startsWith("Evening walk"), body)
        assertTrue(body.contains("Route: Home & <Work> → Cafe O'Neil"), body)
        assertTrue(body.contains("Travel mode: Walking"), body)
        assertTrue(body.contains("Outcome: Completed"), body)
        assertTrue(body.contains("Recorded: 612 m · 1 min (moving)"), body)
        assertTrue(body.contains("Recorded points: 2"), body)
        assertTrue(body.contains("Started: 2025-10-16T"), body)
        assertTrue(body.contains("Ended: 2025-10-16T"), body)
        assertTrue(body.contains("Planned (at start): 900 m · 5 min"), body)
        assertTrue(body.contains(TripExporter.PRIVACY_NOTE), body)
        assertTrue(body.contains("(UTC)"), body)
    }

    @Test
    fun `summary omits the planned line when the trip never recorded one`() {
        val body = TripExporter.summary(trip(plannedDistanceMeters = null, plannedDurationSeconds = null)).body
        assertFalse(body.contains("Planned"), body)
    }

    @Test
    fun `interrupted summary states the interruption, never completion`() {
        val body = TripExporter.summary(trip(outcome = TripOutcome.Interrupted)).body
        assertTrue(body.contains("Outcome: Recording interrupted"), body)
        assertFalse(body.contains("Completed"), body)
    }

    @Test
    fun `summary uses the display name as the title when present and the route otherwise`() {
        assertTrue(TripExporter.summary(trip(displayName = "Evening walk")).body.startsWith("Evening walk"))
        assertTrue(TripExporter.summary(trip()).body.startsWith("Home & <Work>"), "no display name → the route itself")
    }

    // --- GPX: the explicit opt-in ------------------------------------------------

    @Test
    fun `gpx contains the recorded track with timestamps and accuracy`() {
        val content = TripExporter.gpxTrack(trip())
        assertEquals("application/gpx+xml", content.mimeType)
        assertTrue(content.containsPath, "the GPX opt-in must embed the actual recorded path")
        assertTrue(content.fileName.endsWith(".gpx"), content.fileName)
        val body = content.body
        assertTrue(
            body.contains("<gpx version=\"1.1\" creator=\"Rider App\" xmlns=\"http://www.topografix.com/GPX/1/1\">"),
            body,
        )
        assertTrue(body.contains("<trkpt lat=\"12.9738\" lon=\"77.5962\">"), body)
        assertTrue(body.contains("<trkpt lat=\"12.9801\" lon=\"77.6082\">"), body)
        assertEquals(2, body.split("<trkpt ").size - 1)
        assertTrue(body.contains("<time>2025-10-16T"), body)
        assertTrue(
            body.contains("<extensions><accuracyMeters xmlns=\"urn:riderapp:trips:1\">5.0</accuracyMeters></extensions>"),
            body,
        )
        assertTrue(body.trimEnd().endsWith("</gpx>"), body)
    }

    @Test
    fun `gpx escapes xml-significant characters in titles`() {
        val body = TripExporter.gpxTrack(trip()).body
        assertFalse(body.contains("Home & <Work>"), "raw ampersands/angle brackets must be escaped")
        assertTrue(
            body.contains("<name>Home &amp; &lt;Work&gt; → Cafe O&apos;Neil</name>"),
            body,
        )
    }

    @Test
    fun `gpx for an empty path is an honest empty track`() {
        val content = TripExporter.gpxTrack(trip(path = emptyList()))
        assertFalse(content.containsPath, "an export with no recorded points embeds nothing")
        assertEquals(0, content.body.split("<trkpt ").size - 1)
    }

    // --- shared contracts ----------------------------------------------------------

    @Test
    fun `export content toString redacts the body`() {
        val content = TripExporter.gpxTrack(trip())
        val repr = content.toString()
        assertFalse(repr.contains("lat="), "toString must not echo the GPX body")
        assertFalse(repr.contains("<trkpt"), "toString must not echo the GPX body")
        assertTrue(repr.contains("chars"), repr)
    }

    // --- pure formatting helpers -----------------------------------------------------

    @Test
    fun `fixedDecimal renders plain decimals without scientific notation`() {
        assertEquals("0.0", TripExporter.fixedDecimal(0.0))
        assertEquals("12.9738", TripExporter.fixedDecimal(12.9738))
        assertEquals("-77.5962", TripExporter.fixedDecimal(-77.5962))
        assertEquals("1.0", TripExporter.fixedDecimal(0.99999996))
        assertEquals("12.9738001", TripExporter.fixedDecimal(12.97380009))
        assertEquals("13.0", TripExporter.fixedDecimal(12.99999999))
    }

    @Test
    fun `fileToken sanitizes hostile ids for the file name`() {
        assertEquals("abc1", TripExporter.fileToken("ab/c1"))
        assertEquals("trip", TripExporter.fileToken("///"))
        assertEquals("trip", TripExporter.fileToken(""))
        assertEquals("a".repeat(TripExporter.MAX_EXPORT_TOKEN_LENGTH), TripExporter.fileToken("a".repeat(80)))
    }
}
