package com.riderapp.app.feature.navigation.domain

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.destination.domain.RoutePreview
import com.riderapp.app.feature.location.LocationError
import com.riderapp.app.feature.location.LocationFix
import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripIds
import com.riderapp.app.feature.trips.domain.TripOutcome
import com.riderapp.app.feature.trips.domain.TripRecorder
import com.riderapp.app.feature.trips.domain.TripStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.concurrent.Volatile

/**
 * One live navigation session (brick 9, blueprint 04).
 *
 * Responsibilities:
 * - Owns the session lifecycle: an explicit [start] creates it; [pause],
 *   [resume], [cancel] and [end] are the only transitions out of
 *   [NavigationPhase.Navigating]; each ends in exactly one terminal phase.
 * - Consumes location fixes (fed by the ViewModel from the platform
 *   [com.riderapp.app.feature.location.LocationStreamProvider]), projects
 *   them onto the selected route with [RouteProgressTracker], and records
 *   accepted samples into a [TripRecorder] while not paused.
 * - Persists the finalized trip through [TripStore] on [end] and on an
 *   interrupted finish — local-only, never uploaded (D-044).
 *
 * Invariants (blueprint):
 * - Opening a preview, the map, or the trip history never starts a session:
 *   only [start] does, and only from an explicit user action.
 * - [cancel] discards the in-progress recording (a cancelled session is
 *   never presented as a completed trip) and leaves any active ride
 *   untouched — cancel navigation ≠ end ride.
 * - [end] finalizes the trip exactly once, even if called twice.
 * - No step, maneuver, distance or ETA is invented: guidance fields are
 *   real or null.
 *
 * Thread confinement: one session is driven by one collector (the
 * ViewModel's). The stop flag is @Volatile only so [stopCollecting] from
 * another thread (lifecycle teardown) is observed promptly.
 */
