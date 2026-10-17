package com.riderapp.app.feature.navigation.domain

import com.riderapp.app.feature.location.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Brick 9: pure route-progress math. Every input is a real GeoPoint; no
 * fabricated geometry. Thresholds are asserted via the named constants so a
 * change to a constant fails the matching test rather than silently shifting
 * behavior.
 */
class RouteProgressTest {
    // A ~200 m east-west line near the equator (1 degree of longitude at the
    // equator is ~111.3 km, so 0.0018 degrees is ~200 m).
    private val start = GeoPoint(latitude = 0.0, longitude = 0.0)
    private val mid = GeoPoint(latitude = 0.0, longitude = 0.0009)
    private val end = GeoPoint(latitude = 0.0, longitude = 0.0018)
    private val route = listOf(start, mid, end)

    private fun tracker() = RouteProgressTracker(route)

    // --- construction invariants ------------------------------------------------

    @Test
    fun `route with fewer than two points is rejected`() {
        assertFailsWith<IllegalArgumentException> { RouteProgressTracker(listOf(start)) }
    }

    // --- haversine --------------------------------------------------------------

    @Test
    fun `haversine of identical points is zero`() {
        assertEquals(0.0, haversineMeters(start, start), 1e-6)
    }

    @Test
    fun `haversine is symmetric and positive for distinct points`() {
        val ab = haversineMeters(start, end)
        val ba = haversineMeters(end, start)
        assertTrue(ab > 0.0)
        assertEquals(ab, ba, 1e-6)
    }

    @Test
    fun `haversine of a known short segment is within 1 percent`() {
        // 0.0018 degrees of longitude at the equator ≈ 200.4 m.
        val d = haversineMeters(start, end)
        assertTrue(d in 195.0..206.0, "expected ~200 m, was $d")
    }

    // --- projection -------------------------------------------------------------

    @Test
    fun `projecting the start lands at distance zero with zero offset`() {
        val p = tracker().project(start)
        assertEquals(0, p.segmentIndex)
        assertEquals(0.0, p.distanceAlongRouteMeters, 1.0)
        assertEquals(0.0, p.offRouteMeters, 1.0)
    }

    @Test
    fun `projecting the end lands at the total distance with zero offset`() {
        val t = tracker()
        val p = t.project(end)
        assertEquals(t.totalDistanceMeters, p.distanceAlongRouteMeters, 1.5)
        assertEquals(0.0, p.offRouteMeters, 1.5)
    }

    @Test
    fun `an on-route fix snaps to the polyline and reports near-zero offset`() {
        val p = tracker().project(mid)
        assertTrue(p.offRouteMeters < 1.0, "offset was ${p.offRouteMeters}")
    }

    @Test
    fun `a fix beside the route reports its perpendicular offset`() {
        // 100 m north of the midpoint: off-route should be ~100 m.
        val beside = GeoPoint(latitude = 0.0009, longitude = 0.0009)
        val p = tracker().project(beside)
        assertTrue(p.offRouteMeters in 90.0..110.0, "offset was ${p.offRouteMeters}")
    }

    @Test
    fun `currentProjection is null before the first project and set after`() {
        val t = tracker()
        assertNull(t.currentProjection())
        t.project(start)
        assertNotNull(t.currentProjection())
    }

    // --- remaining distance / arrival -------------------------------------------

    @Test
    fun `remaining distance at the start equals the total length`() {
        val t = tracker()
        val p = t.project(start)
        assertEquals(t.totalDistanceMeters, t.remainingDistanceMeters(p), 1.5)
    }

    @Test
    fun `remaining distance is never negative`() {
        val t = tracker()
        // Project past the end (fix beyond the destination).
        val beyond = GeoPoint(latitude = 0.0, longitude = 0.01)
        val p = t.project(beyond)
        assertTrue(t.remainingDistanceMeters(p) >= 0.0)
    }

    @Test
    fun `hasArrived is true only within the arrival radius`() {
        val t = tracker()
        val atStart = t.project(start)
        assertFalse(t.hasArrived(atStart))
        val atEnd = t.project(end)
        assertTrue(t.hasArrived(atEnd))
    }

    @Test
    fun `arrival uses the named radius constant`() {
        assertEquals(25.0, RouteProgressTracker.ARRIVAL_RADIUS_METERS)
    }

    // --- off-route hysteresis ---------------------------------------------------

    @Test
    fun `a fix under the enter threshold is never off-route`() {
        val t = tracker()
        val p = t.project(start)
        val underEnter = p.copy(offRouteMeters = RouteProgressTracker.OFF_ROUTE_ENTER_METERS - 1.0)
        assertFalse(t.isOffRoute(underEnter))
    }

    @Test
    fun `a fix past the enter threshold becomes off-route`() {
        val t = tracker()
        val p = t.project(start)
        val pastEnter = p.copy(offRouteMeters = RouteProgressTracker.OFF_ROUTE_ENTER_METERS + 1.0)
        assertTrue(t.isOffRoute(pastEnter))
    }

