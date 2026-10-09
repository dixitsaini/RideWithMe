package com.riderapp.app.feature.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.riderapp.app.core.designsystem.tokens.Spacing

object ShellInfoTestTags {
    const val BODY = "shell_info_body"
}

/** Static build/shell information. No fabricated environment or account data. */
@Composable
fun ShellInfoScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(Spacing.Lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.Md),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            text = "About this build",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text =
                "Development foundation of the Rider App KMP client. " +
                    "No accounts, maps, or ride features are connected yet.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(ShellInfoTestTags.BODY),
        )
        TextButton(onClick = onBack) {
            Text("Back")
        }
    }
}
