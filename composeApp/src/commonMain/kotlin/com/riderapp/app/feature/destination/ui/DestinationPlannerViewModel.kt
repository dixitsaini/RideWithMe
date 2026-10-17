package com.riderapp.app.feature.destination.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riderapp.app.feature.destination.DestinationPlatformSupport
import com.riderapp.app.feature.destination.domain.DESTINATION_QUERY_MIN_LENGTH
import com.riderapp.app.feature.destination.domain.DestinationError
import com.riderapp.app.feature.destination.domain.DestinationSuggestion
import com.riderapp.app.feature.destination.domain.DestinationUseCases
import com.riderapp.app.feature.destination.domain.RouteError
import com.riderapp.app.feature.destination.domain.RoutePoint
import com.riderapp.app.feature.destination.domain.RoutePreview
import com.riderapp.app.feature.destination.domain.RouteRequest
import com.riderapp.app.feature.destination.domain.SelectedDestination
import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.destination.domain.normalizeDestinationQuery
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationError
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationResult
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.PermissionStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Destination search surface state. Every state is a real, non-faked outcome. */
sealed interface DestinationSearchUiState {
    /** Search overlay not open. */
    data object Hidden : DestinationSearchUiState

    /** Query too short; nothing is requested from the provider. */
    data object Idle : DestinationSearchUiState

    /** Autocomplete request in flight. */
    data object Loading : DestinationSearchUiState

    /** Real, provider-returned suggestions. May be empty (empty is not an error). */
    data class Suggestions(
        val items: List<DestinationSuggestion>,
    ) : DestinationSearchUiState

    /** Provider answered with zero matches. */
    data object Empty : DestinationSearchUiState

    /**
     * Typed failure. [message] is [DestinationError.toUserMessage] — the only
     * text the UI may show. [canRetry] distinguishes transient from setup
     * failures so the user is never offered a retry that cannot succeed.
     */
    data class Failed(
        val message: String,
        val canRetry: Boolean,
    ) : DestinationSearchUiState

    /** Search is unavailable/unconfigured in this build. Explicit, never silent. */
    data class Unavailable(
        val message: String,
    ) : DestinationSearchUiState
}

/** Where the route's start point came from; never implied to the user. */
enum class OriginSource { CurrentLocation, Manual }

/** Typed origin-acquisition failures. No coordinates ever appear here. */
sealed interface OriginFailure {
    data object PermissionBlocked : OriginFailure

    data object ServicesDisabled : OriginFailure

    data object NoFix : OriginFailure

    data object PlatformUnavailable : OriginFailure

    data class ProviderError(
        val reason: String,
    ) : OriginFailure
}

/**
 * Origin acquisition state, kept separate from route calculation so the UI can
 * explain *why* there is no route yet.
 */
sealed interface OriginUiState {
    /** No start point chosen. The route preview cannot exist. */
    data object None : OriginUiState

    /** Inline education must precede the system prompt. */
    data class NeedsPermission(
        val canAskAgain: Boolean,
    ) : OriginUiState

    /** System permission dialog visible. */
    data object RequestingPermission : OriginUiState

    /** On-demand fix request in flight (never continuous tracking). */
    data object Locating : OriginUiState

    /** A real fix is the route's start; freshness is explicit. */
    data class Set(
        val name: String,
        val point: GeoPoint,
        val source: OriginSource,
        val recency: FixRecency,
    ) : OriginUiState

    data class Failed(
        val failure: OriginFailure,
    ) : OriginUiState
}

/** Route-preview surface state. */
sealed interface RoutePreviewUiState {
    data object Hidden : RoutePreviewUiState

    /** Explicit calculation request in flight. */
    data object Loading : RoutePreviewUiState

    /** Real, provider-calculated preview. */
    data class Ready(
        val preview: RoutePreview,
    ) : RoutePreviewUiState

    data class Failed(
        val message: String,
        val canRetry: Boolean,
    ) : RoutePreviewUiState

