package com.riderapp.app.feature.destination.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.riderapp.app.core.designsystem.components.AppIcons
import com.riderapp.app.core.designsystem.theme.appColorExtras
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.destination.domain.DestinationSuggestion
import com.riderapp.app.feature.destination.domain.RoutePreview
import com.riderapp.app.feature.destination.domain.TravelMode

object DestinationTestTags {
    const val OVERLAY = "destination_overlay"

    /**
     * The planner surfaces the brick-12 instrumentation tests measure against
     * the setup-notice contract: the notice text must stay inside the open
     * area these opaque cards leave when the planner is idle (brick 11
     * regression pin).
     */
    const val SEARCH_CARD = "destination_search_card"

    const val ORIGIN_CARD = "destination_origin_card"
    const val SEARCH_INPUT = "destination_search_input"
    const val SEARCH_CLOSE = "destination_search_close"
    const val SEARCH_CLEAR = "destination_search_clear"
    const val SEARCH_LOADING = "destination_search_loading"
    const val SEARCH_EMPTY = "destination_search_empty"
    const val SEARCH_UNAVAILABLE = "destination_search_unavailable"
    const val SEARCH_ERROR = "destination_search_error"
    const val SEARCH_ERROR_RETRY = "destination_search_error_retry"
    const val SUGGESTIONS = "destination_suggestions"
    const val SUGGESTION_ITEM = "destination_suggestion_item"
    const val USE_MY_LOCATION = "destination_use_my_location"
    const val ORIGIN_STATUS = "destination_origin_status"
    const val ORIGIN_CONTINUE_PERMISSION = "destination_origin_continue_permission"
    const val ORIGIN_FAILED = "destination_origin_failed"
    const val ORIGIN_RETRY = "destination_origin_retry"
    const val DESTINATION_NAME = "destination_name"
    const val DESTINATION_CLEAR = "destination_clear"
    const val TRAVEL_MODE_ROW = "destination_travel_mode_row"
    const val ROUTE_LOADING = "destination_route_loading"
    const val ROUTE_READY = "destination_route_ready"
    const val ROUTE_OPTION = "destination_route_option"
    const val ROUTE_SELECT_OPTION = "destination_route_select_option"
    const val ROUTE_FAILED = "destination_route_failed"
    const val ROUTE_UNAVAILABLE = "destination_route_unavailable"
    const val START_NAVIGATION = "destination_start_navigation"
    const val ROUTE_RETRY = "destination_route_retry"
}

/**
 * Destination search + route preview overlay for the Home map (brick 8,
 * blueprint 01 §3.A/B/C and 04 §7.4).
 *
 * Layout: the search entry is pinned to the top of the map box; the origin,
 * chosen destination, travel-mode and route surfaces sit at the bottom so the
 * middle of the map — and the recenter button's neighbourhood — stay clear.
 *
 * Deliberately absent, per the brick boundary: **no** navigation destination,
 * **no** Start Ride / Start Navigation control, **no** group context. This
 * overlay previews a route; only later bricks introduce ride actions.
 *
 * Every state is real: a missing Places/Routes key shows an explicit setup
 * notice, an empty result says so, and a failure shows the typed message plus
 * a retry only when retrying could actually help.
 */
@Composable
fun DestinationPlannerOverlay(
    search: DestinationSearchUiState,
    query: String,
    origin: OriginUiState,
    destination: com.riderapp.app.feature.destination.domain.SelectedDestination?,
    travelMode: TravelMode,
    route: RoutePreviewUiState,
    onQueryChanged: (String) -> Unit,
    onSuggestionSelected: (DestinationSuggestion) -> Unit,
    onSearchDismissed: () -> Unit,
    onUseMyLocation: () -> Unit,
    onOriginPermissionContinue: () -> Unit,
    onTravelModeSelected: (TravelMode) -> Unit,
    onClearDestination: () -> Unit,
    onRetryRoute: () -> Unit,
    onSelectRouteOption: (Int) -> Unit,
    onStartNavigation: (RoutePreview) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(Spacing.S12)
                .testTag(DestinationTestTags.OVERLAY),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        SearchCard(
            search = search,
            query = query,
            onQueryChanged = onQueryChanged,
            onSuggestionSelected = onSuggestionSelected,
            onSearchDismissed = onSearchDismissed,
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Spacing.S8),
        ) {
            if (search !is DestinationSearchUiState.Loading) {
                OriginCard(
                    origin = origin,
                    onUseMyLocation = onUseMyLocation,
                    onOriginPermissionContinue = onOriginPermissionContinue,
                )
            }
            if (destination != null) {
                DestinationCard(name = destination.name, onClearDestination = onClearDestination)
                TravelModeRow(selected = travelMode, onTravelModeSelected = onTravelModeSelected)
                RouteCard(
                    route = route,
                    onSelectRouteOption = onSelectRouteOption,
                    onRetryRoute = onRetryRoute,
                    onStartNavigation = onStartNavigation,
                )
            }
        }
    }
}

