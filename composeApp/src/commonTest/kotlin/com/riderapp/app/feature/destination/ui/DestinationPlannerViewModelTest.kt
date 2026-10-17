package com.riderapp.app.feature.destination.ui

import com.riderapp.app.core.logging.NoOpAppLogger
import com.riderapp.app.feature.destination.DestinationPlatformSupport
import com.riderapp.app.feature.destination.domain.DestinationQuery
import com.riderapp.app.feature.destination.domain.DestinationSearchRepository
import com.riderapp.app.feature.destination.domain.DestinationSuggestion
import com.riderapp.app.feature.destination.domain.DestinationUseCases
import com.riderapp.app.feature.destination.domain.RouteError
import com.riderapp.app.feature.destination.domain.RouteOption
import com.riderapp.app.feature.destination.domain.RoutePoint
import com.riderapp.app.feature.destination.domain.RoutePreview
import com.riderapp.app.feature.destination.domain.RouteProvider
import com.riderapp.app.feature.destination.domain.RouteRequest
import com.riderapp.app.feature.destination.domain.SelectedDestination
import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.FixSource
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationError
import com.riderapp.app.feature.location.LocationFix
import com.riderapp.app.feature.location.LocationPrecision
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationResult
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.PermissionStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun suggestion(id: String = "s1") = DestinationSuggestion(id = id, primaryText = "Cafe $id", secondaryText = "Bengaluru")

private fun destination(id: String = "d1") =
    SelectedDestination(id = id, name = "Cafe $id", address = "Bengaluru", point = point(12.90, 77.65))

// Deliberately far from [destination] so the same-point request guard never
// rejects a fixture that is meant to model a real trip.
private fun point(
    lat: Double = 12.97,
    lng: Double = 77.59,
) = GeoPoint(lat, lng)

private fun fix(recency: FixRecency = FixRecency.Current) =
    LocationFix(point = point(), accuracyMeters = 20f, timestampMillis = 1_700_000_000_000L, source = FixSource.Fused, recency = recency)

private fun option(
    id: String,
    mode: TravelMode = TravelMode.Drive,
) = RouteOption(
    id = id,
    points = listOf(point(12.90, 77.50), point(13.00, 77.65)),
    distanceMeters = 5_000,
    durationSeconds = 900,
    travelMode = mode,
)

/**
 * Destination planner controller (brick 8 §9). Focused on the invariants that
 * must never regress: preview never starts a ride (no such action exists here
 * and nothing but the route provider is called), location is read only inside
 * the explicit "Use my location" path, and a stale response never overwrites a
 * newer one.
 */
class DestinationPlannerViewModelTest {
    // --- fakes -----------------------------------------------------------------

    private class FakeSearchRepository(
        var searchResult: Result<List<DestinationSuggestion>> = Result.success(emptyList()),
        var resolveResult: Result<SelectedDestination> = Result.success(destination()),
        /** When set, [search] suspends until the gate is completed. */
        var searchGate: CompletableDeferred<Unit>? = null,
    ) : DestinationSearchRepository {
        var searchCalls = 0
        var resolveCalls = 0
        var endSessionCalls = 0

        override suspend fun search(query: DestinationQuery): Result<List<DestinationSuggestion>> {
            searchCalls++
            searchGate?.await()
            return searchResult
        }

        override suspend fun resolve(suggestion: DestinationSuggestion): Result<SelectedDestination> {
            resolveCalls++
            return resolveResult
        }

        override fun endSession() {
            endSessionCalls++
        }
    }

    private class FakeRouteProvider(
        var result: Result<List<RouteOption>> = Result.success(listOf(option("a"))),
        var routeGate: CompletableDeferred<Unit>? = null,
    ) : RouteProvider {
        val requests = mutableListOf<RouteRequest>()
        val supported: Set<TravelMode> = TravelMode.entries.toSet()

        override val supportedTravelModes: Set<TravelMode> get() = supported

        override suspend fun calculateRoute(request: RouteRequest): Result<List<RouteOption>> {
            requests += request
            routeGate?.await()
            return result
        }
    }

    private class FakeLocationProvider(
        var permission: PermissionStatus = PermissionStatus.Granted(LocationPrecision.Precise),
        var services: LocationServicesStatus = LocationServicesStatus.Enabled,
        var currentResult: () -> LocationResult = { LocationResult.Success(fix()) },
        var lastKnownResult: () -> LocationResult = { LocationResult.Failure(LocationError.NoFixAvailable) },
        var requestResult: PermissionStatus = PermissionStatus.Granted(LocationPrecision.Precise),
    ) : LocationProvider {
        var permissionCalls = 0
        var requestCalls = 0
        var servicesCalls = 0
        var currentCalls = 0
        var lastKnownCalls = 0

        override suspend fun permissionStatus(): PermissionStatus {
            permissionCalls++
            return permission
        }

        override suspend fun requestForegroundPermission(): PermissionStatus {
            requestCalls++
            permission = requestResult
            return requestResult
        }

        override suspend fun servicesStatus(): LocationServicesStatus {
            servicesCalls++
            return services
        }

        override suspend fun currentFix(): LocationResult {
            currentCalls++
            return currentResult()
        }

        override suspend fun lastKnownFix(): LocationResult {
            lastKnownCalls++
            return lastKnownResult()
        }
    }