    data class Unavailable(
        val message: String,
    ) : RoutePreviewUiState
}

/** Combined planner state surfaced to Compose. */
data class DestinationPlannerState(
    val query: String = "",
    val search: DestinationSearchUiState = DestinationSearchUiState.Hidden,
    val selectedDestination: SelectedDestination? = null,
    val origin: OriginUiState = OriginUiState.None,
    val travelMode: TravelMode = TravelMode.Drive,
    val route: RoutePreviewUiState = RoutePreviewUiState.Hidden,
) {
    /** True when a real route can be requested (both ends known). */
    val canCalculateRoute: Boolean
        get() = origin is OriginUiState.Set && selectedDestination != null

    /** True while any search, route or fix request is in flight. */
    val isBusy: Boolean
        get() =
            search is DestinationSearchUiState.Loading ||
                route is RoutePreviewUiState.Loading ||
                origin is OriginUiState.Locating
}

/**
 * Destination search + route preview controller (brick 8).
 *
 * Invariants:
 * - Opening search/route preview NEVER creates a ride, navigation session or
 *   location-sharing session (blueprint 04 §7.4). This class holds no
 *   [com.riderapp.app.feature.ride.domain.RideUseCases] dependency, and no
 *   start/end action exists here.
 * - Location is read only inside an explicit "Use my location" action, through
 *   the Brick 2 [LocationProvider] — never on construction, never continuously.
 * - A route is calculated only when the user has an origin *and* explicitly
 *   picked a destination. Changing mode/origin recalculates that same explicit
 *   request; it does not silently re-plan a trip the user never asked for.
 * - Stale autocomplete responses are dropped: either the query that produced
 *   them no longer matches, or a newer request superseded them.
 *
 * Test seam mirrors [com.riderapp.app.feature.map.MapViewModel]: each action's
 * suspend core is public and settles synchronously against fakes with no UI
 * dispatchers. The debounced [onQueryChanged] wrapper is the only
 * dispatcher-touching entry point.
 */
