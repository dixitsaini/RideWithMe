package com.riderapp.app.feature.trips.domain

import com.riderapp.app.core.logging.AppLogger

/**
 * Trip-history use cases (brick 9, blueprint 04). Stateless; the store is
 * injected. Every operation is a thin, honest pass-through over the local
 * [TripStore] — no caching layer, no network, no fabrication.
 *
 * Privacy: logs carry counts and error class names only — never trip ids,
 * place names, samples, or coordinates.
 */
class TripUseCases(
    private val store: TripStore,
    private val logger: AppLogger,
) {
    /**
     * Newest-first trip history. An empty list is a real state; the UI shows
     * the empty state rather than an error.
     */
    suspend fun listTrips(limit: Int = TripStore.MAX_TRIPS): Result<List<RecordedTrip>> =
        store.list(limit).onFailure { error ->
            logger.warn(
                "Trip list failed",
                mapOf("error" to (error::class.simpleName ?: "unknown"), "count" to "0"),
            )
        }

    /** One trip by id; null when it does not exist (a real state). */
    suspend fun getTrip(id: String): Result<RecordedTrip?> =
        store.get(id).onFailure { error ->
            logger.warn("Trip load failed", mapOf("error" to (error::class.simpleName ?: "unknown")))
        }

    /** Deletes one trip. False when nothing matched. */
    suspend fun deleteTrip(id: String): Result<Boolean> =
        store.delete(id).onFailure { error ->
            logger.warn("Trip delete failed", mapOf("error" to (error::class.simpleName ?: "unknown")))
        }

    /**
     * Renames a trip without touching any of its recorded data (brick 10).
     *
     * - A rejected name ([TripNameRules]) → [TripError.InvalidTrip]; the
     *   existing name is left untouched.
     * - An unknown id → `false` (a real not-found state, not an error).
     * - The persisted trip keeps its path, metrics, and id; only
     *   `displayName` changes.
     */
    suspend fun renameTrip(
        id: String,
        name: String,
    ): Result<Boolean> {
        val display = TripNameRules.normalizeOrReject(name)
        if (display == null) {
            return Result.failure(TripError.InvalidTrip(debugDetails = "rejected trip name"))
        }
        return getTrip(id)
            .fold(
                onSuccess = { stored ->
                    when (stored) {
                        null -> Result.success(false)
                        else -> store.update(stored.copy(displayName = display))
                    }
                },
                onFailure = { error -> Result.failure(error) },
            ).onFailure { error -> logFailure("Trip rename", error) }
    }

    /**
     * Archive/unarchive without touching any recorded data (brick 10).
     * Archived is a display filter, never a hidden deletion: the trip keeps
     * its samples until an explicit delete removes them.
     */
    suspend fun setTripArchived(
        id: String,
        archived: Boolean,
    ): Result<Boolean> =
        getTrip(id)
            .fold(
                onSuccess = { stored ->
                    when (stored) {
                        null -> {
                            Result.success(false)
                        }

                        else -> {
                            when {
                                // Idempotent: a second identical set succeeds
                                // (true) without rewriting storage.
                                stored.archived == archived -> Result.success(true)

                                else -> store.update(stored.copy(archived = archived))
                            }
                        }
                    }
                },
                onFailure = { error -> Result.failure(error) },
            ).onFailure { error -> logFailure("Trip archive", error) }

    private fun logFailure(
        operation: String,
        error: Throwable,
    ) {
        logger.warn(operation, mapOf("error" to (error::class.simpleName ?: "unknown")))
    }
}
