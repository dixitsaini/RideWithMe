package com.riderapp.app.feature.trips.domain

import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.FixSource
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationFix
import com.riderapp.app.feature.navigation.domain.RouteProgressTracker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Brick 9: pure trip-recording accumulator. Caller supplies every timestamp,
 * so all pause/discontinuity/out-of-order rules are deterministic.
 */
class TripRecorderTest {
    private val origin = GeoPoint(latitude = 0.0, longitude = 0.0)
    private val east1 = GeoPoint(latitude = 0.0, longitude = 0.0009)
    private val east2 = GeoPoint(latitude = 0.0, longitude = 0.0018)

    private fun fix(
        point: GeoPoint,
        tMillis: Long,
        accuracy: Float = 5f,
    ) = LocationFix(
        point = point,
        accuracyMeters = accuracy,
        timestampMillis = tMillis,
        source = FixSource.Gps,
        recency = FixRecency.Current,
    )

    private fun recorder(startedAtMillis: Long = 0L) =
        TripRecorder(
            originName = "Origin",
            destinationName = "Destination",
            travelMode = TravelMode.Drive,
            startedAtMillis = startedAtMillis,
            id = "trip-1",
        )

    // --- construction invariants ------------------------------------------------

    @Test
    fun `blank id is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            TripRecorder("A", "B", TravelMode.Drive, 0L, id = "  ")
        }
    }

    @Test
    fun `blank origin or destination is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            TripRecorder("  ", "B", TravelMode.Drive, 0L, id = "t")
        }
        assertFailsWith<IllegalArgumentException> {
            TripRecorder("A", "  ", TravelMode.Drive, 0L, id = "t")
        }
    }

    @Test
    fun `negative start time is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            TripRecorder("A", "B", TravelMode.Drive, -1L, id = "t")
        }
    }

    // --- basic accumulation -----------------------------------------------------

    @Test
    fun `the first accepted fix has zero distance`() {
        val r = recorder()
        assertTrue(r.offer(fix(origin, 0L)))
        assertEquals(1, r.sampleCount)
        assertEquals(0.0, r.distanceMeters, 1e-6)
    }

    @Test
    fun `consecutive fixes accumulate geodesic distance`() {
        val r = recorder()
        r.offer(fix(origin, 0L))
        r.offer(fix(east1, 1_000L))
        r.offer(fix(east2, 2_000L))
        assertEquals(3, r.sampleCount)
        val expected = haversine(origin, east1) + haversine(east1, east2)
        assertEquals(expected, r.distanceMeters, 1.5)
    }

    // --- pause-aware elapsed time ------------------------------------------------

    @Test
    fun `elapsed seconds before start is clamped to zero`() {
        val r = recorder(startedAtMillis = 10_000L)
        assertEquals(0L, r.elapsedSeconds(0L))
    }

    @Test
    fun `elapsed seconds counts forward wall-clock time`() {
        val r = recorder()
        assertEquals(5L, r.elapsedSeconds(5_000L))
    }

    @Test
    fun `paused intervals are excluded from elapsed time`() {
        val r = recorder()
        r.pause(2_000L)
        // While paused, time is frozen at the pause instant.
        assertEquals(2L, r.elapsedSeconds(9_999L))
        r.resume(12_000L)
        // 2 s active + (12 - 2) = 10 s paused; at t = 15 s: 15 - 0 - 10 = 5 s.
        assertEquals(5L, r.elapsedSeconds(15_000L))
    }

    @Test
    fun `pause and resume are idempotent`() {
        val r = recorder()
        r.pause(1_000L)
        r.pause(1_500L) // no-op: already paused
        assertTrue(r.isPaused)
        r.resume(2_000L)
        r.resume(3_000L) // no-op: not paused
        // Banked pause was 1 s (1_000 → 2_000). At t = 4 s: 4 - 0 - 1 = 3 s.
        assertEquals(3L, r.elapsedSeconds(4_000L))
    }

    // --- offer rejections ---------------------------------------------------------

    @Test
    fun `fixes are rejected while paused`() {
        val r = recorder()
        r.offer(fix(origin, 0L))
        r.pause(1_000L)
        assertFalse(r.offer(fix(east1, 2_000L)))
        assertEquals(1, r.sampleCount)
    }

    @Test
    fun `out-of-order timestamps are rejected`() {
        val r = recorder()
        assertTrue(r.offer(fix(origin, 5_000L)))
        assertFalse(r.offer(fix(east1, 4_000L))) // older
        assertFalse(r.offer(fix(east1, 5_000L))) // duplicate
        assertEquals(1, r.sampleCount)
    }

    @Test
    fun `a discontinuity is rejected and the previous point stays the anchor`() {
        val r = recorder()
        r.offer(fix(origin, 0L))
        // A jump far past the discontinuity threshold.
        val teleport = GeoPoint(latitude = 0.05, longitude = 0.05)
        assertFalse(r.offer(fix(teleport, 1_000L)))
        assertEquals(1, r.sampleCount)
        // The next nearby fix is measured from origin, not from the glitch.
        assertTrue(r.offer(fix(east1, 2_000L)))
        assertEquals(2, r.sampleCount)
        assertEquals(haversine(origin, east1), r.distanceMeters, 1.5)
    }

    @Test
    fun `the discontinuity threshold matches the route tracker constant`() {
        assertEquals(200.0, RouteProgressTracker.DISCONTINUITY_JUMP_METERS)
    }

    // --- finish --------------------------------------------------------------------

    @Test
    fun `finish produces a Completed trip with the accepted path`() {
        val r = recorder()
        r.offer(fix(origin, 0L))
        r.offer(fix(east1, 3_000L))
        val trip = r.finish(endedAtMillis = 5_000L, outcome = TripOutcome.Completed)
        assertEquals("trip-1", trip.id)
        assertEquals(TripOutcome.Completed, trip.outcome)
        assertEquals(5L, trip.durationSeconds)
        assertEquals(2, trip.path.size)
        assertEquals(r.distanceMeters, trip.distanceMeters, 1e-6)
    }

    @Test
    fun `finish while paused banks the open pause`() {
        val r = recorder()
        r.offer(fix(origin, 0L))
        r.pause(2_000L)
        val trip = r.finish(endedAtMillis = 60_000L, outcome = TripOutcome.Completed)
        // End time is the pause instant; elapsed is the 2 s before the pause.
        assertEquals(2_000L, trip.endedAtMillis)
        assertEquals(2L, trip.durationSeconds)
    }

    @Test
    fun `finish is single-use`() {
        val r = recorder()
        r.finish(endedAtMillis = 0L, outcome = TripOutcome.Completed)
        assertFailsWith<IllegalStateException> {
            r.finish(endedAtMillis = 0L, outcome = TripOutcome.Completed)
        }
    }

    @Test
    fun `planned distance and duration are carried into the trip`() {
        val r =
            TripRecorder(
                originName = "A",
                destinationName = "B",
                travelMode = TravelMode.Walking,
                startedAtMillis = 0L,
                plannedDistanceMeters = 1_000L,
                plannedDurationSeconds = 600L,
                id = "t",
            )
        val trip = r.finish(endedAtMillis = 0L, outcome = TripOutcome.Interrupted)
        assertEquals(1_000L, trip.plannedDistanceMeters)
        assertEquals(600L, trip.plannedDurationSeconds)
        assertEquals(TripOutcome.Interrupted, trip.outcome)
    }

    // --- privacy --------------------------------------------------------------------

    @Test
    fun `RecordedTrip toString redacts place names and samples`() {
        val r = recorder()
        r.offer(fix(origin, 0L))
        val trip = r.finish(endedAtMillis = 0L, outcome = TripOutcome.Completed)
        val s = trip.toString()
        assertTrue(s.contains("chars"), "place names must be length-only: $s")
        assertFalse(s.contains("Origin"), "toString must not embed the origin name: $s")
        assertTrue(s.contains("TripSample(<redacted>)"), "path samples must be redacted: $s")
    }

    private fun haversine(
        a: GeoPoint,
        b: GeoPoint,
    ): Double =
        com.riderapp.app.feature.navigation.domain
            .haversineMeters(a, b)
}
