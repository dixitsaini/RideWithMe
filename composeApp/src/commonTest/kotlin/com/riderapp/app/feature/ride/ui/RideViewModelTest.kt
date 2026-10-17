package com.riderapp.app.feature.ride.ui

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.common.Data
import com.riderapp.app.core.logging.NoOpAppLogger
import com.riderapp.app.feature.auth.domain.AuthState
import com.riderapp.app.feature.auth.domain.FakeAuthRepository
import com.riderapp.app.feature.auth.domain.User
import com.riderapp.app.feature.navigation.domain.NavigationSession
import com.riderapp.app.feature.ride.domain.ActiveRide
import com.riderapp.app.feature.ride.domain.FakeRideRepository
import com.riderapp.app.feature.ride.domain.RideError
import com.riderapp.app.feature.ride.domain.RideStartResult
import com.riderapp.app.feature.ride.domain.RideUseCases
import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Brick 6 ViewModel tests: authoritative state resolution, explicit-only
 * start/end, idempotent messaging, and the load-never-starts invariant
 * (D-007). Fakes only — no Firebase. Follows the core-twin seam pattern:
 * suspend cores settle synchronously in the test coroutine; only the
 * no-dispatch guard paths exercise the public non-suspend wrappers.
 *
 * Brick 9: [RideViewModel] now owns a [NavigationSession] so ending a ride
 * finalizes the navigation session (and its recording) first.
 */
class RideViewModelTest {
    private val t0 = Instant.fromEpochMilliseconds(1_000L)
    private val ride = ActiveRide(groupId = "g1", startedBy = "test-uid", startedByName = "Test User", startedAt = t0)
    private val rideRepo = FakeRideRepository()

    /** In-memory TripStore so NavigationSession can finalize a recording. */
    private class MemoryTripStore : TripStore {
        val saved = mutableListOf<RecordedTrip>()

        override suspend fun save(trip: RecordedTrip): Result<Unit> {
            saved += trip
            return Result.success(Unit)
        }

        override suspend fun list(limit: Int): Result<List<RecordedTrip>> = Result.success(saved.take(limit))

        override suspend fun get(id: String): Result<RecordedTrip?> = Result.success(saved.firstOrNull { it.id == id })

        override suspend fun delete(id: String): Result<Boolean> {
            val removed = saved.removeAll { it.id == id }
            return Result.success(removed)
        }

        override suspend fun update(trip: RecordedTrip): Result<Boolean> {
            val index = saved.indexOfFirst { it.id == trip.id }
            if (index < 0) return Result.success(false)
            saved[index] = trip
            return Result.success(true)
        }
    }

    private val tripStore = MemoryTripStore()
    private val clock = AppClock { 0L }

    private val user =
        User(
            uid = "test-uid",
            email = "test@example.com",
            displayName = "Test User",
            emailVerified = true,
            createdAt = t0,
            updatedAt = t0,
        )

    private fun viewModel(
        authRepository: FakeAuthRepository = FakeAuthRepository(initialState = AuthState.SignedIn(user), user = user),
    ): RideViewModel {
        val useCases = RideUseCases(authRepository, rideRepo, logger = NoOpAppLogger)
        val session = NavigationSession(clock, tripStore, NoOpAppLogger)
        return RideViewModel(useCases, session, NoOpAppLogger)
    }

    private val signedIn get() = viewModel()

