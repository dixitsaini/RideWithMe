package com.riderapp.app.feature.map.platform

import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.map.MapCameraMoveReason
import com.riderapp.app.feature.map.MapCameraPosition

/**
 * Pure mapping functions between the provider-independent map contract and
 * Google Maps SDK types (mirrors [com.riderapp.app.feature.location.platform
 * .AndroidLocationMappers]). Extracted as plain functions so android host
 * tests can exercise the adapter boundary without an Android runtime or Play
 * services (brick 3 §10; tested in AndroidMapMappersTest).
 *
 * Google's [LatLng] enforces the same coordinate ranges as [GeoPoint]
 * (throws IllegalArgumentException outside them) — validation is preserved,
 * not weakened, when crossing the boundary. Raw coordinates never leave
 * these functions into logs or state.
 */
object AndroidMapMappers {
    fun toLatLng(point: GeoPoint): LatLng = LatLng(point.latitude, point.longitude)

    fun toGeoPoint(latLng: LatLng): GeoPoint = GeoPoint(latLng.latitude, latLng.longitude)

    /** Full camera command: target + zoom + bearing + tilt, no data dropped. */
    fun cameraPosition(position: MapCameraPosition): CameraPosition =
        CameraPosition
            .Builder()
            .target(toLatLng(position.target))
            .zoom(position.zoom)
            .bearing(position.bearingDegrees)
            .tilt(position.tiltDegrees)
            .build()

    /**
     * SDK camera-move reason → contract reason. Anything that is not an
     * explicit user gesture (API animations, developer animations, unknown
     * future codes) is an app command — the safe default keeps user-gesture
     * semantics reserved for actual gestures.
     */
    fun moveReason(sdkReason: Int): MapCameraMoveReason =
        if (sdkReason == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE) {
            MapCameraMoveReason.UserGesture
        } else {
            MapCameraMoveReason.AppCommand
        }
}
