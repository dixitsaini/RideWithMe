package com.riderapp.app.feature.liveLocation.domain

import com.riderapp.app.feature.location.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Brick 7 domain model tests: freshness windows and haversine distance
 * (D-042/D-013). Pure functions over fixed inputs.
 */
class LiveLocationModelsTest {
    private val origin = GeoPoint(12.9716, 77.5946)

    @Test
    fun `freshness is Fresh at or below the fresh window`() {
        assertEquals(LocationFreshness.Fresh, freshnessAt(updatedAtMillis = 1_000L, nowMillis = 1_000L))
        assertEquals(
            LocationFreshness.Fresh,
            freshnessAt(updatedAtMillis = 0L, nowMillis = LiveLocationPolicy.FRESH_WINDOW_MS),
        )
    }

    @Test
    fun `freshness is Stale just beyond the fresh window and at the stale window`() {
        assertEquals(
            LocationFreshness.Stale,
            freshnessAt(updatedAtMillis = 0L, nowMillis = LiveLocationPolicy.FRESH_WINDOW_MS + 1),
        )
        assertEquals(
            LocationFreshness.Stale,
            freshnessAt(updatedAtMillis = 0L, nowMillis = LiveLocationPolicy.STALE_WINDOW_MS),
        )
    }

    @Test
    fun `freshness is Expired beyond the stale window`() {
        assertEquals(
            LocationFreshness.Expired,
            freshnessAt(updatedAtMillis = 0L, nowMillis = LiveLocationPolicy.STALE_WINDOW_MS + 1),
        )
    }

    @Test
    fun `distance to the same point is zero`() {
        assertEquals(0.0, distanceMeters(origin, origin))
    }

    @Test
    fun `distance is symmetric and roughly correct for one degree of latitude`() {
        val oneDegreeNorth = GeoPoint(13.9716, 77.5946)
        val d1 = distanceMeters(origin, oneDegreeNorth)
        val d2 = distanceMeters(oneDegreeNorth, origin)
        assertEquals(d1, d2)
        // One degree of latitude ≈ 111 km.
        assertTrue(d1 in 110_000.0..112_000.0, "expected ~111 km, was $d1")
    }

    @Test
    fun `distance for a short northern hop matches the ~20 m threshold scale`() {
        val north20m = GeoPoint(12.97178, 77.5946)
        val d = distanceMeters(origin, north20m)
        assertTrue(d in 19.0..21.0, "expected ~20 m, was $d")
    }
}