    /**
     * [runTest] with Main routed onto the test scheduler so the thin
     * `viewModelScope.launch` wrappers (refresh/force) are drivable via
     * [TestScope.advanceUntilIdle]. Core-twin tests use plain [runTest].
     */
    private fun vmTest(block: suspend TestScope.() -> Unit) =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                block()
            } finally {
                Dispatchers.resetMain()
            }
        }

    // --- load: authoritative resolution, never a start --------------------------

    @Test
    fun `loading resolves no-active-ride as the ready state`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(null, fromCache = false))
            val vm = signedIn
            vm.loadCore("g1")
            val state = assertIs<RideUiState.Loaded>(vm.uiState.value)
            assertNull(state.ride)
            // D-007: opening the screen must never start a ride.
            assertEquals(0, rideRepo.startCalls)
            assertEquals(0, rideRepo.endCalls)
        }

    @Test
    fun `loading restores an existing ride from authoritative state`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            val vm = signedIn
            vm.loadCore("g1")
            val state = assertIs<RideUiState.Loaded>(vm.uiState.value)
            assertEquals(ride, state.ride)
            assertEquals(0, rideRepo.startCalls)
        }

    @Test
    fun `load failure surfaces a recoverable error state`() =
        runTest {
            rideRepo.getActiveResult = Result.failure(RideError.NotAuthorized(debugDetails = "PERMISSION_DENIED"))
            val vm = signedIn
            vm.loadCore("g1")
            val state = assertIs<RideUiState.Error>(vm.uiState.value)
            assertTrue(state.message.isNotBlank())
            assertTrue(!state.message.contains("PERMISSION_DENIED"))
        }

    @Test
    fun `repeated load for the same group is idempotent unless forced`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            val vm = signedIn
            vm.loadCore("g1")
            vm.load("g1")
            assertEquals(1, rideRepo.getActiveCalls)
            vm.refresh()
            advanceUntilIdle()
            assertEquals(2, rideRepo.getActiveCalls)
        }

    // --- start: explicit action only --------------------------------------------

    @Test
    fun `startRide is an explicit action that reports a new ride`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(null, fromCache = false))
            rideRepo.startResult = Result.success(RideStartResult(ride, created = true))
            val vm = signedIn
            vm.loadCore("g1")
            vm.startCore("g1")
            val state = assertIs<RideUiState.Loaded>(vm.uiState.value)
            assertEquals(ride, state.ride)
            assertEquals("Ride started.", state.message)
            assertEquals(1, rideRepo.startCalls)
        }

    @Test
    fun `idempotent start surfaces the existing ride with an honest message`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(null, fromCache = false))
            rideRepo.startResult = Result.success(RideStartResult(ride, created = false))
            val vm = signedIn
            vm.loadCore("g1")
            vm.startCore("g1")
            val state = assertIs<RideUiState.Loaded>(vm.uiState.value)
            assertEquals(ride, state.ride)
            assertEquals("A ride was already running — you've joined it.", state.message)
        }

    @Test
    fun `start is ignored while a ride is already active`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            val vm = signedIn
            vm.loadCore("g1")
            // Public wrapper guard: Loaded with a ride never dispatches.
            vm.startRide()
            assertEquals(0, rideRepo.startCalls)
        }

    @Test
    fun `start failure keeps the ready state and surfaces the message`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(null, fromCache = false))
            rideRepo.startResult = Result.failure(RideError.NetworkError(debugDetails = "UNAVAILABLE"))
            val vm = signedIn
            vm.loadCore("g1")
            vm.startCore("g1")
            val state = assertIs<RideUiState.Loaded>(vm.uiState.value)
            assertNull(state.ride)
            assertTrue(state.message!!.contains("network", ignoreCase = true))
        }

    // --- end: explicit confirmed action, honest outcomes ------------------------

    @Test
    fun `endRide returns to the ready state with an honest ended message`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            rideRepo.endResult = Result.success(ride)
            val vm = signedIn
            vm.loadCore("g1")
            vm.endCore("g1")
            val state = assertIs<RideUiState.Loaded>(vm.uiState.value)
            assertNull(state.ride)
            assertEquals("Ride ended.", state.message)
        }

    @Test
    fun `ending an already-ended ride never claims a false success`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            rideRepo.endResult = Result.success(null)
            val vm = signedIn
            vm.loadCore("g1")
            vm.endCore("g1")
            val state = assertIs<RideUiState.Loaded>(vm.uiState.value)
            assertNull(state.ride)
            assertEquals("The ride had already ended.", state.message)
        }

    @Test
    fun `end is ignored when no ride is active`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(null, fromCache = false))
            val vm = signedIn
            vm.loadCore("g1")
            // Public wrapper guard: Loaded with no ride never dispatches.
            vm.endRide()
            assertEquals(0, rideRepo.endCalls)
        }

    @Test
    fun `end failure keeps the ride and surfaces the message`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            rideRepo.endResult = Result.failure(RideError.NotAuthorized(debugDetails = "PERMISSION_DENIED"))
            val vm = signedIn
            vm.loadCore("g1")
            vm.endCore("g1")
            val state = assertIs<RideUiState.Loaded>(vm.uiState.value)
            assertEquals(ride, state.ride)
            assertTrue(state.message!!.contains("access", ignoreCase = true))
        }

    // --- blank group and message hygiene ----------------------------------------

    @Test
    fun `blank groupId surfaces an error without storage access`() =
        runTest {
            val vm = signedIn
            vm.load("   ")
            assertIs<RideUiState.Error>(vm.uiState.value)
            assertEquals(0, rideRepo.getActiveCalls)
        }

    @Test
    fun `clearMessage removes the one-shot banner`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(null, fromCache = false))
            rideRepo.startResult = Result.success(RideStartResult(ride, created = true))
            val vm = signedIn
            vm.loadCore("g1")
            vm.startCore("g1")
            assertTrue((vm.uiState.value as RideUiState.Loaded).message != null)
            vm.clearMessage()
            assertNull((vm.uiState.value as RideUiState.Loaded).message)
        }

    // --- brick 9: ride end finalizes the navigation session first ----------------

    @Test
    fun `endCore ends the navigation session before ending the ride`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            rideRepo.endResult = Result.success(ride)
            val session = NavigationSession(clock, tripStore, NoOpAppLogger)
            val useCases =
                RideUseCases(FakeAuthRepository(initialState = AuthState.SignedIn(user), user = user), rideRepo, logger = NoOpAppLogger)
            val vm = RideViewModel(useCases, session, NoOpAppLogger)
            vm.loadCore("g1")
            // No session started: end() on an idle session is a no-op.
            assertNull(session.state.value)
            vm.endCore("g1")
            // The ride ended; the session state is null (never started).
            assertNull(session.state.value)
            assertEquals(1, rideRepo.endCalls)
        }
}
