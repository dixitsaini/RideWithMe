package com.riderapp.app.feature.ride.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.auth.domain.AuthState
import com.riderapp.app.feature.ride.domain.ActiveRide
import com.riderapp.app.feature.ride.domain.RideError
import com.riderapp.app.feature.ride.domain.RideUseCases
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Active-ride screen (brick 6): resolves authoritative ride state on open,
 * and exposes explicit start/end actions. Opening the screen (or navigating
 * back to it) only reads — it never starts a ride (D-007) and never ends
 * one on Back/close/cancel (D-008). State survives navigation via the
 * ViewModel and is re-resolved from storage on re-entry.
 *
 * Test seam mirrors [com.riderapp.app.feature.map.MapViewModel]: each
 * action's suspend core is public and settles synchronously against a fake
 * repository without UI or dispatchers.
 */
class RideViewModel(
    private val rideUseCases: RideUseCases,
    private val navigationSession: com.riderapp.app.feature.navigation.domain.NavigationSession,
    private val logger: AppLogger,
) : ViewModel() {
    val authState: StateFlow<AuthState> = rideUseCases.authState

    private val _uiState = MutableStateFlow<RideUiState>(RideUiState.Loading)
    val uiState: StateFlow<RideUiState> = _uiState.asStateFlow()

    private var loadedGroupId: String? = null

    /**
     * Loads the group's authoritative active-ride state. Idempotent per
     * [groupId] unless [force]; safe across recomposition and re-entry.
     * A missing ride is a real state ("no active ride"), never fabricated.
     */
    fun load(
        groupId: String,
        force: Boolean = false,
    ) {
        if (groupId.isBlank()) {
            _uiState.value = RideUiState.Error(userMessage(RideError.InvalidGroupId()))
            return
        }
        val current = _uiState.value
        if (!force && loadedGroupId == groupId && current is RideUiState.Loaded && !current.starting && !current.ending) {
            return
        }
        viewModelScope.launch { loadCore(groupId) }
    }

    /** Test/core twin of [load]: settles synchronously against a fake repository. */
    suspend fun loadCore(groupId: String) {
        _uiState.value = RideUiState.Loading
        val result = rideUseCases.getActiveRide(groupId)
        result.fold(
            onSuccess = { data ->
                loadedGroupId = groupId
                _uiState.value = RideUiState.Loaded(ride = data.value, fromCache = data.fromCache)
            },
            onFailure = { error ->
                logger.warn("Active ride load failed at UI", mapOf("error" to describe(error), "groupId" to groupId))
                _uiState.value = RideUiState.Error(userMessage(error))
            },
        )
    }

    /** Explicit refresh (retry button, offline refresh). */
    fun refresh() = load(groupId = loadedGroupId.orEmpty(), force = true)

    /**
     * Explicit Start Ride action. Duplicate submissions are ignored while a
     * request is in flight (button disabling is UX, not security — storage
     * rules and the start transaction are the real boundary). An idempotent
     * retry that finds an existing ride surfaces it with an honest message.
     */
    fun startRide() {
        val loaded = _uiState.value as? RideUiState.Loaded ?: return
        if (loaded.starting || loaded.ending || loaded.ride != null) return
        val groupId = loadedGroupId ?: return
        viewModelScope.launch { startCore(groupId) }
    }

    /** Test/core twin of [startRide]: settles synchronously against a fake repository. */
    suspend fun startCore(groupId: String) {
        updateLoaded { it.copy(starting = true, message = null) }
        val result = rideUseCases.startRide(groupId)
        result.fold(
            onSuccess = { startResult ->
                updateLoaded {
                    it.copy(
                        starting = false,
                        ride = startResult.ride,
                        message =
                            if (startResult.created) {
                                "Ride started."
                            } else {
                                "A ride was already running — you've joined it."
                            },
                    )
                }
            },
            onFailure = { error ->
                logger.warn("Ride start failed at UI", mapOf("error" to describe(error), "groupId" to groupId))
                updateLoaded { it.copy(starting = false, message = userMessage(error)) }
            },
        )
    }

    /**
     * Explicit End Ride action (the screen asks for confirmation first).
     * Any current member may end the group's ride. An already-ended ride
     * resolves to the ready state with an honest message — never a false
     * "you ended it" claim.
     */
    fun endRide() {
        val loaded = _uiState.value as? RideUiState.Loaded ?: return
        if (loaded.starting || loaded.ending || loaded.ride == null) return
        val groupId = loadedGroupId ?: return
        viewModelScope.launch { endCore(groupId) }
    }

    /**
     * Test/core twin of [endRide]: settles synchronously against a fake
     * repository. Per the blueprint, ending a ride also ends any active
     * navigation session and finalizes its trip first — the ride, the
     * navigation session and the trip are distinct domains, but ending the
     * ride closes the whole journey.
     */
    suspend fun endCore(groupId: String) {
        updateLoaded { it.copy(ending = true, message = null) }
        // Blueprint: End Ride cancels navigation + ends ride + finalizes trip.
        // The session finalizes (and persists) its trip, then the ride ends.
        navigationSession.end()
        val result = rideUseCases.endRide(groupId)
        result.fold(
            onSuccess = { ended ->
                updateLoaded {
                    it.copy(
                        ending = false,
                        ride = null,
                        message =
                            if (ended != null) {
                                "Ride ended."
                            } else {
                                "The ride had already ended."
                            },
                    )
                }
            },
            onFailure = { error ->
                logger.warn("Ride end failed at UI", mapOf("error" to describe(error), "groupId" to groupId))
                updateLoaded { it.copy(ending = false, message = userMessage(error)) }
            },
        )
    }

    fun clearMessage() {
        updateLoaded { it.copy(message = null) }
    }

    private fun updateLoaded(transform: (RideUiState.Loaded) -> RideUiState.Loaded) {
        _uiState.update { current ->
            val loaded = current as? RideUiState.Loaded ?: return@update current
            transform(loaded)
        }
    }
}

/** Content state for the ride screen; the signed-out gate is handled by the screen. */
sealed interface RideUiState {
    data object Loading : RideUiState

    data class Loaded(
        /** The authoritative active ride, or null when none is active. */
        val ride: ActiveRide?,
        val fromCache: Boolean,
        /** Start request in flight. */
        val starting: Boolean = false,
        /** End request in flight. */
        val ending: Boolean = false,
        /** One-shot user-facing banner. */
        val message: String? = null,
    ) : RideUiState

    data class Error(
        val message: String,
    ) : RideUiState
}

private fun userMessage(throwable: Throwable?): String =
    when (throwable) {
        is RideError -> throwable.toUserMessage()
        else -> "Something went wrong. Please try again."
    }

/** Log-safe failure description: class name only, never the payload-bearing message. */
private fun describe(throwable: Throwable?): String =
    when (throwable) {
        null -> "none"
        is RideError -> throwable::class.simpleName ?: "RideError"
        else -> throwable::class.simpleName ?: "unknown"
    }
