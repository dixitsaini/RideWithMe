package com.riderapp.app.feature.destination.domain

/**
 * Provider-independent destination-search contract (blueprint 02 §5
 * `PlaceSearchProvider`).
 *
 * Contract rules:
 * - The provider owns autocomplete *session* handling: one session spans the
 *   typing phase of a single search and is concluded by [resolve] (place
 *   details), exactly as the Places SDK documents. [endSession] abandons a
 *   session the user dismissed. A new session starts with the next [search]
 *   after a conclusion.
 * - Nothing here fabricates results: [search] may legitimately return an
 *   empty list, and failures are typed [DestinationError]s.
 * - Google SDK types must never appear in this interface.
 * - Callers cancel in-flight work through coroutine cancellation; the
 *   provider must propagate [kotlinx.coroutines.CancellationException]
 *   untouched rather than swallowing it.
 * - Raw coordinates and full addresses must never be logged by
 *   implementations.
 */
interface DestinationSearchRepository {
    /** Autocomplete for a validated query. Returns an empty list when nothing matched. */
    suspend fun search(query: DestinationQuery): Result<List<DestinationSuggestion>>

    /**
     * Resolves a user-selected suggestion into real coordinates and concludes
     * the current search session (the provider reference becomes spent).
     */
    suspend fun resolve(suggestion: DestinationSuggestion): Result<SelectedDestination>

    /** Abandons the current search session (query cleared / search dismissed). */
    fun endSession()
}
