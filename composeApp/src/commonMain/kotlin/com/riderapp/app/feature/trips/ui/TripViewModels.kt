package com.riderapp.app.feature.trips.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripError
import com.riderapp.app.feature.trips.domain.TripUseCases
import com.riderapp.app.feature.trips.export.TripExportFormat
import com.riderapp.app.feature.trips.export.TripExporter
import com.riderapp.app.feature.trips.export.TripShareHandoff
import com.riderapp.app.feature.trips.export.TripShareOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** Trip-history screen state. Every state is a real, non-faked outcome. */
sealed interface TripHistoryUiState {
    data object Loading : TripHistoryUiState

    /**
     * [trips] holds ALL stored trips (newest-first). Which of them the rider
     * currently sees is [showArchived] — derived, display-only, never
     * persisted. An empty list is a real state, not an error.
     */
    data class Loaded(
        val trips: List<RecordedTrip>,
        val showArchived: Boolean = false,
        val notice: String? = null,
    ) : TripHistoryUiState {
        /** Default view: archived trips stay out of the way (brick 10). */
        val visibleTrips: List<RecordedTrip> get() = if (showArchived) trips else trips.filterNot { it.archived }

        val archivedCount: Int get() = trips.count { it.archived }
    }

    data class Error(
        val message: String,
    ) : TripHistoryUiState
}

/**
 * Trip-history controller (brick 9, extended brick 10 with rename/archive).
 *
 * Invariants:
 * - The list is device-local only (D-044). Nothing is fetched from a server;
 *   there is no cache flag because there is no remote source to be stale
 *   against.
 * - An empty list is a real state shown as the empty state, not an error.
 * - Archived trips are hidden by default; showing them is an explicit filter
 *   the rider controls. Archive never deletes — removal stays the explicit
 *   delete.
 */
class TripHistoryViewModel(
    private val tripUseCases: TripUseCases,
    private val logger: AppLogger,
) : ViewModel() {
    private val _uiState = MutableStateFlow<TripHistoryUiState>(TripHistoryUiState.Loading)
    val uiState: StateFlow<TripHistoryUiState> = _uiState.asStateFlow()

    private var loaded = false

    /**
     * Loads the history. Idempotent unless [force]; safe across recomposition
     * and re-entry. Opening the screen only reads — it never creates, edits
     * or uploads a trip.
     */
    fun load(force: Boolean = false) {
        if (loaded && !force) return
        viewModelScope.launch { loadCore() }
    }

    /** Test/core twin of [load]. */
    suspend fun loadCore(force: Boolean = false) {
        if (loaded && !force) return
        val showArchived = (_uiState.value as? TripHistoryUiState.Loaded)?.showArchived ?: false
        _uiState.value = TripHistoryUiState.Loading
        tripUseCases.listTrips().fold(
            onSuccess = { trips ->
                loaded = true
                _uiState.value = TripHistoryUiState.Loaded(trips = trips, showArchived = showArchived)
            },
            onFailure = { error ->
                logger.warn("Trip history load failed", mapOf("error" to (error::class.simpleName ?: "unknown")))
                _uiState.value = TripHistoryUiState.Error(userMessage(error))
            },
        )
    }

    /**
     * Flips the archive filter without re-reading storage — the full list is
     * already in memory; the toggle is a pure display decision.
     */
    fun onToggleShowArchived() {
        val state = _uiState.value
        if (state is TripHistoryUiState.Loaded) {
            _uiState.value = state.copy(showArchived = !state.showArchived, notice = null)
        }
    }

    /** Explicit rename of one trip (D-045: an explicit user action only). */
    fun onRename(
        tripId: String,
        name: String,
    ) {
        viewModelScope.launch { renameCore(tripId, name) }
    }

    /** Archive/unarchive toggle for the row's current state. */
    fun onToggleArchived(tripId: String) {
        val state = _uiState.value as? TripHistoryUiState.Loaded
        val trip = state?.trips?.firstOrNull { it.id == tripId }
        if (trip != null) {
            viewModelScope.launch { archiveCore(tripId, !trip.archived) }
        }
    }

    /** Explicit delete of one trip; refreshes the list on success. */
    fun onDelete(tripId: String) {
        viewModelScope.launch { deleteCore(tripId) }
    }

    public fun clearNotice() {
        updateLoaded { it.copy(notice = null) }
    }

    /** Test/core twin of [onRename]. */
    suspend fun renameCore(
        tripId: String,
        name: String,
    ) {
        tripUseCases.renameTrip(tripId, name).fold(
            onSuccess = { renamed ->
                when {
                    renamed -> forceReloadPreservingFilter(notice = "Trip renamed.")
                    else -> updateLoaded { it.copy(notice = NOT_FOUND_NOTICE) }
                }
            },
            onFailure = { error ->
                noticeFailure("Trip rename failed", error)
            },
        )
    }

    /** Test/core twin of [onToggleArchived]. */
    suspend fun archiveCore(
        tripId: String,
        archived: Boolean,
    ) {
        tripUseCases.setTripArchived(tripId, archived).fold(
            onSuccess = { changed ->
                when {
                    !changed -> updateLoaded { it.copy(notice = NOT_FOUND_NOTICE) }
                    else -> forceReloadPreservingFilter(notice = if (archived) "Trip archived." else "Trip unarchived.")
                }
            },
            onFailure = { error ->
                noticeFailure("Trip archive failed", error)
            },
        )
    }

    /**
     * Deletes one trip and refreshes the list, keeping the current archive
     * filter, with a confirmation notice. A delete that misses (trip
     * already gone) is a notice, not an error.
     */
    suspend fun deleteCore(tripId: String) {
        tripUseCases.deleteTrip(tripId).fold(
            onSuccess = { deleted ->
                if (deleted) {
                    forceReloadPreservingFilter(notice = "Trip deleted.")
                } else {
                    updateLoaded { it.copy(notice = NOT_FOUND_NOTICE) }
                }
            },
            onFailure = { error -> noticeFailure("Trip delete failed", error) },
        )
    }

    /**
     * Re-reads the store while keeping the rider's current archive filter
     * and carrying the mutation notice through one intentional reload —
     * an archive from the unfiltered list must not suddenly open the
     * archive, and the confirmation of the action must reach the rider.
     */
    private suspend fun forceReloadPreservingFilter(notice: String? = null) {
        val showArchived = (_uiState.value as? TripHistoryUiState.Loaded)?.showArchived ?: false
        loaded = false
        _uiState.value = TripHistoryUiState.Loading
        tripUseCases.listTrips().fold(
            onSuccess = { trips ->
                loaded = true
                _uiState.value = TripHistoryUiState.Loaded(trips = trips, showArchived = showArchived, notice = notice)
            },
            onFailure = { error ->
                logger.warn("Trip history load failed", mapOf("error" to (error::class.simpleName ?: "unknown")))
                _uiState.value = TripHistoryUiState.Error(userMessage(error))
            },
        )
    }

    private fun noticeFailure(
        operation: String,
        error: Throwable,
    ) {
        logger.warn(operation, mapOf("error" to (error::class.simpleName ?: "unknown")))
        updateLoaded { it.copy(notice = userMessage(error)) }
    }

    /** Shared Loaded-state update guard: no-op outside Loaded. */
    private fun updateLoaded(transform: (TripHistoryUiState.Loaded) -> TripHistoryUiState.Loaded) {
        val state = _uiState.value
        if (state is TripHistoryUiState.Loaded) {
            _uiState.value = transform(state)
        }
    }

    private fun userMessage(throwable: Throwable?): String =
        when (throwable) {
            is TripError -> throwable.toUserMessage()
            else -> "Something went wrong. Please try again."
        }

    private companion object {
        /** Fixed not-found copy surfaced when a mutation missed its trip. */
        const val NOT_FOUND_NOTICE: String = "That trip isn't on this device anymore."
    }
}

