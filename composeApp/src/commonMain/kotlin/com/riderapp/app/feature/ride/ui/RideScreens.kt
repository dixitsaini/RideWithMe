package com.riderapp.app.feature.ride.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.riderapp.app.core.designsystem.components.EmptyState
import com.riderapp.app.core.designsystem.components.ErrorState
import com.riderapp.app.core.designsystem.components.LoadingState
import com.riderapp.app.core.designsystem.components.OfflineNotice
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.auth.domain.AuthState
import com.riderapp.app.feature.ride.domain.ActiveRide
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import org.koin.compose.viewmodel.koinViewModel

/** Test tags for the shared ride surfaces (blueprint 07 pattern). */
object RideTestTags {
    const val TITLE = "ride_title"
    const val BUSY = "ride_busy"
    const val MESSAGE = "ride_message"
    const val REFRESH = "ride_refresh"
    const val SIGN_IN_CTA = "ride_sign_in_cta"
    const val NO_ACTIVE_RIDE = "ride_no_active_ride"
    const val ACTIVE_RIDE_CARD = "ride_active_card"
    const val ACTIVE_STARTED_BY = "ride_active_started_by"
    const val ACTIVE_STARTED_AT = "ride_active_started_at"
    const val START_BUTTON = "ride_start_button"
    const val END_BUTTON = "ride_end_button"
    const val END_CONFIRM_BUTTON = "ride_end_confirm_button"
    const val END_CANCEL_BUTTON = "ride_end_cancel_button"
    const val OPEN_LIVE_MAP_BUTTON = "ride_open_live_map_button"
}

/**
 * Active-ride screen (brick 6): authoritative state only. Opening the
 * screen loads the ride — it never starts one, never requests location
 * permission, and never starts tracking (D-007). Back, cancellation, and
 * dismissal never end the ride (D-008); ending is an explicit, confirmed
 * action. The signed-out gate mirrors the groups screens so navigation
 * cannot present ride actions without authentication.
 */
