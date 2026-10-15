package com.riderapp.app.feature.liveLocation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.common.Data
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.auth.domain.AuthRepository
import com.riderapp.app.feature.auth.domain.AuthState
import com.riderapp.app.feature.liveLocation.domain.LiveLocationError
import com.riderapp.app.feature.liveLocation.domain.LiveLocationRepository
import com.riderapp.app.feature.liveLocation.domain.LiveShareSession
import com.riderapp.app.feature.liveLocation.domain.LocationFreshness
import com.riderapp.app.feature.liveLocation.domain.ShareEvent
import com.riderapp.app.feature.liveLocation.domain.SharedRiderLocation
import com.riderapp.app.feature.liveLocation.domain.freshnessAt
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.PermissionStatus
import com.riderapp.app.feature.ride.domain.RideError
import com.riderapp.app.feature.ride.domain.RideRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Live group map screen (brick 7, D-042): observes the group's active ride
 * and each member's latest shared location, and owns the rider's own
 * foreground-only share session.
 *
 * Contracts:
 * - Opening/returning loads the ride + starts observing — it never starts
 *   sharing, never requests permission, and never starts the location
 *   stream (consent is explicit, D-042).
 * - [requestStartSharing] is the only path to the permission prompt, and
 *   it runs after the screen's consent dialog has been accepted.
 * - [stopSharing] is explicit; backgrounding (ON_STOP) also stops the
 *   session; re-foregrounding (ON_START) re-validates permission + ride
 *   before resuming only if the rider had opted in.
 * - Freshness labels come from [freshnessAt] against [AppClock] so tests
 *   are deterministic.
 *
 * Test seam mirrors [com.riderapp.app.feature.ride.ui.RideViewModel]:
 * each action's suspend core is public and settles synchronously against
 * fakes without UI or dispatchers.
 */