/** Trip-detail screen state (single trip by id). */
sealed interface TripDetailUiState {
    data object Loading : TripDetailUiState

    data class Loaded(
        val trip: RecordedTrip,
        val notice: String? = null,
    ) : TripDetailUiState

    /** The id does not match any stored trip — a real state, not an error. */
    data object NotFound : TripDetailUiState

    data class Error(
        val message: String,
    ) : TripDetailUiState
}

/**
 * Trip-detail controller (brick 9, extended brick 10 with rename, archive
 * and share/export).
 *
 * Invariants: same local-only rules as the history. A missing id resolves to
 * [TripDetailUiState.NotFound] — the detail screen never invents a trip to
 * fill itself. Sharing is local export only (D-045): the GPX content — which
 * embeds the recorded path — is generated only when the rider explicitly
 * chose it in the share dialog.
 */
class TripDetailViewModel(
    private val tripUseCases: TripUseCases,
    private val tripShareHandoff: TripShareHandoff,
    private val logger: AppLogger,
) : ViewModel() {
    private val _uiState = MutableStateFlow<TripDetailUiState>(TripDetailUiState.Loading)
    val uiState: StateFlow<TripDetailUiState> = _uiState.asStateFlow()

    private var loadedId: String? = null

    /** Loads the trip. Idempotent per [tripId] unless [force]. */
    fun load(
        tripId: String,
        force: Boolean = false,
    ) {
        if (tripId.isBlank()) {
            _uiState.value = TripDetailUiState.NotFound
            return
        }
        if (!force && loadedId == tripId && _uiState.value is TripDetailUiState.Loaded) return
        viewModelScope.launch { loadCore(tripId) }
    }

    /** Test/core twin of [load]. */
    suspend fun loadCore(tripId: String) {
        _uiState.value = TripDetailUiState.Loading
        tripUseCases.getTrip(tripId).fold(
            onSuccess = { trip ->
                loadedId = tripId
                _uiState.value =
                    if (trip == null) {
                        TripDetailUiState.NotFound
                    } else {
                        TripDetailUiState.Loaded(trip)
                    }
            },
            onFailure = { error ->
                logger.warn("Trip detail load failed", mapOf("error" to (error::class.simpleName ?: "unknown")))
                _uiState.value = TripDetailUiState.Error(userMessage(error))
            },
        )
    }

    /** Explicit rename (brick 10). */
    fun onRename(name: String) {
        viewModelScope.launch { renameCore(name) }
    }

    /** Archive/unarchive toggle for the loaded trip. */
    fun onToggleArchived() {
        val trip = (uiState.value as? TripDetailUiState.Loaded)?.trip ?: return
        viewModelScope.launch { archiveCore(!trip.archived) }
    }

    /**
     * Shares the loaded trip through the platform handoff (D-045). The GPX
     * format is the recorded-path opt-in; the summary never carries
     * coordinates.
     */
    fun onShare(format: TripExportFormat) {
        viewModelScope.launch { shareCore(format) }
    }

    public fun clearNotice() {
        updateLoaded { it.copy(notice = null) }
    }

    /** Test/core twin of [onRename]. */
    suspend fun renameCore(name: String) {
        val tripId = loadedId
        if (tripId == null) return
        tripUseCases.renameTrip(tripId, name).fold(
            onSuccess = { renamed ->
                when {
                    renamed -> {
                        loadCore(tripId)
                        updateLoaded { it.copy(notice = "Trip renamed.") }
                    }

                    else -> {
                        loadedId = null
                        _uiState.value = TripDetailUiState.NotFound
                    }
                }
            },
            onFailure = { error ->
                noticeFailure("Trip rename failed", error)
            },
        )
    }

    /** Test/core twin of [onToggleArchived]. */
    suspend fun archiveCore(archived: Boolean) {
        val tripId = loadedId
        if (tripId == null) return
        tripUseCases.setTripArchived(tripId, archived).fold(
            onSuccess = { changed ->
                when {
                    !changed -> {
                        loadedId = null
                        _uiState.value = TripDetailUiState.NotFound
                    }

                    else -> {
                        loadCore(tripId)
                        updateLoaded {
                            it.copy(notice = if (archived) "Trip archived." else "Trip unarchived.")
                        }
                    }
                }
            },
            onFailure = { error ->
                noticeFailure("Trip archive failed", error)
            },
        )
    }

    /** Test/core twin of [onShare]. */
    suspend fun shareCore(format: TripExportFormat) {
        val current = _uiState.value
        val trip = (current as? TripDetailUiState.Loaded)?.trip ?: return // nothing loaded — nothing shared, no fake success
        val content =
            when (format) {
                TripExportFormat.Summary -> TripExporter.summary(trip)
                TripExportFormat.Gpx -> TripExporter.gpxTrack(trip)
            }
        when (
            val outcome =
                try {
                    tripShareHandoff.share(content)
                } catch (e: CancellationException) {
                    throw e
                } catch (error: Exception) {
                    logger.warn(
                        "Trip share failed",
                        mapOf("error" to (error::class.simpleName ?: "unknown"), "format" to format.name),
                    )
                    null
                }
        ) {
            null -> {
                notice("Something went wrong. Please try again.")
            }

            TripShareOutcome.Opened -> {
                notice(
                    "Pick an app in the share sheet to send the ${when (format) {
                        TripExportFormat.Summary -> "summary"
                        TripExportFormat.Gpx -> "GPX file"
                    }}. A receiver can keep a copy; it can't be revoked remotely.",
                )
            }

            is TripShareOutcome.Unavailable -> {
                notice(outcome.reason)
            }
        }
    }

    /**
     * Deletes the loaded trip (the brick-9 detail delete was a stub; brick
     * 10 wires it honestly through the store). Returns true when the trip
     * is gone (deleted or already absent) so the screen may close; false
     * leaves the screen up after surfacing a typed failure.
     */
    suspend fun deleteCore(): Boolean {
        val tripId = loadedId ?: return false
        return tripUseCases.deleteTrip(tripId).fold(
            onSuccess = {
                loadedId = null
                true
            },
            onFailure = { error ->
                noticeFailure("Trip delete failed", error)
                false
            },
        )
    }

    private fun notice(notice: String) {
        updateLoaded { it.copy(notice = notice) }
    }

    private fun noticeFailure(
        operation: String,
        error: Throwable,
    ) {
        logger.warn(operation, mapOf("error" to (error::class.simpleName ?: "unknown")))
        updateLoaded { it.copy(notice = userMessage(error)) }
    }

    /** Shared Loaded-state update guard: no-op outside Loaded. */
    private fun updateLoaded(transform: (TripDetailUiState.Loaded) -> TripDetailUiState.Loaded) {
        val state = _uiState.value
        if (state is TripDetailUiState.Loaded) {
            _uiState.value = transform(state)
        }
    }

    private fun userMessage(throwable: Throwable?): String =
        when (throwable) {
            is TripError -> throwable.toUserMessage()
            else -> "Something went wrong. Please try again."
        }
}