@Composable
fun RideScreen(
    groupId: String,
    onSignIn: () -> Unit,
    onOpenLiveMap: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: RideViewModel = koinViewModel(),
) {
    val authState by viewModel.authState.collectAsState()
    val uiState by viewModel.uiState.collectAsState()

    // Load only — never a side-effecting start (D-007). Re-fires when the
    // auth session resolves so a cold start restores authoritative state.
    LaunchedEffect(authState, groupId) {
        if (authState is AuthState.SignedIn) {
            viewModel.load(groupId)
        }
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(Spacing.S16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.S16),
    ) {
        Text(
            text = "Group ride",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(RideTestTags.TITLE),
        )

        if (authState is AuthState.SignedIn && uiState is RideUiState.Loaded) {
            val loaded = uiState as RideUiState.Loaded
            if (loaded.fromCache) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OfflineNotice(message = "You're offline — showing saved ride state.")
                    TextButton(onClick = { viewModel.refresh() }) {
                        Text("Refresh", modifier = Modifier.testTag(RideTestTags.REFRESH))
                    }
                }
            }
        }

        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
        ) {
            RideRegion(
                authState = authState,
                uiState = uiState,
                onStart = { viewModel.startRide() },
                onEnd = { viewModel.endRide() },
                onRetry = { viewModel.refresh() },
                onSignIn = onSignIn,
                onOpenLiveMap = onOpenLiveMap,
                onClearMessage = { viewModel.clearMessage() },
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun RideRegion(
    authState: AuthState,
    uiState: RideUiState,
    onStart: () -> Unit,
    onEnd: () -> Unit,
    onRetry: () -> Unit,
    onSignIn: () -> Unit,
    onOpenLiveMap: () -> Unit,
    onClearMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (authState) {
        AuthState.SignedOut -> {
            RideSignedOutGate(onSignIn = onSignIn, modifier = modifier)
        }

        is AuthState.Error -> {
            RideSignedOutGate(onSignIn = onSignIn, modifier = modifier)
        }

        AuthState.Restoring,
        is AuthState.Loading,
        -> {
            LoadingState(label = "Restoring your session…", modifier = modifier)
        }

        is AuthState.SignedIn -> {
            when (uiState) {
                is RideUiState.Loading -> {
                    LoadingState(label = "Checking for an active ride…", modifier = modifier)
                }

                is RideUiState.Error -> {
                    ErrorState(
                        title = "Couldn't check the ride",
                        description = uiState.message,
                        onRetry = onRetry,
                        modifier = modifier,
                    )
                }

                is RideUiState.Loaded -> {
                    RideLoadedContent(
                        state = uiState,
                        onStart = onStart,
                        onEnd = onEnd,
                        onOpenLiveMap = onOpenLiveMap,
                        onClearMessage = onClearMessage,
                        modifier = modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun RideLoadedContent(
    state: RideUiState.Loaded,
    onStart: () -> Unit,
    onEnd: () -> Unit,
    onOpenLiveMap: () -> Unit,
    onClearMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmEnd by remember { mutableStateOf(false) }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.S16),
    ) {
        RideOneShotMessage(state.message, onClear = onClearMessage)

        if (state.starting || state.ending) {
            LinearProgressIndicator(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(RideTestTags.BUSY),
            )
        }

        val ride = state.ride
        if (ride == null) {
            EmptyState(
                title = "No active ride",
                description = "Start a ride for this group when everyone is ready.",
                modifier = Modifier.weight(1f, fill = true),
            )
            Button(
                onClick = onStart,
                enabled = !state.starting && !state.ending,
                modifier =
                    Modifier
                        .widthIn(max = Size.ContentMaxWidth)
                        .fillMaxWidth()
                        .testTag(RideTestTags.START_BUTTON),
            ) {
                Text("Start ride", style = MaterialTheme.typography.labelLarge)
            }
        } else {
            ActiveRideCard(ride = ride)
            Button(
                onClick = onOpenLiveMap,
                enabled = !state.starting && !state.ending,
                modifier =
                    Modifier
                        .widthIn(max = Size.ContentMaxWidth)
                        .fillMaxWidth()
                        .testTag(RideTestTags.OPEN_LIVE_MAP_BUTTON),
            ) {
                Text("Open live map", style = MaterialTheme.typography.labelLarge)
            }
            Button(
                onClick = { confirmEnd = true },
                enabled = !state.starting && !state.ending,
                modifier =
                    Modifier
                        .widthIn(max = Size.ContentMaxWidth)
                        .fillMaxWidth()
                        .testTag(RideTestTags.END_BUTTON),
            ) {
                Text("End ride", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    if (confirmEnd) {
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            title = { Text("End this ride?") },
            text = { Text("The active ride for this group will be ended for everyone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmEnd = false
                        onEnd()
                    },
                    modifier = Modifier.testTag(RideTestTags.END_CONFIRM_BUTTON),
                ) {
                    Text("End ride")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmEnd = false },
                    modifier = Modifier.testTag(RideTestTags.END_CANCEL_BUTTON),
                ) {
                    Text("Keep riding")
                }
            },
        )
    }
}

@Composable
private fun ActiveRideCard(
    ride: ActiveRide,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier =
            modifier
                .widthIn(max = Size.ContentMaxWidth)
                .fillMaxWidth()
                .testTag(RideTestTags.ACTIVE_RIDE_CARD),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.S16),
            verticalArrangement = Arrangement.spacedBy(Spacing.S8),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Ride in progress",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Started by " + (ride.startedByName ?: "a group member"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag(RideTestTags.ACTIVE_STARTED_BY),
            )
            Text(
                text = "Started ${instantLabel(ride.startedAt)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag(RideTestTags.ACTIVE_STARTED_AT),
            )
        }
    }
}

@Composable
private fun RideSignedOutGate(
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = Size.ContentMaxWidth)
                    .padding(Spacing.S24),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.S16),
        ) {
            Text(
                text = "Sign in to see this group's ride",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Rides are shared with the group and require an account.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onSignIn,
                modifier = Modifier.testTag(RideTestTags.SIGN_IN_CTA),
            ) {
                Text("Sign in", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** One-shot banner: shown while set, auto-dismissed, and cleared by the ViewModel. */
@Composable
private fun RideOneShotMessage(
    message: String?,
    onClear: () -> Unit = {},
) {
    if (message == null) return
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center,
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(RideTestTags.MESSAGE),
    )
    LaunchedEffect(message) {
        delay(6_000)
        onClear()
    }
}

/** Display-only relative wording; the stored timestamp is authoritative. */
private fun instantLabel(startedAt: Instant): String {
    val remaining = Clock.System.now() - startedAt
    return when {
        remaining.isNegative() -> "just now"
        remaining.inWholeMinutes < 1 -> "just now"
        remaining.inWholeHours < 1 -> "${remaining.inWholeMinutes} min ago"
        remaining.inWholeDays < 1 -> "${remaining.inWholeHours} h ago"
        else -> "${remaining.inWholeDays} d ago"
    }
}
