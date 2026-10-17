package com.riderapp.app.feature.trips.domain

import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationFix
import com.riderapp.app.feature.navigation.domain.RouteProgressTracker
import com.riderapp.app.feature.navigation.domain.haversineMeters

/**
 * Pure trip-recording accumulator (brick 9, blueprint 04).
 *
 * Responsibilities:
 * - Accepts fixes only while recording is active (paused time is excluded —
 *   neither time nor samples are recorded while paused).
 * - Drops discontinuities (a jump larger than
 *   [RouteProgressTracker.DISCONTINUITY_JUMP_METERS] between consecutive
 *   samples is a GPS glitch, not travel) so the recorded distance is never
 *   inflated by a tunnel-exit teleport.
 * - Sums geodesic distance between consecutive accepted samples; no
 *   straight-line shortcut across dropped samples.
 * - Tracks pause-aware elapsed time from the caller-supplied clock.
 *
 * Pure: no clock, no provider, no storage. The caller supplies `nowMillis`
 * explicitly, so every timing rule is unit-testable with fixed values.
 */
class TripRecorder(
    private val originName: String,
    private val destinationName: String,
    private val travelMode: TravelMode,
    private val startedAtMillis: Long,
    private val plannedDistanceMeters: Long? = null,
    private val plannedDurationSeconds: Long? = null,
    private val id: String,
) {
    init {
        require(id.isNotBlank()) { "trip id must not be blank" }
        require(originName.isNotBlank()) { "origin name must not be blank" }
        require(destinationName.isNotBlank()) { "destination name must not be blank" }
        require(startedAtMillis >= 0) { "start time must not be negative" }
    }

    private val samples = mutableListOf<TripSample>()

    /** Cumulative distance of accepted samples, meters. */
    var distanceMeters: Double = 0.0
        private set

    /** Whether the recorder is currently accepting samples. */
    var isPaused: Boolean = false
        private set

    private var pausedAtMillis: Long? = null

    /** Total paused time accumulated so far, milliseconds. */
    private var pausedTotalMillis: Long = 0L

    private var lastAcceptedPoint: GeoPoint? = null

    /** Number of samples accepted so far. */
    val sampleCount: Int get() = samples.size

    /**
     * Pause-aware elapsed time at [nowMillis], seconds. Paused intervals are
     * excluded; a session paused for an hour records an hour of wall clock
     * but zero navigation time.
     */
    fun elapsedSeconds(nowMillis: Long): Long {
        val pausedNow = pausedAtMillis
        val effectiveNow = if (pausedNow != null) pausedNow else nowMillis
        val raw = (effectiveNow - startedAtMillis - pausedTotalMillis).coerceAtLeast(0L)
        return raw / 1000L
    }

    /** Starts excluding time and samples. Idempotent. */
    fun pause(nowMillis: Long) {
        if (isPaused) return
        isPaused = true
        pausedAtMillis = nowMillis
    }

    /** Resumes recording, banking the paused interval. Idempotent. */
    fun resume(nowMillis: Long) {
        val pausedStart = pausedAtMillis ?: return
        if (!isPaused) return
        isPaused = false
        pausedAtMillis = null
        pausedTotalMillis += (nowMillis - pausedStart).coerceAtLeast(0L)
    }

    /**
     * Offers one fix to the recorder. Returns true when the sample was
     * accepted into the path. Rejected (not an error): while paused, a
     * discontinuity, or a duplicate/backward timestamp.
     */
    fun offer(fix: LocationFix): Boolean {
        if (isPaused) return false
        if (samples.isNotEmpty() && fix.timestampMillis <= samples.last().timestampMillis) {
            // Out-of-order stream items never regress the recording.
            return false
        }
        val previous = lastAcceptedPoint
        if (previous != null &&
            RouteProgressTracker.DISCONTINUITY_JUMP_METERS.let { jump ->
                haversineMeters(previous, fix.point) > jump
            }
        ) {
            // GPS glitch: not travel. The sample is dropped and the previous
            // point stays the anchor, so the next real fix is measured from
            // where the user actually was.
            return false
        }
        samples += TripSample(point = fix.point, timestampMillis = fix.timestampMillis, accuracyMeters = fix.accuracyMeters)
        if (previous != null) {
            distanceMeters += haversineMeters(previous, fix.point)
        }
        lastAcceptedPoint = fix.point
        return true
    }

    /**
     * Finalizes the recording into a [RecordedTrip]. [endedAtMillis] is the
     * wall-clock end; [outcome] distinguishes a user-confirmed End from an
     * interrupted session. The recorder is single-use: after [finish] it
     * accepts no more samples.
     */
    fun finish(
        endedAtMillis: Long,
        outcome: TripOutcome,
    ): RecordedTrip {
        check(!finished) { "recorder already finished" }
        finished = true
        val effectiveEnd = if (isPaused) pausedAtMillis ?: endedAtMillis else endedAtMillis
        return RecordedTrip(
            id = id,
            originName = originName,
            destinationName = destinationName,
            travelMode = travelMode,
            outcome = outcome,
            startedAtMillis = startedAtMillis,
            endedAtMillis = effectiveEnd,
            durationSeconds = elapsedSeconds(endedAtMillis),
            distanceMeters = distanceMeters,
            path = samples.toList(),
            plannedDistanceMeters = plannedDistanceMeters,
            plannedDurationSeconds = plannedDurationSeconds,
        )
    }

    private var finished: Boolean = false
}
