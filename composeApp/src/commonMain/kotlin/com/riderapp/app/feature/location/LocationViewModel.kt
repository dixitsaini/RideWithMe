package com.riderapp.app.feature.location

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riderapp.app.core.common.AppClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Explicit UI states for the location foundation (blueprint 01 §6 UI state
 * contract, brick-2 scope list). Permission state, device-services state,
 * current-fix availability and last-known freshness are kept separate —
 * never collapsed into one Boolean (blueprint 02 §7).
 *
 * No raw coordinates appear in any state (display metadata only), so states
 * are log-safe by construction.
 */
sealed interface LocationUiState {
    /** Startup check in flight (permission/services). */
    data object Checking : LocationUiState

    /** First-run education, shown before any system prompt. */
    data object ExplainingPermission : LocationUiState

    /** System permission dialog is showing. */
    data object RequestingPermission : LocationUiState

    /** Denied but the platform prompt can be shown again. */
    data class PermissionDenied(
        val canAskAgain: Boolean,
    ) : LocationUiState

    /** Denied with only system Settings able to change it. */
    data object PermissionBlocked : LocationUiState

    /** Permission OK but device location services are off. */
    data object ServicesDisabled : LocationUiState

    /** Granted; ready to fetch on explicit user action. */
    data class Ready(
        val precision: LocationPrecision,
    ) : LocationUiState

    /** Current-fix request in flight. */
    data object RetrievingCurrent : LocationUiState

    /** Fresh current fix available (display metadata only). */
    data class CurrentAvailable(
        val fix: LocationFix,
        val ageMillis: Long,
    ) : LocationUiState

    /** Only a stale last-known fix; explicitly labeled, never shown as current. */
    data class LastKnownStale(
        val fix: LocationFix,
        val ageMillis: Long,
    ) : LocationUiState

    /** Neither current nor last-known fix obtainable (timeout/no fix). */
    data object Unavailable : LocationUiState

    /** Recoverable platform/provider failure with a retry path. */
    data class RecoverableError(
        val reason: String,
    ) : LocationUiState

    /** This platform build has no location implementation yet (honest state). */
    data class PlatformNotImplemented(
        val reason: String,
    ) : LocationUiState
}

/**
 * Location flow controller. Owns the permission-education → request →
 * acquire journey for the location card.
 *
 * Invariants:
 * - Nothing acquires location until an explicit user action (education CTA
 *   or Refresh/Get-location). Opening the app or the screen only *reads*
 *   permission/services status.
 * - Never starts continuous tracking; single on-demand fixes only.
 * - [start] is idempotent (safe for re-attach/LaunchedEffect re-run).
 * - A concurrent [acquireLocation] is not started while one is in flight.
 *
 * Test seam: the suspend core of each action is public and returns normally
 * after state settles, so common tests drive the machine with a fake
 * [LocationProvider] and a fixed [AppClock] without needing UI or dispatchers.
 * The `on*` wrappers merely launch the same cores in [viewModelScope].
 */