@Composable
private fun SearchCard(
    search: DestinationSearchUiState,
    query: String,
    onQueryChanged: (String) -> Unit,
    onSuggestionSelected: (DestinationSuggestion) -> Unit,
    onSearchDismissed: () -> Unit,
) {
    PlannerCard(tag = DestinationTestTags.SEARCH_CARD) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Where to?",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (query.isNotEmpty()) {
                TextButton(
                    onClick = { onQueryChanged("") },
                    modifier = Modifier.testTag(DestinationTestTags.SEARCH_CLEAR),
                ) {
                    Text("Clear", style = MaterialTheme.typography.labelMedium)
                }
            }
            TextButton(
                onClick = onSearchDismissed,
                modifier = Modifier.testTag(DestinationTestTags.SEARCH_CLOSE),
            ) {
                Text("Close", style = MaterialTheme.typography.labelMedium)
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChanged,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(DestinationTestTags.SEARCH_INPUT),
            singleLine = true,
            placeholder = { Text("Search for a destination") },
        )
        when (search) {
            is DestinationSearchUiState.Hidden,
            is DestinationSearchUiState.Idle,
            -> {
                Unit
            }

            DestinationSearchUiState.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .padding(top = Spacing.S8)
                            .testTag(DestinationTestTags.SEARCH_LOADING),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(Size.IndicatorSm),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Searching…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Spacing.S8),
                    )
                }
            }

            is DestinationSearchUiState.Suggestions -> {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = SUGGESTIONS_MAX_HEIGHT)
                            .verticalScroll(rememberScrollState())
                            .testTag(DestinationTestTags.SUGGESTIONS),
                ) {
                    search.items.forEach { suggestion ->
                        SuggestionRow(
                            primary = suggestion.primaryText,
                            secondary = suggestion.secondaryText,
                            onClick = { onSuggestionSelected(suggestion) },
                        )
                    }
                }
            }

            DestinationSearchUiState.Empty -> {
                Text(
                    text = "No places match that search. Try a different name or address.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = Spacing.S8)
                            .testTag(DestinationTestTags.SEARCH_EMPTY),
                )
            }

            is DestinationSearchUiState.Failed -> {
                Text(
                    text = search.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = Spacing.S8)
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag(DestinationTestTags.SEARCH_ERROR),
                )
                if (search.canRetry) {
                    TextButton(
                        onClick = { onQueryChanged(query) },
                        modifier =
                            Modifier
                                .align(Alignment.CenterHorizontally)
                                .testTag(DestinationTestTags.SEARCH_ERROR_RETRY),
                    ) {
                        Text("Try again", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            is DestinationSearchUiState.Unavailable -> {
                Text(
                    text = search.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = appColorExtras().warning,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = Spacing.S8)
                            .testTag(DestinationTestTags.SEARCH_UNAVAILABLE),
                )
            }
        }
    }
}