class LiveMapViewModel(
    private val authRepository: AuthRepository,
    private val rideRepository: RideRepository,
    private val liveLocationRepository: LiveLocationRepository,
    private val liveShareSession: LiveShareSession,
    private val locationProvider: LocationProvider,
    private val clock: AppClock,
    private val logger: AppLogger,
) : ViewModel() {
    val authState: StateFlow<AuthState> = authRepository.authState

    private val _uiState = MutableStateFlow<LiveMapUiState>(LiveMapUiState.Loading)
    val uiState: StateFlow<LiveMapUiState> = _uiState.asStateFlow()

    private var loadedGroupId: String? = null
    private var rideStartedAtMillis: Long? = null
    private var observeJob: Job? = null
    private var shareJob: Job? = null

    /** True while the rider has opted in and we should resume on ON_START. */
    private var sharingOptedIn: Boolean = false

    /**
     * Loads the ride + starts observing member locations. Idempotent per
     * [groupId] unless [force]; safe across recomposition and re-entry.
     * Never starts sharing (D-042).
     */
    fun load(
        groupId: String,
        force: Boolean = false,
    ) {
        if (groupId.isBlank()) {
            _uiState.value = LiveMapUiState.Error(userMessage(LiveLocationError.InvalidGroupId()))
            return
        }
        val current = _uiState.value
        if (!force && loadedGroupId == groupId && current is LiveMapUiState.Loaded) {
            return
        }
        viewModelScope.launch { loadCore(groupId) }
    }

    /** Test/core twin of [load]: settles synchronously against fakes. */
    suspend fun loadCore(groupId: String) {
        _uiState.value = LiveMapUiState.Loading
        val uid = authRepository.getCurrentUser()?.uid
        if (uid == null) {
            stopObserving()
            _uiState.value = LiveMapUiState.Error(userMessage(LiveLocationError.NotAuthenticated()))
            return
        }
        val rideResult = rideRepository.getActiveRide(groupId)
        if (rideResult.isFailure) {
            val error = mapRideError(rideResult.exceptionOrNull())
            logger.warn(
                "Live map ride load failed",
                mapOf("error" to describe(error), "groupId" to groupId),
            )
            stopObserving()
            _uiState.value = LiveMapUiState.Error(userMessage(error))
            return
        }
        val activeRide = rideResult.getOrNull()?.value
        if (activeRide == null) {
            loadedGroupId = groupId
            rideStartedAtMillis = null
            stopObserving()
            _uiState.value =
                LiveMapUiState.Loaded(
                    rideActive = false,
                    members = emptyList(),
                    fromCache = false,
                    sharing = SharingState.NotShared,
                )
            return
        }
        loadedGroupId = groupId
        rideStartedAtMillis = activeRide.startedAt.toEpochMilliseconds()
        _uiState.value =
            LiveMapUiState.Loaded(
                rideActive = true,
                members = emptyList(),
                fromCache = rideResult.getOrNull()?.fromCache ?: false,
                sharing = SharingState.NotShared,
            )
        startObserving(groupId, activeRide.startedAt.toEpochMilliseconds())
    }

    /**
     * Explicit "Share my location" after the consent dialog was accepted.
     * Requests the foreground permission (never background, D-042), then
     * starts a share session if granted. A denial surfaces a typed message
     * and leaves sharing off — never a silent retry loop.
     */
    fun requestStartSharing() {
        val loaded = _uiState.value as? LiveMapUiState.Loaded ?: return
        if (!loaded.rideActive || loaded.sharing != SharingState.NotShared) return
        val groupId = loadedGroupId ?: return
        val rideStart = rideStartedAtMillis ?: return
        val uid = authRepository.getCurrentUser()?.uid ?: return
        viewModelScope.launch { requestStartSharingCore(groupId, uid, rideStart) }
    }

    /** Test/core twin of [requestStartSharing]. */
    suspend fun requestStartSharingCore(
        groupId: String,
        uid: String,
        rideStartedAtMillis: Long,
    ) {
        updateLoaded { it.copy(sharing = SharingState.RequestingPermission, message = null) }
        val permission = locationProvider.requestForegroundPermission()
        if (permission !is PermissionStatus.Granted) {
            sharingOptedIn = false
            updateLoaded {
                it.copy(
                    sharing = SharingState.NotShared,
                    message =
                        when (permission) {
                            is PermissionStatus.NotSupported -> permission.reason
                            else -> "Location permission is needed to share your position. You can try again anytime."
                        },
                )
            }
            return
        }
        if (locationProvider.servicesStatus() == LocationServicesStatus.Disabled) {
            sharingOptedIn = false
            updateLoaded {
                it.copy(
                    sharing = SharingState.NotShared,
                    message = "Turn on location services to share your position with the group.",
                )
            }
            return
        }
        sharingOptedIn = true
        startShareSession(groupId, uid, rideStartedAtMillis)
    }

    /**
     * Explicit stop: cancels the session and deletes the rider's own
     * published document (idempotent). Also the path used when the rider
     * opts out from the sharing controls.
     */
    fun stopSharing() {
        val loaded = _uiState.value as? LiveMapUiState.Loaded ?: return
        if (loaded.sharing != SharingState.Active) return
        val groupId = loadedGroupId ?: return
        viewModelScope.launch { stopSharingCore(groupId) }
    }

    /** Test/core twin of [stopSharing]. */
    suspend fun stopSharingCore(groupId: String) {
        sharingOptedIn = false
        liveShareSession.stop()
        shareJob?.cancel()
        shareJob = null
        val result = liveLocationRepository.stopSharing(groupId)
        val error = result.exceptionOrNull()
        if (result.isFailure) {
            logger.warn(
                "Live location stop-sharing failed",
                mapOf("error" to describe(error), "groupId" to groupId),
            )
        }
        updateLoaded {
            it.copy(
                sharing = SharingState.Stopped,
                message = if (result.isSuccess) "You've stopped sharing your location." else null,
            )
        }
    }

    /**
     * Lifecycle ON_STOP (D-042): stop publishing and delete the rider's own
     * document while backgrounded — no live data remains visible. Does not
     * clear the opted-in flag — [onForegrounded] may resume after
     * re-validating permission + ride.
     */
    fun onBackgrounded() {
        val loaded = _uiState.value as? LiveMapUiState.Loaded ?: return
        if (loaded.sharing != SharingState.Active) return
        val groupId = loadedGroupId ?: return
        viewModelScope.launch {
            liveShareSession.stop()
            shareJob?.cancel()
            shareJob = null
            val result = liveLocationRepository.stopSharing(groupId)
            if (result.isFailure) {
                logger.warn(
                    "Live location background cleanup failed",
                    mapOf("error" to describe(result.exceptionOrNull()), "groupId" to groupId),
                )
            }
            updateLoaded {
                it.copy(sharing = SharingState.Stopped, message = "Sharing paused while the app is in the background.")
            }
        }
    }

    /**
     * Lifecycle ON_START: if the rider had opted in, re-validate permission
     * + active ride before resuming. Never resumes without those checks
     * (D-042 — no silent collection).
     */
    fun onForegrounded() {
        val loaded = _uiState.value as? LiveMapUiState.Loaded ?: return
        if (!sharingOptedIn || !loaded.rideActive) return
        if (loaded.sharing != SharingState.Stopped) return
        val groupId = loadedGroupId ?: return
        val uid = authRepository.getCurrentUser()?.uid ?: return
        viewModelScope.launch { resumeShareSession(groupId, uid) }
    }

    /** Test/core twin of [onForegrounded]: re-validate permission + ride, then resume. */
    suspend fun resumeShareSession(
        groupId: String,
        uid: String,
    ) {
        val permission = locationProvider.permissionStatus()
        if (permission !is PermissionStatus.Granted) {
            sharingOptedIn = false
            updateLoaded {
                it.copy(
                    sharing = SharingState.NotShared,
                    message = "Location permission is needed to keep sharing. Turn it back on to resume.",
                )
            }
            return
        }
        if (locationProvider.servicesStatus() == LocationServicesStatus.Disabled) {
            sharingOptedIn = false
            updateLoaded {
                it.copy(
                    sharing = SharingState.NotShared,
                    message = "Turn on location services to keep sharing.",
                )
            }
            return
        }
        val ride = rideRepository.getActiveRide(groupId).getOrNull()?.value
        if (ride == null) {
            sharingOptedIn = false
            updateLoaded {
                it.copy(
                    rideActive = false,
                    members = emptyList(),
                    sharing = SharingState.NotShared,
                    message = "The ride has ended, so location sharing stopped.",
                )
            }
            return
        }
        this.rideStartedAtMillis = ride.startedAt.toEpochMilliseconds()
        startShareSession(groupId, uid, ride.startedAt.toEpochMilliseconds())
    }

    fun clearMessage() {
        updateLoaded { it.copy(message = null) }
    }

    // --- internals -------------------------------------------------------------

    private fun startShareSession(
        groupId: String,
        uid: String,
        rideStartedAtMillis: Long,
    ) {
        shareJob?.cancel()
        updateLoaded { it.copy(sharing = SharingState.Active, message = null) }
        shareJob =
            viewModelScope.launch {
                liveShareSession
                    .share(groupId, uid, rideStartedAtMillis)
                    .collect { event ->
                        when (event) {
                            ShareEvent.SessionStarted -> {
                                Unit
                            }

                            // already Active
                            is ShareEvent.Published -> {
                                Unit
                            }

                            // pins update via observe
                            ShareEvent.Stopped -> {
                                updateLoaded { it.copy(sharing = SharingState.Stopped) }
                            }

                            is ShareEvent.Failed -> {
                                sharingOptedIn = false
                                logger.warn(
                                    "Live share session failed",
                                    mapOf("error" to describe(event.error), "groupId" to groupId),
                                )
                                updateLoaded {
                                    it.copy(
                                        sharing = SharingState.NotShared,
                                        message = userMessage(event.error),
                                    )
                                }
                            }
                        }
                    }
            }
    }

    private fun startObserving(
        groupId: String,
        rideStartedAtMillis: Long,
    ) {
        stopObserving()
        observeJob =
            viewModelScope.launch {
                liveLocationRepository
                    .observe(groupId, rideStartedAtMillis)
                    .collect { result ->
                        result.fold(
                            onSuccess = { data: Data<List<SharedRiderLocation>> ->
                                updateLoaded {
                                    it.copy(members = data.value, fromCache = data.fromCache)
                                }
                            },
                            onFailure = { error ->
                                logger.warn(
                                    "Live location observe failed",
                                    mapOf("error" to describe(error), "groupId" to groupId),
                                )
                                updateLoaded { it.copy(message = userMessage(error)) }
                            },
                        )
                    }
            }
    }

    private fun stopObserving() {
        observeJob?.cancel()
        observeJob = null
    }

    override fun onCleared() {
        liveShareSession.stop()
        shareJob?.cancel()
        observeJob?.cancel()
        super.onCleared()
    }

    private fun updateLoaded(transform: (LiveMapUiState.Loaded) -> LiveMapUiState.Loaded) {
        _uiState.update { current ->
            val loaded = current as? LiveMapUiState.Loaded ?: return@update current
            transform(loaded)
        }
    }
}