class LocationViewModel(
    private val provider: LocationProvider,
    private val settingsOpener: SettingsOpener,
    private val clock: AppClock,
) : ViewModel() {
    private val _state = MutableStateFlow<LocationUiState>(LocationUiState.Checking)
    val state: StateFlow<LocationUiState> = _state.asStateFlow()

    private var started = false

    /** Reads status only; safe on open. Idempotent. */
    fun onStart() {
        viewModelScope.launch { start() }
    }

    /** Test/core twin of [onStart]; no-op after the first successful evaluation. */
    suspend fun start() {
        if (started) return
        started = true
        evaluateStatus()
    }

    /** Re-reads status (e.g. "Check again" after re-enabling services). */
    fun onRecheck() {
        viewModelScope.launch { recheck() }
    }

    /** Test/core twin of [onRecheck]; always re-evaluates. */
    suspend fun recheck() {
        evaluateStatus()
    }

    /** Education CTA → explicit permission request → auto-acquire on grant. */
    fun onEducationContinue() {
        viewModelScope.launch { requestPermissionAfterEducation() }
    }

    /** Test/core twin of [onEducationContinue]. */
    suspend fun requestPermissionAfterEducation() {
        _state.value = LocationUiState.RequestingPermission
        val status =
            try {
                provider.requestForegroundPermission()
            } catch (e: Exception) {
                // Honest failure: the platform bridge itself was not ready.
                _state.value = LocationUiState.RecoverableError(e::class.simpleName ?: "bridge failure")
                return
            }
        when (status) {
            is PermissionStatus.Granted -> {
                acquireLocation()
            }

            PermissionStatus.DeniedForever -> {
                _state.value = LocationUiState.PermissionBlocked
            }

            PermissionStatus.Denied, PermissionStatus.NotRequested -> {
                _state.value = LocationUiState.PermissionDenied(canAskAgain = true)
            }

            is PermissionStatus.NotSupported -> {
                _state.value = LocationUiState.PlatformNotImplemented(status.reason)
            }
        }
    }

    /** "Ask again" reuses the same explicit-request path (may auto-fail to Blocked). */
    fun onAskAgain() {
        viewModelScope.launch { requestPermissionAfterEducation() }
    }

    /** Get current location / retry. No-op while a request is in flight. */
    fun onAcquireLocation() {
        viewModelScope.launch { acquireLocation() }
    }

    /** Test/core twin of [onAcquireLocation]; idempotent while in flight. */
    suspend fun acquireLocation() {
        if (_state.value == LocationUiState.RetrievingCurrent) return
        when (provider.servicesStatus()) {
            LocationServicesStatus.Disabled -> {
                _state.value = LocationUiState.ServicesDisabled
                return
            }

            LocationServicesStatus.Unknown, LocationServicesStatus.Enabled -> {
                Unit
            }
        }
        when (val permission = provider.permissionStatus()) {
            is PermissionStatus.Granted -> {
                Unit
            }

            PermissionStatus.DeniedForever -> {
                _state.value = LocationUiState.PermissionBlocked
                return
            }

            PermissionStatus.Denied -> {
                _state.value = LocationUiState.PermissionDenied(canAskAgain = true)
                return
            }

            PermissionStatus.NotRequested -> {
                _state.value = LocationUiState.ExplainingPermission
                return
            }

            is PermissionStatus.NotSupported -> {
                _state.value = LocationUiState.PlatformNotImplemented(permission.reason)
                return
            }
        }
        _state.value = LocationUiState.RetrievingCurrent
        when (val result = provider.currentFix()) {
            is LocationResult.Success -> {
                _state.value = currentAvailable(result.fix)
            }

            is LocationResult.Failure -> {
                when (result.error) {
                    LocationError.Timeout, LocationError.NoFixAvailable -> {
                        fallbackToLastKnown()
                    }

                    LocationError.PermissionDenied -> {
                        _state.value = LocationUiState.PermissionDenied(canAskAgain = true)
                    }

                    LocationError.PermissionDeniedForever -> {
                        _state.value = LocationUiState.PermissionBlocked
                    }

                    LocationError.ServicesDisabled -> {
                        _state.value = LocationUiState.ServicesDisabled
                    }

                    is LocationError.PlatformUnavailable -> {
                        _state.value = LocationUiState.PlatformNotImplemented(result.error.reason)
                    }

                    is LocationError.ProviderFailure -> {
                        _state.value = LocationUiState.RecoverableError(result.error.reason)
                    }
                }
            }
        }
    }

    fun onOpenAppSettings() {
        settingsOpener.openAppSettings()
    }

    fun onOpenLocationSettings() {
        settingsOpener.openLocationSettings()
    }

    /** Last-known fallback after a failed current-fix attempt; stale is labeled. */
    private suspend fun fallbackToLastKnown() {
        when (val result = provider.lastKnownFix()) {
            is LocationResult.Success -> {
                _state.value =
                    LocationUiState.LastKnownStale(
                        fix = result.fix,
                        ageMillis = clock.nowMillis() - result.fix.timestampMillis,
                    )
            }

            is LocationResult.Failure -> {
                _state.value = LocationUiState.Unavailable
            }
        }
    }

    private fun currentAvailable(fix: LocationFix): LocationUiState =
        LocationUiState.CurrentAvailable(
            fix = fix,
            ageMillis = (clock.nowMillis() - fix.timestampMillis).coerceAtLeast(0L),
        )

    private suspend fun evaluateStatus() {
        when (val permission = provider.permissionStatus()) {
            is PermissionStatus.NotSupported -> {
                _state.value = LocationUiState.PlatformNotImplemented(permission.reason)
            }

            PermissionStatus.NotRequested -> {
                _state.value = LocationUiState.ExplainingPermission
            }

            PermissionStatus.Denied -> {
                _state.value = LocationUiState.PermissionDenied(canAskAgain = true)
            }

            PermissionStatus.DeniedForever -> {
                _state.value = LocationUiState.PermissionBlocked
            }

            is PermissionStatus.Granted -> {
                when (provider.servicesStatus()) {
                    LocationServicesStatus.Disabled -> {
                        _state.value = LocationUiState.ServicesDisabled
                    }

                    LocationServicesStatus.Enabled, LocationServicesStatus.Unknown -> {
                        _state.value = LocationUiState.Ready(permission.precision)
                    }
                }
            }
        }
    }
}
