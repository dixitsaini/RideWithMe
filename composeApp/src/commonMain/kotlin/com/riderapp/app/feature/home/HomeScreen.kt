package com.riderapp.app.feature.home

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.destination.ui.DestinationPlannerOverlay
import com.riderapp.app.feature.destination.ui.DestinationPlannerViewModel
import com.riderapp.app.feature.destination.ui.RoutePreviewUiState
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationViewModel
import com.riderapp.app.feature.location.ui.LocationStatusSection
import com.riderapp.app.feature.map.MapCameraFit
import com.riderapp.app.feature.map.MapPolyline
import com.riderapp.app.feature.map.MapPolylineKind
import com.riderapp.app.feature.map.MapViewModel
import com.riderapp.app.feature.map.MapViewport
import com.riderapp.app.feature.map.mapStyleFor
import com.riderapp.app.feature.map.ui.MapSection
import com.riderapp.app.feature.navigation.ui.NavigationViewModel
import org.koin.compose.viewmodel.koinViewModel

object HomeTestTags {
    const val TITLE = "home_title"
    const val SUBTITLE = "home_subtitle"
    const val OPEN_SHELL_INFO = "home_open_shell_info"
    const val OPEN_GROUPS = "home_open_groups"
    const val OPEN_TRIPS = "home_open_trips"
}

/**
 * Map-first Home (brick 3, blueprint 04 §7.2, extended by brick 8): the
 * renderer occupies the primary portion of the screen; the destination search
 * and route preview overlay sits on top of it; title, location card, and shell
 * info sit below in a width-capped scrollable column.
 *
 * Behavior invariants:
 * - Startup runs status-only evaluation for all ViewModels: no location
 *   acquisition, no camera moves, no ride/navigation state on open.
 * - The map theme follows the app's system dark/light setting via
 *   [mapStyleFor] — one shared mapping, no per-screen duplication.
 * - Location actions stay with the brick-2 location card; the map's recenter
 *   and the planner's "use my location" are separate explicit actions over the
 *   same provider.
 * - Route preview geometry is rendered as [MapPolyline]s and the camera is
 *   fitted with [MapCameraFit]; neither path creates a ride or a navigation
 *   session.
 */
@Composable
fun HomeScreen(
    onOpenShellInfo: () -> Unit,
    onOpenGroups: () -> Unit,
    onOpenTrips: () -> Unit,
    onStartNavigation: () -> Unit,
    modifier: Modifier = Modifier,
    locationViewModel: LocationViewModel = koinViewModel(),
    mapViewModel: MapViewModel = koinViewModel(),
    destinationPlannerViewModel: DestinationPlannerViewModel = koinViewModel(),
    navigationViewModel: NavigationViewModel = koinViewModel(),
) {
    val locationState by locationViewModel.state.collectAsState()
    val mapState by mapViewModel.state.collectAsState()
    val plannerState by destinationPlannerViewModel.state.collectAsState()
    var viewport by remember { mutableStateOf<MapViewport?>(null) }

    // Status-only evaluation; idempotent, safe across recomposition/re-attach.
    LaunchedEffect(locationViewModel) { locationViewModel.start() }
    LaunchedEffect(mapViewModel) { mapViewModel.start() }

    val polylines = remember(plannerState.route) { plannerPolylines(plannerState.route) }
    val routePoints = remember(plannerState.route) { plannerRoutePoints(plannerState.route) }

    // Fit the chosen route into the measured viewport whenever the geometry,
    // the selection or the viewport changes. Never runs before both exist, and
    // never requests a fit for an empty point list.
    LaunchedEffect(routePoints, viewport) {
        val points = routePoints
        val measured = viewport
        if (points != null && points.size >= 2 && measured != null) {
            val position = MapCameraFit.positionFor(points, measured)
            if (position != null) {
                mapViewModel.onCameraMoveRequested(position, animated = true)
            }
        }
    }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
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
            onViewportChanged = { viewport = it },
            polylines = polylines,
            overlay = {
                DestinationPlannerOverlay(
                    search = plannerState.search,
                    query = plannerState.query,
                    origin = plannerState.origin,
                    destination = plannerState.selectedDestination,
                    travelMode = plannerState.travelMode,
                    route = plannerState.route,
                    onQueryChanged = destinationPlannerViewModel::onQueryChanged,
                    onSuggestionSelected = destinationPlannerViewModel::onSuggestionSelected,
                    onSearchDismissed = destinationPlannerViewModel::onSearchDismissed,
                    onUseMyLocation = destinationPlannerViewModel::onUseMyLocation,
                    onOriginPermissionContinue = destinationPlannerViewModel::onOriginPermissionContinue,
                    onTravelModeSelected = destinationPlannerViewModel::onTravelModeSelected,
                    onClearDestination = destinationPlannerViewModel::onClearDestination,
                    onRetryRoute = destinationPlannerViewModel::onRetryRoute,
                    onSelectRouteOption = destinationPlannerViewModel::onRouteOptionSelected,
                    onStartNavigation = { preview ->
                        // Hand the confirmed preview to the singleton session,
                        // then open the navigation screen. This is the ONLY
                        // path that creates a navigation session (D-007).
                        navigationViewModel.onStartNavigation(preview)
                        onStartNavigation()
                    },
                )
            },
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
                        "Groups, rides, navigation and on-device trips are ready. " +
                            "Trips are stored on this device only.",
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
                    onClick = onOpenTrips,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(HomeTestTags.OPEN_TRIPS),
                ) {
                    Text(
                        text = "Trips",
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

/**
 * Maps the planner's real preview onto renderer polylines. The selected option
 * is drawn with the strongest weight; genuine alternatives are drawn lighter
 * and dashed so the choice is never conveyed by colour alone.
 */
internal fun plannerPolylines(route: RoutePreviewUiState): List<MapPolyline> {
    val preview = (route as? RoutePreviewUiState.Ready)?.preview ?: return emptyList()
    return preview.options.mapIndexed { index, option ->
        MapPolyline(
            id = "route-${option.id}",
            points = option.points,
            kind = if (index == preview.selectedIndex) MapPolylineKind.Selected else MapPolylineKind.Alternative,
        )
    }
}

/** The points the camera should fit, or null when there is nothing to fit. */
internal fun plannerRoutePoints(route: RoutePreviewUiState): List<GeoPoint>? {
    val preview = (route as? RoutePreviewUiState.Ready)?.preview ?: return null
    return preview.selected.points
}