/** Sharing lifecycle for the rider's own location. */
enum class SharingState {
    /** Not sharing; consent dialog not yet accepted (or previously stopped). */
    NotShared,

    /** Foreground permission prompt in flight (after consent). */
    RequestingPermission,

    /** Session active; publishing under the [com.riderapp.app.feature.liveLocation.domain.LiveLocationPolicy] rules. */
    Active,

    /** Session stopped cleanly (explicit stop, ride end, or background). */
    Stopped,
}

/** Content state for the live map; the signed-out gate is handled by the screen. */
sealed interface LiveMapUiState {
    data object Loading : LiveMapUiState

    data class Loaded(
        /** Whether the group currently has an active ride (generation key). */
        val rideActive: Boolean,
        /** Latest published locations of all members for the current ride. */
        val members: List<SharedRiderLocation>,
        val fromCache: Boolean,
        val sharing: SharingState,
        /** One-shot user-facing banner. */
        val message: String? = null,
    ) : LiveMapUiState

    data class Error(
        val message: String,
    ) : LiveMapUiState
}

/** Marker-ready projection of a member pin with its freshness label. */
data class LivePin(
    val uid: String,
    val latitude: Double,
    val longitude: Double,
    val freshnessLabel: String,
    val updatedAtMillis: Long,
)

