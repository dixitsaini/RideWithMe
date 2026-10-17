package com.riderapp.app.feature.map.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState
import com.riderapp.app.feature.map.MapCameraController
import com.riderapp.app.feature.map.MapCameraMoveReason
import com.riderapp.app.feature.map.MapCameraPosition
import com.riderapp.app.feature.map.MapMarker
import com.riderapp.app.feature.map.MapPolyline
import com.riderapp.app.feature.map.MapPolylineKind
import com.riderapp.app.feature.map.MapStyle
import com.riderapp.app.feature.map.platform.AndroidMapCameraController
import com.riderapp.app.feature.map.platform.AndroidMapMappers
import com.riderapp.app.shared.R

/**
 * Genuine Google Maps renderer for Android (maps-compose 9.x) — the only real
 * renderer in this brick; see ADR-010.
 *
 * Truthfulness rules encoded here:
 * - The provider's own location layer and "my location" button stay disabled:
 *   location work happens only through the explicit recenter flow (brick 2).
 * - The camera starts at the neutral world overview — never a fabricated
 *   "user position".
 * - Dark mode applies a bundled night-style JSON; light mode keeps the
 *   provider default. A style-load failure degrades to the default style,
 *   never to a fake map.
 * - Readiness comes from onMapLoaded (buffered camera commands flush there);
 *   no fabricated "loading success" signal exists.
 * - Markers/polylines render from typed inputs only; this brick passes none.
 */
@Composable
actual fun PlatformMapRenderer(
    style: MapStyle,
    markers: List<MapMarker>,
    polylines: List<MapPolyline>,
    onCameraControllerReady: suspend (MapCameraController) -> Unit,
    onCameraMoveStarted: (MapCameraMoveReason) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val nightStyle =
        remember(style) {
            if (style == MapStyle.Dark) {
                runCatching {
                    MapStyleOptions.loadRawResourceStyle(context, R.raw.map_style_dark)
                }.getOrNull()
            } else {
                null
            }
        }
    val cameraPositionState =
        rememberCameraPositionState {
            position = AndroidMapMappers.cameraPosition(MapCameraPosition.NEUTRAL_WORLD)
        }
    val scope = rememberCoroutineScope()
    val controller =
        remember(cameraPositionState, scope) {
            AndroidMapCameraController(cameraPositionState, scope)
        }
    LaunchedEffect(controller) { onCameraControllerReady(controller) }
    // maps-compose 9.x reports move-start reasons on the camera state instead
    // of a GoogleMap callback: edge-trigger on isMoving false→true and read the
    // reason the SDK just recorded, so consecutive gestures each get reported.
    LaunchedEffect(cameraPositionState, onCameraMoveStarted) {
        var wasMoving = false
        snapshotFlow { cameraPositionState.isMoving to cameraPositionState.cameraMoveStartedReason }
            .collect { (moving, reason) ->
                if (moving && !wasMoving) {
                    onCameraMoveStarted(AndroidMapMappers.moveReason(reason.value))
                }
                wasMoving = moving
            }
    }
    DisposableEffect(controller) {
        onDispose { controller.dispose() }
    }
    GoogleMap(
        modifier = modifier,
        cameraPositionState = cameraPositionState,
        properties =
            MapProperties(
                mapStyleOptions = nightStyle,
                // Deliberately never enabled (brick 3 scope + privacy): the SDK
                // location layer would start location work outside the approved
                // user flow.
                isMyLocationEnabled = false,
            ),
        uiSettings =
            MapUiSettings(
                zoomControlsEnabled = false,
                mapToolbarEnabled = false,
                myLocationButtonEnabled = false,
                compassEnabled = true,
                zoomGesturesEnabled = true,
                scrollGesturesEnabled = true,
                tiltGesturesEnabled = true,
                rotationGesturesEnabled = true,
            ),
        onMapLoaded = { controller.onMapLoaded() },
    ) {
        markers.forEach { marker ->
            key(marker.id) {
                Marker(
                    state = rememberMarkerState(position = AndroidMapMappers.toLatLng(marker.position)),
                    title = marker.title,
                )
            }
        }
        polylines.forEach { line ->
            key(line.id) {
                when (line.kind) {
                    // Selected: strongest weight and contrast, solid.
                    MapPolylineKind.Selected -> {
                        Polyline(
                            points = line.points.map { AndroidMapMappers.toLatLng(it) },
                            color = MaterialTheme.colorScheme.primary,
                            width = SELECTED_POLYLINE_WIDTH,
                            pattern = null,
                        )
                    }

                    // Alternative: lighter, thinner, dashed, so it reads as a
                    // distinct choice (colour alone is not enough, blueprint
                    // 01 §3.C).
                    MapPolylineKind.Alternative -> {
                        Polyline(
                            points = line.points.map { AndroidMapMappers.toLatLng(it) },
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = ALTERNATIVE_POLYLINE_ALPHA),
                            width = ALTERNATIVE_POLYLINE_WIDTH,
                            pattern = listOf(Dash(ALTERNATIVE_DASH_LENGTH), Gap(ALTERNATIVE_GAP_LENGTH)),
                        )
                    }
                }
            }
        }
    }
}

/** Selected-route line weight, wide enough to read at city zoom. */
private const val SELECTED_POLYLINE_WIDTH: Float = 12f

/** Alternative-route line weight, deliberately thinner than the selected route. */
private const val ALTERNATIVE_POLYLINE_WIDTH: Float = 7f

/** Dash pattern for alternatives: [dash, gap, dash, gap, …]. */
private const val ALTERNATIVE_DASH_LENGTH: Float = 36f

private const val ALTERNATIVE_GAP_LENGTH: Float = 24f

/** Fade so alternatives never compete with the selected route for attention. */
private const val ALTERNATIVE_POLYLINE_ALPHA: Float = 0.55f
