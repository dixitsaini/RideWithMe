package com.riderapp.app.feature.map

import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.map.platform.AndroidMapMappers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Brick 3 §10 android host tests: the provider-boundary mapping of
 * coordinates, full camera commands, and SDK camera-move reasons. Pure JVM —
 * no Android runtime, no Play services connection, no API key, no GPS.
 */
class AndroidMapMappersTest {
    @Test
    fun geoPointMapsToLatLngWithoutLoss() {
        val latLng = AndroidMapMappers.toLatLng(GeoPoint(12.5, 77.59))
        assertEquals(12.5, latLng.latitude)
        assertEquals(77.59, latLng.longitude)
        val back = AndroidMapMappers.toGeoPoint(latLng)
        assertEquals(GeoPoint(12.5, 77.59), back)
    }

    @Test
    fun contractValidationRejectsOutOfRangeBeforeTheSdkSeesIt() {
        // The shared contract is the enforcement point: an out-of-range
        // GeoPoint cannot even be constructed, so the adapter can never hand
        // invalid data to the SDK (asserts the static, non-leaking message).
        val message =
            assertFailsWith<IllegalArgumentException> { GeoPoint(91.0, 0.0) }.message
        assertEquals("latitude must be finite and within [-90, 90]", message)
        assertFailsWith<IllegalArgumentException> { GeoPoint(0.0, -181.0) }
        assertFailsWith<IllegalArgumentException> { AndroidMapMappers.toLatLng(GeoPoint(91.0, 0.0)) }
    }

    @Test
    fun sdkLatLngIsLenientWhereTheContractIsStrict() {
        // Documented asymmetry (verified against play-services-maps in this
        // build): the SDK clamps out-of-range latitude instead of throwing.
        // Our contract stays stricter so bad data fails fast at the boundary
        // rather than silently rendering a different place.
        assertEquals(90.0, LatLng(91.0, 0.0).latitude)
        assertEquals(-90.0, LatLng(-91.0, 0.0).latitude)
    }

    @Test
    fun cameraPositionCarriesEveryField() {
        val mapped =
            AndroidMapMappers.cameraPosition(
                MapCameraPosition(
                    target = GeoPoint(1.5, 2.5),
                    zoom = 16f,
                    bearingDegrees = 45f,
                    tiltDegrees = 30f,
                ),
            )
        assertEquals(1.5, mapped.target.latitude)
        assertEquals(2.5, mapped.target.longitude)
        assertEquals(16f, mapped.zoom)
        assertEquals(45f, mapped.bearing)
        assertEquals(30f, mapped.tilt)
    }

    @Test
    fun neutralWorldCameraMapsToProviderDefaults() {
        val mapped = AndroidMapMappers.cameraPosition(MapCameraPosition.NEUTRAL_WORLD)
        assertEquals(0.0, mapped.target.latitude)
        assertEquals(0.0, mapped.target.longitude)
        assertEquals(2f, mapped.zoom)
        assertEquals(0f, mapped.bearing)
        assertEquals(0f, mapped.tilt)
    }

    @Test
    fun onlySdkUserGestureBecomesUserGesture() {
        assertEquals(
            MapCameraMoveReason.UserGesture,
            AndroidMapMappers.moveReason(GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE),
        )
        assertEquals(
            MapCameraMoveReason.AppCommand,
            AndroidMapMappers.moveReason(GoogleMap.OnCameraMoveStartedListener.REASON_API_ANIMATION),
        )
        assertEquals(
            MapCameraMoveReason.AppCommand,
            AndroidMapMappers.moveReason(GoogleMap.OnCameraMoveStartedListener.REASON_DEVELOPER_ANIMATION),
        )
        // Unknown future codes default to app commands: user-gesture semantics
        // stay reserved for actual gestures.
        assertEquals(MapCameraMoveReason.AppCommand, AndroidMapMappers.moveReason(99))
    }
}
