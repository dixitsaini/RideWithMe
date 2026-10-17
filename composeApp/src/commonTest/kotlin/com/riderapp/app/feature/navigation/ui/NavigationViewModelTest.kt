package com.riderapp.app.feature.navigation.ui

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.NoOpAppLogger
import com.riderapp.app.feature.destination.domain.RouteOption
import com.riderapp.app.feature.destination.domain.RoutePoint
import com.riderapp.app.feature.destination.domain.RoutePreview
import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.FixSource
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationPrecision
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationResult
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.LocationStreamProvider
import com.riderapp.app.feature.location.PermissionStatus
import com.riderapp.app.feature.location.SettingsOpener
import com.riderapp.app.feature.navigation.domain.NavigationPhase
import com.riderapp.app.feature.navigation.domain.NavigationSession
import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Brick 9: navigation ViewModel. Invariants:
 * - Opening the screen NEVER starts a session (D-007).
 * - [onStartNavigation] is the only session-creating action.
 * - [onCancel] shows Cancelled and the session discarded its recording.
 * - [onEnd] shows Ended with the saved trip.
 * - Stream completion finalizes an interrupted trip (never labeled completed).
 */
class NavigationViewModelTest {
    private var nowMillis = 0L
    private val clock = AppClock { nowMillis }

    private class MemoryTripStore : TripStore {
        val saved = mutableListOf<RecordedTrip>()

