package com.riderapp.app.feature.destination.domain

import com.riderapp.app.core.logging.AppLogger

/**
 * Destination search + route preview use cases (brick 8): input validation,
 * typed error surfacing, preview assembly, and privacy-safe logging.
 *
 * Invariants encoded here:
 * - Validation happens before any provider call, so a bad query never costs a
 *   request (cost control) and never reaches a provider.
 * - Logging carries only lengths/counts/mode/class names — never query text,
 *   addresses, place ids, or coordinates (D-015/D-019 extended).
 * - Nothing here touches ride state, live-location sharing, or Firestore:
 *   search results and route previews are ephemeral UI state (blueprint
 *   04 §7.4 — selecting a destination never starts a ride).
 */
class DestinationUseCases(
    private val searchRepository: DestinationSearchRepository,
    private val routeProvider: RouteProvider,
    private val logger: AppLogger,
) {
    /**
     * Autocomplete for raw user input. Normalizes first; a query below
     * [DESTINATION_QUERY_MIN_LENGTH] (or above [DESTINATION_QUERY_MAX_LENGTH])
     * fails fast as [DestinationError.InvalidQuery] without contacting the
     * provider.
     */
    suspend fun search(rawQuery: String): Result<List<DestinationSuggestion>> {
        val query =
            DestinationQuery.from(rawQuery)
                ?: return Result.failure(
                    DestinationError.InvalidQuery(debugDetails = "query length ${normalizeDestinationQuery(rawQuery).length}"),
                )
        val result = searchRepository.search(query)
        logSearchOutcome(query, result)
        return result
    }

    /** Resolves a selected suggestion into real coordinates; concludes the search session. */
    suspend fun resolve(suggestion: DestinationSuggestion): Result<SelectedDestination> {
        val result = searchRepository.resolve(suggestion)
        result.fold(
            onSuccess = {
                logger.info(
                    "Destination resolved",
                    mapOf("destinationIdLength" to it.id.length.toString()),
                )
            },
            onFailure = { error ->
                logger.warn(
                    "Destination resolution failed",
                    mapOf("error" to errorClass(error)),
                )
            },
        )
        return result
    }

    /** Abandons the current search session (query cleared or search dismissed). */
    fun dismissSearch() {
        searchRepository.endSession()
    }

    /**
     * Calculates real routes and assembles the temporary preview.
     * An empty provider answer is reported honestly as
     * [RouteError.NoRouteFound] — the preview never invents geometry.
     */
    suspend fun calculateRoute(request: RouteRequest): Result<RoutePreview> {
        if (request.origin.point == request.destination.point) {
            return Result.failure(RouteError.InvalidRequest(debugDetails = "origin equals destination"))
        }
        val result = routeProvider.calculateRoute(request)
        return result.fold(
            onSuccess = { options ->
                if (options.isEmpty()) {
                    logger.warn(
                        "Route calculation returned no options",
                        mapOf("travelMode" to request.travelMode.name, "optionCount" to 0.toString()),
                    )
                    Result.failure(RouteError.NoRouteFound())
                } else {
                    logger.info(
                        "Route preview ready",
                        mapOf(
                            "travelMode" to request.travelMode.name,
                            "optionCount" to options.size.toString(),
                        ),
                    )
                    Result.success(
                        RoutePreview(
                            origin = request.origin,
                            destination = request.destination,
                            travelMode = request.travelMode,
                            options = options,
                            selectedIndex = 0,
                        ),
                    )
                }
            },
            onFailure = { error ->
                logger.warn(
                    "Route calculation failed",
                    mapOf(
                        "travelMode" to request.travelMode.name,
                        "error" to errorClass(error),
                    ),
                )
                Result.failure(error)
            },
        )
    }

    private fun logSearchOutcome(
        query: DestinationQuery,
        result: Result<List<DestinationSuggestion>>,
    ) {
        result.fold(
            onSuccess = { suggestions ->
                logger.info(
                    "Destination search completed",
                    mapOf(
                        "queryLength" to query.text.length.toString(),
                        "resultCount" to suggestions.size.toString(),
                    ),
                )
            },
            onFailure = { error ->
                logger.warn(
                    "Destination search failed",
                    mapOf(
                        "queryLength" to query.text.length.toString(),
                        "error" to errorClass(error),
                    ),
                )
            },
        )
    }

    /** Log-safe failure description: sealed-type class name only, never a payload. */
    private fun errorClass(throwable: Throwable?): String =
        when (throwable) {
            null -> "none"
            is DestinationError -> throwable::class.simpleName ?: "DestinationError"
            is RouteError -> throwable::class.simpleName ?: "RouteError"
            else -> throwable::class.simpleName ?: "unknown"
        }
}
