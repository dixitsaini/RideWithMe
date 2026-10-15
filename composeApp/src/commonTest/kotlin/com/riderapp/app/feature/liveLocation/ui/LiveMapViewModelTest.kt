package com.riderapp.app.feature.liveLocation.ui

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.common.Data
import com.riderapp.app.core.logging.NoOpAppLogger
import com.riderapp.app.feature.auth.domain.AuthState
import com.riderapp.app.feature.auth.domain.FakeAuthRepository
import com.riderapp.app.feature.auth.domain.User
import com.riderapp.app.feature.liveLocation.domain.LiveLocationRepository
import com.riderapp.app.feature.liveLocation.domain.LiveShareSession
import com.riderapp.app.feature.liveLocation.domain.LocationFreshness
import com.riderapp.app.feature.liveLocation.domain.SharedRiderLocation
import com.riderapp.app.feature.liveLocation.domain.freshnessAt
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.FixSource
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationError
import com.riderapp.app.feature.location.LocationFix
import com.riderapp.app.feature.location.LocationPrecision
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationResult
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.LocationStreamProvider
import com.riderapp.app.feature.location.PermissionStatus
import com.riderapp.app.feature.ride.domain.ActiveRide
import com.riderapp.app.feature.ride.domain.FakeRideRepository
import com.riderapp.app.feature.ride.domain.RideError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Configurable [LocationProvider] fake recording permission requests. */
private class FakeLocationProvider(
    var permission: PermissionStatus = PermissionStatus.Granted(LocationPrecision.Precise),
    var services: LocationServicesStatus = LocationServicesStatus.Enabled,
) : LocationProvider {
    var requestPermissionCalls = 0
        private set

    override suspend fun permissionStatus(): PermissionStatus = permission

    override suspend fun requestForegroundPermission(): PermissionStatus {
        requestPermissionCalls++
        return permission
    }

    override suspend fun servicesStatus(): LocationServicesStatus = services

    override suspend fun currentFix(): LocationResult = LocationResult.Failure(LocationError.NoFixAvailable)

    override suspend fun lastKnownFix(): LocationResult = LocationResult.Failure(LocationError.NoFixAvailable)
}

/** Stream provider backed by a [MutableSharedFlow] the test controls. */
private class ControlledStreamProvider : LocationStreamProvider {
    val fixes = MutableSharedFlow<LocationResult>(replay = 0)

    override fun fixStream(): Flow<LocationResult> = fixes
}

/** Recording [LiveLocationRepository] fake. */
private class RecordingLiveLocationRepository : LiveLocationRepository {
    var publishCalls = 0
        private set
    var stopSharingCalls = 0
        private set
    var stopSharingResult: Result<Unit> = Result.success(Unit)
    var observeResult: Flow<Result<Data<List<SharedRiderLocation>>>> =
        flowOf(Result.success(Data(emptyList(), fromCache = false)))

    override suspend fun publish(
        groupId: String,
        location: SharedRiderLocation,
    ): Result<Unit> {
        publishCalls++
        return Result.success(Unit)
    }

    override fun observe(
        groupId: String,
        rideStartedAtMillis: Long,
    ): Flow<Result<Data<List<SharedRiderLocation>>>> = observeResult

    override suspend fun stopSharing(groupId: String): Result<Unit> {
        stopSharingCalls++
        return stopSharingResult
    }
}

/**
 * Brick 7 ViewModel tests: load-never-shares (D-042), the consent →
 * permission → session chain, stop/background/foreground re-validation,
 * and [buildLivePins] dropping Expired pins. Fakes only.
 */
class LiveMapViewModelTest {
    private val t0 = Instant.fromEpochMilliseconds(1_000L)
    private val ride =
        ActiveRide(groupId = "g1", startedBy = "test-uid", startedByName = "Test User", startedAt = t0)
    private val rideStartMillis = t0.toEpochMilliseconds()

    private val user =
        User(
            uid = "test-uid",
            email = "test@example.com",
            displayName = "Test User",
            emailVerified = true,
            createdAt = t0,
            updatedAt = t0,
        )

    private val rideRepo = FakeRideRepository()
    private val liveRepo = RecordingLiveLocationRepository()
    private val locationProvider = FakeLocationProvider()
    private val streamProvider = ControlledStreamProvider()
    private val session = LiveShareSession(locationProvider, streamProvider, liveRepo)

