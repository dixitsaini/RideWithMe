package com.riderapp.app.feature.navigation.domain

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.NoOpAppLogger
import com.riderapp.app.feature.destination.domain.RouteManeuver
import com.riderapp.app.feature.destination.domain.RoutePoint
import com.riderapp.app.feature.destination.domain.RoutePreview
import com.riderapp.app.feature.destination.domain.RouteStep
import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.FixSource
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationError
import com.riderapp.app.feature.location.LocationFix
import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripOutcome
import com.riderapp.app.feature.trips.domain.TripStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Brick 9: navigation-session lifecycle. Invariants under test:
 * - Opening a preview never starts a session; only [start] does, once.
 * - [cancel] discards the recording and leaves any ride untouched.
 * - [end] finalizes the trip exactly once and persists it.
 * - [finishInterrupted] persists a partial trip labeled Interrupted.
 * - Nothing fabricates steps, distance or ETA.
 */
class NavigationSessionTest {
    private var nowMillis = 0L
    private val clock = AppClock { nowMillis }

    private class MemoryTripStore : TripStore {
        val saved = mutableListOf<RecordedTrip>()
        var failSaves = false

        override suspend fun save(trip: RecordedTrip): Result<Unit> {
            if (failSaves) return Result.failure(RuntimeException("storage down"))
            saved += trip
            return Result.success(Unit)
        }

        override suspend fun list(limit: Int): Result<List<RecordedTrip>> = Result.success(saved.take(limit))

        override suspend fun get(id: String): Result<RecordedTrip?> = Result.success(saved.firstOrNull { it.id == id })

        override suspend fun delete(id: String): Result<Boolean> = Result.success(saved.removeAll { it.id == id })

        override suspend fun update(trip: RecordedTrip): Result<Boolean> {
            val index = saved.indexOfFirst { it.id == trip.id }
            if (index < 0) return Result.success(false)
            saved[index] = trip
            return Result.success(true)
        }
    }

    private val tripStore = MemoryTripStore()

    private fun session() = NavigationSession(clock, tripStore, NoOpAppLogger)

    // A real east-west polyline ~200 m long near the equator.
    private val start = GeoPoint(0.0, 0.0)
    private val mid = GeoPoint(0.0, 0.0009)
    private val end = GeoPoint(0.0, 0.0018)

    private val step0 =
        RouteStep(
            id = "step-0",
            instruction = "Head east",
            maneuver = RouteManeuver.Depart,
            distanceMeters = 100L,
            points = listOf(start, mid),
        )
    private val step1 =
        RouteStep(
            id = "step-1",
            instruction = "Continue east",
            maneuver = RouteManeuver.Straight,
            distanceMeters = 100L,
            points = listOf(mid, end),
        )

    private fun preview(
        points: List<GeoPoint> = listOf(start, mid, end),
        steps: List<RouteStep> = emptyList(),
    ) = RoutePreview(
        origin = RoutePoint(name = "Origin", point = points.first()),
        destination = RoutePoint(name = "Destination", point = points.last()),
        travelMode = TravelMode.Drive,
        options =
            listOf(
                com.riderapp.app.feature.destination.domain.RouteOption(
                    id = "opt-0",
                    points = points,
                    distanceMeters = 200L,
                    durationSeconds = 600L,
                    travelMode = TravelMode.Drive,
                    steps = steps,
                ),
            ),
        selectedIndex = 0,
    )

    private fun fix(
        point: GeoPoint,
        tMillis: Long,
    ) = LocationFix(
        point = point,
        accuracyMeters = 5f,
        timestampMillis = tMillis,
        source = FixSource.Gps,
        recency = FixRecency.Current,
    )

    // --- start ----------------------------------------------------------------------

    @Test
    fun `start creates a Preparing session with a WaitingForFix blocker`() {
        val s = session()
        assertNull(s.state.value)
        val result = s.start(StartNavigation(preview()))
        assertTrue(result.isSuccess)
        val state = s.state.value!!
        assertEquals(NavigationPhase.Preparing, state.phase)
        assertEquals(NavigationBlocker.WaitingForFix, state.blocker)
        assertEquals(0, state.trip.sampleCount)
    }

    @Test
    fun `a second start while live fails with AlreadyActive`() {
        val s = session()
        s.start(StartNavigation(preview()))
        val second = s.start(StartNavigation(preview()))
        assertTrue(second.isFailure)
        assertIs<NavigationError.AlreadyActive>(second.exceptionOrNull())
    }

    @Test
    fun `a new start after a terminal phase succeeds`() {
        val s = session()
        s.start(StartNavigation(preview()))
        s.cancel()
        val third = s.start(StartNavigation(preview()))
        assertTrue(third.isSuccess, "a new start after a terminal phase must succeed")
    }

    // --- onFix / guidance ------------------------------------------------------------

