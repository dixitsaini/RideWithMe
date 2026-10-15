package com.riderapp.app.feature.liveLocation.ui

import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.riderapp.app.core.designsystem.components.ErrorState
import com.riderapp.app.core.designsystem.components.LoadingState
import com.riderapp.app.core.designsystem.components.OfflineNotice
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.auth.domain.AuthState
import com.riderapp.app.feature.liveLocation.domain.LocationFreshness
import com.riderapp.app.feature.liveLocation.domain.SharedRiderLocation
import com.riderapp.app.feature.liveLocation.domain.freshnessAt
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.map.MapMarker
import com.riderapp.app.feature.map.MapViewModel
import com.riderapp.app.feature.map.mapStyleFor
import com.riderapp.app.feature.map.ui.MapSection
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import org.koin.compose.viewmodel.koinViewModel

/** Test tags for the live-map surfaces (blueprint 07 pattern). */
object LiveMapTestTags {
    const val TITLE = "live_map_title"
    const val NO_RIDE = "live_map_no_ride"
    const val SHARE_BUTTON = "live_map_share_button"
    const val STOP_BUTTON = "live_map_stop_button"
    const val CONSENT_DIALOG = "live_map_consent_dialog"
    const val CONSENT_ACCEPT = "live_map_consent_accept"
    const val CONSENT_DECLINE = "live_map_consent_decline"
    const val MEMBER_LIST = "live_map_member_list"
    const val MESSAGE = "live_map_message"
    const val SIGN_IN_CTA = "live_map_sign_in_cta"
    const val SHARING_STATUS = "live_map_sharing_status"
}

/**
 * Live group map (brick 7, D-042): renders the group's member pins with
 * freshness labels and owns the rider's own foreground-only share session.
 *
 * Contracts:
 * - Opening/returning loads the ride + starts observing — it never starts
 *   sharing and never requests location permission (D-042).
 * - Sharing starts only via the consent dialog → system permission prompt
 *   → session chain ([LiveMapViewModel.requestStartSharing]).
 * - `ON_STOP` pauses publishing and deletes the rider's own document;
 *   `ON_START` re-validates permission + ride before resuming an opted-in
 *   session — never silent collection.
 * - Expired pins are not rendered; Fresh/Stale pins always carry a text
 *   label (D-013).
 */
@Composable
fun LiveMapScreen(
    groupId: String,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
    liveMapViewModel: LiveMapViewModel = koinViewModel(),
    mapViewModel: MapViewModel = koinViewModel(),
) {
    val authState by liveMapViewModel.authState.collectAsState()
    val uiState by liveMapViewModel.uiState.collectAsState()
    val mapState by mapViewModel.state.collectAsState()
    var showConsent by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Load only — never a side-effecting share start (D-042). Re-fires when
    // the auth session resolves so a cold start restores authoritative state.
    LaunchedEffect(authState, groupId) {
        if (authState is AuthState.SignedIn) {
            mapViewModel.start()
            liveMapViewModel.load(groupId)
        }
    }

    // Foreground/background lifecycle (D-042): pause on stop, re-validate
    // and resume on start only if the rider had opted in.
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_STOP -> liveMapViewModel.onBackgrounded()
                    Lifecycle.Event.ON_START -> liveMapViewModel.onForegrounded()
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    when (authState) {
        AuthState.SignedOut,
        is AuthState.Error,
        -> {
            LiveMapSignedOutGate(onSignIn = onSignIn, modifier = modifier)
        }

        AuthState.Restoring,
        is AuthState.Loading,
        -> {
            LoadingState(label = "Restoring your session…", modifier = modifier)
        }

        is AuthState.SignedIn -> {
            LiveMapSignedInContent(
                uiState = uiState,
                mapState = mapState,
                mapViewModel = mapViewModel,
                onShare = { showConsent = true },
                onStop = { liveMapViewModel.stopSharing() },
                onRetry = { liveMapViewModel.load(groupId, force = true) },
                onClearMessage = { liveMapViewModel.clearMessage() },
                modifier = modifier,
            )
        }
    }

    if (showConsent) {
        LiveShareConsentDialog(
            onAccept = {
                showConsent = false
                liveMapViewModel.requestStartSharing()
            },
            onDecline = { showConsent = false },
        )
    }
}

@Composable
private fun LiveMapSignedInContent(
    uiState: LiveMapUiState,
    mapState: com.riderapp.app.feature.map.MapUiState,
    mapViewModel: MapViewModel,
    onShare: () -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onClearMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (uiState) {
        is LiveMapUiState.Loading -> {
            LoadingState(label = "Loading the live map…", modifier = modifier)
        }

        is LiveMapUiState.Error -> {
            ErrorState(
                title = "Couldn't load the live map",
                description = uiState.message,
                onRetry = onRetry,
                modifier = modifier,
            )
        }

        is LiveMapUiState.Loaded -> {
            val nowMillis = Clock.System.now().toEpochMilliseconds()
            val pins = buildLivePins(uiState.members, nowMillis)
            val markers =
                pins.map { pin ->
                    MapMarker(
                        id = pin.uid,
                        position = GeoPoint(pin.latitude, pin.longitude),
                        title = pin.freshnessLabel,
                    )
                }
            Column(modifier = modifier.fillMaxSize()) {
                // Map first (primary surface, same layout as Home); status and
                // controls sit below in a fixed column so they never obscure it.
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
                    markers = markers,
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
                            .verticalScroll(rememberScrollState())
                            .padding(Spacing.S16),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.S8),
                ) {
                    Text(
                        text = "Live group map",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .testTag(LiveMapTestTags.TITLE),
                    )
                    LiveMapOneShotMessage(uiState.message, onClear = onClearMessage)

                    if (uiState.fromCache) {
                        OfflineNotice(message = "You're offline — showing saved locations.")
                    }

                    if (!uiState.rideActive) {
                        Text(
                            text = "No active ride",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .testTag(LiveMapTestTags.NO_RIDE),
                        )
                        Text(
                            text = "Start a ride for this group to see live locations.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        SharingControls(
                            sharing = uiState.sharing,
                            onShare = onShare,
                            onStop = onStop,
                        )
                        MemberList(members = uiState.members, nowMillis = nowMillis)
                    }
                }
            }
        }
    }
}

