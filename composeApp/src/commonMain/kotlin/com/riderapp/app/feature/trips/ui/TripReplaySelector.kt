package com.riderapp.app.feature.trips.ui

import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.map.MapCameraFit
import com.riderapp.app.feature.map.MapCameraPosition
import com.riderapp.app.feature.map.MapViewport

/**
 * Pure decision logic for replaying a recorded path on the trip detail map
 * (brick 10). No new camera authority: the replay applies the fit computed by
 * the existing brick-8 [MapCameraFit] through the existing
 * `MapViewModel.onCameraMoveRequested` buffering — the same single mechanism
 * route preview uses.
 *
 * Decision rules:
 * - The replay happens exactly once per screen entry. After it is applied the
 *   rider owns the camera (manual control wins, like the live map) — no fit
 *   re-fire, no follow mode, never a competing camera.
 * - No fit is attempted before a real viewport is measured by the shared
 *   [com.riderapp.app.feature.map.ui.MapSection].
 * - An empty recorded path has no geometry to fit — no camera move, and the
 *   UI states that honestly.
 */
internal object TripReplaySelector {
    /**
     * @param points the recorded samples (already the genuine path — nothing
     *   is fabricated here, ever).
     * @param viewport the map box measured by [MapSection], or null before
     *   the first measurement.
     * @param appliedAlready true once a fit has been applied for this screen
     *   entry.
     * @return the camera to apply once, or null (no move — apply nothing).
     */
    fun decide(
        points: List<GeoPoint>,
        viewport: MapViewport?,
        appliedAlready: Boolean,
    ): MapCameraPosition? {
        if (appliedAlready || viewport == null || points.isEmpty()) return null
        return MapCameraFit.positionFor(points, viewport)
    }
}
