package com.riderapp.app.feature.map

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.FixSource
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationError
import com.riderapp.app.feature.location.LocationFix
import com.riderapp.app.feature.location.LocationPrecision
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationResult
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.PermissionStatus
import com.riderapp.app.feature.location.SettingsOpener
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val FIXED_NOW = 1_700_000_000_000L

private fun fix(
    recency: FixRecency,
    ageMillis: Long = 5_000L,
) = LocationFix(
    point = GeoPoint(latitude = 1.0, longitude = 2.0),
    accuracyMeters = 25f,
    timestampMillis = FIXED_NOW - ageMillis,
    source = FixSource.Fused,
    recency = recency,
)

private class FakeMapPlatformSupport(
    private val rendererAvailable: Boolean = true,
    private val configurationPresent: Boolean = true,
    private val reason: String? = null,
) : MapPlatformSupport {
    var reads = 0

    override val capabilities: MapCapabilities
        get() {
            reads++
            return MapCapabilities("Fake Maps", supportsTilt = true, supportsRotation = true, supportsDarkStyle = true)
        }

    override val isRendererAvailable: Boolean
        get() {
            reads++
            return rendererAvailable
        }

    override val isConfigurationPresent: Boolean
        get() {
            reads++
            return configurationPresent
        }

    override val unavailableReason: String?
        get() = reason
}

private class FakeLocationProvider(
    var permission: PermissionStatus = PermissionStatus.Granted(LocationPrecision.Precise),
    var services: LocationServicesStatus = LocationServicesStatus.Enabled,
    var currentResult: () -> LocationResult = { LocationResult.Failure(LocationError.Timeout) },
    var lastKnownResult: () -> LocationResult = { LocationResult.Failure(LocationError.NoFixAvailable) },
    var requestResult: PermissionStatus = PermissionStatus.Granted(LocationPrecision.Precise),
    var currentDelayMillis: Long = 0L,
) : LocationProvider {
    var permissionCalls = 0
    var requestCalls = 0
    var servicesCalls = 0
    var currentCalls = 0
    var lastKnownCalls = 0

    override suspend fun permissionStatus(): PermissionStatus {
        permissionCalls++
        return permission
    }

    override suspend fun requestForegroundPermission(): PermissionStatus {
        requestCalls++
        permission = requestResult
        return requestResult
    }

    override suspend fun servicesStatus(): LocationServicesStatus {
        servicesCalls++
        return services
    }

    override suspend fun currentFix(): LocationResult {
        currentCalls++
        if (currentDelayMillis > 0L) delay(currentDelayMillis)
        return currentResult()
    }

    override suspend fun lastKnownFix(): LocationResult {
        lastKnownCalls++
        return lastKnownResult()
    }
}

private class RecordingCameraController : MapCameraController {
    val moves = mutableListOf<Pair<MapCameraPosition, Boolean>>()

    override suspend fun moveTo(
        position: MapCameraPosition,
        animated: Boolean,
    ) {
        moves += position to animated
    }
}

private class RecordingSettingsOpener : SettingsOpener {
    var appSettingsCalls = 0
    var locationSettingsCalls = 0

    override fun openAppSettings(): Boolean {
        appSettingsCalls++
        return true
    }

    override fun openLocationSettings(): Boolean {
        locationSettingsCalls++
        return true
    }
}

/**
 * Brick 3 §10 common tests, fakes only (no GPS, network, or credentials):
 * - renderer setup states (configured / setup-required / platform-unavailable);
 * - NO location access on start or map gesture (opening the map never
 *   acquires, tracks, or touches permission);
 * - recenter success, stale-last-known fallback, and typed failure mapping;
 * - camera commands move only on an actual fix, deterministic and buffered
 *   until the renderer is ready;
 * - user gestures win over in-flight recenter and clear "centered" claims.
 */
class MapViewModelTest {
    private val clock = AppClock { FIXED_NOW }

    private fun viewModel(
        support: FakeMapPlatformSupport = FakeMapPlatformSupport(),
        provider: FakeLocationProvider = FakeLocationProvider(),
    ): Triple<MapViewModel, FakeLocationProvider, RecordingSettingsOpener> {
        val opener = RecordingSettingsOpener()
        return Triple(MapViewModel(support, provider, opener, clock), provider, opener)
    }

    // --- renderer setup states (startup touches only MapPlatformSupport) ---

