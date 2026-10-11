package com.riderapp.app.feature.map.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.riderapp.app.feature.map.MapCameraController
import com.riderapp.app.feature.map.MapCameraMoveReason
import com.riderapp.app.feature.map.MapMarker
import com.riderapp.app.feature.map.MapPolyline
import com.riderapp.app.feature.map.MapStyle

/**
 * Platform map renderer (blueprint 02 `MapRenderer`), the single seam between
 * shared map UI and provider-specific SDKs. Chosen as Compose expect/actual
 * — the renderer IS platform UI; all decision logic lives in the tested
 * [com.riderapp.app.feature.map.MapViewModel] instead.
 *
 * Contract:
 * - Android actual: genuine Google Maps Compose renderer (maps-compose).
 * - iOS/desktop actuals: honest "not available" placeholder — never a fake
 *   map, never a substitute provider (ADR-010 §5/§7).
 * - [MapMarker]/[MapPolyline] are capability inputs; callers pass real data
 *   only — this brick ships zero fabricated markers or routes.
 * - The renderer never enables the provider's own location layer; location
 *   stays behind the explicit recenter flow (brick 2 contract).
 */
@Composable
expect fun PlatformMapRenderer(
    style: MapStyle,
    markers: List<MapMarker>,
    polylines: List<MapPolyline>,
    onCameraControllerReady: suspend (MapCameraController) -> Unit,
    onCameraMoveStarted: (MapCameraMoveReason) -> Unit,
    modifier: Modifier,
)
