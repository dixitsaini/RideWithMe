package com.riderapp.app.feature.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riderapp.app.core.common.AppClock
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.LocationError
import com.riderapp.app.feature.location.LocationFix
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationResult
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.PermissionStatus
import com.riderapp.app.feature.location.SettingsOpener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Renderer readiness / configuration state for the map surface (never a fake success). */
sealed interface MapRendererUiState {
    /** One-shot configuration check in flight. */
    data object CheckingSetup : MapRendererUiState

    /** Renderer exists but no usable API key — explicit setup state, no blank/fake map. */
    data class SetupRequired(
        val message: String,
    ) : MapRendererUiState

    /** Platform ships no renderer in this build (desktop, iOS pending bridge). */
    data class PlatformUnavailable(
        val reason: String,
    ) : MapRendererUiState

    /** Real renderer available and configured; genuine map may render. */
    data class Ready(
        val capabilities: MapCapabilities,
    ) : MapRendererUiState
}

/** What the next explicit recenter step needs from the user, kept honest and separate. */
sealed interface RecenterState {
    /** No recenter yet, or the claim was cleared by a user camera gesture. */
    data object Idle : RecenterState

    /** Inline education precedes the system prompt (permission not yet usable). */
    data class NeedsPermission(
        val canAskAgain: Boolean,
    ) : RecenterState

    /** System permission dialog visible. */
    data object RequestingPermission : RecenterState

    /** On-demand one-shot fix request in flight (never continuous tracking). */
    data object Locating : RecenterState

    /**
     * Camera moved to an actual usable fix. Freshness is explicit: a
     * [FixRecency.LastKnown] fix is always stale by definition.
     */
    data class Centered(
        val accuracyMeters: Float,
        val ageMillis: Long,
        val recency: FixRecency,
    ) : RecenterState

    /** Operation failed at a typed boundary; each carries a recovery path in the UI. */
    data class Unavailable(
        val failure: RecenterFailure,
    ) : RecenterState
}

/** Typed recenter failures. Coordinates never appear here — states are log-safe. */
sealed interface RecenterFailure {
    data object ServicesDisabled : RecenterFailure

    data object PermissionBlocked : RecenterFailure

    data object NoFix : RecenterFailure

    data object PlatformLocationUnavailable : RecenterFailure

    data class ProviderError(
        val reason: String,
    ) : RecenterFailure
}

/** Combined map screen state: renderer readiness + recenter status. */
data class MapUiState(
    val renderer: MapRendererUiState = MapRendererUiState.CheckingSetup,
    val recenter: RecenterState = RecenterState.Idle,
)

/**
 * Map feature controller (brick 3).
 *
 * Invariants:
 * - [start] only reads [MapPlatformSupport] — opening the map NEVER reads
 *   permission, requests a fix, starts tracking, or creates any ride or
 *   navigation state (blueprint D-009/D-011).
 * - Location access happens only inside an explicit recenter action, through
 *   the Brick 2 [LocationProvider] (no second permission implementation).
 * - Camera moves only on an actual usable fix; a stale last-known fix is
 *   labeled stale, never presented as current.
 * - A user camera gesture during an in-flight recenter cancels the camera
 *   move (manual control wins) and clears any "centered" claim.
 * - [start] is idempotent; a second recenter never starts while one is in
 *   flight.
 *
 * Test seam mirrors [com.riderapp.app.feature.location.LocationViewModel]:
 * each action's suspend core is public and settles synchronously against a
 * fake provider + fixed clock without UI or dispatchers.
 */
