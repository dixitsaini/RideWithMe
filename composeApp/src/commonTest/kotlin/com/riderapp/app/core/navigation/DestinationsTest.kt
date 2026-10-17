package com.riderapp.app.core.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DestinationsTest {
    @Test
    fun `destination routes are unique`() {
        val routes = allDestinations.map { it.route }
        assertEquals(routes.size, routes.toSet().size, "routes must be unique: $routes")
    }

    @Test
    fun `home is the start destination contract`() {
        assertEquals("home", Destination.Home.route)
    }

    @Test
    fun `shell info destination exists`() {
        assertTrue(allDestinations.any { it.route == "shell-info" })
    }

    @Test
    fun `brick 5 group destinations exist`() {
        assertTrue(allDestinations.any { it.route == "groups" })
        assertTrue(allDestinations.any { it.route == "create-or-join-group" })
        assertTrue(allDestinations.any { it.route == "group-details/{groupId}" })
    }

    @Test
    fun `group details route helper fills the placeholder`() {
        assertEquals("group-details/abc123", groupDetailsRoute("abc123"))
        assertTrue(allDestinations.none { it.route == groupDetailsRoute("abc123") })
    }

    @Test
    fun `brick 6 ride destination exists`() {
        assertTrue(allDestinations.any { it.route == "ride/{groupId}" })
    }

    @Test
    fun `ride route helper fills the placeholder`() {
        assertEquals("ride/abc123", rideRoute("abc123"))
        // The concrete route is never registered as a destination pattern.
        assertTrue(allDestinations.none { it.route == rideRoute("abc123") })
    }

    @Test
    fun `brick 7 live map destination exists`() {
        assertTrue(allDestinations.any { it.route == "live-map/{groupId}" })
    }

    @Test
    fun `live map route helper fills the placeholder`() {
        assertEquals("live-map/abc123", liveMapRoute("abc123"))
        // The concrete route is never registered as a destination pattern.
        assertTrue(allDestinations.none { it.route == liveMapRoute("abc123") })
    }

    @Test
    fun `brick 9 adds navigation and trip destinations`() {
        assertTrue(allDestinations.any { it.route == "navigation" })
        assertTrue(allDestinations.any { it.route == "trip-history" })
        assertTrue(allDestinations.any { it.route == "trip-detail/{tripId}" })
    }

    @Test
    fun `trip detail route helper fills the placeholder`() {
        assertEquals("trip-detail/abc123", tripDetailRoute("abc123"))
        // The concrete route is never registered as a destination pattern.
        assertTrue(allDestinations.none { it.route == tripDetailRoute("abc123") })
    }

    @Test
    fun `registered destination set matches the current brick`() {
        // Update this set when a brick adds a real screen destination.
        val expectedRoutes =
            setOf(
                "home",
                "shell-info",
                "sign-in",
                "register",
                "reset-password",
                "email-verification",
                "groups",
                "create-or-join-group",
                "group-details/{groupId}",
                "ride/{groupId}",
                "live-map/{groupId}",
                "navigation",
                "trip-history",
                "trip-detail/{tripId}",
            )
        assertEquals(expectedRoutes, allDestinations.map { it.route }.toSet(), "registered destinations must match the current brick")
    }
}