    @Test
    fun startReadsRendererSetupWithoutTouchingLocation() =
        runTest {
            val (vm, provider, _) = viewModel()
            vm.start()
            val state = vm.state.value
            assertIs<MapRendererUiState.Ready>(state.renderer)
            assertEquals(RecenterState.Idle, state.recenter)
            assertEquals(0, provider.permissionCalls, "start must not read permission")
            assertEquals(0, provider.servicesCalls, "start must not read services")
            assertEquals(0, provider.currentCalls, "start must not acquire a fix")
            assertEquals(0, provider.requestCalls, "start must not request permission")
        }

    @Test
    fun startIsIdempotent() =
        runTest {
            val support = FakeMapPlatformSupport()
            val (vm, _, _) = viewModel(support)
            vm.start()
            val readsAfterFirst = support.reads
            vm.start()
            assertEquals(readsAfterFirst, support.reads, "second start must not re-evaluate")
        }

    @Test
    fun missingApiKeyShowsSetupRequiredAndBlocksLocationWork() =
        runTest {
            val (vm, provider, _) = viewModel(support = FakeMapPlatformSupport(configurationPresent = false))
            vm.start()
            val renderer = vm.state.value.renderer
            assertIs<MapRendererUiState.SetupRequired>(renderer)
            assertTrue(renderer.message.contains("MAPS_API_KEY"), "setup state must say what to configure")
            vm.recenter()
            assertEquals(0, provider.currentCalls, "no location work without a renderer")
            assertEquals(RecenterState.Idle, vm.state.value.recenter)
        }

    @Test
    fun unavailablePlatformReportsItsReason() =
        runTest {
            val (vm, provider, _) =
                viewModel(support = FakeMapPlatformSupport(rendererAvailable = false, reason = "pending Xcode"))
            vm.start()
            val renderer = vm.state.value.renderer
            assertIs<MapRendererUiState.PlatformUnavailable>(renderer)
            assertEquals("pending Xcode", renderer.reason)
            vm.recenter()
            assertEquals(0, provider.permissionCalls)
        }

    @Test
    fun recenterBeforeStartIsIgnored() =
        runTest {
            val (vm, provider, _) = viewModel()
            vm.recenter()
            assertEquals(0, provider.servicesCalls)
            assertEquals(0, provider.currentCalls)
        }

    // --- recenter: success / stale fallback / no fix ---

    @Test
    fun recenterMovesCameraToActualCurrentFix() =
        runTest {
            val (vm, _, _) =
                viewModel(
                    provider =
                        FakeLocationProvider(
                            currentResult = { LocationResult.Success(fix(FixRecency.Current)) },
                        ),
                )
            vm.start()
            val controller = RecordingCameraController()
            vm.onCameraControllerReady(controller)
            vm.recenter()
            val recenterState = vm.state.value.recenter
            assertIs<RecenterState.Centered>(recenterState)
            assertEquals(FixRecency.Current, recenterState.recency)
            assertEquals(5_000L, recenterState.ageMillis)
            assertEquals(1, controller.moves.size, "camera must move exactly once")
            val (position, animated) = controller.moves.single()
            assertEquals(GeoPoint(1.0, 2.0), position.target, "camera targets the real fix")
            assertEquals(MapViewModel.RECENTER_ZOOM, position.zoom)
            assertTrue(animated, "explicit recenter may animate")
        }

    @Test
    fun recenterFallsBackToStaleLastKnownAndLabelsIt() =
        runTest {
            val (vm, _, _) =
                viewModel(
                    provider =
                        FakeLocationProvider(
                            currentResult = { LocationResult.Failure(LocationError.Timeout) },
                            lastKnownResult = { LocationResult.Success(fix(FixRecency.LastKnown, ageMillis = 300_000L)) },
                        ),
                )
            vm.start()
            val controller = RecordingCameraController()
            vm.onCameraControllerReady(controller)
            vm.recenter()
            val recenterState = vm.state.value.recenter
            assertIs<RecenterState.Centered>(recenterState)
            assertEquals(FixRecency.LastKnown, recenterState.recency, "stale must not be shown as current")
            assertEquals(300_000L, recenterState.ageMillis)
            assertEquals(1, controller.moves.size, "stale fix still moves the camera, honestly labeled")
        }

