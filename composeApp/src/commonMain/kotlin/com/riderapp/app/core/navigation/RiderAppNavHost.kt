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
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.savedstate.read
import com.riderapp.app.core.designsystem.components.AppIcons
import com.riderapp.app.feature.auth.ui.EmailVerificationScreen
import com.riderapp.app.feature.auth.ui.RegisterScreen
import com.riderapp.app.feature.auth.ui.ResetPasswordScreen
import com.riderapp.app.feature.auth.ui.SignInScreen
import com.riderapp.app.feature.groups.ui.CreateOrJoinGroupScreen
import com.riderapp.app.feature.groups.ui.GroupDetailsScreen
import com.riderapp.app.feature.groups.ui.GroupsScreen
import com.riderapp.app.feature.home.HomeScreen
import com.riderapp.app.feature.liveLocation.ui.LiveMapScreen
import com.riderapp.app.feature.navigation.ui.NavigationScreen
import com.riderapp.app.feature.ride.ui.RideScreen
import com.riderapp.app.feature.shell.ShellInfoScreen
import com.riderapp.app.feature.trips.ui.TripDetailScreen
import com.riderapp.app.feature.trips.ui.TripHistoryScreen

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

    fun navigateToAndClear(route: String) {
        navController.navigate(route) {
            launchSingleTop = true
            popUpTo(Destination.Home.route) { inclusive = true }
        }
    }

    /**
     * After sign-in/verification, return to the groups list when the journey
     * started there (the groups screen is the sign-in entry point in this
     * build); otherwise fall back to clearing to Home — the brick-4 contract.
     */
    fun returnAfterSignIn() {
        if (navController.popBackStack(Destination.Groups.route, inclusive = false)) {
            return
        }
        navigateToAndClear(Destination.Home.route)
    }

    /** Opens group detail with the list beneath it, dropping intermediate steps. */
    fun navigateToGroup(groupId: String) {
        navController.navigate(groupDetailsRoute(groupId)) {
            popUpTo(Destination.Groups.route) { inclusive = false }
            launchSingleTop = true
        }
    }

    /** Opens the group's ride screen with group detail beneath it (Back returns there). */
    fun navigateToRide(groupId: String) {
        navController.navigate(rideRoute(groupId)) {
            launchSingleTop = true
        }
    }

    /** Opens the group's live map with the ride screen beneath it (Back returns there). */
    fun navigateToLiveMap(groupId: String) {
        navController.navigate(liveMapRoute(groupId)) {
            launchSingleTop = true
        }
    }

    /** Opens active navigation. The route was handed to the session before this call. */
    fun navigateToNavigation() {
        navController.navigate(Destination.Navigation.route) {
            launchSingleTop = true
        }
    }

    /** Opens the device-local trip history. */
    fun navigateToTripHistory() {
        navController.navigate(Destination.TripHistory.route) {
            launchSingleTop = true
        }
    }

    /** Opens one recorded trip with the history beneath it (Back returns there). */
    fun navigateToTripDetail(tripId: String) {
        navController.navigate(tripDetailRoute(tripId)) {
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
                    onOpenGroups = { navigateTo(Destination.Groups.route) },
                    onOpenTrips = { navigateToTripHistory() },
                    onStartNavigation = { navigateToNavigation() },
                )
            }
            composable(Destination.ShellInfo.route) {
                ShellInfoScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Destination.SignIn.route) {
                SignInScreen(
                    onNavigateToRegister = { navigateTo(Destination.Register.route) },
                    onNavigateToResetPassword = { navigateTo(Destination.ResetPassword.route) },
                    onSignedIn = { returnAfterSignIn() },
                )
            }
            composable(Destination.Register.route) {
                RegisterScreen(
                    onNavigateToSignIn = { navigateTo(Destination.SignIn.route) },
                    onSignedIn = { returnAfterSignIn() },
                )
            }
            composable(Destination.ResetPassword.route) {
                ResetPasswordScreen(
                    onNavigateToSignIn = { navigateTo(Destination.SignIn.route) },
                    onResetSent = { navigateTo(Destination.SignIn.route) },
                )
            }
            composable(Destination.EmailVerification.route) {
                EmailVerificationScreen(
                    onVerified = { returnAfterSignIn() },
                    onResendVerification = { /* handled by viewModel */ },
                    onSignOut = { navigateToAndClear(Destination.SignIn.route) },
                )
            }
            composable(Destination.Groups.route) {
                GroupsScreen(
                    onCreateOrJoin = { navigateTo(Destination.CreateOrJoinGroup.route) },
                    onOpenGroup = { groupId -> navigateToGroup(groupId) },
                    onSignIn = { navigateTo(Destination.SignIn.route) },
                )
            }
            composable(Destination.CreateOrJoinGroup.route) {
                CreateOrJoinGroupScreen(
                    onJoined = { groupId -> navigateToGroup(groupId) },
                    onCreated = { groupId -> navigateToGroup(groupId) },
                )
            }
            composable(
                route = Destination.GroupDetails.route,
                arguments = listOf(navArgument("groupId") { type = NavType.StringType }),
            ) { entry ->
                val groupId = entry.arguments?.read { getString("groupId") }.orEmpty()
                GroupDetailsScreen(
                    groupId = groupId,
                    onLeft = {
                        navController.popBackStack(Destination.Groups.route, inclusive = false)
                    },
                    onOpenRide = { navigateToRide(groupId) },
                )
            }
            composable(
                route = Destination.Ride.route,
                arguments = listOf(navArgument("groupId") { type = NavType.StringType }),
            ) { entry ->
                val groupId = entry.arguments?.read { getString("groupId") }.orEmpty()
                RideScreen(
                    groupId = groupId,
                    onSignIn = { returnAfterSignIn() },
                    onOpenLiveMap = { navigateToLiveMap(groupId) },
                )
            }
            composable(
                route = Destination.LiveMap.route,
                arguments = listOf(navArgument("groupId") { type = NavType.StringType }),
            ) { entry ->
                val groupId = entry.arguments?.read { getString("groupId") }.orEmpty()
                LiveMapScreen(
                    groupId = groupId,
                    onSignIn = { returnAfterSignIn() },
                )
            }
            composable(Destination.Navigation.route) {
                NavigationScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Destination.TripHistory.route) {
                TripHistoryScreen(
                    onOpenTrip = { tripId -> navigateToTripDetail(tripId) },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = Destination.TripDetail.route,
                arguments = listOf(navArgument("tripId") { type = NavType.StringType }),
            ) { entry ->
                val tripId = entry.arguments?.read { getString("tripId") }.orEmpty()
                TripDetailScreen(
                    tripId = tripId,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
