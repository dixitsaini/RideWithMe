package com.riderapp.app.feature.trips.ui

import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.map.MapCameraFit
import com.riderapp.app.feature.map.MapViewport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Brick 10: replay camera decision rules. The fit math itself is covered by
 * MapCameraFitTest (brick 8); here only the apply-once / viewport-guard /
 * empty-path honest-statement rules.
 */
class TripReplaySelectorTest {
    private val viewport = MapViewport(widthPx = 1000, heightPx = 800, paddingHorizontalPx = 50, paddingVerticalPx = 100)

    @Test
    fun `no fit before a viewport is measured`() {
        val path = listOf(GeoPoint(12.9738, 77.5962))
        assertNull(TripReplaySelector.decide(path, viewport = null, appliedAlready = false))
    }

    @Test
    fun `the replay applies exactly once per screen entry`() {
        val path = listOf(GeoPoint(12.9738, 77.5962), GeoPoint(12.9800, 77.6000))
        assertNull(
            TripReplaySelector.decide(path, viewport, appliedAlready = true),
            "after the first apply, the rider owns the camera — never a re-fire",
        )
    }

    @Test
    fun `an empty recorded path never moves the camera`() {
        assertNull(TripReplaySelector.decide(emptyList(), viewport, appliedAlready = false))
    }

    @Test
    fun `a single recorded point is centred, not fitted`() {
        val point = GeoPoint(12.9738, 77.5962)
        val decision = assertNotNull(TripReplaySelector.decide(listOf(point), viewport, appliedAlready = false))
        assertEquals(point, decision.target)
        assertEquals(MapCameraFit.SINGLE_POINT_ZOOM, decision.zoom)
    }

    @Test
    fun `a multi-point path fits the recorded span`() {
        val path =
            listOf(
                GeoPoint(12.9, 77.59),
                GeoPoint(13.0, 77.61),
            )
        val decision = assertNotNull(TripReplaySelector.decide(path, viewport, appliedAlready = false))
        // The fit must land between the recorded extremes, not on one endpoint.
        check(decision.target.latitude in 12.9..13.0)
        check(decision.target.longitude in 77.59..77.61)
        check(decision.zoom in MapCameraFit.MIN_ZOOM..MapCameraFit.MAX_ZOOM)
    }

    private fun check(condition: Boolean) = assertEquals(true, condition)
}
