package com.riderapp.app.feature.navigation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.destination.domain.RouteManeuver
import com.riderapp.app.feature.navigation.domain.NavigationBlocker
import com.riderapp.app.feature.navigation.domain.NavigationGuidance
import com.riderapp.app.feature.navigation.domain.NavigationPhase
import com.riderapp.app.feature.navigation.domain.NavigationSessionState
import com.riderapp.app.feature.trips.domain.TripOutcome
import org.koin.compose.viewmodel.koinViewModel

object NavigationTestTags {
    const val GUIDANCE_CARD = "navigation_guidance_card"
    const val MANEUVER_TEXT = "navigation_maneuver_text"
    const val REMAINING_TEXT = "navigation_remaining_text"
    const val TRIP_TEXT = "navigation_trip_text"
    const val OFF_ROUTE_BANNER = "navigation_off_route_banner"
    const val BLOCKER_CARD = "navigation_blocker_card"
    const val PAUSE_BUTTON = "navigation_pause_button"
    const val RESUME_BUTTON = "navigation_resume_button"
    const val END_BUTTON = "navigation_end_button"
    const val CANCEL_BUTTON = "navigation_cancel_button"
    const val CANCEL_CONFIRM = "navigation_cancel_confirm"
    const val END_CONFIRM = "navigation_end_confirm"
    const val ARRIVED_CARD = "navigation_arrived_card"
    const val ENDED_CARD = "navigation_ended_card"
    const val CANCELLED_CARD = "navigation_cancelled_card"
    const val IDLE_CARD = "navigation_idle_card"
}

/**
 * Active navigation screen (brick 9, blueprint 07).
 *
 * Contract:
 * - Shows ONLY real guidance: the maneuver/step the provider returned, the
 *   remaining distance from the projection, and the trip's own recorded
 *   counters. A missing value renders as "—" — never an invented ETA or a
 *   fabricated step.
 * - Pause/Resume/End/Cancel are explicit. Back/close NEVER silently ends the
 *   session or the ride: the screen asks, and the cancel path discards the
 *   recording while leaving any active ride untouched.
 * - Off-route is a banner over the map, not a silent re-route: recalculation
 *   requires a new explicit action (the user's selected route is preserved).
 * - Location blockers (permission, services, no fix) render a recovery card
 *   with the right action; they never fake a position.
 */
@Composable
fun NavigationScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NavigationViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    var showCancelConfirm by rememberSaveable { mutableStateOf(false) }
    var showEndConfirm by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) { viewModel.onScreenOpened() }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.S16),
        verticalArrangement = Arrangement.spacedBy(Spacing.S12),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (val state = uiState) {
            NavigationUiState.Idle -> {
                IdleCard(modifier = Modifier.testTag(NavigationTestTags.IDLE_CARD))
            }

            is NavigationUiState.Active -> {
                ActiveContent(
                    session = state.session,
                    onPause = viewModel::onPause,
                    onResume = viewModel::onResume,
                    onEnd = { showEndConfirm = true },
                    onCancel = { showCancelConfirm = true },
                    onRetryLocation = viewModel::onRetryLocation,
                    onPermissionContinue = viewModel::onPermissionContinue,
                    onOpenAppSettings = viewModel::onOpenAppSettings,
                    onOpenLocationSettings = viewModel::onOpenLocationSettings,
                )
            }

            NavigationUiState.Cancelled -> {
                CancelledCard(onBack = onBack, modifier = Modifier.testTag(NavigationTestTags.CANCELLED_CARD))
            }

            is NavigationUiState.Ended -> {
                EndedCard(
                    trip = state.trip,
                    saveFailed = state.saveFailed,
                    onBack = onBack,
                    modifier = Modifier.testTag(NavigationTestTags.ENDED_CARD),
                )
            }

            is NavigationUiState.Failed -> {
                FailedCard(
                    message = state.message,
                    canRetry = state.canRetry,
                    onBack = onBack,
                )
            }
        }
    }

    if (showCancelConfirm) {
        ConfirmDialog(
            title = "Cancel navigation?",
            body =
                "The distance and time recorded so far will be discarded. " +
                    "Any active ride is not affected.",
            confirmLabel = "Discard and cancel",
            confirmTag = NavigationTestTags.CANCEL_CONFIRM,
            onConfirm = {
                showCancelConfirm = false
                viewModel.onCancel()
            },
            onDismiss = { showCancelConfirm = false },
        )
    }

    if (showEndConfirm) {
        ConfirmDialog(
            title = "End navigation?",
            body = "The trip so far will be saved on this device.",
            confirmLabel = "End and save trip",
            confirmTag = NavigationTestTags.END_CONFIRM,
            onConfirm = {
                showEndConfirm = false
                viewModel.onEnd()
            },
            onDismiss = { showEndConfirm = false },
        )
    }
}