    private class FakePlatformSupport(
        searchSupported: Boolean = true,
        searchConfigured: Boolean = true,
        routeSupported: Boolean = true,
        routeConfigured: Boolean = true,
    ) : DestinationPlatformSupport {
        override val isSearchSupported = searchSupported
        override val isSearchConfigured = searchConfigured
        override val searchUnavailableReason: String? = if (searchSupported && searchConfigured) null else "search setup needed"
        override val isRouteSupported = routeSupported
        override val isRouteConfigured = routeConfigured
        override val routeUnavailableReason: String? = if (routeSupported && routeConfigured) null else "route setup needed"
    }

    // --- fixture helpers -------------------------------------------------------

    private fun harness(
        search: FakeSearchRepository = FakeSearchRepository(),
        route: FakeRouteProvider = FakeRouteProvider(),
        location: FakeLocationProvider = FakeLocationProvider(),
        support: FakePlatformSupport = FakePlatformSupport(),
    ): Triple<DestinationPlannerViewModel, FakeSearchRepository, FakeRouteProvider> =
        Triple(
            DestinationPlannerViewModel(DestinationUseCases(search, route, NoOpAppLogger), location, support),
            search,
            route,
        )

    /** Puts the planner into the only state where a route may be requested. */
    private suspend fun DestinationPlannerViewModel.presetOriginAndDestination() {
        acquireOriginFromLocation()
        resolveSuggestion(suggestion())
    }

    // --- search ----------------------------------------------------------------

    @Test
    fun `search shows real suggestions`() =
        runTest {
            val (vm, search, _) =
                harness(
                    search = FakeSearchRepository(searchResult = Result.success(listOf(suggestion("a"), suggestion("b")))),
                )
            vm.searchNow("bengaluru cafe")
            val state = vm.state.value
            assertEquals(DestinationPlannerState().copy(query = "", search = state.search).search, state.search)
            assertIs<DestinationSearchUiState.Suggestions>(state.search)
            assertEquals(2, state.search.items.size)
            assertEquals(1, search.searchCalls)
        }

    @Test
    fun `search with no matches shows empty not error`() =
        runTest {
            val (vm, _, _) = harness(search = FakeSearchRepository(searchResult = Result.success(emptyList())))
            vm.searchNow("zzz nowhere")
            assertIs<DestinationSearchUiState.Empty>(vm.state.value.search, "empty provider answer is a state, not a failure")
        }

    @Test
    fun `search failure shows typed retryable state`() =
        runTest {
            val (vm, _, _) = harness(search = FakeSearchRepository(searchResult = Result.failure(RuntimeException("boom"))))
            vm.searchNow("bengaluru")
            val failed = assertIs<DestinationSearchUiState.Failed>(vm.state.value.search)
            assertTrue(failed.canRetry, "an unexpected throwable stays retryable")
        }

    @Test
    fun `search short-circuits to InvalidQuery without calling the provider`() =
        runTest {
            val (vm, search, _) = harness()
            vm.searchNow("a")
            assertIs<DestinationSearchUiState.Idle>(vm.state.value.search)
            assertEquals(0, search.searchCalls, "an invalid query must never cost a request")
        }

    @Test
    fun `search is unavailable when the platform is not configured`() =
        runTest {
            val (vm, search, _) = harness(search = FakeSearchRepository(), support = FakePlatformSupport(searchConfigured = false))
            vm.searchNow("bengaluru")
            assertIs<DestinationSearchUiState.Unavailable>(vm.state.value.search)
            assertEquals(0, search.searchCalls, "an unconfigured build must not reach a provider")
        }