    @Test
    fun `the first fix moves the session to Navigating and clears WaitingForFix`() {
        val s = session()
        s.start(StartNavigation(preview()))
        nowMillis = 1_000L
        s.onFix(fix(start, 0L))
        val state = s.state.value!!
        assertEquals(NavigationPhase.Navigating, state.phase)
        assertNull(state.blocker)
        assertTrue(state.guidance!!.remainingDistanceMeters!! > 0.0)
    }

    @Test
    fun `a stale fix older than the session start is ignored`() {
        val s = session()
        nowMillis = 5_000L
        s.start(StartNavigation(preview()))
        s.onFix(fix(start, 0L)) // timestamp 0 < startedAt 5_000
        assertEquals(
            0,
            s.state.value!!
                .trip.sampleCount,
        )
        assertEquals(NavigationPhase.Preparing, s.state.value!!.phase)
    }

    @Test
    fun `guidance carries real step data when the route has steps`() {
        val s = session()
        s.start(StartNavigation(preview(steps = listOf(step0, step1))))
        nowMillis = 1_000L
        s.onFix(fix(start, 0L))
        val guidance = s.state.value!!.guidance!!
        assertEquals("step-0", guidance.step?.id)
        assertTrue(guidance.remainingDistanceMeters!! > 0.0)
        assertTrue(guidance.estimatedRemainingSeconds!! > 0L)
    }

    @Test
    fun `guidance has no step when the route carries none`() {
        val s = session()
        s.start(StartNavigation(preview()))
        nowMillis = 1_000L
        s.onFix(fix(start, 0L))
        assertNull(
            s.state.value!!
                .guidance!!
                .step,
        )
    }

    @Test
    fun `ETA is null when the provider returned no duration`() {
        val noDuration =
            RoutePreview(
                origin = RoutePoint("Origin", start),
                destination = RoutePoint("Destination", end),
                travelMode = TravelMode.Drive,
                options =
                    listOf(
                        com.riderapp.app.feature.destination.domain.RouteOption(
                            id = "opt",
                            points = listOf(start, mid, end),
                            distanceMeters = null,
                            durationSeconds = null,
                            travelMode = TravelMode.Drive,
                        ),
                    ),
                selectedIndex = 0,
            )
        val s = session()
        s.start(StartNavigation(noDuration))
        nowMillis = 1_000L
        s.onFix(fix(start, 0L))
        assertNull(
            s.state.value!!
                .guidance!!
                .estimatedRemainingSeconds,
        )
    }

    // --- arrival ------------------------------------------------------------------------

    @Test
    fun `a fix near the destination transitions to Arrived`() {
        val s = session()
        s.start(StartNavigation(preview()))
        nowMillis = 1_000L
        s.onFix(fix(end, 0L))
        assertEquals(NavigationPhase.Arrived, s.state.value!!.phase)
        assertTrue(s.state.value!!.arrived)
    }

    // --- pause / resume -----------------------------------------------------------------

    @Test
    fun `pause excludes samples and freezes elapsed time`() {
        val s = session()
        s.start(StartNavigation(preview()))
        nowMillis = 1_000L
        s.onFix(fix(start, 0L))
        assertEquals(
            1,
            s.state.value!!
                .trip.sampleCount,
        )
        nowMillis = 2_000L
        s.pause()
        assertEquals(NavigationPhase.Paused, s.state.value!!.phase)
        // A fix while paused still tracks progress but records nothing.
        nowMillis = 3_000L
        s.onFix(fix(mid, 2_000L))
        val state = s.state.value!!
        assertEquals(NavigationPhase.Paused, state.phase)
        assertEquals(1, state.trip.sampleCount)
        assertTrue(state.trip.paused)
        s.resume()
        assertEquals(NavigationPhase.Navigating, s.state.value!!.phase)
    }

    @Test
    fun `pause while Preparing is a no-op`() {
        val s = session()
        s.start(StartNavigation(preview()))
        s.pause()
        assertEquals(NavigationPhase.Preparing, s.state.value!!.phase)
    }

    // --- cancel ---------------------------------------------------------------------------

    @Test
    fun `cancel discards the recording and persists nothing`() =
        runTest {
            val s = session()
            s.start(StartNavigation(preview()))
            nowMillis = 1_000L
            s.onFix(fix(start, 0L))
            assertEquals(
                1,
                s.state.value!!
                    .trip.sampleCount,
            )
            s.cancel()
            assertEquals(NavigationPhase.Cancelled, s.state.value!!.phase)
            assertTrue(
                s.state.value!!
                    .phase.isTerminal,
            )
            assertTrue(tripStore.saved.isEmpty(), "cancel must never persist a trip")
        }

    @Test
    fun `cancel then end is a no-op (no double save)`() =
        runTest {
            val s = session()
            s.start(StartNavigation(preview()))
            s.cancel()
            val endResult = s.end()
            assertEquals(null, endResult.getOrThrow())
            assertTrue(tripStore.saved.isEmpty())
        }

