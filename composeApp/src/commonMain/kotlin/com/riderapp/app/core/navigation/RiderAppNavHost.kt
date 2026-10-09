package com.riderapp.app.core.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.riderapp.app.feature.home.HomeScreen
import com.riderapp.app.feature.shell.ShellInfoScreen

object AppTestTags {
    const val SHELL_TOP_BAR = "shell_top_bar"
    const val SHELL_INFO_BUTTON = "shell_info_button"
}

/**
 * Minimal app shell: top bar + single-level navigation.
 * Feature bricks replace placeholder destinations with real journey screens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RiderAppNavHost(modifier: Modifier = Modifier) {
    val navController = rememberNavController()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Rider App") },
                modifier = Modifier.testTag(AppTestTags.SHELL_TOP_BAR),
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        titleContentColor = MaterialTheme.colorScheme.onPrimary,
                        actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                actions = {
                    IconButton(
                        onClick = {
                            navController.navigate(Destination.ShellInfo.route) {
                                launchSingleTop = true
                            }
                        },
                        modifier = Modifier.testTag(AppTestTags.SHELL_INFO_BUTTON),
                    ) {
                        Text(
                            text = "i",
                            style = MaterialTheme.typography.titleMedium,
                            modifier =
                                Modifier.semantics {
                                    contentDescription = "About this build"
                                },
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Destination.Home.route,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(Destination.Home.route) {
                HomeScreen(
                    onOpenShellInfo = {
                        navController.navigate(Destination.ShellInfo.route) {
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(Destination.ShellInfo.route) {
                ShellInfoScreen(
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
