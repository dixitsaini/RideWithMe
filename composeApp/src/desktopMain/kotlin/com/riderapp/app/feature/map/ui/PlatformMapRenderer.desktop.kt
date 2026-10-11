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
 * Desktop has no Google Maps renderer (Google ships no desktop Maps SDK for
 * JVM; substituting another provider would misrepresent the selected
 * provider — ADR-010 §7). The shared [com.riderapp.app.feature.map.MapViewModel]
 * gates composition to renderer-ready platforms, so this actual is
 * defense-in-depth: an honest placeholder, never a fabricated map.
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
            text = "Map rendering isn't available on desktop in this build.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
