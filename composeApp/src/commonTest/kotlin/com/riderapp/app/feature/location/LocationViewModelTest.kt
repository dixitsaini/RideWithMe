package com.riderapp.app.feature.location

import com.riderapp.app.core.common.AppClock
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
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

private class FakeLocationProvider(
    var permission: PermissionStatus = PermissionStatus.NotRequested,
    var services: LocationServicesStatus = LocationServicesStatus.Enabled,
    var currentResult: () -> LocationResult = { LocationResult.Failure(LocationError.Timeout) },
    var lastKnownResult: () -> LocationResult = { LocationResult.Failure(LocationError.NoFixAvailable) },
    var requestResult: PermissionStatus = PermissionStatus.Denied,
    var requestThrows: Boolean = false,
) : LocationProvider {
    var permissionCalls = 0
    var requestCalls = 0
    var currentCalls = 0
    var lastKnownCalls = 0

    override suspend fun permissionStatus(): PermissionStatus {
        permissionCalls++
        return permission
    }

    override suspend fun requestForegroundPermission(): PermissionStatus {
        requestCalls++
        if (requestThrows) throw IllegalStateException("bridge not attached")
        permission = requestResult
        return requestResult
    }

    override suspend fun servicesStatus(): LocationServicesStatus = services

    override suspend fun currentFix(): LocationResult {
        currentCalls++
        return currentResult()
    }

    override suspend fun lastKnownFix(): LocationResult {
        lastKnownCalls++
        return lastKnownResult()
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
 * Brick 2 §8 common tests: permission-state mapping and transitions,
 * current-vs-last-known representation, stale-vs-unavailable distinction,
 * error/recovery mapping, idempotency. Fakes only — no GPS/network.
 */
class LocationViewModelTest {
    private val clock = AppClock { FIXED_NOW }

    private fun viewModel(provider: FakeLocationProvider): Pair<LocationViewModel, RecordingSettingsOpener> {
        val opener = RecordingSettingsOpener()
        return LocationViewModel(provider, opener, clock) to opener
    }

    // --- startup evaluation (status reads only; no acquisition on open) ---

    @Test
    fun startShowsEducationBeforeAnyPrompt() =
        runTest {
            val (vm, _) = viewModel(FakeLocationProvider())
            vm.start()
            assertEquals(LocationUiState.ExplainingPermission, vm.state.value)
        }

    @Test
    fun startMapsDeniedForeverToBlocked() =
        runTest {
            val (vm, _) = viewModel(FakeLocationProvider(permission = PermissionStatus.DeniedForever))
            vm.start()
            assertEquals(LocationUiState.PermissionBlocked, vm.state.value)
        }

    @Test
    fun startMapsGrantedWithServicesOffToServicesDisabled() =
        runTest {
            val (vm, _) =
                viewModel(
                    FakeLocationProvider(
                        permission = PermissionStatus.Granted(LocationPrecision.Precise),
                        services = LocationServicesStatus.Disabled,
                    ),
                )
            vm.start()
            assertEquals(LocationUiState.ServicesDisabled, vm.state.value)
        }

    @Test
    fun startMapsGrantedAndEnabledToReadyWithPrecision() =
        runTest {
            val (vm, _) =
                viewModel(FakeLocationProvider(permission = PermissionStatus.Granted(LocationPrecision.Approximate)))
            vm.start()
            assertEquals(LocationUiState.Ready(LocationPrecision.Approximate), vm.state.value)
        }

    @Test
    fun startMapsNotSupportedToHonestPlatformState() =
        runTest {
            val (vm, _) = viewModel(FakeLocationProvider(permission = PermissionStatus.NotSupported("no adapter")))
            vm.start()
            assertEquals(LocationUiState.PlatformNotImplemented("no adapter"), vm.state.value)
        }

    @Test
    fun startIsIdempotentAndReadsStatusOnce() =
        runTest {
            val provider = FakeLocationProvider()
            val (vm, _) = viewModel(provider)
            vm.start()
            vm.start()
            assertEquals(1, provider.permissionCalls, "start() must evaluate status exactly once")
        }

    @Test
    fun recheckReReadsStatusAfterRecovery() =
        runTest {
            val provider =
                FakeLocationProvider(
                    permission = PermissionStatus.Granted(LocationPrecision.Precise),
                    services = LocationServicesStatus.Disabled,
                )
            val (vm, _) = viewModel(provider)
            vm.start()
            assertEquals(LocationUiState.ServicesDisabled, vm.state.value)
            provider.services = LocationServicesStatus.Enabled
            vm.recheck()
            assertEquals(LocationUiState.Ready(LocationPrecision.Precise), vm.state.value)
        }

    // --- education → request → acquire flow ---

    @Test
    fun educationGrantAcquiresCurrentFixWithHonestAge() =
        runTest {
            val provider =
                FakeLocationProvider(
                    requestResult = PermissionStatus.Granted(LocationPrecision.Precise),
                    currentResult = { LocationResult.Success(fix(FixRecency.Current, ageMillis = 2_000L)) },
                )
            val (vm, _) = viewModel(provider)
            vm.start()
            vm.requestPermissionAfterEducation()
            assertEquals(1, provider.requestCalls)
            val state = vm.state.value
            assertTrue(state is LocationUiState.CurrentAvailable, "expected current fix, got $state")
            assertEquals(2_000L, state.ageMillis)
        }

    @Test
    fun educationDenialLandsInDeniedState() =
        runTest {
            val (vm, _) = viewModel(FakeLocationProvider(requestResult = PermissionStatus.Denied))
            vm.start()
            vm.requestPermissionAfterEducation()
            assertEquals(LocationUiState.PermissionDenied(canAskAgain = true), vm.state.value)
        }

    @Test
    fun educationDenialForeverLandsInBlockedState() =
        runTest {
            val (vm, _) = viewModel(FakeLocationProvider(requestResult = PermissionStatus.DeniedForever))
            vm.start()
            vm.requestPermissionAfterEducation()
            assertEquals(LocationUiState.PermissionBlocked, vm.state.value)
        }

    @Test
    fun bridgeFailureIsRecoverableNotAFakeGrant() =
        runTest {
            val (vm, _) = viewModel(FakeLocationProvider(requestThrows = true))
            vm.start()
            vm.requestPermissionAfterEducation()
            assertTrue(vm.state.value is LocationUiState.RecoverableError, "got ${vm.state.value}")
        }

    // --- acquisition paths ---

    @Test
    fun acquireWithServicesDisabledNeverTouchesTheProvider() =
        runTest {
            val provider =
                FakeLocationProvider(
                    permission = PermissionStatus.Granted(LocationPrecision.Precise),
                    services = LocationServicesStatus.Disabled,
                )
            val (vm, _) = viewModel(provider)
            vm.start()
            vm.acquireLocation()
            assertEquals(LocationUiState.ServicesDisabled, vm.state.value)
            assertEquals(0, provider.currentCalls, "no fix attempt while services are off")
        }

    @Test
    fun acquireWithRevokedPermissionSurfacesDenied() =
        runTest {
            val provider = FakeLocationProvider(permission = PermissionStatus.Denied)
            val (vm, _) = viewModel(provider)
            vm.start()
            vm.acquireLocation()
            assertEquals(LocationUiState.PermissionDenied(canAskAgain = true), vm.state.value)
            assertEquals(0, provider.currentCalls)
        }

    @Test
    fun timeoutFallsBackToLabeledLastKnownStale() =
        runTest {
            val provider =
                FakeLocationProvider(
                    permission = PermissionStatus.Granted(LocationPrecision.Precise),
                    currentResult = { LocationResult.Failure(LocationError.Timeout) },
                    lastKnownResult = { LocationResult.Success(fix(FixRecency.LastKnown, ageMillis = 90_000L)) },
                )
            val (vm, _) = viewModel(provider)
            vm.start()
            vm.acquireLocation()
            val state = vm.state.value
            assertTrue(state is LocationUiState.LastKnownStale, "expected stale last-known, got $state")
            assertEquals(90_000L, state.ageMillis)
            assertEquals(FixRecency.LastKnown, state.fix.recency)
        }

    @Test
    fun noFixAnywhereIsUnavailableNotStale() =
        runTest {
            val provider =
                FakeLocationProvider(
                    permission = PermissionStatus.Granted(LocationPrecision.Precise),
                    currentResult = { LocationResult.Failure(LocationError.NoFixAvailable) },
                    lastKnownResult = { LocationResult.Failure(LocationError.NoFixAvailable) },
                )
            val (vm, _) = viewModel(provider)
            vm.start()
            vm.acquireLocation()
            assertEquals(LocationUiState.Unavailable, vm.state.value)
        }

    @Test
    fun providerFailureIsRecoverableAndRetrySucceeds() =
        runTest {
            var failFirst = true
            val provider =
                FakeLocationProvider(
                    permission = PermissionStatus.Granted(LocationPrecision.Precise),
                    currentResult = {
                        if (failFirst) {
                            LocationResult.Failure(LocationError.ProviderFailure("ApiException"))
                        } else {
                            LocationResult.Success(fix(FixRecency.Current))
                        }
                    },
                )
            val (vm, _) = viewModel(provider)
            vm.start()
            vm.acquireLocation()
            assertTrue(vm.state.value is LocationUiState.RecoverableError, "got ${vm.state.value}")
            failFirst = false
            vm.acquireLocation()
            assertTrue(vm.state.value is LocationUiState.CurrentAvailable, "retry must recover, got ${vm.state.value}")
        }

    @Test
    fun midFlowPermissionRevocationMapsToDenied() =
        runTest {
            val provider =
                FakeLocationProvider(
                    permission = PermissionStatus.Granted(LocationPrecision.Precise),
                    currentResult = { LocationResult.Failure(LocationError.PermissionDenied) },
                )
            val (vm, _) = viewModel(provider)
            vm.start()
            vm.acquireLocation()
            assertEquals(LocationUiState.PermissionDenied(canAskAgain = true), vm.state.value)
        }

    @Test
    fun platformUnavailableFromProviderMapsToHonestState() =
        runTest {
            val provider =
                FakeLocationProvider(
                    permission = PermissionStatus.Granted(LocationPrecision.Precise),
                    currentResult = { LocationResult.Failure(LocationError.PlatformUnavailable("desktop")) },
                )
            val (vm, _) = viewModel(provider)
            vm.start()
            vm.acquireLocation()
            assertEquals(LocationUiState.PlatformNotImplemented("desktop"), vm.state.value)
        }

    @Test
    fun settingsRecoveryActionsReachThePlatformOpener() =
        runTest {
            val (vm, opener) = viewModel(FakeLocationProvider())
            vm.start()
            vm.onOpenAppSettings()
            vm.onOpenLocationSettings()
            assertEquals(1, opener.appSettingsCalls)
            assertEquals(1, opener.locationSettingsCalls)
        }
}