class NavigationSession(
    private val clock: AppClock,
    private val tripStore: TripStore,
    private val logger: AppLogger,
) {
    private val _state = MutableStateFlow<NavigationSessionState?>(null)
    val state: StateFlow<NavigationSessionState?> = _state.asStateFlow()

    @Volatile
    private var stopRequested: Boolean = false

    private var tracker: RouteProgressTracker? = null

    private var recorder: TripRecorder? = null

    private var stepStartIndices: IntArray = IntArray(0)

    private var startedAtMillis: Long = 0L

    /**
     * Creates the session from the preview the user explicitly confirmed.
     * A second [start] while a session is live fails with
     * [NavigationError.AlreadyActive] and never silently replaces the first.
     */
    fun start(request: StartNavigation): Result<Unit> {
        val existing = _state.value
        if (existing != null && !existing.phase.isTerminal) {
            return Result.failure(NavigationError.AlreadyActive())
        }
        val preview = request.preview
        if (preview.selected.points.size < RouteProgressTracker.MINIMUM_ROUTE_POINTS) {
            return Result.failure(NavigationError.InvalidSession(debugDetails = "route has no usable geometry"))
        }
        val now = clock.nowMillis()
        stopRequested = false
        startedAtMillis = now
        tracker = RouteProgressTracker(preview.selected.points)
        recorder =
            TripRecorder(
                originName = preview.origin.name,
                destinationName = preview.destination.name,
                travelMode = preview.travelMode,
                startedAtMillis = now,
                plannedDistanceMeters = preview.selected.distanceMeters,
                plannedDurationSeconds = preview.selected.durationSeconds,
                id = TripIds.next(now),
            )
        stepStartIndices = computeStepStartIndices(preview)
        _state.value =
            NavigationSessionState(
                phase = NavigationPhase.Preparing,
                preview = preview,
                blocker = NavigationBlocker.WaitingForFix,
                trip = TripProgress(distanceMeters = 0.0, elapsedSeconds = 0, sampleCount = 0, paused = false),
            )
        return Result.success(Unit)
    }

    /**
     * Offers one location fix to the session. No-op when no session is live
     * or a stop has been requested. A fix older than the session start is
     * ignored — a stale bootstrap fix never appears as live progress.
     */
    fun onFix(fix: LocationFix) {
        if (stopRequested) return
        val current = _state.value ?: return
        if (current.phase.isTerminal) return
        val activeTracker = tracker ?: return
        val activeRecorder = recorder ?: return
        if (fix.timestampMillis < startedAtMillis) return

        // A paused session still tracks progress (the map stays useful) but
        // records no samples and advances no elapsed time.
        val paused = current.phase == NavigationPhase.Paused
        if (!paused) {
            activeRecorder.offer(fix)
        }

        val projection = activeTracker.project(fix.point)
        val arrived = activeTracker.hasArrived(projection)
        val remaining = activeTracker.remainingDistanceMeters(projection)

        val stepIndex = activeStepIndex(projection)
        val step =
            stepIndex?.let {
                current.preview.selected.steps
                    .getOrNull(it)
            }
        val distanceToStepEnd =
            stepIndex?.let { index ->
                val endIndex = stepEndIndex(index, current)
                endIndex?.let { activeTracker.distanceToStepEndMeters(projection, it) }
            }

        val guidance =
            NavigationGuidance(
                step = step,
                distanceToStepEndMeters = distanceToStepEnd,
                remainingDistanceMeters = remaining,
                estimatedRemainingSeconds =
                    activeTracker.estimatedRemainingSeconds(
                        projection = projection,
                        providerDurationSeconds = current.preview.selected.durationSeconds,
                    ),
                offRouteMeters = projection.offRouteMeters,
            )

        val phase =
            when {
                paused -> NavigationPhase.Paused
                arrived -> NavigationPhase.Arrived
                else -> NavigationPhase.Navigating
            }

        _state.value =
            current.copy(
                phase = phase,
                guidance = guidance,
                trip = tripProgress(activeRecorder, paused),
                // The first accepted fix clears the "waiting for fix" state;
                // every other blocker is cleared by [clearBlocker] once the
                // platform reports recovery.
                blocker = if (current.blocker == NavigationBlocker.WaitingForFix) null else current.blocker,
                arrived = arrived || current.arrived,
            )
    }

    /**
     * Surfaces a typed location failure as a session blocker so the UI can
     * offer the right recovery (permission, services, retry). A failure never
     * ends the session on its own — only the user's explicit actions do.
     */
    fun onLocationFailure(error: LocationError) {
        val current = _state.value ?: return
        if (current.phase.isTerminal) return
        _state.value =
            current.copy(
                blocker =
                    when (error) {
                        LocationError.PermissionDenied -> NavigationBlocker.PermissionRequired
                        LocationError.PermissionDeniedForever -> NavigationBlocker.PermissionBlocked
                        LocationError.ServicesDisabled -> NavigationBlocker.ServicesDisabled
                        LocationError.Timeout, LocationError.NoFixAvailable -> NavigationBlocker.WaitingForFix
                        is LocationError.PlatformUnavailable -> NavigationBlocker.PlatformUnavailable(error.reason)
                        is LocationError.ProviderFailure -> NavigationBlocker.ProviderError(error.reason)
                    },
            )
    }

    /** Clears a blocker once the platform reports recovery (e.g. a new fix). */
    fun clearBlocker() {
        _state.update { current ->
            if (current == null || current.phase.isTerminal) current else current.copy(blocker = null)
        }
    }

    /**
     * Pauses recording. Idempotent; a paused session still receives fixes for
     * progress but records no samples and no elapsed time.
     */
    fun pause() {
        val current = _state.value ?: return
        if (current.phase != NavigationPhase.Navigating && current.phase != NavigationPhase.Arrived) return
        val activeRecorder = recorder ?: return
        activeRecorder.pause(clock.nowMillis())
        _state.value = current.copy(phase = NavigationPhase.Paused, trip = tripProgress(activeRecorder, paused = true))
    }

    /** Resumes a paused session. Idempotent. */
    fun resume() {
        val current = _state.value ?: return
        if (current.phase != NavigationPhase.Paused) return
        val activeRecorder = recorder ?: return
        val now = clock.nowMillis()
        activeRecorder.resume(now)
        _state.value =
            current.copy(
                phase = if (current.arrived) NavigationPhase.Arrived else NavigationPhase.Navigating,
                trip = tripProgress(activeRecorder, paused = false),
            )
    }

    /**
     * Cancels navigation: the in-progress recording is discarded (never
     * presented as a completed trip), any active ride is left untouched, and
     * the session ends in [NavigationPhase.Cancelled]. Idempotent.
     */
    fun cancel() {
        val current = _state.value ?: return
        if (current.phase.isTerminal) return
        stopRequested = true
        recorder = null // discarded, not persisted
        _state.value = current.copy(phase = NavigationPhase.Cancelled, guidance = null, blocker = null)
        logger.info("Navigation cancelled", mapOf("recorded" to "discarded"))
    }

    /**
     * Ends navigation and persists the trip locally. Returns the finalized
     * trip, or null when there was no live session to end (idempotent — a
     * second call after [end] or [cancel] is a no-op, never a double save).
     *
     * A persistence failure is surfaced on the state's message; the session
     * still ends (the user asked to stop) and the trip object is still
     * returned so nothing genuinely recorded is lost in memory.
     */
    suspend fun end(): Result<RecordedTrip?> {
        val current = _state.value ?: return Result.success(null)
        if (current.phase.isTerminal) return Result.success(null)
        stopRequested = true
        val activeRecorder =
            recorder ?: run {
                _state.value = current.copy(phase = NavigationPhase.Ended, guidance = null, blocker = null)
                return Result.success(null)
            }
        val now = clock.nowMillis()
        activeRecorder.resume(now) // bank any open pause so elapsed time is correct
        val trip = activeRecorder.finish(endedAtMillis = now, outcome = TripOutcome.Completed)
        recorder = null
        _state.value = current.copy(phase = NavigationPhase.Ended, guidance = null, blocker = null, trip = tripProgressFrom(trip))
        return persist(trip)
    }

    /**
     * Interrupted finish (stream ended, permission revoked mid-session, or
     * lifecycle teardown). Persists what was genuinely recorded with
     * [TripOutcome.Interrupted] so the user's travelled distance is not lost,
     * but the trip is never labeled completed.
     */
    suspend fun finishInterrupted(): Result<RecordedTrip?> {
        val current = _state.value ?: return Result.success(null)
        if (current.phase.isTerminal) return Result.success(null)
        stopRequested = true
        val activeRecorder = recorder ?: return Result.success(null)
        val now = clock.nowMillis()
        activeRecorder.resume(now)
        val trip = activeRecorder.finish(endedAtMillis = now, outcome = TripOutcome.Interrupted)
        recorder = null
        _state.value = current.copy(phase = NavigationPhase.Ended, guidance = null, blocker = null, trip = tripProgressFrom(trip))
        return persist(trip)
    }

    /**
     * Requests the collector stop consuming fixes (lifecycle teardown or a
     * terminal action). Does not change the phase by itself — the explicit
     * [end]/[cancel] actions own the transition; a teardown without either
     * leaves the session resumable, and [finishInterrupted] finalizes it.
     */
    fun stopCollecting() {
        stopRequested = true
    }

    private suspend fun persist(trip: RecordedTrip): Result<RecordedTrip> =
        tripStore.save(trip).fold(
            onSuccess = {
                logger.info(
                    "Trip saved",
                    mapOf(
                        "samples" to trip.path.size.toString(),
                        "durationSeconds" to trip.durationSeconds.toString(),
                        "outcome" to trip.outcome.name,
                    ),
                )
                Result.success(trip)
            },
            onFailure = { error ->
                logger.warn("Trip save failed", mapOf("error" to (error::class.simpleName ?: "unknown")))
                _state.value = _state.value?.copy(message = NavigationError.TripPersistenceFailed().toUserMessage())
                Result.success(trip)
            },
        )

    private fun tripProgress(
        activeRecorder: TripRecorder,
        paused: Boolean,
    ): TripProgress =
        TripProgress(
            distanceMeters = activeRecorder.distanceMeters,
            elapsedSeconds = activeRecorder.elapsedSeconds(clock.nowMillis()),
            sampleCount = activeRecorder.sampleCount,
            paused = paused,
        )

    private fun tripProgressFrom(trip: RecordedTrip): TripProgress =
        TripProgress(
            distanceMeters = trip.distanceMeters,
            elapsedSeconds = trip.durationSeconds,
            sampleCount = trip.path.size,
            paused = false,
        )

    /** Index of the step covering the projection, or null when there are no steps. */
    private fun activeStepIndex(projection: RouteProjection): Int? {
        if (stepStartIndices.isEmpty()) return null
        val index = tracker?.activeStepIndex(projection, stepStartIndices) ?: return null
        return if (index < 0) null else index
    }

    /**
     * Route-point index at which the step at [stepIndex] ends: the next
     * step's start, or the last route point for the final step.
     */
    private fun stepEndIndex(
        stepIndex: Int,
        current: NavigationSessionState,
    ): Int? {
        val nextStart = stepStartIndices.getOrNull(stepIndex + 1)
        return nextStart ?: (current.routePoints.size - 1).takeIf { it >= 0 }
    }

    /**
     * Route-point index at which each step begins, derived from the step
     * polylines stitched in provider order. A step with no geometry starts
     * where the previous one ended.
     */
    private fun computeStepStartIndices(preview: RoutePreview): IntArray {
        val steps = preview.selected.steps
        if (steps.isEmpty()) return IntArray(0)
        val indices = IntArray(steps.size)
        var cursor = 0
        steps.forEachIndexed { index, step ->
            indices[index] = cursor
            cursor += step.points.size.coerceAtLeast(1)
        }
        return indices
    }
}