    @Test
    fun recenterWithoutAnyFixReportsNoFixAndKeepsCamera() =
        runTest {
            val (vm, provider, _) =
                viewModel(
                    provider =
                        FakeLocationProvider(
                            currentResult = { LocationResult.Failure(LocationError.NoFixAvailable) },
                            lastKnownResult = { LocationResult.Failure(LocationError.NoFixAvailable) },
                        ),
                )
            vm.start()
            val controller = RecordingCameraController()
            vm.onCameraControllerReady(controller)
            vm.recenter()
            assertEquals(
                RecenterState.Unavailable(RecenterFailure.NoFix),
                vm.state.value.recenter,
            )
            assertTrue(controller.moves.isEmpty(), "no fix means no camera move — never a fake position")
            assertEquals(1, provider.lastKnownCalls, "last-known must be attempted before giving up")
        }

    // --- recenter: permission education precedes the prompt ---

    @Test
    fun recenterWithoutPermissionEducatesBeforeAnyRequest() =
        runTest {
            val (vm, provider, _) =
                viewModel(provider = FakeLocationProvider(permission = PermissionStatus.NotRequested))
            vm.start()
            vm.recenter()
            assertEquals(RecenterState.NeedsPermission(canAskAgain = true), vm.state.value.recenter)
            assertEquals(0, provider.requestCalls, "system prompt only after explicit consent")
            assertEquals(0, provider.currentCalls, "no acquisition during education")
        }

    @Test
    fun educationContinueRequestsThenAcquiresAndCenters() =
        runTest {
            val (vm, provider, _) =
                viewModel(
                    provider =
                        FakeLocationProvider(
                            permission = PermissionStatus.NotRequested,
                            requestResult = PermissionStatus.Granted(LocationPrecision.Precise),
                            currentResult = { LocationResult.Success(fix(FixRecency.Current)) },
                        ),
                )
            vm.start()
            vm.recenter()
            assertEquals(RecenterState.NeedsPermission(canAskAgain = true), vm.state.value.recenter)
            val controller = RecordingCameraController()
            vm.onCameraControllerReady(controller)
            vm.continueWithPermission()
            assertEquals(1, provider.requestCalls)
            assertEquals(1, provider.currentCalls)
            assertIs<RecenterState.Centered>(vm.state.value.recenter)
            assertEquals(1, controller.moves.size)
        }

    // --- recenter: typed failures (each with an honest recovery state) ---

    @Test
    fun servicesDisabledFailsBeforeAnyPermissionOrFixAttempt() =
        runTest {
            val (vm, provider, _) =
                viewModel(provider = FakeLocationProvider(services = LocationServicesStatus.Disabled))
            vm.start()
            vm.recenter()
            assertEquals(
                RecenterState.Unavailable(RecenterFailure.ServicesDisabled),
                vm.state.value.recenter,
            )
            assertEquals(0, provider.permissionCalls)
            assertEquals(0, provider.currentCalls)
        }

    @Test
    fun permissionBlockedReportsSettingsRecovery() =
        runTest {
            val (vm, provider, _) =
                viewModel(provider = FakeLocationProvider(permission = PermissionStatus.DeniedForever))
            vm.start()
            vm.recenter()
            assertEquals(
                RecenterState.Unavailable(RecenterFailure.PermissionBlocked),
                vm.state.value.recenter,
            )
            assertEquals(0, provider.requestCalls, "blocked permission must not re-prompt")
        }

    @Test
    fun fixPermissionDenialFallsBackToEducation() =
        runTest {
            val (vm, _, _) =
                viewModel(
                    provider =
                        FakeLocationProvider(
                            currentResult = { LocationResult.Failure(LocationError.PermissionDenied) },
                        ),
                )
            vm.start()
            vm.recenter()
            assertEquals(RecenterState.NeedsPermission(canAskAgain = true), vm.state.value.recenter)
        }

    @Test
    fun providerFailureSurfacesTypedReason() =
        runTest {
            val (vm, _, _) =
                viewModel(
                    provider =
                        FakeLocationProvider(
                            currentResult = { LocationResult.Failure(LocationError.ProviderFailure("play services missing")) },
                        ),
                )
            vm.start()
            val controller = RecordingCameraController()
            vm.onCameraControllerReady(controller)
            vm.recenter()
            assertEquals(
                RecenterState.Unavailable(RecenterFailure.ProviderError("play services missing")),
                vm.state.value.recenter,
            )
            assertTrue(controller.moves.isEmpty())
        }

    @Test
    fun platformUnavailableFixMapsToPlatformState() =
        runTest {
            val (vm, _, _) =
                viewModel(
                    provider =
                        FakeLocationProvider(
                            currentResult = { LocationResult.Failure(LocationError.PlatformUnavailable("no adapter")) },
                        ),
                )
            vm.start()
            vm.recenter()
            assertEquals(
                RecenterState.Unavailable(RecenterFailure.PlatformLocationUnavailable),
                vm.state.value.recenter,
            )
        }

