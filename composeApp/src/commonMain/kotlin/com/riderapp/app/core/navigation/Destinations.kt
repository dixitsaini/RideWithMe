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

    // Auth destinations
    data object SignIn : Destination("sign-in")

    data object Register : Destination("register")

    data object ResetPassword : Destination("reset-password")

    data object EmailVerification : Destination("email-verification")

    // Group destinations (brick 5)
    data object Groups : Destination("groups")

    data object CreateOrJoinGroup : Destination("create-or-join-group")

    data object GroupDetails : Destination("group-details/{groupId}")
}

/**
 * Route helper for [Destination.GroupDetails]. The id comes from this app's
 * own Firestore documents (URL-safe auto-ids), never from free-form input.
 */
fun groupDetailsRoute(groupId: String): String = "group-details/$groupId"

val allDestinations: List<Destination> =
    listOf(
        Destination.Home,
        Destination.ShellInfo,
        Destination.SignIn,
        Destination.Register,
        Destination.ResetPassword,
        Destination.EmailVerification,
        Destination.Groups,
        Destination.CreateOrJoinGroup,
        Destination.GroupDetails,
    )
