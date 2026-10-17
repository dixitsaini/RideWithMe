package com.riderapp.app.feature.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing

object ShellInfoTestTags {
    const val HEADING = "shell_info_heading"
    const val BODY = "shell_info_body"
}

/**
 * Static build/shell information. No fabricated environment or account data.
 *
 * Scrollable and width-capped so content survives font scaling and short
 * (landscape) windows. Back is available in the toolbar and via system Back;
 * the in-content button is the same single popBackStack action.
 */
@Composable
fun ShellInfoScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopStart,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = Size.ContentMaxWidth)
                    .fillMaxWidth()
                    .padding(Spacing.S24),
            verticalArrangement = Arrangement.spacedBy(Spacing.S16),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = "About this build",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .semantics { heading() }
                        .testTag(ShellInfoTestTags.HEADING),
            )
            Text(
                text =
                    "Map-first riding app in early development. Foundation surfaces are in " +
                        "place — the home map with its explicit setup state, destination " +
                        "planning with honest unavailable reasons, location onboarding, and " +
                        "the groups, rides, and device-local trip screens — and every " +
                        "unconfigured service reports itself instead of crashing. Live " +
                        "Maps/Places/Routes responses, Firebase-backed sign-in, ride state, " +
                        "and location sharing still need owner configuration and are not " +
                        "working in this build.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(ShellInfoTestTags.BODY),
            )
            TextButton(onClick = onBack) {
                Text(
                    text = "Back",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}
