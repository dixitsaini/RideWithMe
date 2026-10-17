package com.riderapp.app.feature.trips.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Brick 10: the single rename contract shared by the use case and the UI.
 * Trim + explicit rejection; the store never receives a fabricated name.
 */
class TripNameRulesTest {
    @Test
    fun `leading and trailing whitespace is trimmed`() {
        assertEquals("Evening ride", TripNameRules.normalizeOrReject("  Evening ride  "))
    }

    @Test
    fun `whitespace-only input is rejected`() {
        assertNull(TripNameRules.normalizeOrReject("   "))
    }

    @Test
    fun `empty input is rejected`() {
        assertNull(TripNameRules.normalizeOrReject(""))
    }

    @Test
    fun `a name beyond the bound is rejected, not truncated`() {
        assertNull(TripNameRules.normalizeOrReject("a".repeat(TripNameRules.MAX_LENGTH + 1)))
    }

    @Test
    fun `a name exactly at the bound is accepted`() {
        assertEquals("z".repeat(TripNameRules.MAX_LENGTH), TripNameRules.normalizeOrReject("z".repeat(TripNameRules.MAX_LENGTH)))
    }
}