@Composable
private fun IdleCard(modifier: Modifier = Modifier) {
    CardSurface(modifier = modifier) {
        Text(
            text = "No navigation is running.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Pick a destination on the home map and choose Start Navigation to begin.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ActiveContent(
    session: NavigationSessionState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
    onRetryLocation: () -> Unit,
    onPermissionContinue: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
) {
    // Location blocker takes precedence: without a fix, guidance is stale.
    session.blocker?.let { blocker ->
        BlockerCard(
            blocker = blocker,
            onRetry = onRetryLocation,
            onPermissionContinue = onPermissionContinue,
            onOpenAppSettings = onOpenAppSettings,
            onOpenLocationSettings = onOpenLocationSettings,
            modifier = Modifier.testTag(NavigationTestTags.BLOCKER_CARD),
        )
    }

    if (session.arrived || session.phase == NavigationPhase.Arrived) {
        ArrivedCard(modifier = Modifier.testTag(NavigationTestTags.ARRIVED_CARD))
    }

    GuidanceCard(
        guidance = session.guidance,
        phase = session.phase,
        modifier = Modifier.testTag(NavigationTestTags.GUIDANCE_CARD),
    )

    session.guidance?.let { guidance ->
        if (guidance.offRouteMeters != null && guidance.offRouteMeters > OFF_ROUTE_BANNER_THRESHOLD) {
            OffRouteBanner(modifier = Modifier.testTag(NavigationTestTags.OFF_ROUTE_BANNER))
        }
    }

    TripCard(session = session, modifier = Modifier.testTag(NavigationTestTags.TRIP_TEXT))

    ControlsRow(
        phase = session.phase,
        onPause = onPause,
        onResume = onResume,
        onEnd = onEnd,
        onCancel = onCancel,
    )
}

@Composable
private fun GuidanceCard(
    guidance: NavigationGuidance?,
    phase: NavigationPhase,
    modifier: Modifier = Modifier,
) {
    CardSurface(modifier = modifier) {
        val step = guidance?.step
        Text(
            text = maneuverLabel(step?.maneuver),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(NavigationTestTags.MANEUVER_TEXT)
                    .semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (step?.instruction != null) {
            Text(
                text = step.instruction,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text =
                when {
                    guidance?.distanceToStepEndMeters != null -> {
                        "In ${formatMeters(guidance.distanceToStepEndMeters)}"
                    }

                    else -> {
                        "In —"
                    }
                },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text =
                "Remaining: " +
                    when (guidance?.remainingDistanceMeters) {
                        null -> "—"
                        else -> formatMeters(guidance.remainingDistanceMeters)
                    },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(NavigationTestTags.REMAINING_TEXT),
        )
        Text(
            text =
                "Est. arrival: " +
                    when (guidance?.estimatedRemainingSeconds) {
                        null -> "—"
                        else -> formatDuration(guidance.estimatedRemainingSeconds)
                    } +
                    if (guidance?.estimatedRemainingSeconds != null) " (estimate)" else "",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (phase == NavigationPhase.Paused) {
            Text(
                text = "Paused — time and distance are not being recorded.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

@Composable
private fun TripCard(
    session: NavigationSessionState,
    modifier: Modifier = Modifier,
) {
    CardSurface(modifier = modifier) {
        Text(
            text = "This trip",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text =
                "${formatMeters(session.trip.distanceMeters)} travelled · " +
                    "${formatDuration(session.trip.elapsedSeconds)} · " +
                    "${session.trip.sampleCount} samples",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun OffRouteBanner(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Text(
            text = "You appear to be off the planned route. The route is kept — recalculate from the home map if you want a new one.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(Spacing.S12),
        )
    }
}

@Composable
private fun ArrivedCard(modifier: Modifier = Modifier) {
    CardSurface(modifier = modifier) {
        Text(
            text = "You've arrived.",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "End navigation to save the trip on this device.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BlockerCard(
    blocker: NavigationBlocker,
    onRetry: () -> Unit,
    onPermissionContinue: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CardSurface(modifier = modifier) {
        Text(
            text = blockerTitle(blocker),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = blockerBody(blocker),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (blocker) {
            NavigationBlocker.PermissionRequired -> {
                Button(onClick = onPermissionContinue, modifier = Modifier.fillMaxWidth()) {
                    Text("Continue")
                }
            }

            NavigationBlocker.PermissionBlocked -> {
                OutlinedButton(onClick = onOpenAppSettings, modifier = Modifier.fillMaxWidth()) {
                    Text("Open app settings")
                }
            }

            NavigationBlocker.ServicesDisabled -> {
                OutlinedButton(onClick = onOpenLocationSettings, modifier = Modifier.fillMaxWidth()) {
                    Text("Open location settings")
                }
            }

            NavigationBlocker.WaitingForFix, is NavigationBlocker.ProviderError, is NavigationBlocker.PlatformUnavailable -> {
                OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                    Text("Try again")
                }
            }
        }
    }
}

@Composable
private fun ControlsRow(
    phase: NavigationPhase,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
) {
    val canPause = phase == NavigationPhase.Navigating || phase == NavigationPhase.Arrived
    val canResume = phase == NavigationPhase.Paused
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.S8),
    ) {
        if (canPause) {
            OutlinedButton(
                onClick = onPause,
                modifier =
                    Modifier
                        .weight(1f)
                        .testTag(NavigationTestTags.PAUSE_BUTTON),
            ) {
                Text("Pause")
            }
        }
        if (canResume) {
            Button(
                onClick = onResume,
                modifier =
                    Modifier
                        .weight(1f)
                        .testTag(NavigationTestTags.RESUME_BUTTON),
            ) {
                Text("Resume")
            }
        }
        OutlinedButton(
            onClick = onCancel,
            modifier =
                Modifier
                    .weight(1f)
                    .testTag(NavigationTestTags.CANCEL_BUTTON),
        ) {
            Text("Cancel")
        }
        Button(
            onClick = onEnd,
            modifier =
                Modifier
                    .weight(1f)
                    .testTag(NavigationTestTags.END_BUTTON),
        ) {
            Text("End")
        }
    }
}

@Composable
private fun EndedCard(
    trip: com.riderapp.app.feature.trips.domain.RecordedTrip?,
    saveFailed: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CardSurface(modifier = modifier) {
        Text(
            text = "Navigation ended.",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        if (saveFailed) {
            Text(
                text = "The trip couldn't be saved on this device. Nothing was uploaded — it exists only in this session.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (trip != null) {
            Text(
                text =
                    when (trip.outcome) {
                        TripOutcome.Completed -> "Trip saved on this device."
                        TripOutcome.Interrupted -> "Trip saved as interrupted on this device."
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text =
                    "${formatMeters(trip.distanceMeters)} · ${formatDuration(trip.durationSeconds)} · " +
                        "${trip.path.size} samples",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        } else {
            Text(
                text = "Nothing was recorded.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("Done")
        }
    }
}

@Composable
private fun CancelledCard(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CardSurface(modifier = modifier) {
        Text(
            text = "Navigation cancelled.",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "The recorded distance and time were discarded. Any active ride was not affected.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("Done")
        }
    }
}

@Composable
private fun FailedCard(
    message: String,
    canRetry: Boolean,
    onBack: () -> Unit,
) {
    CardSurface {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text(if (canRetry) "Back" else "Done")
        }
    }
}

@Composable
private fun CardSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(Spacing.S16),
            verticalArrangement = Arrangement.spacedBy(Spacing.S8),
        ) {
            content()
        }
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    confirmTag: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.widthIn(max = Size.ContentMaxWidth),
        ) {
            Column(
                modifier = Modifier.padding(Spacing.S24),
                verticalArrangement = Arrangement.spacedBy(Spacing.S12),
            ) {
                Text(text = title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(text = body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("Keep navigating") }
                    Button(
                        onClick = onConfirm,
                        modifier = Modifier.testTag(confirmTag),
                    ) {
                        Text(confirmLabel)
                    }
                }
            }
        }
    }
}

/** Honest formatter: null renders "—", never a fabricated zero. */
internal fun formatMeters(meters: Double?): String =
    when {
        meters == null -> {
            "—"
        }

        meters < 1000 -> {
            "${meters.toInt()} m"
        }

        else -> {
            // One decimal place without String.format (not multiplatform).
            val tenths = ((meters / 100.0).toInt()) // 1234 m → 12
            val wholeKm = tenths / 10
            val frac = tenths % 10
            "$wholeKm.$frac km"
        }
    }

/** Honest formatter: null or zero renders "—". */
internal fun formatDuration(seconds: Long?): String =
    when {
        seconds == null || seconds <= 0 -> "—"
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${seconds / 60} min"
        else -> "${seconds / 3600} h ${(seconds % 3600) / 60} min"
    }

/** Maneuver label; Unknown shows a neutral prompt, never a guessed turn. */
internal fun maneuverLabel(maneuver: RouteManeuver?): String =
    when (maneuver) {
        null, RouteManeuver.Unknown -> "Follow the route"
        RouteManeuver.Depart -> "Start"
        RouteManeuver.Straight -> "Continue straight"
        RouteManeuver.TurnSlightLeft -> "Slight left"
        RouteManeuver.TurnLeft -> "Turn left"
        RouteManeuver.TurnSharpLeft -> "Sharp left"
        RouteManeuver.TurnSlightRight -> "Slight right"
        RouteManeuver.TurnRight -> "Turn right"
        RouteManeuver.TurnSharpRight -> "Sharp right"
        RouteManeuver.UTurnLeft -> "U-turn left"
        RouteManeuver.UTurnRight -> "U-turn right"
        RouteManeuver.Roundabout -> "Roundabout"
        RouteManeuver.Merge -> "Merge"
        RouteManeuver.Fork -> "Keep fork"
        RouteManeuver.Ramp -> "Take the ramp"
        RouteManeuver.Ferry -> "Take the ferry"
        RouteManeuver.Arrive -> "Arrive"
    }

private fun blockerTitle(blocker: NavigationBlocker): String =
    when (blocker) {
        NavigationBlocker.PermissionRequired -> "Location permission needed"
        NavigationBlocker.PermissionBlocked -> "Location permission blocked"
        NavigationBlocker.ServicesDisabled -> "Location services are off"
        is NavigationBlocker.PlatformUnavailable -> "Location unavailable"
        NavigationBlocker.WaitingForFix -> "Waiting for a location fix"
        is NavigationBlocker.ProviderError -> "Location error"
    }

private fun blockerBody(blocker: NavigationBlocker): String =
    when (blocker) {
        NavigationBlocker.PermissionRequired -> {
            "Navigation needs your location to show where you are on the route. Nothing is recorded until you continue."
        }

        NavigationBlocker.PermissionBlocked -> {
            "Location permission is turned off for this app. Grant it in system settings to navigate."
        }

        NavigationBlocker.ServicesDisabled -> {
            "Turn on device location services (GPS) to navigate. Nothing is recorded until then."
        }

        is NavigationBlocker.PlatformUnavailable -> {
            blocker.reason
        }

        NavigationBlocker.WaitingForFix -> {
            "Waiting for a usable GPS fix. Move to an open area if you are indoors."
        }

        is NavigationBlocker.ProviderError -> {
            "Couldn't get a location update. Try again."
        }
    }

/** Banner threshold: offset beyond which the off-route notice is shown. */
private const val OFF_ROUTE_BANNER_THRESHOLD: Double = 60.0
