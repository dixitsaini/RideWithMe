package com.riderapp.app.feature.trips.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.riderapp.app.core.designsystem.components.EmptyState
import com.riderapp.app.core.designsystem.components.ErrorState
import com.riderapp.app.core.designsystem.components.LoadingState
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.map.MapMarker
import com.riderapp.app.feature.map.MapPolyline
import com.riderapp.app.feature.map.MapPolylineKind
import com.riderapp.app.feature.map.MapViewModel
import com.riderapp.app.feature.map.MapViewport
import com.riderapp.app.feature.map.mapStyleFor
import com.riderapp.app.feature.map.ui.MapSection
import com.riderapp.app.feature.navigation.ui.formatDuration
import com.riderapp.app.feature.navigation.ui.formatMeters
import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripNameRules
import com.riderapp.app.feature.trips.domain.TripOutcome
import com.riderapp.app.feature.trips.export.TripExportFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

object TripTestTags {
    const val TITLE = "trip_history_title"
    const val LIST = "trip_history_list"
    const val TRIP_ITEM_PREFIX = "trip_item_"
    const val DELETE_BUTTON_PREFIX = "trip_delete_"
    const val ARCHIVE_BUTTON_PREFIX = "trip_archive_"
    const val RENAME_BUTTON_PREFIX = "trip_rename_"
    const val FILTER = "trip_history_filter"
    const val NOTICE = "trip_history_notice"
    const val RENAME_DIALOG = "trip_rename_dialog"
    const val RENAME_INPUT = "trip_rename_input"
    const val RENAME_CONFIRM = "trip_rename_confirm"
    const val RENAME_CANCEL = "trip_rename_cancel"
    const val DETAIL_METRICS = "trip_detail_metrics"
    const val DETAIL_PATH = "trip_detail_path"
    const val DETAIL_PLANNED = "trip_detail_planned"
    const val DETAIL_OUTCOME = "trip_detail_outcome"
    const val MAP = "trip_detail_map"
    const val DELETE_FROM_DETAIL = "trip_detail_delete"
    const val DETAIL_RENAME = "trip_detail_rename"
    const val DETAIL_ARCHIVE = "trip_detail_archive"
    const val DETAIL_ARCHIVE_LABEL = "trip_detail_archive_label"
    const val DETAIL_SHARE = "trip_detail_share"
    const val DETAIL_NOTICE = "trip_detail_notice"
    const val SHARE_DIALOG = "trip_share_dialog"
    const val SHARE_SUMMARY_OPTION = "trip_share_summary_option"
    const val SHARE_GPX_OPTION = "trip_share_gpx_option"
    const val SHARE_CONFIRM = "trip_share_confirm"
    const val SHARE_CANCEL = "trip_share_cancel"
}

/**
 * Trip history screen (brick 9, extended brick 10). Lists device-local
 * recorded trips, newest first.
 *
 * Contract:
 * - Device-local only (D-044): there is no network call and no cache flag.
 * - Archived trips are hidden from the default list; the "show archived"
 *   filter is the rider's explicit view of them. Archive never deletes.
 * - An empty history is a real state (empty state), not an error.
 * - Opening the screen only reads — it never creates, edits or uploads a
 *   trip.
 */
@Composable
fun TripHistoryScreen(
    onOpenTrip: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TripHistoryViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    var renamingTrip by remember { mutableStateOf<RecordedTrip?>(null) }

    LaunchedEffect(viewModel) { viewModel.load() }

    // One-shot notices (archive/rename outcomes) clear on a timer; the
    // message text is a fixed typed string, never a payload echo.
    NoticeAutoClear(
        text = (uiState as? TripHistoryUiState.Loaded)?.notice,
        onCleared = viewModel::clearNotice,
    )

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(Spacing.S16),
        verticalArrangement = Arrangement.spacedBy(Spacing.S12),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Your trips",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(TripTestTags.TITLE),
        )
        when (val state = uiState) {
            TripHistoryUiState.Loading -> {
                LoadingState(label = "Loading your trips…")
            }

            is TripHistoryUiState.Error -> {
                ErrorState(
                    title = "Couldn't load trips",
                    description = state.message,
                    onRetry = { viewModel.load(force = true) },
                )
            }

            is TripHistoryUiState.Loaded -> {
                TripHistoryContent(
                    state = state,
                    onOpenTrip = onOpenTrip,
                    onDelete = { viewModel.onDelete(it) },
                    onRenameRequest = { trip -> renamingTrip = trip },
                    onToggleArchived = { viewModel.onToggleArchived(it) },
                    onToggleShowArchived = { viewModel.onToggleShowArchived() },
                )
            }
        }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("Back")
        }
    }

    renamingTrip?.let { trip ->
        TripRenameDialog(
            initialName = trip.displayName ?: "",
            onDismiss = { renamingTrip = null },
            onConfirm = { name ->
                renamingTrip = null
                viewModel.onRename(trip.id, name)
            },
        )
    }
}