@Composable
private fun SuggestionRow(
    primary: String,
    secondary: String,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(DestinationTestTags.SUGGESTION_ITEM),
        contentPadding =
            androidx.compose.foundation.layout
                .PaddingValues(horizontal = Spacing.S8, vertical = Spacing.S4),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
            Text(
                text = primary,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (secondary.isNotBlank()) {
                Text(
                    text = secondary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun OriginCard(
    origin: OriginUiState,
    onUseMyLocation: () -> Unit,
    onOriginPermissionContinue: () -> Unit,
) {
    PlannerCard(tag = DestinationTestTags.ORIGIN_CARD) {
        when (origin) {
            OriginUiState.None -> {
                TextButton(
                    onClick = onUseMyLocation,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(DestinationTestTags.USE_MY_LOCATION),
                ) {
                    Icon(
                        imageVector = AppIcons.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(Size.IndicatorSm),
                    )
                    Text(
                        text = "Use my location as start",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = Spacing.S8),
                    )
                }
            }

            is OriginUiState.NeedsPermission -> {
                Text(
                    text = "We need location access to set your starting point.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = onOriginPermissionContinue,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(DestinationTestTags.ORIGIN_CONTINUE_PERMISSION),
                ) {
                    Text("Allow location", style = MaterialTheme.typography.labelLarge)
                }
            }

            OriginUiState.RequestingPermission,
            OriginUiState.Locating,
            -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(Size.IndicatorSm),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Finding your starting point…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Spacing.S8),
                    )
                }
            }

            is OriginUiState.Set -> {
                Text(
                    text = "Start: ${origin.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(DestinationTestTags.ORIGIN_STATUS),
                )
            }

            is OriginUiState.Failed -> {
                val message =
                    when (origin.failure) {
                        OriginFailure.PermissionBlocked -> {
                            "Location permission is blocked. Allow it in settings to set a start point."
                        }

                        OriginFailure.ServicesDisabled -> {
                            "Location services are off. Turn them on to set a start point."
                        }

                        OriginFailure.NoFix -> {
                            "We couldn't get a location fix yet."
                        }

                        OriginFailure.PlatformUnavailable -> {
                            "This build has no location support."
                        }

                        is OriginFailure.ProviderError -> {
                            "We couldn't get a location fix."
                        }
                    }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = appColorExtras().warning,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag(DestinationTestTags.ORIGIN_FAILED),
                )
                TextButton(
                    onClick = onUseMyLocation,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(DestinationTestTags.ORIGIN_RETRY),
                ) {
                    Text("Try again", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun DestinationCard(
    name: String,
    onClearDestination: () -> Unit,
) {
    PlannerCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier
                        .weight(1f)
                        .testTag(DestinationTestTags.DESTINATION_NAME),
            )
            TextButton(
                onClick = onClearDestination,
                modifier = Modifier.testTag(DestinationTestTags.DESTINATION_CLEAR),
            ) {
                Text("Remove", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun TravelModeRow(
    selected: TravelMode,
    onTravelModeSelected: (TravelMode) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(DestinationTestTags.TRAVEL_MODE_ROW),
        horizontalArrangement = Arrangement.spacedBy(Spacing.S4),
    ) {
        TravelMode.entries.forEach { mode ->
            FilterChip(
                selected = mode == selected,
                onClick = { onTravelModeSelected(mode) },
                label = { Text(text = mode.label, style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.testTag("destination_mode_${mode.name}"),
            )
        }
    }
}

@Composable
private fun RouteCard(
    route: RoutePreviewUiState,
    onSelectRouteOption: (Int) -> Unit,
    onRetryRoute: () -> Unit,
    onStartNavigation: (RoutePreview) -> Unit,
) {
    PlannerCard {
        when (route) {
            RoutePreviewUiState.Hidden -> {
                Unit
            }

            RoutePreviewUiState.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .testTag(DestinationTestTags.ROUTE_LOADING)
                            .padding(vertical = Spacing.S4),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(Size.IndicatorSm),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Calculating route…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Spacing.S8),
                    )
                }
            }

            is RoutePreviewUiState.Ready -> {
                RoutePreviewBody(
                    preview = route.preview,
                    onSelectRouteOption = onSelectRouteOption,
                    onStartNavigation = onStartNavigation,
                )
            }

            is RoutePreviewUiState.Failed -> {
                Text(
                    text = route.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag(DestinationTestTags.ROUTE_FAILED),
                )
                if (route.canRetry) {
                    TextButton(
                        onClick = onRetryRoute,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .testTag(DestinationTestTags.ROUTE_RETRY),
                    ) {
                        Text("Try again", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            is RoutePreviewUiState.Unavailable -> {
                Text(
                    text = route.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = appColorExtras().warning,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(DestinationTestTags.ROUTE_UNAVAILABLE),
                )
            }
        }
    }
}

@Composable
private fun RoutePreviewBody(
    preview: RoutePreview,
    onSelectRouteOption: (Int) -> Unit,
    onStartNavigation: (RoutePreview) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(DestinationTestTags.ROUTE_READY),
        verticalArrangement = Arrangement.spacedBy(Spacing.S4),
    ) {
        preview.options.forEachIndexed { index, option ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag("${DestinationTestTags.ROUTE_OPTION}_$index"),
            ) {
                Text(
                    text = formatOptionSummary(option.distanceMeters, option.durationSeconds),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (index == preview.selectedIndex) {
                    Text(
                        text = "Selected",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    TextButton(
                        onClick = { onSelectRouteOption(index) },
                        modifier = Modifier.testTag("${DestinationTestTags.ROUTE_SELECT_OPTION}_$index"),
                    ) {
                        Text("Select", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        if (preview.options.size > 1) {
            Text(
                text = "${preview.options.size} routes available",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(
            onClick = { onStartNavigation(preview) },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(DestinationTestTags.START_NAVIGATION),
        ) {
            Text("Start Navigation", style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * Human summary of a route option. "—" means the provider genuinely returned
 * no value; a missing metric is never replaced with a fabricated number.
 */
internal fun formatOptionSummary(
    distanceMeters: Long?,
    durationSeconds: Long?,
): String {
    val distance = distanceMeters?.let { "$it m" } ?: "—"
    val duration = durationSeconds?.let { "${formatDuration(it)}" } ?: "—"
    return "$distance · $duration"
}

/** Compact "1h 5m" / "9m" / "45s" formatting; seconds are kept below a minute. */
internal fun formatDuration(seconds: Long): String {
    if (seconds < 60) return "${seconds}s"
    val minutes = seconds / 60
    if (minutes < 60) return "${minutes}m"
    val hours = minutes / 60
    val remainingMinutes = minutes % 60
    return if (remainingMinutes == 0L) "${hours}h" else "${hours}h ${remainingMinutes}m"
}

@Composable
private fun PlannerCard(
    tag: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .widthIn(max = Size.ContentMaxWidth)
                .then(if (tag != null) Modifier.testTag(tag) else Modifier),
        shape = RoundedCornerShape(Spacing.S12),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(modifier = Modifier.padding(Spacing.S12), content = content)
    }
}

/** Upper bound so a long suggestion list never swallows the whole map. */
private val SUGGESTIONS_MAX_HEIGHT = Size.ContentMaxWidth / 2
