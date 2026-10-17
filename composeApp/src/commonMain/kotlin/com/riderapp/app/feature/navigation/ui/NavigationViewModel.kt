package com.riderapp.app.feature.navigation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.destination.domain.RoutePreview
import com.riderapp.app.feature.location.LocationError
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationResult
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.LocationStreamProvider
import com.riderapp.app.feature.location.PermissionStatus
import com.riderapp.app.feature.location.SettingsOpener
import com.riderapp.app.feature.navigation.domain.NavigationBlocker
import com.riderapp.app.feature.navigation.domain.NavigationError
import com.riderapp.app.feature.navigation.domain.NavigationPhase
import com.riderapp.app.feature.navigation.domain.NavigationSession
import com.riderapp.app.feature.navigation.domain.NavigationSessionState
import com.riderapp.app.feature.navigation.domain.StartNavigation
import com.riderapp.app.feature.trips.domain.RecordedTrip
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the navigation screen renders. Every state is a real, non-faked outcome. */
sealed interface NavigationUiState {
    /** No session has been started (the user has not tapped Start Navigation). */
    data object Idle : NavigationUiState

    /**
     * A session exists and is live. [session] carries the real guidance,
     * trip counters and blocker. The screen renders from it directly — no
     * derived copy that could drift.
     */
    data class Active(
        val session: NavigationSessionState,
    ) : NavigationUiState

    /** The session was cancelled; the recording was discarded, not saved. */
    data object Cancelled : NavigationUiState

    /**
     * The session ended and the trip was finalized. [trip] is the saved trip
     * (non-null when anything was recorded); null means nothing was saved.
     */
    data class Ended(
        val trip: RecordedTrip?,
        /** True when the trip could not be persisted locally. */
        val saveFailed: Boolean = false,
    ) : NavigationUiState

    /** Typed failure at the session boundary (invalid preview, storage, …). */
    data class Failed(
        val message: String,
        val canRetry: Boolean,
    ) : NavigationUiState
}

/**
 * Navigation screen controller (brick 9).
 *
 * Responsibilities:
 * - Owns the location-stream collection for the active session (foreground
 *   only, D-042): the ViewModel's [viewModelScope] is the lifetime, so
 *   leaving the screen stops tracking exactly like [NavigationSession
 *   .stopCollecting].
 * - Pre-checks permission/services before starting the stream, exactly like
 *   the live-map session — a typed failure is surfaced, never swallowed.
 * - Feeds real fixes (or typed failures) into the [NavigationSession]; the
 *   session owns the lifecycle, the VM owns the collection.
 *
 * Invariants:
 * - [onStartNavigation] is the ONLY path that creates a session. Opening the
 *   screen, the map, or the trip history calls [onScreenOpened], which only
 *   re-attaches to an already-running session — it never starts one.
 * - Leaving the screen (onCleared) requests the session stop collecting and
 *   finalizes an interrupted trip; it never silently "ends" as completed.
 *
 * Test seam: suspend cores are public and settle synchronously against fakes
 * without UI or dispatchers.
 */