@Composable
private fun ColumnScope.TripHistoryContent(
    state: TripHistoryUiState.Loaded,
    onOpenTrip: (String) -> Unit,
    onDelete: (String) -> Unit,
    onRenameRequest: (RecordedTrip) -> Unit,
    onToggleArchived: (String) -> Unit,
    onToggleShowArchived: () -> Unit,
) {
    when {
        // A truly empty history is a real state.
        state.trips.isEmpty() -> {
            EmptyState(
                title = "No trips yet",
                description =
                    "Trips you record while navigating are saved on this device. " +
                        "They are never uploaded.",
            )
        }

        // The default (unfiltered) view has no content: everything recorded
        // lives in the archive until the rider opens it explicitly.
        state.visibleTrips.isEmpty() -> {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.S8)) {
                EmptyState(
                    title = "No trips in the default list",
                    description = "Every trip you have is archived. Archived trips are kept until you delete them.",
                )
                OutlinedButton(
                    onClick = onToggleShowArchived,
                    modifier = Modifier.testTag(TripTestTags.FILTER),
                ) {
                    Text("Show archived (${state.archivedCount})")
                }
            }
        }

        else -> {
            OutlinedButton(
                onClick = onToggleShowArchived,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(TripTestTags.FILTER),
            ) {
                Text(
                    text =
                        when {
                            state.showArchived -> "Hide archived trips"
                            else -> "Show archived (${state.archivedCount})"
                        },
                )
            }
            LazyColumn(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag(TripTestTags.LIST),
                verticalArrangement = Arrangement.spacedBy(Spacing.S8),
            ) {
                items(state.visibleTrips, key = { it.id }) { trip ->
                    TripRow(
                        trip = trip,
                        onClick = { onOpenTrip(trip.id) },
                        onDelete = { onDelete(trip.id) },
                        onRename = { onRenameRequest(trip) },
                        onToggleArchived = { onToggleArchived(trip.id) },
                        modifier = Modifier.testTag(TripTestTags.TRIP_ITEM_PREFIX + trip.id),
                    )
                }
            }
        }
    }
    state.notice?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(TripTestTags.NOTICE),
        )
    }
}

