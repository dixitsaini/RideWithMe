package com.riderapp.app.feature.map.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riderapp.app.core.designsystem.components.AppIcons
import com.riderapp.app.core.designsystem.components.LoadingState
import com.riderapp.app.core.designsystem.theme.appColorExtras
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.map.MapCameraController
import com.riderapp.app.feature.map.MapCameraMoveReason
import com.riderapp.app.feature.map.MapMarker
import com.riderapp.app.feature.map.MapPolyline
import com.riderapp.app.feature.map.MapRendererUiState
import com.riderapp.app.feature.map.MapStyle
import com.riderapp.app.feature.map.MapUiState
import com.riderapp.app.feature.map.MapViewport
import com.riderapp.app.feature.map.RecenterFailure
import com.riderapp.app.feature.map.RecenterState

object MapTestTags {
    const val SECTION = "map_section"
    const val CHECKING = "map_checking"
    const val SETUP_REQUIRED = "map_setup_required"
    const val PLATFORM_UNAVAILABLE = "map_platform_unavailable"
    const val RENDERER = "map_renderer"
    const val RECENTER = "map_recenter"
    const val STATUS = "map_status"
    const val STATUS_TEXT = "map_status_text"
    const val CONTINUE_PERMISSION = "map_continue_permission"
    const val RETRY = "map_retry"
    const val OPEN_APP_SETTINGS = "map_open_app_settings"
    const val OPEN_LOCATION_SETTINGS = "map_open_location_settings"
}

/**
 * Insets the brick 8 planner overlay may cover inside the map box, reported
 * with the measured viewport so route-fit math keeps the chosen line clear of
 * the search entry (top) and the origin/destination/route surfaces (bottom).
 * The values are UI layout facts, not camera policy — the camera maths itself
 * lives in [com.riderapp.app.feature.map.MapCameraFit].
 */
private val ROUTE_FIT_HORIZONTAL_PADDING = 16.dp
private val ROUTE_FIT_VERTICAL_PADDING = 96.dp

/**
 * Map-first Home surface (brick 3, blueprint 04 §7.2): the renderer occupies
 * the primary area, with an explicit recenter control overlaid bottom-end and
 * a fixed-height status strip below (never covering the map, never hiding
 * state).
 *
 * Rendering rules:
 * - Only [MapRendererUiState.Ready] composes [PlatformMapRenderer]; setup /
 *   platform-unavailable states show explicit notices — a missing API key or
 *   missing platform renderer is never rendered as a blank or fake map.
 * - The renderer draws first, the planner overlay last, and the notice
 *   content is vertically centered: the brick 8 overlay's opaque cards
 *   otherwise covered a top-aligned notice entirely (brick 11 emulator
 *   finding), so the honest setup state was invisible on a keyless build.
 *   While an active search expands the overlay cards, the search card
 *   surfaces its own honest unavailable reason — no state ever reads as a
 *   blank or fake map.
 * - Recenter is a real button wired to the tested recenter flow; it exists
 *   only on a Ready renderer. No search, no group/ride markers, no routes,
 *   no ride state — those arrive with real data in later bricks.
 * - [overlay] composes *inside* the map box (brick 8 destination search /
 *   route preview), so the overlay never resizes the renderer mid-gesture and
 *   never receives map pixels it does not own.
 * - [onViewportChanged] reports the measured renderer box (pixels + the insets
 *   an overlay may cover) so route preview can fit geometry without this shared
 *   component ever owning camera math.
 * - Status text is a polite live region; all controls meet the 48dp floor
 *   with content descriptions (blueprint 07 §7.1 accessibility).
 */
