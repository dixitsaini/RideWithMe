package com.riderapp.app.feature.home

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.location.LocationViewModel
import com.riderapp.app.feature.location.ui.LocationStatusSection
import com.riderapp.app.feature.map.MapViewModel
import com.riderapp.app.feature.map.mapStyleFor
import com.riderapp.app.feature.map.ui.MapSection
import org.koin.compose.viewmodel.koinViewModel

object HomeTestTags {
    const val TITLE = "home_title"
    const val SUBTITLE = "home_subtitle"
    const val OPEN_SHELL_INFO = "home_open_shell_info"
    const val OPEN_GROUPS = "home_open_groups"
}

/**
 * Map-first Home (brick 3, blueprint 04 §7.2): the renderer occupies the
 * primary portion of the screen; title, location card, and shell info sit
 * below in a width-capped scrollable column.
 *
 * Behavior invariants:
 * - Startup runs status-only evaluation for both ViewModels: no location
 *   acquisition, no camera moves, no ride/navigation state on open.
 * - The map theme follows the app's system dark/light setting via
 *   [mapStyleFor] — one shared mapping, no per-screen duplication.
 * - Location actions stay with the brick-2 location card; the map's recenter
 *   is a separate explicit action on [MapViewModel] over the same provider.
 */
@Composable
fun HomeScreen(
    onOpenShellInfo: () -> Unit,
    onOpenGroups: () -> Unit,
    modifier: Modifier = Modifier,
    locationViewModel: LocationViewModel = koinViewModel(),
    mapViewModel: MapViewModel = koinViewModel(),
) {
    val locationState by locationViewModel.state.collectAsState()
    val mapState by mapViewModel.state.collectAsState()
    // Status-only evaluation; idempotent, safe across recomposition/re-attach.
    LaunchedEffect(locationViewModel) { locationViewModel.start() }
    LaunchedEffect(mapViewModel) { mapViewModel.start() }
    Column(modifier = modifier.fillMaxSize()) {
        MapSection(
            state = mapState,
            style = mapStyleFor(isSystemInDarkTheme()),
            onRecenter = mapViewModel::onRecenterClick,
            onRecenterContinue = mapViewModel::onRecenterContinue,
            onRetryRecenter = mapViewModel::onRetryRecenter,
            onOpenAppSettings = mapViewModel::onOpenAppSettings,
            onOpenLocationSettings = mapViewModel::onOpenLocationSettings,
            onCameraControllerReady = mapViewModel::onCameraControllerReady,
            onCameraMoveStarted = mapViewModel::onCameraMoveStarted,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1.4f),
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier =
                    Modifier
                        .widthIn(max = Size.ContentMaxWidth)
                        .fillMaxWidth()
                        .padding(Spacing.S16),
                verticalArrangement = Arrangement.spacedBy(Spacing.S12),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Rider App",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(HomeTestTags.TITLE),
                )
                Text(
                    text =
                        "Groups and rides are ready — trips and navigation " +
                            "are planned for later milestones.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(HomeTestTags.SUBTITLE),
                )
                LocationStatusSection(
                    state = locationState,
                    onEducationContinue = locationViewModel::onEducationContinue,
                    onAskAgain = locationViewModel::onAskAgain,
                    onAcquireLocation = locationViewModel::onAcquireLocation,
                    onRecheck = locationViewModel::onRecheck,
                    onOpenAppSettings = locationViewModel::onOpenAppSettings,
                    onOpenLocationSettings = locationViewModel::onOpenLocationSettings,
                )
                Button(
                    onClick = onOpenGroups,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(HomeTestTags.OPEN_GROUPS),
                ) {
                    Text(
                        text = "Groups",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Button(
                    onClick = onOpenShellInfo,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(HomeTestTags.OPEN_SHELL_INFO),
                ) {
                    Text(
                        text = "About this build",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
