package com.riderapp.app.feature.map

/**
 * Explicit camera-command seam (blueprint 02 `MapRenderer`: camera/viewport).
 * Implemented by the platform renderer around its camera state; the
 * [MapViewModel] only ever sees this interface, so recenter logic is fully
 * testable with a recording fake.
 *
 * Contract:
 * - [moveTo] applies a full camera position (target + zoom + bearing + tilt).
 * - Implementations buffer commands issued before the underlying map has
 *   loaded and apply them once, deterministically, on load/disposal-safe
 *   paths — they never silently drop an explicit user command.
 * - No-op after disposal: a renderer that is no longer composed must not
 *   move a stale camera.
 */
interface MapCameraController {
    suspend fun moveTo(
        position: MapCameraPosition,
        animated: Boolean,
    )
}