class NavigationViewModel(
    private val session: NavigationSession,
    private val locationProvider: LocationProvider,
    private val streamProvider: LocationStreamProvider,
    private val settingsOpener: SettingsOpener,
    private val logger: AppLogger,
) : ViewModel() {
    private val _uiState = MutableStateFlow<NavigationUiState>(NavigationUiState.Idle)
    val uiState: StateFlow<NavigationUiState> = _uiState.asStateFlow()

    private var streamJob: Job? = null

    init {
        // Mirror the session's lifecycle into UI state so a session started
        // elsewhere (or finalized by a lifecycle hook) is reflected here.
        viewModelScope.launch {
            session.state.collect { sessionState ->
                _uiState.value = sessionState.toUiState(_uiState.value)
            }
        }
    }

    /**
     * Called when the screen opens. Re-attaches to a live session if one
     * exists (Back-and-return, process-recreation); otherwise stays Idle.
     * NEVER starts a session — only [onStartNavigation] does (D-007).
     */
    fun onScreenOpened() {
        val current = session.state.value ?: return
        _uiState.value = current.toUiState(_uiState.value)
    }

    /**
     * The ONLY session-creating action: an explicit Start Navigation from a
     * confirmed route preview. Idempotent while a session is live (the
     * session rejects a second start; the VM surfaces the typed error).
     */
    fun onStartNavigation(preview: RoutePreview) {
        viewModelScope.launch { startNavigation(preview) }
    }

    /** Test/core twin of [onStartNavigation]. */
    suspend fun startNavigation(preview: RoutePreview) {
        val result = session.start(StartNavigation(preview))
        result.fold(
            onSuccess = {
                _uiState.value = session.state.value?.toUiState(_uiState.value) ?: NavigationUiState.Idle
                beginCollecting()
            },
            onFailure = { error ->
                logger.warn("Navigation start failed", mapOf("error" to (error::class.simpleName ?: "unknown")))
                _uiState.value =
                    NavigationUiState.Failed(
                        message = (error as? NavigationError)?.toUserMessage() ?: "Something went wrong. Please try again.",
                        canRetry = error is NavigationError.AlreadyActive,
                    )
            },
        )
    }

    fun onPause() {
        viewModelScope.launch { pause() }
    }

    /** Test/core twin of [onPause]. */
    suspend fun pause() {
        session.pause()
        _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
    }

    fun onResume() {
        viewModelScope.launch { resume() }
    }

    /** Test/core twin of [onResume]. */
    suspend fun resume() {
        session.resume()
        _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
    }

    /** Explicit End: finalizes and persists the trip. Confirmation is the screen's job. */
    fun onEnd() {
        viewModelScope.launch { end() }
    }

    /** Test/core twin of [onEnd]. */
    suspend fun end() {
        streamJob?.cancel()
        streamJob = null
        val result = session.end()
        result.fold(
            onSuccess = { trip ->
                _uiState.value = NavigationUiState.Ended(trip = trip, saveFailed = false)
            },
            onFailure = { error ->
                logger.warn("Navigation end failed", mapOf("error" to (error::class.simpleName ?: "unknown")))
                _uiState.value =
                    NavigationUiState.Failed(
                        message = (error as? NavigationError)?.toUserMessage() ?: "Something went wrong. Please try again.",
                        canRetry = false,
                    )
            },
        )
    }

    /** Explicit Cancel: discards the recording, leaves any active ride untouched. */
    fun onCancel() {
        viewModelScope.launch { cancel() }
    }

    /** Test/core twin of [onCancel]. */
    suspend fun cancel() {
        streamJob?.cancel()
        streamJob = null
        session.cancel()
        _uiState.value = NavigationUiState.Cancelled
    }

    /** Retry a blocked location state (permission denied, services off, no fix). */
    fun onRetryLocation() {
        viewModelScope.launch { retryLocation() }
    }

    /** Test/core twin of [onRetryLocation]. */
    suspend fun retryLocation() {
        when (locationProvider.permissionStatus()) {
            is PermissionStatus.Granted -> {
                beginCollecting()
            }

            PermissionStatus.NotRequested, PermissionStatus.Denied -> {
                session.onLocationFailure(LocationError.PermissionDenied)
                _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
            }

            PermissionStatus.DeniedForever -> {
                session.onLocationFailure(LocationError.PermissionDeniedForever)
                _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
            }

            is PermissionStatus.NotSupported -> {
                session.onLocationFailure(LocationError.PlatformUnavailable("Location is not supported on this platform."))
                _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
            }
        }
    }

    /** Inline education continue → system prompt → collect on grant. */
    fun onPermissionContinue() {
        viewModelScope.launch { continuePermission() }
    }

    /** Test/core twin of [onPermissionContinue]. */
    suspend fun continuePermission() {
        when (locationProvider.requestForegroundPermission()) {
            is PermissionStatus.Granted -> {
                beginCollecting()
            }

            PermissionStatus.DeniedForever -> {
                session.onLocationFailure(LocationError.PermissionDeniedForever)
                _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
            }

            else -> {
                session.onLocationFailure(LocationError.PermissionDenied)
                _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
            }
        }
    }

    fun onOpenAppSettings() {
        settingsOpener.openAppSettings()
    }

    fun onOpenLocationSettings() {
        settingsOpener.openLocationSettings()
    }

    /**
     * Pre-checks, then collects the platform fix stream into the session.
     * Foreground-only: collection stops when the ViewModel's scope ends
     * (screen leaves composition), and the session is finalized interrupted.
     */
    private suspend fun beginCollecting() {
        if (streamJob?.isActive == true) return

        if (locationProvider.servicesStatus() == LocationServicesStatus.Disabled) {
            session.onLocationFailure(LocationError.ServicesDisabled)
            _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
            return
        }
        when (val permission = locationProvider.permissionStatus()) {
            is PermissionStatus.Granted -> {
                Unit
            }

            PermissionStatus.NotRequested, PermissionStatus.Denied -> {
                session.onLocationFailure(LocationError.PermissionDenied)
                _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
                return
            }

            PermissionStatus.DeniedForever -> {
                session.onLocationFailure(LocationError.PermissionDeniedForever)
                _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
                return
            }

            is PermissionStatus.NotSupported -> {
                session.onLocationFailure(LocationError.PlatformUnavailable(permission.reason))
                _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
                return
            }
        }

        streamJob =
            viewModelScope.launch {
                try {
                    streamProvider.fixStream().collect { result ->
                        when (result) {
                            is LocationResult.Success -> {
                                session.clearBlocker()
                                session.onFix(result.fix)
                                _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
                            }

                            is LocationResult.Failure -> {
                                session.onLocationFailure(result.error)
                                _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
                            }
                        }
                    }
                    // Stream completed without failure (platform ended tracking).
                    // Finalize interrupted so a genuine partial trip is not lost.
                    session.finishInterrupted()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // Screen leaving composition: stop collecting; a later
                    // reopen re-attaches. Do not mark the trip interrupted here —
                    // the session may still be resumed.
                    session.stopCollecting()
                    throw e
                } catch (e: Exception) {
                    logger.warn("Navigation stream failed", mapOf("error" to (e::class.simpleName ?: "unknown")))
                    session.onLocationFailure(LocationError.ProviderFailure(e::class.simpleName ?: "stream failure"))
                    _uiState.value = session.state.value?.toUiState(_uiState.value) ?: _uiState.value
                }
            }
    }

    override fun onCleared() {
        streamJob?.cancel()
        streamJob = null
        session.stopCollecting()
        super.onCleared()
    }
}