/**
 * Projects stored locations into map pins, dropping Expired pins (they are
 * not rendered per D-042/D-013) and stamping Fresh/Stale labels so the UI
 * never shows a colored dot without text.
 */
fun buildLivePins(
    members: List<SharedRiderLocation>,
    nowMillis: Long,
): List<LivePin> =
    members
        .mapNotNull { member ->
            val freshness = freshnessAt(member.updatedAtMillis, nowMillis)
            if (freshness == LocationFreshness.Expired) {
                return@mapNotNull null
            }
            LivePin(
                uid = member.uid,
                latitude = member.point.latitude,
                longitude = member.point.longitude,
                freshnessLabel = freshness.name,
                updatedAtMillis = member.updatedAtMillis,
            )
        }

private fun userMessage(throwable: Throwable?): String =
    when (throwable) {
        is LiveLocationError -> throwable.toUserMessage()
        else -> "Something went wrong. Please try again."
    }

private fun mapRideError(throwable: Throwable?): LiveLocationError =
    when (throwable) {
        null -> LiveLocationError.Unknown()
        is LiveLocationError -> throwable
        is RideError.NotAuthenticated -> LiveLocationError.NotAuthenticated(throwable.debugDetails, throwable)
        is RideError.InvalidGroupId -> LiveLocationError.InvalidGroupId(throwable.debugDetails)
        is RideError.NotAuthorized -> LiveLocationError.NotAuthorized(throwable.debugDetails, throwable)
        is RideError.NetworkError -> LiveLocationError.NetworkError(throwable.debugDetails, throwable)
        is RideError.PlatformUnavailable -> LiveLocationError.PlatformUnavailable(throwable.reason)
        else -> LiveLocationError.Unknown(debugDetails = throwable::class.simpleName, cause = throwable)
    }

/** Log-safe failure description: class name only, never the payload-bearing message. */
private fun describe(throwable: Throwable?): String =
    when (throwable) {
        null -> "none"
        is LiveLocationError -> throwable::class.simpleName ?: "LiveLocationError"
        else -> throwable::class.simpleName ?: "unknown"
    }