    @Test
    fun `a cancelled session can be restarted`() {
        val s = session()
        s.start(StartNavigation(preview()))
        s.cancel()
        assertTrue(s.start(StartNavigation(preview())).isSuccess)
    }

    // --- end ------------------------------------------------------------------------------

    @Test
    fun `end finalizes and persists a Completed trip`() =
        runTest {
            val s = session()
            s.start(StartNavigation(preview()))
            nowMillis = 1_000L
            s.onFix(fix(start, 0L))
            nowMillis = 3_000L
            val result = s.end()
            val trip = result.getOrThrow()!!
            assertEquals(TripOutcome.Completed, trip.outcome)
            assertEquals(1, trip.path.size)
            assertEquals(1, tripStore.saved.size)
            assertEquals(NavigationPhase.Ended, s.state.value!!.phase)
            assertTrue(
                s.state.value!!
                    .phase.isTerminal,
            )
        }

    @Test
    fun `end is idempotent — a second call saves nothing more`() =
        runTest {
            val s = session()
            s.start(StartNavigation(preview()))
            nowMillis = 1_000L
            s.onFix(fix(start, 0L))
            s.end()
            val second = s.end()
            assertEquals(null, second.getOrThrow())
            assertEquals(1, tripStore.saved.size)
        }

    @Test
    fun `end with no live session returns null`() =
        runTest {
            assertEquals(null, session().end().getOrThrow())
        }

    @Test
    fun `end with a storage failure still ends and surfaces a message`() =
        runTest {
            tripStore.failSaves = true
            val s = session()
            s.start(StartNavigation(preview()))
            nowMillis = 1_000L
            s.onFix(fix(start, 0L))
            val result = s.end()
            // The trip object is still returned so nothing recorded is lost in memory.
            assertTrue(result.getOrThrow() != null)
            assertEquals(NavigationPhase.Ended, s.state.value!!.phase)
            assertTrue(
                s.state.value!!
                    .message!!
                    .isNotBlank(),
            )
        }

    // --- finishInterrupted -------------------------------------------------------------------

    @Test
    fun `finishInterrupted persists a partial trip labeled Interrupted`() =
        runTest {
            val s = session()
            s.start(StartNavigation(preview()))
            nowMillis = 1_000L
            s.onFix(fix(start, 0L))
            nowMillis = 2_000L
            val result = s.finishInterrupted()
            val trip = result.getOrThrow()!!
            assertEquals(TripOutcome.Interrupted, trip.outcome)
            assertEquals(1, tripStore.saved.size)
            assertEquals(NavigationPhase.Ended, s.state.value!!.phase)
        }

    @Test
    fun `finishInterrupted on an idle session is a no-op`() =
        runTest {
            assertEquals(null, session().finishInterrupted().getOrThrow())
            assertTrue(tripStore.saved.isEmpty())
        }

    // --- location failures ----------------------------------------------------------------------

    @Test
    fun `a permission failure surfaces the typed blocker`() {
        val s = session()
        s.start(StartNavigation(preview()))
        s.onLocationFailure(LocationError.PermissionDenied)
        assertEquals(NavigationBlocker.PermissionRequired, s.state.value!!.blocker)
    }

    @Test
    fun `a services-disabled failure surfaces the typed blocker`() {
        val s = session()
        s.start(StartNavigation(preview()))
        s.onLocationFailure(LocationError.ServicesDisabled)
        assertEquals(NavigationBlocker.ServicesDisabled, s.state.value!!.blocker)
    }

    @Test
    fun `clearBlocker clears a blocker without ending the session`() {
        val s = session()
        s.start(StartNavigation(preview()))
        s.onLocationFailure(LocationError.PermissionDenied)
        s.clearBlocker()
        assertNull(s.state.value!!.blocker)
        assertEquals(NavigationPhase.Preparing, s.state.value!!.phase)
    }

    @Test
    fun `a location failure never ends the session on its own`() {
        val s = session()
        s.start(StartNavigation(preview()))
        s.onLocationFailure(LocationError.Timeout)
        assertFalse(
            s.state.value!!
                .phase.isTerminal,
        )
    }

    // --- privacy -----------------------------------------------------------------------------

    @Test
    fun `session state toString redacts guidance and trip data`() {
        val s = session()
        s.start(StartNavigation(preview()))
        nowMillis = 1_000L
        s.onFix(fix(start, 0L))
        val text = s.state.value!!.toString()
        assertFalse(text.contains("latitude="), "state toString must not embed coordinates")
        assertTrue(text.contains("chars") || text.contains("phase="), "state toString should be log-safe")
    }

    @Test
    fun `stopCollecting does not change the phase`() {
        val s = session()
        s.start(StartNavigation(preview()))
        s.stopCollecting()
        assertEquals(NavigationPhase.Preparing, s.state.value!!.phase)
    }
}