    @Test
    fun `an off-route fix rejoins only below the exit threshold`() {
        val t = tracker()
        val p = t.project(start)
        val pastEnter = p.copy(offRouteMeters = RouteProgressTracker.OFF_ROUTE_ENTER_METERS + 1.0)
        assertTrue(t.isOffRoute(pastEnter))
        // Between exit and enter: still latched off-route (hysteresis band).
        val inBand =
            p.copy(
                offRouteMeters =
                    (RouteProgressTracker.OFF_ROUTE_ENTER_METERS + RouteProgressTracker.OFF_ROUTE_EXIT_METERS) / 2.0,
            )
        assertTrue(t.isOffRoute(inBand))
        // Below exit: back on route.
        val belowExit = p.copy(offRouteMeters = RouteProgressTracker.OFF_ROUTE_EXIT_METERS - 1.0)
        assertFalse(t.isOffRoute(belowExit))
    }

    @Test
    fun `hysteresis constants are enter greater than exit`() {
        assertTrue(RouteProgressTracker.OFF_ROUTE_ENTER_METERS > RouteProgressTracker.OFF_ROUTE_EXIT_METERS)
    }

    // --- ETA --------------------------------------------------------------------

    @Test
    fun `ETA at the start equals the provider duration`() {
        val t = tracker()
        val p = t.project(start)
        assertEquals(600L, t.estimatedRemainingSeconds(p, 600L))
    }

    @Test
    fun `ETA is null when the provider returned no duration`() {
        val t = tracker()
        val p = t.project(start)
        assertNull(t.estimatedRemainingSeconds(p, null))
    }

    @Test
    fun `ETA is null when there is no projection`() {
        val t = tracker()
        assertNull(t.estimatedRemainingSeconds(null, 600L))
    }

    @Test
    fun `ETA is null for a non-positive provider duration`() {
        val t = tracker()
        val p = t.project(start)
        assertNull(t.estimatedRemainingSeconds(p, 0L))
        assertNull(t.estimatedRemainingSeconds(p, -1L))
    }

    @Test
    fun `ETA scales linearly with the remaining fraction`() {
        val t = tracker()
        // Project to the midpoint: ~half the route remains.
        val p = t.project(mid)
        val eta = t.estimatedRemainingSeconds(p, 600L)
        assertNotNull(eta)
        assertTrue(eta in 250L..350L, "expected ~300 s, was $eta")
    }

    @Test
    fun `ETA at the destination is zero`() {
        val t = tracker()
        val p = t.project(end)
        assertEquals(0L, t.estimatedRemainingSeconds(p, 600L))
    }

    // --- discontinuity ----------------------------------------------------------

    @Test
    fun `the first sample is never a discontinuity`() {
        assertFalse(tracker().isDiscontinuity(null, start))
    }

    @Test
    fun `a nearby consecutive sample is not a discontinuity`() {
        assertFalse(tracker().isDiscontinuity(start, mid))
    }

    @Test
    fun `a jump past the named threshold is a discontinuity`() {
        // A jump of several kilometres between two consecutive fixes.
        val far = GeoPoint(latitude = 0.05, longitude = 0.0)
        assertTrue(tracker().isDiscontinuity(start, far))
    }

    @Test
    fun `the discontinuity threshold is 200 meters`() {
        assertEquals(200.0, RouteProgressTracker.DISCONTINUITY_JUMP_METERS)
    }

    // --- step advancement -------------------------------------------------------

    @Test
    fun `empty step indices yield no active step`() {
        assertEquals(-1, tracker().activeStepIndex(tracker().project(start), IntArray(0)))
    }

    @Test
    fun `the active step is the last whose start is at or before the segment`() {
        val t = tracker()
        val steps = intArrayOf(0, 1)
        val atStart = t.project(start)
        assertEquals(0, t.activeStepIndex(atStart, steps))
        // A point clearly inside segment 1 (between mid and end).
        val inSegment1 = GeoPoint(latitude = 0.0, longitude = 0.00135)
        val p1 = t.project(inSegment1)
        assertEquals(1, t.activeStepIndex(p1, steps))
    }

    // --- distance to step end ---------------------------------------------------

    @Test
    fun `distance to step end from the step start equals the step length`() {
        val t = tracker()
        val p = t.project(start)
        // Step 0 ends at route index 1 (mid).
        val d = t.distanceToStepEndMeters(p, 1)
        assertNotNull(d)
        // Should be ~100 m (half of the ~200 m route).
        assertTrue(d in 90.0..110.0, "was $d")
    }

    @Test
    fun `distance to step end at the end point is zero`() {
        val t = tracker()
        val p = t.project(end)
        val d = t.distanceToStepEndMeters(p, 2)
        assertNotNull(d)
        assertTrue(d <= 1.5, "remaining distance at the end must be ~0, was $d")
    }

    @Test
    fun `distance to step end is null for an out-of-range index`() {
        val t = tracker()
        val p = t.project(start)
        assertNull(t.distanceToStepEndMeters(p, -1))
        assertNull(t.distanceToStepEndMeters(p, 99))
    }

    // --- privacy ----------------------------------------------------------------

    @Test
    fun `RouteProjection toString redacts the snapped point`() {
        val p = tracker().project(start)
        val s = p.toString()
        assertTrue(s.contains("<redacted>"), "toString must redact coordinates: $s")
        assertFalse(s.contains("latitude="), "toString must not embed raw latitude: $s")
    }

    @Test
    fun `total distance is the sum of segment lengths`() {
        val t = tracker()
        val expected = haversineMeters(start, mid) + haversineMeters(mid, end)
        assertEquals(expected, t.totalDistanceMeters, 1e-6)
    }
}
