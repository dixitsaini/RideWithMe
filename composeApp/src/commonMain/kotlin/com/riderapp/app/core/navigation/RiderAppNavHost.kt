package com.riderapp.app.core.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.riderapp.app.core.designsystem.components.AppIcons
import com.riderapp.app.feature.home.HomeScreen
import com.riderapp.app.feature.shell.ShellInfoScreen

object AppTestTags {
    const val SHELL_TOP_BAR = "shell_top_bar"
    const val SHELL_INFO_BUTTON = "shell_info_button"
    const val SHELL_BACK_BUTTON = "shell_back_button"
}

/**
 * Minimal app shell: top bar + single-level navigation.
 *
 * Top-bar contract (blueprint 07 §7.1):
 * - Home shows the app title and the About action.
 * - Non-home destinations show a back affordance (in addition to system Back);
 *   the About action is hidden so it cannot relaunch the current screen.
 * Feature bricks replace placeholder destinations with real journey screens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RiderAppNavHost(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val onHome = currentRoute == null || currentRoute == Destination.Home.route

    fun navigateTo(route: String) {
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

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
                        navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                        actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                navigationIcon = {
                    if (!onHome) {
                        IconButton(
                            onClick = { navController.popBackStack() },
                            modifier = Modifier.testTag(AppTestTags.SHELL_BACK_BUTTON),
                        ) {
                            Icon(
                                imageVector = AppIcons.ArrowBack,
                                contentDescription = "Back",
                            )
                        }
                    }
                },
                actions = {
                    if (onHome) {
                        IconButton(
                            onClick = { navigateTo(Destination.ShellInfo.route) },
                            modifier = Modifier.testTag(AppTestTags.SHELL_INFO_BUTTON),
                        ) {
                            Icon(
                                imageVector = AppIcons.Info,
                                contentDescription = "About this build",
                            )
                        }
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
                    onOpenShellInfo = { navigateTo(Destination.ShellInfo.route) },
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
