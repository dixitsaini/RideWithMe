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
}