    // --- camera readiness / buffering ---

    @Test
    fun cameraCommandIsBufferedUntilRendererReady() =
        runTest {
            val (vm, _, _) =
                viewModel(
                    provider =
                        FakeLocationProvider(
                            currentResult = { LocationResult.Success(fix(FixRecency.Current)) },
                        ),
                )
            vm.start()
            vm.recenter() // renderer not composed yet (unit-test timeline)
            assertIs<RecenterState.Centered>(vm.state.value.recenter)
            val controller = RecordingCameraController()
            vm.onCameraControllerReady(controller)
            assertEquals(1, controller.moves.size, "buffered command must flush on ready")
            assertFalse(controller.moves.single().second, "flush is deterministic, not animated")
        }

    // --- gesture ownership (manual control always wins) ---

    @Test
    fun userGestureDuringRecenterSuppressesTheCameraYank() =
        runTest {
            val (vm, provider, _) =
                viewModel(
                    provider =
                        FakeLocationProvider(
                            currentResult = { LocationResult.Success(fix(FixRecency.Current)) },
                            currentDelayMillis = 5_000L,
                        ),
                )
            vm.start()
            val controller = RecordingCameraController()
            vm.onCameraControllerReady(controller)
            val job = launch { vm.recenter() }
            runCurrent() // now suspended inside the fix request
            vm.onCameraMoveStarted(MapCameraMoveReason.UserGesture) // user pans away
            advanceUntilIdle()
            assertTrue(job.isCompleted)
            assertEquals(RecenterState.Idle, vm.state.value.recenter, "centered claim was invalidated")
            assertTrue(controller.moves.isEmpty(), "in-flight recenter must not yank a panned camera")
            assertEquals(1, provider.currentCalls)
        }

    @Test
    fun userGestureClearsCenteredClaimButAppCommandKeepsIt() =
        runTest {
            val (vm, _, _) =
                viewModel(
                    provider =
                        FakeLocationProvider(
                            currentResult = { LocationResult.Success(fix(FixRecency.Current)) },
                        ),
                )
            vm.start()
            vm.onCameraControllerReady(RecordingCameraController())
            vm.recenter()
            assertIs<RecenterState.Centered>(vm.state.value.recenter)
            vm.onCameraMoveStarted(MapCameraMoveReason.AppCommand) // our own animation
            assertIs<RecenterState.Centered>(vm.state.value.recenter, "own move keeps the claim")
            vm.onCameraMoveStarted(MapCameraMoveReason.UserGesture)
            assertEquals(RecenterState.Idle, vm.state.value.recenter, "user pan invalidates it")
        }

    @Test
    fun gesturesAloneNeverTriggerLocationWork() =
        runTest {
            val (vm, provider, _) = viewModel()
            vm.start()
            vm.onCameraMoveStarted(MapCameraMoveReason.UserGesture)
            vm.onCameraMoveStarted(MapCameraMoveReason.AppCommand)
            assertEquals(0, provider.permissionCalls)
            assertEquals(0, provider.servicesCalls)
            assertEquals(0, provider.currentCalls)
            assertEquals(0, provider.requestCalls)
        }

    // --- in-flight guard ---

    @Test
    fun secondRecenterDoesNotStartWhileOneIsInFlight() =
        runTest {
            val (vm, provider, _) =
                viewModel(
                    provider =
                        FakeLocationProvider(
                            currentResult = { LocationResult.Success(fix(FixRecency.Current)) },
                            currentDelayMillis = 5_000L,
                        ),
                )
            vm.start()
            vm.onCameraControllerReady(RecordingCameraController())
            val first = launch { vm.recenter() }
            runCurrent()
            vm.recenter() // double-tap: must be ignored, not queued
            advanceUntilIdle()
            first.join()
            assertEquals(1, provider.currentCalls, "exactly one acquisition per explicit action")
        }

    // --- settings recovery seams reuse the existing bridge ---

    @Test
    fun settingsRecoveryGoesThroughTheExistingOpener() =
        runTest {
            val (vm, _, opener) = viewModel()
            vm.onOpenAppSettings()
            vm.onOpenLocationSettings()
            assertEquals(1, opener.appSettingsCalls)
            assertEquals(1, opener.locationSettingsCalls)
        }
}
