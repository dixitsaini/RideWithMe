package com.riderapp.app.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.riderapp.app.core.designsystem.tokens.Spacing

object HomeTestTags {
    const val TITLE = "home_title"
    const val SUBTITLE = "home_subtitle"
}

/**
 * Foundation placeholder home. Deliberately shows no fake riders, map,
 * or ride state — real content arrives with later bricks.
 */
@Composable
fun HomeScreen(
    onOpenShellInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.Lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.Md, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Rider App",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.testTag(HomeTestTags.TITLE),
        )
        Text(
            text = "Foundation shell — map, groups, and rides arrive in later milestones.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(HomeTestTags.SUBTITLE),
        )
        Button(
            onClick = onOpenShellInfo,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("home_open_shell_info"),
        ) {
            Text("About this build")
        }
    }
}