@Composable
fun MapSection(
    state: MapUiState,
    style: MapStyle,
    onRecenter: () -> Unit,
    onRecenterContinue: () -> Unit,
    onRetryRecenter: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onCameraControllerReady: suspend (MapCameraController) -> Unit,
    onCameraMoveStarted: (MapCameraMoveReason) -> Unit,
    modifier: Modifier = Modifier,
    markers: List<MapMarker> = emptyList(),
    polylines: List<MapPolyline> = emptyList(),
    overlay: @Composable BoxScope.() -> Unit = {},
    onViewportChanged: (MapViewport) -> Unit = {},
) {
    val density = LocalDensity.current
    val horizontalPaddingPx = with(density) { ROUTE_FIT_HORIZONTAL_PADDING.toPx() }.toInt()
    val verticalPaddingPx = with(density) { ROUTE_FIT_VERTICAL_PADDING.toPx() }.toInt()
    Column(modifier = modifier.testTag(MapTestTags.SECTION)) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onSizeChanged { size ->
                        if (size.width > 0 && size.height > 0) {
                            onViewportChanged(
                                MapViewport(
                                    widthPx = size.width,
                                    heightPx = size.height,
                                    paddingHorizontalPx = horizontalPaddingPx,
                                    paddingVerticalPx = verticalPaddingPx,
                                ),
                            )
                        }
                    },
            contentAlignment = Alignment.Center,
        ) {
            // Renderer state, then the brick 8 planner overlay last, so the
            // overlay draws above the renderer (never above the notices):
            // the notice content is centered, which keeps it visible through
            // the open area the overlay leaves when the planner is idle
            // (brick 11 emulator finding: a top-aligned notice was completely
            // covered by the overlay's opaque search card). While an active
            // search expands the cards, the search card surfaces its own
            // honest unavailable reason, so no state ever reads as a fake
            // or blank map.
            when (val renderer = state.renderer) {
                MapRendererUiState.CheckingSetup -> {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .testTag(MapTestTags.CHECKING),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadingState(label = "Checking map setup…")
                    }
                }

                is MapRendererUiState.SetupRequired -> {
                    MapNotice(
                        tag = MapTestTags.SETUP_REQUIRED,
                        title = "Map setup required",
                        body = renderer.message,
                    )
                }

                is MapRendererUiState.PlatformUnavailable -> {
                    MapNotice(
                        tag = MapTestTags.PLATFORM_UNAVAILABLE,
                        title = "Map isn't available in this build",
                        body = renderer.reason,
                    )
                }

                is MapRendererUiState.Ready -> {
                    PlatformMapRenderer(
                        style = style,
                        markers = markers,
                        polylines = polylines,
                        onCameraControllerReady = onCameraControllerReady,
                        onCameraMoveStarted = onCameraMoveStarted,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .testTag(MapTestTags.RENDERER),
                    )
                    FilledIconButton(
                        onClick = onRecenter,
                        enabled = RecenterStatusFormat.isActionAvailable(state.recenter),
                        modifier =
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(Spacing.S12)
                                .size(Size.TouchTargetMin)
                                .testTag(MapTestTags.RECENTER),
                    ) {
                        Icon(
                            imageVector = AppIcons.MyLocation,
                            contentDescription = "Recenter map on my location",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            overlay()
        }
        RecenterStatusStrip(
            recenter = state.recenter,
            onRecenterContinue = onRecenterContinue,
            onRetryRecenter = onRetryRecenter,
            onOpenAppSettings = onOpenAppSettings,
            onOpenLocationSettings = onOpenLocationSettings,
        )
    }
}

/**
 * Fixed-height strip below the map: constant layout so status changes never
 * resize the map mid-gesture, and nothing ever obscures the map surface.
 */
@Composable
private fun RecenterStatusStrip(
    recenter: RecenterState,
    onRecenterContinue: () -> Unit,
    onRetryRecenter: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
) {
    val status = RecenterStatusFormat.statusText(recenter)
    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = Size.TouchTargetMin)
                .testTag(MapTestTags.STATUS),
        color =
            if (status == null) {
                MaterialTheme.colorScheme.background
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        shape = RectangleShape,
    ) {
        Column(
            modifier =
                Modifier
                    .padding(horizontal = Spacing.S16, vertical = Spacing.S8)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(Spacing.S8),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (status != null) {
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = statusColor(recenter),
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(MapTestTags.STATUS_TEXT),
                )
                when (recenter) {
                    is RecenterState.NeedsPermission -> {
                        StripButton(
                            text = "Allow location",
                            testTag = MapTestTags.CONTINUE_PERMISSION,
                            onClick = onRecenterContinue,
                            filled = true,
                        )
                    }

                    is RecenterState.Unavailable -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.S8)) {
                            when (recenter.failure) {
                                RecenterFailure.ServicesDisabled -> {
                                    StripButton(
                                        text = "Open location settings",
                                        testTag = MapTestTags.OPEN_LOCATION_SETTINGS,
                                        onClick = onOpenLocationSettings,
                                        filled = false,
                                    )
                                }

                                RecenterFailure.PermissionBlocked -> {
                                    StripButton(
                                        text = "Open app settings",
                                        testTag = MapTestTags.OPEN_APP_SETTINGS,
                                        onClick = onOpenAppSettings,
                                        filled = false,
                                    )
                                }

                                else -> {
                                    Unit
                                }
                            }
                            if (
                                recenter.failure != RecenterFailure.PlatformLocationUnavailable
                            ) {
                                StripButton(
                                    text = "Try again",
                                    testTag = MapTestTags.RETRY,
                                    onClick = onRetryRecenter,
                                    filled = true,
                                )
                            }
                        }
                    }

                    else -> {
                        Unit
                    }
                }
            }
        }
    }
}

/** Freshness/failure color pairing; never the only signal (always with text). */
@Composable
private fun statusColor(recenter: RecenterState) =
    when {
        recenter is RecenterState.Centered && recenter.recency == FixRecency.LastKnown -> {
            appColorExtras().stale
        }

        recenter is RecenterState.Unavailable -> {
            appColorExtras().warning
        }

        else -> {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

@Composable
private fun StripButton(
    text: String,
    testTag: String,
    onClick: () -> Unit,
    filled: Boolean,
) {
    if (filled) {
        Button(
            onClick = onClick,
            contentPadding = PaddingValues(horizontal = Spacing.S16, vertical = Spacing.S4),
            modifier = Modifier.testTag(testTag),
        ) {
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            contentPadding = PaddingValues(horizontal = Spacing.S16, vertical = Spacing.S4),
            modifier = Modifier.testTag(testTag),
        ) {
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun MapNotice(
    tag: String,
    title: String,
    body: String,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(Spacing.S24)
                .testTag(tag),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