/** Maps a session state onto the screen state. Terminal phases win over live. */
private fun NavigationSessionState?.toUiState(previous: NavigationUiState): NavigationUiState =
    when (this) {
        null -> {
            when (previous) {
                is NavigationUiState.Ended, is NavigationUiState.Cancelled, is NavigationUiState.Failed -> previous
                else -> NavigationUiState.Idle
            }
        }

        else -> {
            when (phase) {
                NavigationPhase.Cancelled -> {
                    NavigationUiState.Cancelled
                }

                NavigationPhase.Ended -> {
                    // The session's persist() already reported save failure on
                    // the state message; surface it on the Ended card.
                    val saveFailed = message != null
                    NavigationUiState.Ended(trip = null, saveFailed = saveFailed)
                }

                else -> {
                    NavigationUiState.Active(this)
                }
            }
        }
    }

/** Log-safe blocker description for diagnostics. Never carries coordinates. */
internal fun NavigationBlocker.describeForLog(): String =
    when (this) {
        NavigationBlocker.PermissionRequired -> "permission-required"
        NavigationBlocker.PermissionBlocked -> "permission-blocked"
        NavigationBlocker.ServicesDisabled -> "services-disabled"
        is NavigationBlocker.PlatformUnavailable -> "platform-unavailable"
        NavigationBlocker.WaitingForFix -> "waiting-for-fix"
        is NavigationBlocker.ProviderError -> "provider-error"
    }