@Composable
private fun TripRow(
    trip: RecordedTrip,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onToggleArchived: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(modifier = Modifier.padding(Spacing.S12)) {
            when (val display = trip.displayName) {
                null -> {
                    Text(
                        text = "${trip.originName} → ${trip.destinationName}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                else -> {
                    // Renamed trips lead with the rider's own label; the
                    // original route stays visible under it.
                    Text(
                        text = display,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${trip.originName} → ${trip.destinationName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text =
                    "${formatMeters(trip.distanceMeters)} · ${formatDuration(trip.durationSeconds)} · " +
                        "${trip.travelMode.label}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text =
                    when {
                        trip.archived -> {
                            "Archived"
                        }

                        else -> {
                            when (trip.outcome) {
                                TripOutcome.Completed -> "Completed"
                                TripOutcome.Interrupted -> "Interrupted"
                            }
                        }
                    },
                style = MaterialTheme.typography.labelSmall,
                color =
                    when {
                        trip.archived -> MaterialTheme.colorScheme.tertiary
                        trip.outcome == TripOutcome.Completed -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.tertiary
                    },
            )
            Row(
                modifier =
                    Modifier
                        .padding(top = Spacing.S8)
                        .fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                OutlinedButton(
                    onClick = onRename,
                    modifier = Modifier.testTag(TripTestTags.RENAME_BUTTON_PREFIX + trip.id),
                ) {
                    Text("Rename")
                }
                OutlinedButton(
                    onClick = onToggleArchived,
                    modifier =
                        Modifier
                            .padding(start = Spacing.S8)
                            .testTag(TripTestTags.ARCHIVE_BUTTON_PREFIX + trip.id),
                ) {
                    Text(
                        when {
                            trip.archived -> "Unarchive"
                            else -> "Archive"
                        },
                    )
                }
                OutlinedButton(
                    onClick = onDelete,
                    modifier =
                        Modifier
                            .padding(start = Spacing.S8)
                            .testTag(TripTestTags.DELETE_BUTTON_PREFIX + trip.id),
                ) {
                    Text("Delete")
                }
            }
        }
    }
}

/**
 * Trip detail screen (brick 9, extended brick 10): the recorded path replays
 * on the shared [MapSection] (fit by the existing MapCameraFit through the
 * existing MapViewModel buffering — no second camera authority), the trip can
 * be renamed/archived/deleted, and it exports through the OS share sheet
 * only.
 */
@Composable
fun TripDetailScreen(
    tripId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TripDetailViewModel = koinViewModel(),
    mapViewModel: MapViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(tripId) { viewModel.load(tripId) }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(Spacing.S16),
        verticalArrangement = Arrangement.spacedBy(Spacing.S12),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (val state = uiState) {
            TripDetailUiState.Loading -> {
                LoadingState(label = "Loading trip…")
            }

            TripDetailUiState.NotFound -> {
                EmptyState(
                    title = "Trip not found",
                    description = "This trip isn't on this device anymore.",
                )
            }

            is TripDetailUiState.Error -> {
                ErrorState(
                    title = "Couldn't load the trip",
                    description = state.message,
                    onRetry = { viewModel.load(tripId, force = true) },
                )
            }

            is TripDetailUiState.Loaded -> {
                val scope = rememberCoroutineScope()
                var showRename by remember { mutableStateOf(false) }
                var showShare by remember { mutableStateOf<TripExportFormat?>(null) }
                TripDetailLoaded(
                    trip = state.trip,
                    notice = state.notice,
                    mapViewModel = mapViewModel,
                    modifier = Modifier.weight(1f),
                    onRenameRequest = { showRename = true },
                    onToggleArchived = { viewModel.onToggleArchived() },
                    onShare = { format -> showShare = format },
                    onDelete = {
                        scope.launch {
                            // Deleted (or already gone) → leave the screen;
                            // a real storage failure leaves the screen up
                            // with a typed notice.
                            if (viewModel.deleteCore()) {
                                onBack()
                            }
                        }
                    },
                )
                if (state.notice != null) {
                    LaunchedEffect(state.notice) {
                        delay(NOTICE_CLEAR_MILLIS)
                        viewModel.clearNotice()
                    }
                }
                if (showRename) {
                    TripRenameDialog(
                        initialName = state.trip.displayName ?: "",
                        onDismiss = { showRename = false },
                        onConfirm = { name ->
                            showRename = false
                            viewModel.onRename(name)
                        },
                    )
                }
                if (showShare != null) {
                    TripShareDialog(
                        trip = state.trip,
                        onDismiss = { showShare = null },
                        onConfirm = { format ->
                            showShare = null
                            viewModel.onShare(format)
                        },
                    )
                }
            }
        }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("Back")
        }
    }
}

@Composable
private fun TripDetailLoaded(
    trip: RecordedTrip,
    notice: String?,
    mapViewModel: MapViewModel,
    onRenameRequest: () -> Unit,
    onToggleArchived: () -> Unit,
    onShare: (TripExportFormat) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mapState by mapViewModel.state.collectAsState()
    var viewport: MapViewport? by remember { mutableStateOf(null) }
    val replayApplied = remember { mutableStateOf(false) }

    LaunchedEffect(mapViewModel) { mapViewModel.start() }

    val replayDecision =
        TripReplaySelector.decide(
            points = trip.path.map { it.point },
            viewport = viewport,
            appliedAlready = replayApplied.value,
        )
    LaunchedEffect(replayDecision) {
        if (replayDecision != null) {
            mapViewModel.onCameraMoveRequested(replayDecision, animated = false)
            replayApplied.value = true
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.S8)) {
        Column(modifier = Modifier.widthIn(max = Size.ContentMaxWidth).fillMaxWidth()) {
            when (val display = trip.displayName) {
                null -> {
                    Text(
                        text = "${trip.originName} → ${trip.destinationName}",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                else -> {
                    Text(
                        text = display,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${trip.originName} → ${trip.destinationName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text =
                    when (trip.outcome) {
                        TripOutcome.Completed -> "Completed"
                        TripOutcome.Interrupted -> "Interrupted"
                    },
                style = MaterialTheme.typography.labelLarge,
                color =
                    when (trip.outcome) {
                        TripOutcome.Completed -> MaterialTheme.colorScheme.primary
                        TripOutcome.Interrupted -> MaterialTheme.colorScheme.tertiary
                    },
                modifier = Modifier.testTag(TripTestTags.DETAIL_OUTCOME),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.S8, Alignment.End),
        ) {
            OutlinedButton(onClick = onRenameRequest, modifier = Modifier.testTag(TripTestTags.DETAIL_RENAME)) {
                Text("Rename")
            }
            OutlinedButton(onClick = onToggleArchived, modifier = Modifier.testTag(TripTestTags.DETAIL_ARCHIVE)) {
                Text(
                    when {
                        trip.archived -> "Unarchive"
                        else -> "Archive"
                    },
                    modifier = Modifier.testTag(TripTestTags.DETAIL_ARCHIVE_LABEL),
                )
            }
            OutlinedButton(onClick = { onShare(TripExportFormat.Summary) }, modifier = Modifier.testTag(TripTestTags.DETAIL_SHARE)) {
                Text("Share…")
            }
        }

        // Replay: the recorded path only — the renderer itself states the
        // honest setup/unavailable states when the map isn't renderable.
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
            polylines =
                if (trip.path.isEmpty()) {
                    emptyList()
                } else {
                    listOf(
                        // The genuine recorded path — no fabricated geometry.
                        MapPolyline(
                            id = "trip.replay.${trip.id}",
                            points = trip.path.map { it.point },
                            kind = MapPolylineKind.Selected,
                        ),
                    )
                },
            markers =
                when {
                    trip.path.isEmpty() -> {
                        emptyList()
                    }

                    trip.path.size == 1 -> {
                        listOf(
                            MapMarker(
                                id = "trip.replay.${trip.id}.only",
                                position = trip.path.first().point,
                                title = "Recorded point",
                            ),
                        )
                    }

                    else -> {
                        listOf(
                            MapMarker(
                                id = "trip.replay.${trip.id}.start",
                                position = trip.path.first().point,
                                title = "Recorded start",
                            ),
                            MapMarker(
                                id = "trip.replay.${trip.id}.end",
                                position = trip.path.last().point,
                                title = "Recorded end",
                            ),
                        )
                    }
                },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag(TripTestTags.MAP),
        )

        notice?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(TripTestTags.DETAIL_NOTICE),
            )
        }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.S12),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DetailCard(
                title = "Recorded",
                body =
                    "${formatMeters(trip.distanceMeters)} travelled · " +
                        "${formatDuration(trip.durationSeconds)} · " +
                        "${trip.path.size} samples · ${trip.travelMode.label}",
                modifier = Modifier.testTag(TripTestTags.DETAIL_METRICS),
            )
            DetailCard(
                title = "Planned (at start)",
                body =
                    "Route: " +
                        when (trip.plannedDistanceMeters) {
                            null -> "—"
                            else -> formatMeters(trip.plannedDistanceMeters.toDouble())
                        } +
                        " · ETA: " +
                        when (trip.plannedDurationSeconds) {
                            null -> "—"
                            else -> formatDuration(trip.plannedDurationSeconds)
                        },
                modifier = Modifier.testTag(TripTestTags.DETAIL_PLANNED),
            )
            DetailCard(
                title = "Path",
                body =
                    "${trip.path.size} recorded points, drawn above from the actual GPS trace. " +
                        "The trace stays on this device; never uploaded.",
                modifier = Modifier.testTag(TripTestTags.DETAIL_PATH),
            )
            Text(
                text = "Stored on this device only.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onDelete,
                modifier = Modifier.testTag(TripTestTags.DELETE_FROM_DETAIL),
            ) {
                Text("Delete trip")
            }
        }
    }
}

@Composable
private fun TripRenameDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    // The same contract as the use case: trimmed, non-blank, bounded; the
    // confirm button travels out-of-bounds without a trailing resubmit loop.
    val accepted = TripNameRules.normalizeOrReject(name) != null
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(TripTestTags.RENAME_DIALOG),
        title = { Text("Rename trip") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.S8)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    placeholder = { Text("Trip name") },
                    isError = TripNameRules.normalizeOrReject(name) == null,
                    modifier = Modifier.testTag(TripTestTags.RENAME_INPUT),
                )
                Text(
                    text = "Up to ${TripNameRules.MAX_LENGTH} characters. Leave empty to keep the route labels.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = accepted,
                modifier = Modifier.testTag(TripTestTags.RENAME_CONFIRM),
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(TripTestTags.RENAME_CANCEL),
            ) {
                Text("Cancel")
            }
        },
    )
}

