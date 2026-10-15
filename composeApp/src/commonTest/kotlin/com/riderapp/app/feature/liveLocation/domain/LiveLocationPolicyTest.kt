package com.riderapp.app.feature.liveLocation.domain

import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.FixSource
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationFix
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Brick 7 [LiveLocationPolicy.shouldPublish] tests: the pure publish gate
 * over rate floor, movement threshold, heartbeat, and out-of-order fixes
 * (D-042). Fixed inputs only — no clock, no provider.
 */
class LiveLocationPolicyTest {
    private val origin = GeoPoint(12.9716, 77.5946)
    private val north10m = GeoPoint(12.97169, 77.5946) // ~10 m north, below threshold
    private val north30m = GeoPoint(12.97187, 77.5946) // ~30 m north, above threshold

    private fun fix(
        point: GeoPoint = origin,
        timestampMillis: Long,
    ) = LocationFix(
        point = point,
        accuracyMeters = 5f,
        timestampMillis = timestampMillis,
        source = FixSource.Fused,
        recency = FixRecency.Current,
    )

    @Test
    fun `first fix always publishes`() {
        assertTrue(
            LiveLocationPolicy.shouldPublish(
                lastPublishedAtMillis = null,
                lastPublishedPoint = null,
                nowMillis = 0L,
                fix = fix(timestampMillis = 0L),
            ),
        )
    }

    @Test
    fun `rate floor blocks a second publish sooner than the minimum interval`() {
        assertFalse(
            LiveLocationPolicy.shouldPublish(
                lastPublishedAtMillis = 0L,
                lastPublishedPoint = origin,
                nowMillis = 1_000L,
                fix = fix(point = north30m, timestampMillis = 1_000L),
            ),
        )
    }

    @Test
    fun `movement over the threshold publishes after the rate floor`() {
        assertTrue(
            LiveLocationPolicy.shouldPublish(
                lastPublishedAtMillis = 0L,
                lastPublishedPoint = origin,
                nowMillis = 6_000L,
                fix = fix(point = north30m, timestampMillis = 6_000L),
            ),
        )
    }

    @Test
    fun `movement below the threshold does not publish before the heartbeat`() {
        assertFalse(
            LiveLocationPolicy.shouldPublish(
                lastPublishedAtMillis = 0L,
                lastPublishedPoint = origin,
                nowMillis = 6_000L,
                fix = fix(point = north10m, timestampMillis = 6_000L),
            ),
        )
    }

    @Test
    fun `heartbeat publishes when stationary after the heartbeat interval`() {
        assertTrue(
            LiveLocationPolicy.shouldPublish(
                lastPublishedAtMillis = 0L,
                lastPublishedPoint = origin,
                nowMillis = LiveLocationPolicy.HEARTBEAT_INTERVAL_MS,
                fix = fix(point = origin, timestampMillis = LiveLocationPolicy.HEARTBEAT_INTERVAL_MS),
            ),
        )
    }

    @Test
    fun `an out-of-order fix never regresses the store`() {
        assertFalse(
            LiveLocationPolicy.shouldPublish(
                lastPublishedAtMillis = 10_000L,
                lastPublishedPoint = origin,
                nowMillis = 20_000L,
                fix = fix(point = north30m, timestampMillis = 5_000L),
            ),
        )
    }

    @Test
    fun `exactly at the heartbeat interval a stationary fix publishes`() {
        assertTrue(
            LiveLocationPolicy.shouldPublish(
                lastPublishedAtMillis = 0L,
                lastPublishedPoint = origin,
                nowMillis = LiveLocationPolicy.HEARTBEAT_INTERVAL_MS,
                fix = fix(point = origin, timestampMillis = LiveLocationPolicy.HEARTBEAT_INTERVAL_MS),
            ),
        )
    }
}
