package com.riderapp.app.feature.map.platform

import com.google.android.gms.maps.CameraUpdateFactory
import com.google.maps.android.compose.CameraPositionState
import com.riderapp.app.feature.map.MapCameraController
import com.riderapp.app.feature.map.MapCameraPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * [MapCameraController] around the Maps Compose [CameraPositionState].
 *
 * - Buffers commands issued before the map finishes loading, then applies the
 *   last one exactly once on load (never silently drops an explicit command).
 * - Becomes inert after [dispose] so a renderer that left composition can
 *   never move a stale camera.
 * - Animation goes through the state's suspend [animateCamera]; non-animated
 *   moves through [moveCamera] — both dispatch through the Compose clock in
 *   the renderer's scope, so tests of the shared contract stay dispatcher-free
 *   and this class stays a thin adapter.
 */
internal class AndroidMapCameraController(
    private val cameraPositionState: CameraPositionState,
    private val scope: CoroutineScope,
) : MapCameraController {
    private var loaded = false
    private var disposed = false
    private var pending: MapCameraPosition? = null
    private var pendingAnimated: Boolean = false

    override suspend fun moveTo(
        position: MapCameraPosition,
        animated: Boolean,
    ) {
        if (disposed) return
        if (!loaded) {
            pending = position
            pendingAnimated = animated
            return
        }
        val update = CameraUpdateFactory.newCameraPosition(AndroidMapMappers.cameraPosition(position))
        if (animated) {
            cameraPositionState.animate(update)
        } else {
            cameraPositionState.move(update)
        }
    }

    /** Called from the SDK's onMapLoaded callback; flushes the buffered command. */
    fun onMapLoaded() {
        loaded = true
        val buffered = pending ?: return
        pending = null
        if (disposed) return
        scope.launch { moveTo(buffered, pendingAnimated) }
    }

    fun dispose() {
        disposed = true
        pending = null
    }
}