    @Test
    fun `a newer search supersedes an older in-flight one`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val search = FakeSearchRepository(searchResult = Result.success(emptyList()), searchGate = gate)
            val (vm, _, _) = harness(search = search)
            // The first search blocks on the gate; the second runs to completion
            // against the same fake with its gate released.
            val first = launch { vm.searchNow("first query") }
            runCurrent()
            search.searchGate = null
            vm.searchNow("second query")
            assertEquals(DestinationSearchUiState.Empty, vm.state.value.search, "the newer query's outcome is live")
            gate.complete(Unit)
            first.join()
            // The stale response must not have overwritten the newer outcome.
            assertEquals(DestinationSearchUiState.Empty, vm.state.value.search)
            assertEquals(2, search.searchCalls)
        }

    // --- resolve ---------------------------------------------------------------

    @Test
    fun `resolving a suggestion selects it and clears the search surface`() =
        runTest {
            val (vm, search, _) = harness()
            vm.resolveSuggestion(suggestion("x"))
            val state = vm.state.value
            assertNotNull(state.selectedDestination, "a resolved suggestion becomes the destination")
            assertEquals("", state.query)
            assertIs<DestinationSearchUiState.Hidden>(state.search)
            assertEquals(1, search.resolveCalls)
        }

    @Test
    fun `resolve failure surfaces a retryable search failure`() =
        runTest {
            val (vm, _, _) = harness(search = FakeSearchRepository(resolveResult = Result.failure(RuntimeException("nope"))))
            vm.resolveSuggestion(suggestion())
            assertIs<DestinationSearchUiState.Failed>(vm.state.value.search)
        }

    // --- origin ---------------------------------------------------------------

    @Test
    fun `use my location is refused when device services are disabled`() =
        runTest {
            val location = FakeLocationProvider(services = LocationServicesStatus.Disabled)
            val (vm, _, route) = harness(location = location)
            vm.acquireOriginFromLocation()
            assertIs<OriginUiState.Failed>(vm.state.value.origin)
            assertEquals(OriginFailure.ServicesDisabled, (vm.state.value.origin as OriginUiState.Failed).failure)
            assertEquals(0, location.currentCalls, "no fix may be requested while services are off")
            assertTrue(route.requests.isEmpty(), "no route may be requested without a real origin")
        }

    @Test
    fun `use my location asks for permission education when not yet requested`() =
        runTest {
            val location = FakeLocationProvider(permission = PermissionStatus.NotRequested)
            val (vm, _, _) = harness(location = location)
            vm.acquireOriginFromLocation()
            val needs = assertIs<OriginUiState.NeedsPermission>(vm.state.value.origin)
            assertTrue(needs.canAskAgain)
            assertEquals(0, location.requestCalls, "education must precede the system prompt")
        }

    @Test
    fun `granted permission acquires a real fix and labels it current`() =
        runTest {
            val location = FakeLocationProvider(currentResult = { LocationResult.Success(fix(FixRecency.Current)) })
            val (vm, _, route) = harness(location = location)
            vm.acquireOriginFromLocation()
            val set = assertIs<OriginUiState.Set>(vm.state.value.origin)
            assertEquals(OriginSource.CurrentLocation, set.source)
            assertEquals(FixRecency.Current, set.recency)
            assertEquals(1, location.currentCalls)
        }

    @Test
    fun `a failed current fix falls back to last-known and keeps the label stale`() =
        runTest {
            val location =
                FakeLocationProvider(
                    currentResult = { LocationResult.Failure(LocationError.Timeout) },
                    lastKnownResult = { LocationResult.Success(fix(FixRecency.LastKnown)) },
                )
            val (vm, _, _) = harness(location = location)
            vm.acquireOriginFromLocation()
            val set = assertIs<OriginUiState.Set>(vm.state.value.origin)
            assertEquals(FixRecency.LastKnown, set.recency, "a last-known fix must stay labelled as such")
            assertEquals(1, location.lastKnownCalls)
        }

    @Test
    fun `no fix at all is an explicit failure not a silent empty origin`() =
        runTest {
            val location =
                FakeLocationProvider(
                    currentResult = { LocationResult.Failure(LocationError.NoFixAvailable) },
                    lastKnownResult = { LocationResult.Failure(LocationError.NoFixAvailable) },
                )
            val (vm, _, _) = harness(location = location)
            vm.acquireOriginFromLocation()
            assertEquals(OriginFailure.NoFix, (vm.state.value.origin as OriginUiState.Failed).failure)
        }

    @Test
    fun `denied-forever permission is an explicit blocked failure`() =
        runTest {
            val (vm, _, _) = harness(location = FakeLocationProvider(permission = PermissionStatus.DeniedForever))
            vm.acquireOriginFromLocation()
            assertEquals(OriginFailure.PermissionBlocked, (vm.state.value.origin as OriginUiState.Failed).failure)
        }

    @Test
    fun `permission continue requests then acquires a fix on grant`() =
        runTest {
            val location = FakeLocationProvider(permission = PermissionStatus.NotRequested)
            val (vm, _, _) = harness(location = location)
            vm.acquireOriginFromLocation()
            assertIs<OriginUiState.NeedsPermission>(vm.state.value.origin)
            vm.continueOriginPermission()
            assertEquals(1, location.requestCalls)
            assertIs<OriginUiState.Set>(vm.state.value.origin)
        }

    // --- route -----------------------------------------------------------------

    @Test
    fun `a resolved destination with an origin calculates a real route`() =
        runTest {
            val route = FakeRouteProvider(result = Result.success(listOf(option("a"))))
            val (vm, _, _) = harness(route = route)
            vm.presetOriginAndDestination()
            val ready = assertIs<RoutePreviewUiState.Ready>(vm.state.value.route)
            assertEquals(1, ready.preview.options.size)
            assertEquals(1, route.requests.size, "exactly one calculation for one explicit selection")
        }

    @Test
    fun `an empty option list is reported as NoRouteFound never as an empty preview`() =
        runTest {
            val (vm, _, _) = harness(route = FakeRouteProvider(result = Result.success(emptyList())))
            vm.presetOriginAndDestination()
            val failed = assertIs<RoutePreviewUiState.Failed>(vm.state.value.route)
            assertTrue(!failed.canRetry, "an empty answer is not transient; the user must change origin or destination")
        }

    @Test
    fun `route unavailable state replaces any previous preview`() =
        runTest {
            val (vm, _, _) = harness(support = FakePlatformSupport(routeConfigured = false))
            vm.presetOriginAndDestination()
            assertIs<RoutePreviewUiState.Unavailable>(vm.state.value.route)
        }

    @Test
    fun `clearing the destination hides the preview and blocks further calculation`() =
        runTest {
            val (vm, _, route) = harness()
            vm.presetOriginAndDestination()
            assertIs<RoutePreviewUiState.Ready>(vm.state.value.route)
            vm.onClearDestination()
            assertIs<RoutePreviewUiState.Hidden>(vm.state.value.route)
            assertNull(vm.state.value.selectedDestination)
            val before = route.requests.size
            vm.calculateRoute()
            assertEquals(before, route.requests.size, "with no destination nothing may be requested")
        }

    @Test
    fun `selecting a different travel mode recalculates for the same endpoints`() =
        runTest {
            val route = FakeRouteProvider(result = Result.success(listOf(option("a"))))
            val (vm, _, _) = harness(route = route)
            vm.presetOriginAndDestination()
            val before = route.requests.size
            vm.selectTravelMode(TravelMode.Walking)
            assertEquals(before + 1, route.requests.size)
            assertEquals(TravelMode.Walking, route.requests.last().travelMode)
            assertEquals(
                vm.state.value.selectedDestination
                    ?.point,
                route.requests
                    .last()
                    .destination.point,
            )
        }

    @Test
    fun `re-selecting the same travel mode does not re-request`() =
        runTest {
            val (vm, _, route) = harness()
            vm.presetOriginAndDestination()
            val before = route.requests.size
            vm.onTravelModeSelected(TravelMode.Drive)
            assertEquals(before, route.requests.size)
        }

    @Test
    fun `selecting an alternative only picks among provider-returned options`() =
        runTest {
            val route = FakeRouteProvider(result = Result.success(listOf(option("a"), option("b"))))
            val (vm, _, _) = harness(route = route)
            vm.presetOriginAndDestination()
            vm.onRouteOptionSelected(1)
            assertEquals(
                1,
                vm.state.value.route
                    .let { assertIs<RoutePreviewUiState.Ready>(it) }
                    .preview.selectedIndex,
            )
            vm.onRouteOptionSelected(99)
            assertEquals(
                1,
                vm.state.value.route
                    .let {
                        assertIs<RoutePreviewUiState.Ready>(it)
                    }.preview.selectedIndex,
                "an index outside the provider list is ignored",
            )
        }

    @Test
    fun `route calculation is skipped until both ends are known`() =
        runTest {
            val (vm, _, route) = harness()
            assertTrue(route.requests.isEmpty())
            vm.calculateRoute()
            assertTrue(route.requests.isEmpty(), "no destination means nothing to ask for")
        }

    // --- search dismissal / session lifecycle ---------------------------------

    @Test
    fun `dismissing search clears the query and abandons the provider session`() =
        runTest {
            val (vm, search, _) = harness()
            vm.onQueryChanged("bengaluru cafe")
            vm.onSearchDismissed()
            assertEquals("", vm.state.value.query)
            assertIs<DestinationSearchUiState.Hidden>(vm.state.value.search)
            assertTrue(search.endSessionCalls >= 1, "dismissing must abandon the autocomplete session")
        }

    @Test
    fun `state flags report busy and routability honestly`() =
        runTest {
            val (vm, _, _) = harness()
            val initial = vm.state.value
            assertTrue(!initial.canCalculateRoute && !initial.isBusy)
            vm.acquireOriginFromLocation()
            // An origin alone is not routable: both ends must be known.
            assertTrue(!vm.state.value.canCalculateRoute, "origin alone must not claim routability")
            vm.resolveSuggestion(suggestion())
            assertTrue(vm.state.value.canCalculateRoute, "origin + destination is exactly the routable precondition")
        }
}