        override suspend fun save(trip: RecordedTrip): Result<Unit> {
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

    private class FakeLocationProvider(
        var permission: PermissionStatus = PermissionStatus.Granted(LocationPrecision.Precise),
        var services: LocationServicesStatus = LocationServicesStatus.Enabled,
    ) : LocationProvider {
        override suspend fun permissionStatus(): PermissionStatus = permission

        override suspend fun requestForegroundPermission(): PermissionStatus = permission

        override suspend fun servicesStatus(): LocationServicesStatus = services

        override suspend fun currentFix(): LocationResult =
            LocationResult.Failure(com.riderapp.app.feature.location.LocationError.NoFixAvailable)

        override suspend fun lastKnownFix(): LocationResult =
            LocationResult.Failure(com.riderapp.app.feature.location.LocationError.NoFixAvailable)
    }

    /**
     * Fixed [LocationStreamProvider] fake. When [items] is empty and
     * [neverCompletes] is true, the stream suspends forever (simulating an
     * active GPS stream that has not ended). When items are provided, the
     * stream emits them then completes (the platform stopped tracking).
     */
    private class FakeStreamProvider(
        private val items: List<LocationResult>,
        private val neverCompletes: Boolean = false,
    ) : LocationStreamProvider {
        override fun fixStream(): Flow<LocationResult> =
            if (neverCompletes) {
                flow {
                    items.forEach { emit(it) }
                    awaitCancellation()
                }
            } else {
                flowOf(*items.toTypedArray())
            }
    }

    private object FakeSettingsOpener : SettingsOpener {
        var appSettingsOpens = 0
        var locationSettingsOpens = 0

        override fun openAppSettings(): Boolean {
            appSettingsOpens += 1
            return true
        }

        override fun openLocationSettings(): Boolean {
            locationSettingsOpens += 1
            return true
        }
    }

    private val tripStore = MemoryTripStore()
    private val locationProvider = FakeLocationProvider()
    private val settingsOpener = FakeSettingsOpener

    private val start = GeoPoint(0.0, 0.0)
    private val mid = GeoPoint(0.0, 0.0009)
    private val end = GeoPoint(0.0, 0.0018)

    private fun preview() =
        RoutePreview(
            origin = RoutePoint("Origin", start),
            destination = RoutePoint("Destination", end),
            travelMode = TravelMode.Drive,
            options =
                listOf(
                    RouteOption(
                        id = "opt-0",
                        points = listOf(start, mid, end),
                        distanceMeters = 200L,
                        durationSeconds = 600L,
                        travelMode = TravelMode.Drive,
                    ),
                ),
            selectedIndex = 0,
        )

    private fun fix(
        point: GeoPoint,
        tMillis: Long,
    ) = com.riderapp.app.feature.location.LocationFix(
        point = point,
        accuracyMeters = 5f,
        timestampMillis = tMillis,
        source = FixSource.Gps,
        recency = FixRecency.Current,
    )

    private fun vm(
        streamItems: List<LocationResult> = emptyList(),
        neverCompletes: Boolean = false,
        session: NavigationSession = NavigationSession(clock, tripStore, NoOpAppLogger),
    ) = NavigationViewModel(
        session = session,
        locationProvider = locationProvider,
        streamProvider = FakeStreamProvider(streamItems, neverCompletes),
        settingsOpener = settingsOpener,
        logger = NoOpAppLogger,
    )

    /**
     * [runTest] with Main routed onto the test scheduler so the thin
     * `viewModelScope.launch` wrappers are drivable via [advanceUntilIdle].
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

    // --- idle / screen-open -----------------------------------------------------------------

    @Test
    fun `opening the screen stays Idle when no session exists`() =
        vmTest {
            val controller = vm()
            controller.onScreenOpened()
            advanceUntilIdle()
            assertEquals(NavigationUiState.Idle, controller.uiState.value)
        }

    @Test
    fun `onScreenOpened re-attaches to a live session without starting one`() =
        vmTest {
            val session = NavigationSession(clock, tripStore, NoOpAppLogger)
            // A session started elsewhere (not by this VM).
            session.start(
                com.riderapp.app.feature.navigation.domain
                    .StartNavigation(preview()),
            )
            val controller = vm(session = session)
            controller.onScreenOpened()
            advanceUntilIdle()
            assertIs<NavigationUiState.Active>(controller.uiState.value)
        }

    // --- start ------------------------------------------------------------------------

    @Test
    fun `startNavigation creates an Active session`() =
        vmTest {
            val controller = vm(neverCompletes = true)
            controller.startNavigation(preview())
            advanceUntilIdle()
            val state = assertIs<NavigationUiState.Active>(controller.uiState.value)
            assertEquals(NavigationPhase.Preparing, state.session.phase)
        }

    @Test
    fun `startNavigation with permission denied surfaces a blocker, not a failure`() =
        vmTest {
            locationProvider.permission = PermissionStatus.Denied
            val controller = vm(neverCompletes = true)
            controller.startNavigation(preview())
            advanceUntilIdle()
            val state = assertIs<NavigationUiState.Active>(controller.uiState.value)
            assertEquals(com.riderapp.app.feature.navigation.domain.NavigationBlocker.PermissionRequired, state.session.blocker)
        }

    @Test
    fun `startNavigation with services disabled surfaces the blocker`() =
        vmTest {
            locationProvider.services = LocationServicesStatus.Disabled
            val controller = vm(neverCompletes = true)
            controller.startNavigation(preview())
            advanceUntilIdle()
            val state = assertIs<NavigationUiState.Active>(controller.uiState.value)
            assertEquals(com.riderapp.app.feature.navigation.domain.NavigationBlocker.ServicesDisabled, state.session.blocker)
        }

    // --- fixes via the stream -----------------------------------------------------------------

    @Test
    fun `streamed fixes feed the session and update trip progress`() =
        vmTest {
            nowMillis = 0L
            val controller =
                vm(
                    streamItems =
                        listOf(
                            LocationResult.Success(fix(start, 0L)),
                            LocationResult.Success(fix(mid, 1_000L)),
                        ),
                    neverCompletes = true,
                )
            controller.startNavigation(preview())
            advanceUntilIdle()
            val state = assertIs<NavigationUiState.Active>(controller.uiState.value)
            assertEquals(NavigationPhase.Navigating, state.session.phase)
            assertEquals(2, state.session.trip.sampleCount)
            assertTrue(state.session.trip.distanceMeters > 0.0)
        }

    @Test
    fun `stream completion finalizes an interrupted trip`() =
        vmTest {
            nowMillis = 1_000L
            val controller =
                vm(
                    streamItems = listOf(LocationResult.Success(fix(start, 0L))),
                )
            controller.startNavigation(preview())
            advanceUntilIdle()
            val state = assertIs<NavigationUiState.Ended>(controller.uiState.value)
            assertNull(state.trip, "the collector holds no trip; the store does")
            assertTrue(tripStore.saved.isNotEmpty(), "the partial trip must be persisted")
        }

    // --- pause / resume --------------------------------------------------------------------------

    @Test
    fun `pause and resume toggle the session phase`() =
        vmTest {
            nowMillis = 0L
            val controller =
                vm(
                    streamItems = listOf(LocationResult.Success(fix(start, 0L))),
                    neverCompletes = true,
                )
            controller.startNavigation(preview())
            advanceUntilIdle()
            // The first fix moved the session to Navigating.
            val active = assertIs<NavigationUiState.Active>(controller.uiState.value)
            assertEquals(NavigationPhase.Navigating, active.session.phase)
            controller.pause()
            advanceUntilIdle()
            val paused = assertIs<NavigationUiState.Active>(controller.uiState.value)
            assertEquals(NavigationPhase.Paused, paused.session.phase)
            controller.resume()
            advanceUntilIdle()
            val resumed = assertIs<NavigationUiState.Active>(controller.uiState.value)
            assertEquals(NavigationPhase.Navigating, resumed.session.phase)
        }

    // --- end / cancel ------------------------------------------------------------------------------

    @Test
    fun `end finalizes the session and persists a trip`() =
        vmTest {
            nowMillis = 0L
            val controller =
                vm(
                    streamItems = listOf(LocationResult.Success(fix(start, 0L))),
                    neverCompletes = true,
                )
            controller.startNavigation(preview())
            advanceUntilIdle()
            controller.end()
            advanceUntilIdle()
            assertIs<NavigationUiState.Ended>(controller.uiState.value)
            assertEquals(1, tripStore.saved.size)
            assertEquals(com.riderapp.app.feature.trips.domain.TripOutcome.Completed, tripStore.saved[0].outcome)
        }

    @Test
    fun `cancel shows Cancelled and persists nothing`() =
        vmTest {
            nowMillis = 0L
            val controller =
                vm(
                    streamItems = listOf(LocationResult.Success(fix(start, 0L))),
                    neverCompletes = true,
                )
            controller.startNavigation(preview())
            advanceUntilIdle()
            controller.cancel()
            advanceUntilIdle()
            assertEquals(NavigationUiState.Cancelled, controller.uiState.value)
            assertTrue(tripStore.saved.isEmpty(), "cancel must discard the recording")
        }

    // --- retry / permission ----------------------------------------------------------------------

    @Test
    fun `retryLocation with granted permission begins collecting`() =
        vmTest {
            val session = NavigationSession(clock, tripStore, NoOpAppLogger)
            locationProvider.permission = PermissionStatus.Granted(LocationPrecision.Precise)
            val controller = vm(neverCompletes = true, session = session)
            // Session already started elsewhere; retry re-attaches the stream.
            session.start(
                com.riderapp.app.feature.navigation.domain
                    .StartNavigation(preview()),
            )
            controller.onScreenOpened()
            advanceUntilIdle()
            controller.retryLocation()
            advanceUntilIdle()
            // Collection began; the session is still waiting for its first fix
            // (honest WaitingForFix, not a fabricated "on route" state).
            val state = assertIs<NavigationUiState.Active>(controller.uiState.value)
            assertEquals(
                com.riderapp.app.feature.navigation.domain.NavigationBlocker.WaitingForFix,
                state.session.blocker,
            )
        }

    @Test
    fun `openSettings delegates to the injected settings opener`() =
        vmTest {
            val before = FakeSettingsOpener.appSettingsOpens
            val controller = vm()
            controller.onOpenAppSettings()
            assertEquals(before + 1, FakeSettingsOpener.appSettingsOpens)
            val locBefore = FakeSettingsOpener.locationSettingsOpens
            controller.onOpenLocationSettings()
            assertEquals(locBefore + 1, FakeSettingsOpener.locationSettingsOpens)
        }
}