/**
 * Share options (brick 10, D-045). Summary is the privacy default and never
 * carries coordinates; the GPX option is the recorded-path opt-in and stays
 * disabled for trips that genuinely hold no points. The rider is told that a
 * receiver can keep a copy — revocation is not possible.
 */
@Composable
private fun TripShareDialog(
    trip: RecordedTrip,
    onDismiss: () -> Unit,
    onConfirm: (TripExportFormat) -> Unit,
) {
    var selected by remember { mutableStateOf(TripExportFormat.Summary) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(TripTestTags.SHARE_DIALOG),
        title = { Text("Share trip") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.S8)) {
                ShareOptionRow(
                    selected = selected == TripExportFormat.Summary,
                    onSelect = { selected = TripExportFormat.Summary },
                    label = "Trip summary",
                    description = "No location data. Times, distance and outcome only.",
                    enabled = true,
                    testTag = TripTestTags.SHARE_SUMMARY_OPTION,
                )
                ShareOptionRow(
                    selected = selected == TripExportFormat.Gpx,
                    onSelect = { selected = TripExportFormat.Gpx },
                    label = "GPX file",
                    description =
                        "Includes the full recorded GPS path. Opt in only for people you trust.",
                    enabled = trip.path.isNotEmpty(),
                    suffix = if (trip.path.isEmpty()) " — no recorded points" else "",
                    testTag = TripTestTags.SHARE_GPX_OPTION,
                )
                Text(
                    text =
                        "Sharing is local only: the receiver is a person or an app you " +
                            "choose in this device's share sheet, and they can keep a copy. " +
                            "It can't be revoked remotely.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selected) },
                modifier = Modifier.testTag(TripTestTags.SHARE_CONFIRM),
            ) {
                Text("Share")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(TripTestTags.SHARE_CANCEL),
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun ShareOptionRow(
    selected: Boolean,
    onSelect: () -> Unit,
    label: String,
    description: String,
    enabled: Boolean,
    suffix: String = "",
    testTag: String,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(testTag)
                .clickable(enabled = enabled, onClick = onSelect)
                .padding(vertical = Spacing.S4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.S8),
    ) {
        RadioButton(selected = selected, onClick = onSelect, enabled = enabled)
        Column {
            Text(
                text = "$label$suffix",
                style = MaterialTheme.typography.titleSmall,
                color = shareOptionColor(enabled),
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun shareOptionColor(enabled: Boolean) =
    when {
        enabled -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

/** One-shot notices clear on this timer (matches the live-map pattern). */
private const val NOTICE_CLEAR_MILLIS: Long = 6_000L

/**
 * Shared notice auto-clear for the history screen; detail uses an inline
 * effect per state change. Fixed 6 s.
 */
@Composable
private fun NoticeAutoClear(
    text: String?,
    onCleared: () -> Unit,
) {
    if (text != null) {
        LaunchedEffect(text) {
            delay(NOTICE_CLEAR_MILLIS)
            onCleared()
        }
    }
}

@Composable
private fun DetailCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(modifier = Modifier.padding(Spacing.S12), verticalArrangement = Arrangement.spacedBy(Spacing.S4)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