class DestinationPlannerViewModel(
    private val useCases: DestinationUseCases,
    private val provider: LocationProvider,
    private val platformSupport: DestinationPlatformSupport,
) : ViewModel() {
    private val _state = MutableStateFlow(DestinationPlannerState())
    val state: StateFlow<DestinationPlannerState> = _state.asStateFlow()

    private var searchJob: Job? = null

    /** Monotonic token: a response is applied only if it still owns the latest request. */
    private var searchSequence: Long = 0
    private var routeSequence: Long = 0

    /** Test/core twin of [onQueryChanged]; performs one search with no debounce. */
    suspend fun searchNow(rawQuery: String) = performSearch(rawQuery, ++searchSequence)

    /**
     * Debounced query change from the search field. Cancels any in-flight
     * autocomplete so a slow older keystroke can never overwrite a newer one.
     */
    fun onQueryChanged(rawQuery: String) {
        _state.update { it.copy(query = rawQuery) }
        if (normalizeDestinationQuery(rawQuery).length < DESTINATION_QUERY_MIN_LENGTH) {
            searchJob?.cancel()
            searchSequence++
            _state.update { it.copy(search = DestinationSearchUiState.Idle) }
            return
        }
        searchJob?.cancel()
        searchJob =
            viewModelScope.launch {
                delay(SEARCH_DEBOUNCE_MILLIS)
                performSearch(rawQuery, ++searchSequence)
            }
    }

    private suspend fun performSearch(
        rawQuery: String,
        token: Long,
    ) {
        if (token != searchSequence) return
        if (!platformSupport.isSearchSupported || !platformSupport.isSearchConfigured) {
            _state.update {
                it.copy(search = DestinationSearchUiState.Unavailable(unavailableSearchMessage()))
            }
            return
        }
        _state.update { it.copy(search = DestinationSearchUiState.Loading) }
        val result = useCases.search(rawQuery)
        if (token != searchSequence) return
        result.fold(
            onSuccess = { suggestions ->
                _state.update {
                    it.copy(
                        search =
                            if (suggestions.isEmpty()) {
                                DestinationSearchUiState.Empty
                            } else {
                                DestinationSearchUiState.Suggestions(suggestions)
                            },
                    )
                }
            },
            onFailure = { error ->
                _state.update { it.copy(search = error.toSearchUiState()) }
            },
        )
    }

    /** A suggestion was tapped: resolve it into real coordinates. */
    fun onSuggestionSelected(suggestion: DestinationSuggestion) {
        viewModelScope.launch { resolveSuggestion(suggestion) }
    }

    /** Test/core twin of [onSuggestionSelected]. */
    suspend fun resolveSuggestion(suggestion: DestinationSuggestion) {
        _state.update { it.copy(search = DestinationSearchUiState.Loading) }
        useCases.resolve(suggestion).fold(
            onSuccess = { destination ->
                // Resolving concludes the search session, so the list is no
                // longer meaningful and the planner moves on to the preview.
                _state.update {
                    it.copy(query = "", search = DestinationSearchUiState.Hidden, selectedDestination = destination)
                }
                // Awaited inline so this suspend core stays deterministic
                // against fakes (no dispatcher hop) and a failed route never
                // races the selection that caused it.
                calculateRoute()
            },
            onFailure = { error ->
                _state.update { it.copy(search = error.toSearchUiState()) }
            },
        )
    }

    /** Dismisses the search overlay and abandons any open autocomplete session. */
    fun onSearchDismissed() {
        searchJob?.cancel()
        searchSequence++
        useCases.dismissSearch()
        _state.update { it.copy(query = "", search = DestinationSearchUiState.Hidden) }
    }

    /** Explicit "Use my location" as the route's start point. */
    fun onUseMyLocation() {
        viewModelScope.launch { acquireOriginFromLocation() }
    }

    /** Test/core twin of [onUseMyLocation]. */
    suspend fun acquireOriginFromLocation() {
        if (_state.value.origin is OriginUiState.Locating) return
        when (provider.servicesStatus()) {
            LocationServicesStatus.Disabled -> {
                _state.update { it.copy(origin = OriginUiState.Failed(OriginFailure.ServicesDisabled)) }
                return
            }

            LocationServicesStatus.Enabled, LocationServicesStatus.Unknown -> {
                Unit
            }
        }
        when (val permission = provider.permissionStatus()) {
            is PermissionStatus.Granted -> {
                acquireFix(OriginSource.CurrentLocation)
            }

            PermissionStatus.DeniedForever -> {
                _state.update { it.copy(origin = OriginUiState.Failed(OriginFailure.PermissionBlocked)) }
            }

            PermissionStatus.NotRequested, PermissionStatus.Denied -> {
                _state.update { it.copy(origin = OriginUiState.NeedsPermission(canAskAgain = true)) }
            }

            is PermissionStatus.NotSupported -> {
                _state.update { it.copy(origin = OriginUiState.Failed(OriginFailure.PlatformUnavailable)) }
            }
        }
    }

    /** Inline education CTA → system prompt → real fix. */
    fun onOriginPermissionContinue() {
        viewModelScope.launch { continueOriginPermission() }
    }

    /** Test/core twin of [onOriginPermissionContinue]. */
    suspend fun continueOriginPermission() {
        if (_state.value.origin is OriginUiState.Locating) return
        _state.update { it.copy(origin = OriginUiState.RequestingPermission) }
        val status =
            try {
                provider.requestForegroundPermission()
            } catch (e: Exception) {
                _state.update {
                    it.copy(origin = OriginUiState.Failed(OriginFailure.ProviderError(e::class.simpleName ?: "bridge failure")))
                }
                return
            }
        when (status) {
            is PermissionStatus.Granted -> {
                acquireFix(OriginSource.CurrentLocation)
            }

            PermissionStatus.DeniedForever -> {
                _state.update { it.copy(origin = OriginUiState.Failed(OriginFailure.PermissionBlocked)) }
            }

            PermissionStatus.Denied, PermissionStatus.NotRequested -> {
                _state.update { it.copy(origin = OriginUiState.NeedsPermission(canAskAgain = true)) }
            }

            is PermissionStatus.NotSupported -> {
                _state.update { it.copy(origin = OriginUiState.Failed(OriginFailure.PlatformUnavailable)) }
            }
        }
    }

    private suspend fun acquireFix(source: OriginSource) {
        _state.update { it.copy(origin = OriginUiState.Locating) }
        when (val result = provider.currentFix()) {
            is LocationResult.Success -> {
                setOriginFromFix(result.fix.point, result.fix.recency, source)
            }

            is LocationResult.Failure -> {
                when (result.error) {
                    LocationError.Timeout, LocationError.NoFixAvailable -> {
                        fallbackToLastKnown(source)
                    }

                    LocationError.PermissionDenied -> {
                        _state.update { it.copy(origin = OriginUiState.NeedsPermission(canAskAgain = true)) }
                    }

                    LocationError.PermissionDeniedForever -> {
                        _state.update { it.copy(origin = OriginUiState.Failed(OriginFailure.PermissionBlocked)) }
                    }

                    LocationError.ServicesDisabled -> {
                        _state.update { it.copy(origin = OriginUiState.Failed(OriginFailure.ServicesDisabled)) }
                    }

                    is LocationError.PlatformUnavailable -> {
                        _state.update { it.copy(origin = OriginUiState.Failed(OriginFailure.PlatformUnavailable)) }
                    }

                    is LocationError.ProviderFailure -> {
                        _state.update {
                            it.copy(origin = OriginUiState.Failed(OriginFailure.ProviderError(result.error.reason)))
                        }
                    }
                }
            }
        }
    }

    /** Last-known fallback after a failed current-fix attempt; always labeled stale. */
    private suspend fun fallbackToLastKnown(source: OriginSource) {
        when (val result = provider.lastKnownFix()) {
            is LocationResult.Success -> {
                setOriginFromFix(result.fix.point, result.fix.recency, source)
            }

            is LocationResult.Failure -> {
                _state.update { it.copy(origin = OriginUiState.Failed(OriginFailure.NoFix)) }
            }
        }
    }

    private suspend fun setOriginFromFix(
        point: GeoPoint,
        recency: FixRecency,
        source: OriginSource,
    ) {
        val name =
            when (source) {
                OriginSource.CurrentLocation -> CURRENT_LOCATION_LABEL
                OriginSource.Manual -> MANUAL_ORIGIN_LABEL
            }
        _state.update {
            it.copy(
                origin = OriginUiState.Set(name = name, point = point, source = source, recency = recency),
                // A new start point invalidates the previous preview until it
                // is recalculated — never show a line that no longer holds.
                route = if (it.route is RoutePreviewUiState.Ready) RoutePreviewUiState.Hidden else it.route,
            )
        }
        // Awaited inline so acquiring an origin settles in one suspend call.
        calculateRoute()
    }

    /** A different travel mode is an explicit re-request of the same trip. */
    fun onTravelModeSelected(mode: TravelMode) {
        if (_state.value.travelMode == mode) return
        viewModelScope.launch { selectTravelMode(mode) }
    }

    /**
     * Test/core twin of [onTravelModeSelected]. Applies the new mode and awaits
     * the recalculation, so a single suspend call settles the whole change.
     */
    suspend fun selectTravelMode(mode: TravelMode) {
        if (_state.value.travelMode == mode) return
        _state.update { it.copy(travelMode = mode) }
        calculateRoute()
    }

    /** Explicit retry from a failed route preview. Never automatic. */
    fun onRetryRoute() {
        viewModelScope.launch { calculateRoute() }
    }

    /** Picks a different provider-returned alternative. Never invents one. */
    fun onRouteOptionSelected(index: Int) {
        val current = _state.value.route as? RoutePreviewUiState.Ready ?: return
        if (index !in current.preview.options.indices || index == current.preview.selectedIndex) return
        _state.update { state ->
            state.copy(route = RoutePreviewUiState.Ready(current.preview.copy(selectedIndex = index)))
        }
    }

    /** Clears the destination and hides any preview. Never touches ride state. */
    fun onClearDestination() {
        routeSequence++
        _state.update { it.copy(selectedDestination = null, route = RoutePreviewUiState.Hidden) }
    }

    /** Test/core twin of [onRetryRoute] and the auto-calculating triggers. */
    suspend fun calculateRoute() {
        val destination = _state.value.selectedDestination ?: return
        val origin = _state.value.origin as? OriginUiState.Set ?: return
        if (!platformSupport.isRouteSupported || !platformSupport.isRouteConfigured) {
            _state.update { it.copy(route = RoutePreviewUiState.Unavailable(unavailableRouteMessage())) }
            return
        }
        val token = ++routeSequence
        _state.update { it.copy(route = RoutePreviewUiState.Loading) }
        val request =
            RouteRequest(
                origin = RoutePoint(name = origin.name, point = origin.point),
                destination = RoutePoint(name = destination.name, point = destination.point),
                travelMode = _state.value.travelMode,
            )
        val result = useCases.calculateRoute(request)
        if (token != routeSequence) return
        result.fold(
            onSuccess = { preview -> _state.update { it.copy(route = RoutePreviewUiState.Ready(preview)) } },
            onFailure = { error -> _state.update { it.copy(route = error.toRouteUiState()) } },
        )
    }

    private fun unavailableSearchMessage(): String =
        platformSupport.searchUnavailableReason ?: "Destination search isn't available in this build."

    private fun unavailableRouteMessage(): String =
        platformSupport.routeUnavailableReason ?: "Route calculation isn't available in this build."

    private fun Throwable.toSearchUiState(): DestinationSearchUiState =
        when (this) {
            is DestinationError.InvalidQuery,
            is DestinationError.Cancelled,
            -> {
                DestinationSearchUiState.Idle
            }

            is DestinationError.NoResults -> {
                DestinationSearchUiState.Empty
            }

            is DestinationError.NotConfigured,
            is DestinationError.PlatformUnavailable,
            -> {
                DestinationSearchUiState.Unavailable(message = toUserMessage())
            }

            is DestinationError,
            -> {
                DestinationSearchUiState.Failed(message = toUserMessage(), canRetry = true)
            }

            else -> {
                // A non-DestinationError escaping the use case is still shown
                // honestly — never swallowed, never rendered as an empty result.
                DestinationSearchUiState.Failed(message = "Something went wrong. Please try again.", canRetry = true)
            }
        }

    private fun Throwable.toRouteUiState(): RoutePreviewUiState =
        when (this) {
            is RouteError.InvalidRequest,
            is RouteError.NoRouteFound,
            -> {
                RoutePreviewUiState.Failed(message = toUserMessage(), canRetry = false)
            }

            is RouteError.NotConfigured,
            is RouteError.PlatformUnavailable,
            -> {
                RoutePreviewUiState.Unavailable(message = toUserMessage())
            }

            is RouteError.Cancelled -> {
                RoutePreviewUiState.Hidden
            }

            is RouteError,
            -> {
                RoutePreviewUiState.Failed(message = toUserMessage(), canRetry = true)
            }

            else -> {
                RoutePreviewUiState.Failed(message = "Something went wrong. Please try again.", canRetry = true)
            }
        }

    companion object {
        /** Debounce before an autocomplete request; avoids a billable call per keystroke. */
        const val SEARCH_DEBOUNCE_MILLIS = 300L

        const val CURRENT_LOCATION_LABEL = "My current location"
        const val MANUAL_ORIGIN_LABEL = "Chosen start point"
    }
}
