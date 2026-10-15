package com.riderapp.app.feature.liveLocation.domain

import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationFix

/**
 * Publish and freshness policy for live location sharing (brick 7, D-042).
 * Pure values + a pure decision function — no clock, no provider, no
 * storage — so every threshold is unit-testable with a fixed "now".
 *
 * Defaults (numbered per D-042 / task brief):
 * - publish at most every [MIN_UPDATE_INTERVAL_MS] (rate-limit floor)
 * - OR after [MOVEMENT_THRESHOLD_METERS] of travel since the last publish
 * - OR as a [HEARTBEAT_INTERVAL_MS] heartbeat so a stationary member still
 *   shows as present/alive
 * Freshness windows: Fresh ≤ [FRESH_WINDOW_MS], Stale ≤ [STALE_WINDOW_MS],
 * Expired beyond that (see [freshnessAt]).
 */
object LiveLocationPolicy {
    /** Minimum spacing between publishes of the same member, milliseconds. */
    const val MIN_UPDATE_INTERVAL_MS: Long = 5_000L

    /** Distance since last publish that forces an update regardless of time. */
    const val MOVEMENT_THRESHOLD_METERS: Double = 20.0

    /** Maximum silence between publishes while sharing, milliseconds. */
    const val HEARTBEAT_INTERVAL_MS: Long = 30_000L

    /** Age at or below which a shared fix is [LocationFreshness.Fresh]. */
    const val FRESH_WINDOW_MS: Long = 15_000L

    /** Age at or below which a shared fix is [LocationFreshness.Stale]. */
    const val STALE_WINDOW_MS: Long = 120_000L

    /**
     * Whether a new fix should be published, given the last published fix.
     *
     * Rules:
     * 1. Always publish the first fix ([lastPublishedAtMillis] null).
     * 2. Never publish sooner than [MIN_UPDATE_INTERVAL_MS] after the last
     *    publish — a slow or chatty stream cannot bypass the rate floor.
     * 3. After the floor: publish if the member moved at least
     *    [MOVEMENT_THRESHOLD_METERS] (straight-line, last-published point
     *    vs candidate) OR [HEARTBEAT_INTERVAL_MS] has elapsed (stationary
     *    presence signal).
     * 4. A fix whose own timestamp is older than the last published one is
     *    ignored (out-of-order stream items never regress the store).
     *
     * Pure: no I/O, no clock — [nowMillis] and [fix] supply all inputs.
     */
    fun shouldPublish(
        lastPublishedAtMillis: Long?,
        lastPublishedPoint: GeoPoint?,
        nowMillis: Long,
        fix: LocationFix,
    ): Boolean {
        if (lastPublishedAtMillis == null) return true
        if (fix.timestampMillis < lastPublishedAtMillis) return false
        val sinceLastPublishMs = nowMillis - lastPublishedAtMillis
        if (sinceLastPublishMs < MIN_UPDATE_INTERVAL_MS) return false
        if (sinceLastPublishMs >= HEARTBEAT_INTERVAL_MS) return true
        if (lastPublishedPoint == null) return true
        val movedMeters = distanceMeters(lastPublishedPoint, fix.point)
        return movedMeters >= MOVEMENT_THRESHOLD_METERS
    }
}