@Composable
private fun SharingControls(
    sharing: SharingState,
    onShare: () -> Unit,
    onStop: () -> Unit,
) {
    val sharingStatus =
        when (sharing) {
            SharingState.NotShared -> "You're not sharing your location."
            SharingState.RequestingPermission -> "Waiting for location permission…"
            SharingState.Active -> "Sharing your location with the group."
            SharingState.Stopped -> "Sharing is paused."
        }
    Text(
        text = sharingStatus,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(LiveMapTestTags.SHARING_STATUS),
    )
    when (sharing) {
        SharingState.NotShared,
        SharingState.Stopped,
        -> {
            Button(
                onClick = onShare,
                modifier =
                    Modifier
                        .widthIn(max = Size.ContentMaxWidth)
                        .fillMaxWidth()
                        .testTag(LiveMapTestTags.SHARE_BUTTON),
            ) {
                Text("Share my location", style = MaterialTheme.typography.labelLarge)
            }
        }

        SharingState.RequestingPermission,
        SharingState.Active,
        -> {
            OutlinedButton(
                onClick = onStop,
                enabled = sharing == SharingState.Active,
                modifier =
                    Modifier
                        .widthIn(max = Size.ContentMaxWidth)
                        .fillMaxWidth()
                        .testTag(LiveMapTestTags.STOP_BUTTON),
            ) {
                Text("Stop sharing", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun MemberList(
    members: List<SharedRiderLocation>,
    nowMillis: Long,
) {
    if (members.isEmpty()) {
        Text(
            text = "Nobody has shared a location yet.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        return
    }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(LiveMapTestTags.MEMBER_LIST),
        verticalArrangement = Arrangement.spacedBy(Spacing.S4),
    ) {
        members.forEach { member ->
            MemberRow(member = member, nowMillis = nowMillis)
        }
    }
}

@Composable
private fun MemberRow(
    member: SharedRiderLocation,
    nowMillis: Long,
    modifier: Modifier = Modifier,
) {
    val freshness = freshnessAt(member.updatedAtMillis, nowMillis)
    Card(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(Spacing.S8),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = member.uid.take(6) + "…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = freshnessLabel(freshness),
                style = MaterialTheme.typography.labelMedium,
                color = freshnessColor(freshness),
            )
        }
    }
}

internal fun freshnessLabel(freshness: LocationFreshness): String =
    when (freshness) {
        LocationFreshness.Fresh -> "Updated just now"
        LocationFreshness.Stale -> "Updated a moment ago"
        LocationFreshness.Expired -> "Location expired"
    }

@Composable
private fun freshnessColor(freshness: LocationFreshness) =
    when (freshness) {
        LocationFreshness.Fresh -> MaterialTheme.colorScheme.primary
        LocationFreshness.Stale -> MaterialTheme.colorScheme.tertiary
        LocationFreshness.Expired -> MaterialTheme.colorScheme.error
    }

/**
 * Explicit consent dialog shown BEFORE the system permission prompt
 * (D-042): explains who can see the rider, that sharing is foreground-only,
 * and how to stop. Decline is a first-class path — never a dead end.
 */
@Composable
private fun LiveShareConsentDialog(
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDecline,
        modifier = Modifier.testTag(LiveMapTestTags.CONSENT_DIALOG),
        title = { Text("Share your location?") },
        text = {
            Text(
                text =
                    "Your position will be visible to members of this group " +
                        "while a ride is active and you're using the app. " +
                        "Sharing stops when you tap Stop, when the ride ends, " +
                        "or when you background the app — it never runs in " +
                        "the background.",
            )
        },
        confirmButton = {
            TextButton(
                onClick = onAccept,
                modifier = Modifier.testTag(LiveMapTestTags.CONSENT_ACCEPT),
            ) {
                Text("Share")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDecline,
                modifier = Modifier.testTag(LiveMapTestTags.CONSENT_DECLINE),
            ) {
                Text("Not now")
            }
        },
    )
}

@Composable
private fun LiveMapSignedOutGate(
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
                text = "Sign in to see the live map",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Live locations are shared with the group and require an account.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onSignIn,
                modifier = Modifier.testTag(LiveMapTestTags.SIGN_IN_CTA),
            ) {
                Text("Sign in", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** One-shot banner: shown while set, auto-dismissed, and cleared by the ViewModel. */
@Composable
private fun LiveMapOneShotMessage(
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
                .testTag(LiveMapTestTags.MESSAGE),
    )
    LaunchedEffect(message) {
        delay(6_000)
        onClear()
    }
}
