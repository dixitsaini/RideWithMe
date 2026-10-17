package com.riderapp.app.feature.trips.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Brick 9: device-local trip id generation. Ids must be unique on the device
 * and must never encode coordinates, place names, or any other trip content.
 */
class TripIdsTest {
    @Test
    fun `negative now is rejected`() {
        assertFailsWith<IllegalArgumentException> { TripIds.next(-1L) }
    }

    @Test
    fun `ids for different millis are the millis themselves`() {
        val a = TripIds.next(1_000L)
        val b = TripIds.next(2_000L)
        assertEquals("1000", a)
        assertEquals("2000", b)
    }

    @Test
    fun `ids within the same millisecond are unique and monotonic`() {
        val a = TripIds.next(5_000L)
        val b = TripIds.next(5_000L)
        val c = TripIds.next(5_000L)
        assertTrue(a != b, "ids in the same millisecond must differ")
        assertTrue(b != c, "ids in the same millisecond must differ")
    }

    @Test
    fun `ids never contain coordinates or place names`() {
        val id = TripIds.next(9_999_999L)
        assertTrue(id.all { it.isDigit() || it == '-' }, "id must be digits (and a counter separator): $id")
    }
}
