package com.riderapp.app.feature.map.ui

import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.map.RecenterFailure
import com.riderapp.app.feature.map.RecenterState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Brick 3 §10: recenter status copy must be honest about freshness (stale
 * last-known is always labeled) and always pair color-relevant states with a
 * text label. Pure string assertions — no UI rendering required.
 */
class RecenterStatusFormatTest {
    @Test
    fun idleShowsNothing() {
        assertNull(RecenterStatusFormat.statusText(RecenterState.Idle))
    }

    @Test
    fun currentCenteringStatesAccuracyAndFreshness() {
        val text =
            RecenterStatusFormat.statusText(
                RecenterState.Centered(accuracyMeters = 25f, ageMillis = 5_000L, recency = FixRecency.Current),
            )
        requireNotNull(text)
        assertTrue(text.contains("Centered on your location"), "must state what happened: $text")
        assertTrue(text.contains("25 m"), "must state accuracy: $text")
        assertTrue(text.contains("just now"), "must state freshness: $text")
        assertFalse(text.contains("last known"), "current fix must not be mislabeled: $text")
    }

    @Test
    fun lastKnownCenteringIsExplicitlyLabeledStale() {
        val text =
            RecenterStatusFormat.statusText(
                RecenterState.Centered(accuracyMeters = 40f, ageMillis = 300_000L, recency = FixRecency.LastKnown),
            )
        requireNotNull(text)
        assertTrue(text.contains("last known"), "must state it is not current: $text")
        assertTrue(text.contains("5m ago"), "must state actual age: $text")
        assertTrue(
            text.contains("may be out of date"),
            "stale must be called out (blueprint: never represent stale as live): $text",
        )
    }

    @Test
    fun permissionStatesExplainTheNextStep() {
        val needs = RecenterStatusFormat.statusText(RecenterState.NeedsPermission(canAskAgain = true))
        requireNotNull(needs)
        assertTrue(needs.contains("Allow location"), "must explain the ask: $needs")
        assertEquals(
            "Waiting for your response to the system prompt…",
            RecenterStatusFormat.statusText(RecenterState.RequestingPermission),
        )
        assertEquals("Finding your location…", RecenterStatusFormat.statusText(RecenterState.Locating))
    }

    @Test
    fun everyFailureHasActionableText() {
        val failures =
            listOf(
                RecenterFailure.ServicesDisabled,
                RecenterFailure.PermissionBlocked,
                RecenterFailure.NoFix,
                RecenterFailure.PlatformLocationUnavailable,
                RecenterFailure.ProviderError("play services unavailable"),
            )
        failures.forEach { failure ->
            val text = RecenterStatusFormat.statusText(RecenterState.Unavailable(failure))
            requireNotNull(text) { "failure $failure must render text" }
            assertTrue(text.isNotBlank())
        }
        val providerError =
            RecenterStatusFormat.statusText(
                RecenterState.Unavailable(RecenterFailure.ProviderError("play services unavailable")),
            )
        requireNotNull(providerError)
        assertTrue(
            providerError.contains("play services unavailable"),
            "recoverable error must surface its typed reason: $providerError",
        )
    }

    @Test
    fun controlsAreDisabledOnlyWhileWorkIsInFlight() {
        assertFalse(RecenterStatusFormat.isActionAvailable(RecenterState.Locating))
        assertFalse(RecenterStatusFormat.isActionAvailable(RecenterState.RequestingPermission))
        assertTrue(RecenterStatusFormat.isActionAvailable(RecenterState.Idle))
        assertTrue(RecenterStatusFormat.isActionAvailable(RecenterState.NeedsPermission(canAskAgain = true)))
        assertTrue(
            RecenterStatusFormat.isActionAvailable(
                RecenterState.Unavailable(RecenterFailure.NoFix),
            ),
        )
    }
}