class MapViewModel(
    private val platformSupport: MapPlatformSupport,
    private val provider: LocationProvider,
    private val settingsOpener: SettingsOpener,
    private val clock: AppClock,
) : ViewModel() {
    private val _state = MutableStateFlow(MapUiState())
    val state: StateFlow<MapUiState> = _state.asStateFlow()

    private var started = false
    private var recenterInFlight = false
    private var userInterrupted = false
    private var cameraController: MapCameraController? = null
    private var pendingCameraMove: MapCameraPosition? = null

    /** Reads renderer configuration only. Idempotent; touches no location state. */
    fun onStart() {
        viewModelScope.launch { start() }
    }

    /** Test/core twin of [onStart]. */
    suspend fun start() {
        if (started) return
        started = true
        _state.update { it.copy(renderer = rendererState()) }
    }

    /** Renderer capabilities are surfaced once for the Ready state. */
    private fun rendererState(): MapRendererUiState =
        when {
            !platformSupport.isRendererAvailable -> {
                MapRendererUiState.PlatformUnavailable(
                    platformSupport.unavailableReason ?: DEFAULT_UNAVAILABLE_REASON,
                )
            }

            !platformSupport.isConfigurationPresent -> {
                MapRendererUiState.SetupRequired(SETUP_REQUIRED_MESSAGE)
            }

            else -> {
                MapRendererUiState.Ready(platformSupport.capabilities)
            }
        }

    /**
     * Called by the composed renderer (suspend: awaiting this means the
     * command buffer has been handed over); replaces stale controllers after
     * re-attach. Buffered pre-ready commands flush here, once, deterministically.
     */
    suspend fun onCameraControllerReady(controller: MapCameraController) {
        cameraController = controller
        val pending = pendingCameraMove
        if (pending != null) {
            pendingCameraMove = null
            controller.moveTo(pending, animated = false)
        }
    }

    /**
     * Applies an externally computed camera position (brick 8 route preview
     * fits the chosen route's bounds via [com.riderapp.app.feature.map
     * .MapCameraFit]). Buffered until the renderer is ready, exactly like a
     * recenter command, so a route chosen before load is never dropped.
     */
    fun onCameraMoveRequested(
        position: MapCameraPosition,
        animated: Boolean,
    ) {
        viewModelScope.launch { moveCamera(position, animated) }
    }

    /** Test/core twin of [onCameraMoveRequested]. */
    suspend fun moveCamera(
        position: MapCameraPosition,
        animated: Boolean,
    ) {
        val controller = cameraController
        if (controller == null) {
            pendingCameraMove = position
        } else {
            controller.moveTo(position, animated = animated)
        }
    }

    /** Explicit recenter entry point (button tap). No-op while one is in flight. */
    fun onRecenterClick() {
        viewModelScope.launch { recenter() }
    }

    /** Test/core twin of [onRecenterClick]. */
    suspend fun recenter() {
        if (recenterInFlight) return
        if (_state.value.renderer !is MapRendererUiState.Ready) return
        recenterInFlight = true
        userInterrupted = false
        try {
            when (provider.servicesStatus()) {
                LocationServicesStatus.Disabled -> {
                    _state.update { it.copy(recenter = RecenterState.Unavailable(RecenterFailure.ServicesDisabled)) }
                    return
                }

                LocationServicesStatus.Enabled, LocationServicesStatus.Unknown -> {
                    Unit
                }
            }
            when (val permission = provider.permissionStatus()) {
                is PermissionStatus.Granted -> {
                    acquireAndCenter()
                }

                PermissionStatus.NotRequested, PermissionStatus.Denied -> {
                    _state.update { it.copy(recenter = RecenterState.NeedsPermission(canAskAgain = true)) }
                }

                PermissionStatus.DeniedForever -> {
                    _state.update { it.copy(recenter = RecenterState.Unavailable(RecenterFailure.PermissionBlocked)) }
                }

                is PermissionStatus.NotSupported -> {
                    _state.update {
                        it.copy(recenter = RecenterState.Unavailable(RecenterFailure.PlatformLocationUnavailable))
                    }
                }
            }
        } finally {
            recenterInFlight = false
        }
    }

    /**
     * Inline education CTA → system prompt (same Brick 2 bridge) → on grant,
     * acquire a real fix and move the camera.
     */
    fun onRecenterContinue() {
        viewModelScope.launch { continueWithPermission() }
    }

    /** Test/core twin of [onRecenterContinue]. */
    suspend fun continueWithPermission() {
        if (recenterInFlight) return
        if (_state.value.renderer !is MapRendererUiState.Ready) return
        recenterInFlight = true
        userInterrupted = false
        try {
            _state.update { it.copy(recenter = RecenterState.RequestingPermission) }
            when (
                val status =
                    try {
                        provider.requestForegroundPermission()
                    } catch (e: Exception) {
                        // Honest failure: the platform bridge itself was not ready.
                        _state.update {
                            it.copy(
                                recenter =
                                    RecenterState.Unavailable(
                                        RecenterFailure.ProviderError(e::class.simpleName ?: "bridge failure"),
                                    ),
                            )
                        }
                        return
                    }
            ) {
                is PermissionStatus.Granted -> {
                    acquireAndCenter()
                }

                PermissionStatus.DeniedForever -> {
                    _state.update { it.copy(recenter = RecenterState.Unavailable(RecenterFailure.PermissionBlocked)) }
                }

                PermissionStatus.Denied, PermissionStatus.NotRequested -> {
                    _state.update { it.copy(recenter = RecenterState.NeedsPermission(canAskAgain = true)) }
                }

                is PermissionStatus.NotSupported -> {
                    _state.update {
                        it.copy(recenter = RecenterState.Unavailable(RecenterFailure.PlatformLocationUnavailable))
                    }
                }
            }
        } finally {
            recenterInFlight = false
        }
    }

    /** Retry from any failed recenter state (same explicit path). */
    fun onRetryRecenter() {
        onRecenterClick()
    }

    fun onOpenAppSettings() {
        settingsOpener.openAppSettings()
    }

    fun onOpenLocationSettings() {
        settingsOpener.openLocationSettings()
    }

    /**
     * Camera moved for a reason. A user gesture means manual control: a
     * pending recenter must not yank the camera afterwards, and a previous
     * "centered" claim no longer holds. App commands (our own move) keep it.
     */
    fun onCameraMoveStarted(reason: MapCameraMoveReason) {
        if (reason != MapCameraMoveReason.UserGesture) return
        if (recenterInFlight) {
            userInterrupted = true
            _state.update { if (it.recenter != RecenterState.Idle) it.copy(recenter = RecenterState.Idle) else it }
        } else {
            _state.update { if (it.recenter is RecenterState.Centered) it.copy(recenter = RecenterState.Idle) else it }
        }
    }

    private suspend fun acquireAndCenter() {
        if (userInterrupted) return
        _state.update { it.copy(recenter = RecenterState.Locating) }
        when (val result = provider.currentFix()) {
            is LocationResult.Success -> {
                centerOn(result.fix)
            }

            is LocationResult.Failure -> {
                when (result.error) {
                    LocationError.Timeout, LocationError.NoFixAvailable -> {
                        fallbackToLastKnown()
                    }

                    LocationError.PermissionDenied -> {
                        _state.update { it.copy(recenter = RecenterState.NeedsPermission(canAskAgain = true)) }
                    }

                    LocationError.PermissionDeniedForever -> {
                        _state.update { it.copy(recenter = RecenterState.Unavailable(RecenterFailure.PermissionBlocked)) }
                    }

                    LocationError.ServicesDisabled -> {
                        _state.update { it.copy(recenter = RecenterState.Unavailable(RecenterFailure.ServicesDisabled)) }
                    }

                    is LocationError.PlatformUnavailable -> {
                        _state.update {
                            it.copy(recenter = RecenterState.Unavailable(RecenterFailure.PlatformLocationUnavailable))
                        }
                    }

                    is LocationError.ProviderFailure -> {
                        _state.update {
                            it.copy(recenter = RecenterState.Unavailable(RecenterFailure.ProviderError(result.error.reason)))
                        }
                    }
                }
            }
        }
    }

    /** Last-known fallback after a failed current-fix attempt; always labeled stale. */
    private suspend fun fallbackToLastKnown() {
        if (userInterrupted) return
        when (val result = provider.lastKnownFix()) {
            is LocationResult.Success -> {
                centerOn(result.fix)
            }

            is LocationResult.Failure -> {
                _state.update { it.copy(recenter = RecenterState.Unavailable(RecenterFailure.NoFix)) }
            }
        }
    }

    private suspend fun centerOn(fix: LocationFix) {
        if (userInterrupted) return
        val position =
            MapCameraPosition(
                target = fix.point,
                zoom = RECENTER_ZOOM,
                bearingDegrees = 0f,
                tiltDegrees = 0f,
            )
        val controller = cameraController
        if (controller == null) {
            pendingCameraMove = position
        } else {
            controller.moveTo(position, animated = true)
        }
        _state.update {
            it.copy(
                recenter =
                    RecenterState.Centered(
                        accuracyMeters = fix.accuracyMeters,
                        ageMillis = (clock.nowMillis() - fix.timestampMillis).coerceAtLeast(0L),
                        recency = fix.recency,
                    ),
            )
        }
    }

    companion object {
        /** Street-level zoom for "take me to my location" recenter commands. */
        const val RECENTER_ZOOM = 16f

        const val SETUP_REQUIRED_MESSAGE =
            "The Google Maps API key is not configured for this build. " +
                "Add MAPS_API_KEY to an untracked secrets.properties file " +
                "(see secrets.properties.example)."

        const val DEFAULT_UNAVAILABLE_REASON =
            "This platform build has no map renderer yet."
    }
}