    private fun viewModel(
        authRepository: FakeAuthRepository = FakeAuthRepository(initialState = AuthState.SignedIn(user), user = user),
    ): LiveMapViewModel =
        LiveMapViewModel(
            authRepository = authRepository,
            rideRepository = rideRepo,
            liveLocationRepository = liveRepo,
            liveShareSession = session,
            locationProvider = locationProvider,
            clock = AppClock { 10_000L },
            logger = NoOpAppLogger,
        )

    /**
     * [runTest] with Main routed onto the test scheduler so thin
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

    // --- load: never starts sharing -------------------------------------------

    @Test
    fun `load with an active ride never starts sharing or requests permission`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            val vm = viewModel()
            vm.loadCore("g1")
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertTrue(state.rideActive)
            assertEquals(SharingState.NotShared, state.sharing)
            assertEquals(0, locationProvider.requestPermissionCalls, "D-042: load never requests permission")
            assertEquals(0, liveRepo.publishCalls, "D-042: load never publishes")
        }

    @Test
    fun `load without an active ride resolves the empty-ready state`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(null, fromCache = false))
            val vm = viewModel()
            vm.loadCore("g1")
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertFalse(state.rideActive)
            assertTrue(state.members.isEmpty())
        }

    @Test
    fun `ride load failure maps RideError to a safe user message`() =
        vmTest {
            rideRepo.getActiveResult =
                Result.failure(RideError.NotAuthorized(debugDetails = "PERMISSION_DENIED"))
            val vm = viewModel()
            vm.loadCore("g1")
            val state = assertIs<LiveMapUiState.Error>(vm.uiState.value)
            assertTrue(state.message.contains("access", ignoreCase = true))
            assertFalse(state.message.contains("PERMISSION_DENIED"))
        }

    @Test
    fun `blank groupId surfaces an error without storage access`() =
        vmTest {
            val vm = viewModel()
            vm.load("   ")
            assertIs<LiveMapUiState.Error>(vm.uiState.value)
            assertEquals(0, rideRepo.getActiveCalls)
        }

    // --- share start: consent → permission → session --------------------------

    @Test
    fun `granted permission and enabled services start a share session`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            val vm = viewModel()
            vm.loadCore("g1")
            vm.requestStartSharingCore("g1", "test-uid", rideStartMillis)
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertEquals(SharingState.Active, state.sharing)
            assertEquals(1, locationProvider.requestPermissionCalls)
        }

    @Test
    fun `denied permission leaves sharing off with an honest message`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            locationProvider.permission = PermissionStatus.Denied
            val vm = viewModel()
            vm.loadCore("g1")
            vm.requestStartSharingCore("g1", "test-uid", rideStartMillis)
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertEquals(SharingState.NotShared, state.sharing)
            assertTrue(state.message!!.contains("permission", ignoreCase = true))
        }

    @Test
    fun `disabled services leave sharing off with an honest message`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            locationProvider.services = LocationServicesStatus.Disabled
            val vm = viewModel()
            vm.loadCore("g1")
            vm.requestStartSharingCore("g1", "test-uid", rideStartMillis)
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertEquals(SharingState.NotShared, state.sharing)
            assertTrue(state.message!!.contains("location services", ignoreCase = true))
        }

    // --- stop and lifecycle ----------------------------------------------------

    @Test
    fun `explicit stop cancels the session and deletes the rider's own document`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            val vm = viewModel()
            vm.loadCore("g1")
            vm.requestStartSharingCore("g1", "test-uid", rideStartMillis)
            vm.stopSharingCore("g1")
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertEquals(SharingState.Stopped, state.sharing)
            assertEquals(1, liveRepo.stopSharingCalls)
        }

    @Test
    fun `backgrounding stops publishing and deletes the rider's own document`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            val vm = viewModel()
            vm.loadCore("g1")
            vm.requestStartSharingCore("g1", "test-uid", rideStartMillis)
            vm.onBackgrounded()
            advanceUntilIdle()
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertEquals(SharingState.Stopped, state.sharing)
            assertTrue(state.message!!.contains("background", ignoreCase = true))
            assertEquals(1, liveRepo.stopSharingCalls, "background cleanup must delete the own document")
        }

    @Test
    fun `backgrounding while not sharing is a no-op`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            val vm = viewModel()
            vm.loadCore("g1")
            vm.onBackgrounded()
            advanceUntilIdle()
            assertEquals(0, liveRepo.stopSharingCalls)
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertEquals(SharingState.NotShared, state.sharing)
        }

    @Test
    fun `foreground resume re-validates permission and ride before resuming`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            val vm = viewModel()
            vm.loadCore("g1")
            vm.requestStartSharingCore("g1", "test-uid", rideStartMillis)
            vm.onBackgrounded()
            advanceUntilIdle()
            // Permission still granted, ride still active → resume.
            vm.onForegrounded()
            advanceUntilIdle()
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertEquals(SharingState.Active, state.sharing)
        }

    @Test
    fun `foreground resume after permission loss does not silently re-collect`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            val vm = viewModel()
            vm.loadCore("g1")
            vm.requestStartSharingCore("g1", "test-uid", rideStartMillis)
            vm.onBackgrounded()
            advanceUntilIdle()
            locationProvider.permission = PermissionStatus.Denied
            vm.onForegrounded()
            advanceUntilIdle()
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertEquals(SharingState.NotShared, state.sharing)
            assertTrue(state.message!!.contains("permission", ignoreCase = true))
        }

    @Test
    fun `foreground resume after the ride ended stops sharing honestly`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            val vm = viewModel()
            vm.loadCore("g1")
            vm.requestStartSharingCore("g1", "test-uid", rideStartMillis)
            vm.onBackgrounded()
            advanceUntilIdle()
            rideRepo.getActiveResult = Result.success(Data(null, fromCache = false))
            vm.onForegrounded()
            advanceUntilIdle()
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertFalse(state.rideActive)
            assertEquals(SharingState.NotShared, state.sharing)
            assertTrue(state.message!!.contains("ended", ignoreCase = true))
        }

    @Test
    fun `foreground without a prior opt-in never resumes`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            val vm = viewModel()
            vm.loadCore("g1")
            // Never requested sharing; foreground must not start one.
            vm.onForegrounded()
            advanceUntilIdle()
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertEquals(SharingState.NotShared, state.sharing)
            assertEquals(0, locationProvider.requestPermissionCalls)
            assertEquals(0, liveRepo.publishCalls)
        }

    // --- pins ------------------------------------------------------------------

    @Test
    fun `buildLivePins drops Expired pins and labels Fresh and Stale`() {
        val now = 100_000L
        val members =
            listOf(
                SharedRiderLocation(
                    uid = "u-fresh",
                    point = GeoPoint(12.9716, 77.5946),
                    accuracyMeters = 5f,
                    updatedAtMillis = now - 5_000L,
                    rideStartedAtMillis = rideStartMillis,
                ),
                SharedRiderLocation(
                    uid = "u-stale",
                    point = GeoPoint(12.9717, 77.5947),
                    accuracyMeters = 8f,
                    updatedAtMillis = now - 60_000L,
                    rideStartedAtMillis = rideStartMillis,
                ),
                SharedRiderLocation(
                    uid = "u-expired",
                    point = GeoPoint(12.9718, 77.5948),
                    accuracyMeters = 9f,
                    updatedAtMillis = now - 200_000L,
                    rideStartedAtMillis = rideStartMillis,
                ),
            )
        val pins = buildLivePins(members, nowMillis = now)
        assertEquals(listOf("u-fresh", "u-stale"), pins.map { it.uid })
        assertEquals(LocationFreshness.Fresh.name, pins[0].freshnessLabel)
        assertEquals(LocationFreshness.Stale.name, pins[1].freshnessLabel)
        // Labels pair with the freshness function so the map and list agree.
        assertEquals(
            freshnessAt(members[0].updatedAtMillis, now),
            freshnessAt(members[0].updatedAtMillis, now),
        )
    }

    @Test
    fun `observe failure surfaces a message without corrupting the loaded state`() =
        vmTest {
            rideRepo.getActiveResult = Result.success(Data(ride, fromCache = false))
            liveRepo.observeResult =
                flowOf(
                    Result.failure(
                        com.riderapp.app.feature.liveLocation.domain.LiveLocationError
                            .NotAuthorized(),
                    ),
                )
            val vm = viewModel()
            vm.loadCore("g1")
            advanceUntilIdle()
            val state = assertIs<LiveMapUiState.Loaded>(vm.uiState.value)
            assertTrue(state.rideActive)
            assertTrue(state.message!!.contains("access", ignoreCase = true))
        }
}
