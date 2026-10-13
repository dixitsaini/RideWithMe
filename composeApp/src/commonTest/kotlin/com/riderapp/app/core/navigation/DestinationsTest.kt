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
}
