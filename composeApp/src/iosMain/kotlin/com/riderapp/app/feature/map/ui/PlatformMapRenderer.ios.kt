package com.riderapp.app.feature.map.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.riderapp.app.feature.map.MapCameraController
import com.riderapp.app.feature.map.MapCameraMoveReason
import com.riderapp.app.feature.map.MapMarker
import com.riderapp.app.feature.map.MapPolyline
import com.riderapp.app.feature.map.MapStyle

/**
 * iOS renderer: NOT IMPLEMENTED YET — honest placeholder (ADR-010 §5).
 *
 * The native Google Maps SDK for iOS (Swift Package Manager, 11.x) has to be
 * wired into `iosApp` from Xcode and interop'd through UIKit
 * (`GMSMapView` embedded via `UIKitView`) from a Mac — this Windows
 * environment cannot compile or validate that integration, and speculative
 * bridge code would be unverified. Until that follow-up lands, the shared
 * [com.riderapp.app.feature.map.MapViewModel] reports
 * [com.riderapp.app.feature.map.MapRendererUiState.PlatformUnavailable] and
 * this actual never composes in normal flow. It must never render a fake map
 * or silently substitute Apple MapKit while Google Maps is the selected
 * provider.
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
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Google Maps isn't wired into this iOS build yet.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
