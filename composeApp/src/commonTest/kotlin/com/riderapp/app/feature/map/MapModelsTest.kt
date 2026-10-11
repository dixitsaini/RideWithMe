package com.riderapp.app.feature.map

import com.riderapp.app.feature.location.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Brick 3 §10: coordinate validation at the shared boundary, privacy-safe
 * formatting of map models, camera/marker/polyline structural rules, and the
 * theme → map style mapping. Pure common tests — no SDK, no credentials.
 */
class MapModelsTest {
    // --- GeoPoint validation (boundary added in brick 3 / D-020) ---

    @Test
    fun geoPointAcceptsValidRangeIncludingBoundaries() {
        GeoPoint(0.0, 0.0)
        GeoPoint(90.0, 180.0)
        GeoPoint(-90.0, -180.0)
        GeoPoint(12.345678, 98.765432)
    }

    @Test
    fun geoPointRejectsOutOfRangeAndNonFiniteValues() {
        assertFailsWith<IllegalArgumentException> { GeoPoint(90.0001, 0.0) }
        assertFailsWith<IllegalArgumentException> { GeoPoint(-90.1, 0.0) }
        assertFailsWith<IllegalArgumentException> { GeoPoint(0.0, 180.0001) }
        assertFailsWith<IllegalArgumentException> { GeoPoint(0.0, -181.0) }
        assertFailsWith<IllegalArgumentException> { GeoPoint(Double.NaN, 0.0) }
        assertFailsWith<IllegalArgumentException> { GeoPoint(0.0, Double.POSITIVE_INFINITY) }
    }

    @Test
    fun geoPointValidationMessageNeverCarriesTheValue() {
        // Static message only — an exception string must not leak coordinates.
        val message =
            assertFailsWith<IllegalArgumentException> { GeoPoint(91.123456, 0.0) }.message
        assertEquals("latitude must be finite and within [-90, 90]", message)
    }

    @Test
    fun geoPointToStringRedactsCoordinates() {
        assertEquals("GeoPoint(<redacted>)", GeoPoint(12.345678, 98.765432).toString())
    }

    // --- MapCameraPosition ---

    @Test
    fun cameraPositionValidationRejectsImpossibleCamera() {
        assertFailsWith<IllegalArgumentException> {
            MapCameraPosition(GeoPoint(0.0, 0.0), zoom = -1f)
        }
        assertFailsWith<IllegalArgumentException> {
            MapCameraPosition(GeoPoint(0.0, 0.0), zoom = 26f)
        }
        assertFailsWith<IllegalArgumentException> {
            MapCameraPosition(GeoPoint(0.0, 0.0), zoom = Float.NaN)
        }
        assertFailsWith<IllegalArgumentException> {
            MapCameraPosition(GeoPoint(0.0, 0.0), zoom = 10f, tiltDegrees = 91f)
        }
        assertFailsWith<IllegalArgumentException> {
            MapCameraPosition(GeoPoint(0.0, 0.0), zoom = 10f, bearingDegrees = Float.NaN)
        }
    }

    @Test
    fun cameraPositionToStringRedactsTarget() {
        val position = MapCameraPosition(GeoPoint(12.345678, 98.765432), zoom = 16f)
        val text = position.toString()
        assertTrue(text.contains("target=GeoPoint(<redacted>)"), "target must be redacted: $text")
        assertTrue(!text.contains("12.345678"), "raw latitude must not appear: $text")
        assertTrue(!text.contains("98.765432"), "raw longitude must not appear: $text")
    }

    @Test
    fun neutralWorldDefaultIsNotAClaimAboutTheUser() {
        // A void (0,0) center at low zoom: nothing about the user, no home region.
        assertEquals(GeoPoint(0.0, 0.0), MapCameraPosition.NEUTRAL_WORLD.target)
        assertEquals(2f, MapCameraPosition.NEUTRAL_WORLD.zoom)
    }

    // --- Markers / polylines (capability inputs; no fabricated content) ---

    @Test
    fun markerRejectsBlankIdAndRedactsPosition() {
        assertFailsWith<IllegalArgumentException> { MapMarker(id = " ", position = GeoPoint(1.0, 2.0)) }
        val marker = MapMarker(id = "dest-1", position = GeoPoint(12.345678, 98.765432), title = "Depot")
        val text = marker.toString()
        assertTrue(text.contains("dest-1"), "id is not sensitive and may appear: $text")
        assertTrue(text.contains("position=GeoPoint(<redacted>)"), "position must be redacted: $text")
        assertTrue(!text.contains("12.345678"), "raw latitude must not appear: $text")
    }

    @Test
    fun polylineRejectsDegenerateGeometryAndRedactsPoints() {
        assertFailsWith<IllegalArgumentException> { MapPolyline(id = " ", points = listOf(GeoPoint(1.0, 2.0))) }
        assertFailsWith<IllegalArgumentException> { MapPolyline(id = "route-1", points = emptyList()) }
        val polyline =
            MapPolyline(
                id = "route-1",
                points = listOf(GeoPoint(12.345678, 98.765432), GeoPoint(1.0, 2.0)),
            )
        val text = polyline.toString()
        assertTrue(text.contains("2x"), "point count is metadata, not a coordinate: $text")
        assertTrue(!text.contains("12.345678"), "raw latitude must not appear: $text")
        assertTrue(!text.contains("98.765432"), "raw longitude must not appear: $text")
    }

    // --- Theme → map style ---

    @Test
    fun mapStyleFollowsThemeMode() {
        assertEquals(MapStyle.Light, mapStyleFor(isDarkTheme = false))
        assertEquals(MapStyle.Dark, mapStyleFor(isDarkTheme = true))
    }
}
