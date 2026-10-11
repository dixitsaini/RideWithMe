package com.riderapp.app.feature.location.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.location.FixAgeFormat
import com.riderapp.app.feature.location.LocationPrecision
import com.riderapp.app.feature.location.LocationUiState

object LocationTestTags {
    const val CARD = "location_card"
    const val STATUS_TEXT = "location_status_text"
    const val CONTINUE_EDUCATION = "location_continue_education"
    const val ASK_AGAIN = "location_ask_again"
    const val ACQUIRE = "location_acquire"
    const val RETRY = "location_retry"
    const val RECHECK = "location_recheck"
    const val OPEN_APP_SETTINGS = "location_open_app_settings"
    const val OPEN_LOCATION_SETTINGS = "location_open_location_settings"
}

/**
 * Location status card for the Home shell (brick 2 §5). Renders every
 * documented state of [LocationUiState] from explicit state — never from
 * visibility inference (blueprint 01 §6).
 *
 * Privacy: shows accuracy/freshness/source metadata only. Raw coordinates
 * are never rendered (blueprint D-011).
 * Accessibility: status text is a polite live region; all actions are real,
 * labeled buttons at the design-system touch-target floor.
 */
@Composable
fun LocationStatusSection(
    state: LocationUiState,
    onEducationContinue: () -> Unit,
    onAskAgain: () -> Unit,
    onAcquireLocation: () -> Unit,
    onRecheck: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .testTag(LocationTestTags.CARD),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = Spacing.S2,
    ) {
        Column(
            modifier =
                Modifier
                    .padding(Spacing.S24)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(Spacing.S12),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (state) {
                is LocationUiState.Checking -> {
                    StatusRow(label = "Checking location status…") { Progress() }
                }

                is LocationUiState.ExplainingPermission -> {
                    StatusCopy(
                        title = "See where you are",
                        body =
                            "Rider App uses your location to show you on the map and keep " +
                                "your group together during a ride. Nothing is collected or " +
                                "shared until you continue.",
                    ) {
                        PrimaryButton(
                            text = "Continue",
                            testTag = LocationTestTags.CONTINUE_EDUCATION,
                            onClick = onEducationContinue,
                        )
                    }
                }

                is LocationUiState.RequestingPermission -> {
                    StatusRow(label = "Waiting for your response to the system prompt…") { Progress() }
                }

                is LocationUiState.PermissionDenied -> {
                    StatusCopy(
                        title = "Location permission denied",
                        body =
                            "You can still use the app, but maps and rides won't be able " +
                                "to find you.",
                    ) {
                        PrimaryButton(
                            text = "Ask for location again",
                            testTag = LocationTestTags.ASK_AGAIN,
                            onClick = onAskAgain,
                        )
                    }
                }

                is LocationUiState.PermissionBlocked -> {
                    StatusCopy(
                        title = "Location access is turned off",
                        body = "Location permission is blocked for this app. Turn it on in system settings.",
                    ) {
                        PrimaryButton(
                            text = "Open app settings",
                            testTag = LocationTestTags.OPEN_APP_SETTINGS,
                            onClick = onOpenAppSettings,
                        )
                    }
                }

                is LocationUiState.ServicesDisabled -> {
                    StatusCopy(
                        title = "Device location is turned off",
                        body = "Turn on location services, then check again.",
                    ) {
                        PrimaryButton(
                            text = "Open location settings",
                            testTag = LocationTestTags.OPEN_LOCATION_SETTINGS,
                            onClick = onOpenLocationSettings,
                        )
                        SecondaryButton(
                            text = "Check again",
                            testTag = LocationTestTags.RECHECK,
                            onClick = onRecheck,
                        )
                    }
                }

                is LocationUiState.Ready -> {
                    StatusCopy(
                        title = "Location access granted",
                        body =
                            precisionLabel(state.precision) +
                                " · Get your current location when you're ready.",
                    ) {
                        PrimaryButton(
                            text = "Get current location",
                            testTag = LocationTestTags.ACQUIRE,
                            onClick = onAcquireLocation,
                        )
                    }
                }

                is LocationUiState.RetrievingCurrent -> {
                    StatusRow(label = "Getting your current location…") { Progress() }
                }

                is LocationUiState.CurrentAvailable -> {
                    StatusCopy(
                        title = "Current location",
                        body =
                            "Accurate to about ${formatAccuracy(state.fix.accuracyMeters)} · " +
                                "updated ${FixAgeFormat.labelFromAge(state.ageMillis)}" +
                                " · source: ${state.fix.source.name.lowercase()}",
                    ) {
                        SecondaryButton(
                            text = "Refresh",
                            testTag = LocationTestTags.RETRY,
                            onClick = onAcquireLocation,
                        )
                    }
                }

                is LocationUiState.LastKnownStale -> {
                    StatusCopy(
                        title = "Last known location",
                        body =
                            "We couldn't get a fresh fix. Your location from " +
                                "${FixAgeFormat.labelFromAge(state.ageMillis)} " +
                                "may be out of date.",
                    ) {
                        PrimaryButton(
                            text = "Try for current location",
                            testTag = LocationTestTags.RETRY,
                            onClick = onAcquireLocation,
                        )
                    }
                }

                is LocationUiState.Unavailable -> {
                    StatusCopy(
                        title = "Couldn't get your location",
                        body = "No location fix is available right now. Try again in the open.",
                    ) {
                        PrimaryButton(
                            text = "Try again",
                            testTag = LocationTestTags.RETRY,
                            onClick = onAcquireLocation,
                        )
                    }
                }

                is LocationUiState.RecoverableError -> {
                    StatusCopy(
                        title = "Something interrupted location",
                        body = "This can happen when ${state.reason}. You can try again.",
                    ) {
                        PrimaryButton(
                            text = "Try again",
                            testTag = LocationTestTags.RETRY,
                            onClick = onAcquireLocation,
                        )
                    }
                }

                is LocationUiState.PlatformNotImplemented -> {
                    StatusCopy(
                        title = "Location isn't set up in this build",
                        body = state.reason,
                    )
                }
            }
        }
    }
}

@Composable
private fun Progress() {
    CircularProgressIndicator(
        modifier = Modifier.size(Size.IndicatorMd),
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun StatusRow(
    label: String,
    content: @Composable () -> Unit,
) {
    content()
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag(LocationTestTags.STATUS_TEXT),
    )
}

@Composable
private fun StatusCopy(
    title: String,
    body: String,
    actions: @Composable () -> Unit = {},
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(LocationTestTags.STATUS_TEXT),
    )
    Text(
        text = body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    actions()
}

@Composable
private fun PrimaryButton(
    text: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(testTag),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun SecondaryButton(
    text: String,
    testTag: String,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(testTag),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** "35 m", "1.2 km", or a neutral label when the platform reports no accuracy. */
internal fun formatAccuracy(accuracyMeters: Float): String =
    when {
        accuracyMeters <= 0f -> {
            "unknown accuracy"
        }

        accuracyMeters < 1000f -> {
            "${accuracyMeters.toInt()} m"
        }

        else -> {
            // Common code: no String.format (JVM-only); tenth-km precision is enough.
            val km = accuracyMeters / 1000f
            val whole = km.toInt()
            val tenths = ((km - whole) * 10f).toInt()
            "$whole.$tenths km"
        }
    }

internal fun precisionLabel(precision: LocationPrecision): String =
    when (precision) {
        LocationPrecision.Precise -> "Precise location"
        LocationPrecision.Approximate -> "Approximate location"
    }
