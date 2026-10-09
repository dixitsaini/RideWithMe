package com.riderapp.app.core.navigation

/**
 * Navigation destinations owned by core:navigation (route strings only;
 * domain ownership of features stays in feature packages).
 */
sealed class Destination(
    val route: String,
) {
    data object Home : Destination("home")

    data object ShellInfo : Destination("shell-info")
}

val allDestinations: List<Destination> =
    listOf(
        Destination.Home,
        Destination.ShellInfo,
    )
