package com.riderapp.app.feature.destination.domain

/**
 * Provider-independent route-calculation contract (blueprint 02 §5
 * `RoutingProvider`).
 *
 * Contract rules:
 * - Returns the options the provider actually calculated. An empty option
 *   list is impossible in practice: a calculation that yields nothing fails
 *   with a typed [RouteError] instead — alternatives are NEVER invented to
 *   fill the UI.
 * - Geometry must already be decoded and coordinate-validated by the data
 *   layer; malformed payloads are rejected as
 *   [RouteError.MalformedResponse], never partially rendered.
 * - The preview itself (origin/destination labels, selected index) is assembled
 *   by the caller, so providers never own display state.
 * - Callers cancel obsolete requests through coroutine cancellation; the
 *   provider must propagate [kotlinx.coroutines.CancellationException]
 *   untouched so a stale response can never replace a newer one.
 * - Nothing here is persisted: a route preview is ephemeral planning state.
 * - No Google/other vendor types may appear in this interface.
 */
interface RouteProvider {
    /** Travel modes this provider can actually calculate on this platform. */
    val supportedTravelModes: Set<TravelMode>

    /**
     * Calculates real routes for [request]. Index 0 of the returned list is the
     * provider's primary option; any further entries are genuine alternatives
     * the provider chose to return.
     */
    suspend fun calculateRoute(request: RouteRequest): Result<List<RouteOption>>
}
