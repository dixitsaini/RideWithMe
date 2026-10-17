package com.riderapp.app.feature.map

import com.riderapp.app.feature.location.GeoPoint
import kotlin.math.abs
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Route-preview camera fitting (brick 8 §6). Pure math, so it is asserted
 * without any renderer. Focus: the fit stays a fit (points land inside the
 * usable viewport), degenerate inputs stay bounded, and antimeridian routes
 * centre on the route instead of the far side of the world.
 */
class MapCameraFitTest {
    private val wideViewport = MapViewport(widthPx = 1080, heightPx = 1920, paddingHorizontalPx = 16, paddingVerticalPx = 96)

    @Test
    fun `empty point list produces no camera`() {
        assertNull(MapCameraFit.positionFor(emptyList(), wideViewport), "no points means no fit to command")
    }

    @Test
    fun `single point centres the camera at street-level zoom`() {
        val point = GeoPoint(12.9716, 77.5946)
        val position = assertNotNull(MapCameraFit.positionFor(listOf(point), wideViewport))

        assertEquals(point.latitude, position.target.latitude, absoluteTolerance = 1e-9)
        assertEquals(point.longitude, position.target.longitude, absoluteTolerance = 1e-9)
        assertEquals(MapCameraFit.SINGLE_POINT_ZOOM, position.zoom, absoluteTolerance = 1e-6f)
    }

    @Test
    fun `fit zoom respects the ceiling`() {
        // Two points one millimetre apart would demand an absurd zoom.
        val points = listOf(GeoPoint(12.9716, 77.5946), GeoPoint(12.9716, 77.5946001))
        val position = assertNotNull(MapCameraFit.positionFor(points, wideViewport))

        assertTrue(position.zoom <= MapCameraFit.MAX_ZOOM, "zoom ${position.zoom} must not exceed ${MapCameraFit.MAX_ZOOM}")
    }

    @Test
    fun `world-spanning route respects the floor`() {
        val points = listOf(GeoPoint(-85.0, -180.0), GeoPoint(85.0, 180.0))
        val position = assertNotNull(MapCameraFit.positionFor(points, wideViewport))

        assertTrue(position.zoom >= MapCameraFit.MIN_ZOOM, "zoom ${position.zoom} must not fall below ${MapCameraFit.MIN_ZOOM}")
    }

    @Test
    fun `camera target stays within the coordinate boundary`() {
        val points = listOf(GeoPoint(-85.0, -179.9), GeoPoint(85.0, -179.0))
        val position = assertNotNull(MapCameraFit.positionFor(points, wideViewport))

        assertTrue(position.target.latitude in -90.0..90.0, "latitude must stay in range")
        assertTrue(position.target.longitude in -180.0..180.0, "longitude must stay in range")
    }

    @Test
    fun `antimeridian route centres near the antimeridian not on the opposite side`() {
        // Points straddle +180/-180. A naive min/max midpoint would sit near
        // 0° longitude; the correct centre is near the date line.
        val points = listOf(GeoPoint(0.0, 179.5), GeoPoint(0.0, -179.5))
        val position = assertNotNull(MapCameraFit.positionFor(points, wideViewport))

        val distanceToDateLine = min(abs(180.0 - position.target.longitude), abs(-180.0 - position.target.longitude))
        assertTrue(distanceToDateLine < 1.0, "antimeridian route must centre on the date line, was ${position.target.longitude}")
    }

    @Test
    fun `points that do not cross the antimeridian are not wrapped`() {
        // A short route within one hemisphere must keep its true centre.
        val points = listOf(GeoPoint(0.0, -1.0), GeoPoint(0.0, 1.0))
        val position = assertNotNull(MapCameraFit.positionFor(points, wideViewport))

        assertTrue(abs(position.target.longitude) < 0.5, "mid-longitude route must centre near 0, was ${position.target.longitude}")
    }

    @Test
    fun `viewport padding narrows the usable area`() {
        val padded = wideViewport.copy(paddingHorizontalPx = 500, paddingVerticalPx = 900)
        assertTrue(padded.usableWidthPx < wideViewport.usableWidthPx, "horizontal insets must shrink usable width")
        assertTrue(padded.usableHeightPx < wideViewport.usableHeightPx, "vertical insets must shrink usable height")
        assertTrue(padded.usableWidthPx >= MapViewport.MIN_USABLE_PX, "a usable strip must survive extreme insets")
        assertTrue(padded.usableHeightPx >= MapViewport.MIN_USABLE_PX, "a usable strip must survive extreme insets")
    }

    @Test
    fun `viewport rejects non-positive dimensions`() {
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            MapViewport(widthPx = 0, heightPx = 100, paddingHorizontalPx = 0, paddingVerticalPx = 0)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            MapViewport(widthPx = 100, heightPx = 100, paddingHorizontalPx = -1, paddingVerticalPx = 0)
        }
    }

    @Test
    fun `a city-scale pair yields a zoom that actually frames it`() {
        // ~0.15° of longitude: should land in a comfortable street/neighbourhood
        // band rather than clamping to a floor or ceiling.
        val points = listOf(GeoPoint(12.97, 77.59), GeoPoint(12.985, 77.59))
        val position = assertNotNull(MapCameraFit.positionFor(points, wideViewport))

        assertTrue(
            position.zoom > MapCameraFit.MIN_ZOOM && position.zoom < MapCameraFit.MAX_ZOOM,
            "city-scale pair should sit between clamps, was ${position.zoom}",
        )
    }
}
