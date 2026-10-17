package com.riderapp.app.feature.destination.data

import com.riderapp.app.feature.destination.domain.DestinationError
import com.riderapp.app.feature.destination.domain.DestinationQuery
import com.riderapp.app.feature.destination.domain.DestinationSuggestion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Places adapter session lifecycle + error classification (brick 8 §4). The
 * session rules are the billing contract: one session spans typing and one
 * resolve, and a session is never reused across two resolves.
 */
class GooglePlacesDestinationSearchTest {
    private class FakeHandle : PlacesSessionHandle

    private class FakeGateway(
        var predictions: List<PlacePredictionDto> = emptyList(),
        var details: PlaceDetailsDto =
            PlaceDetailsDto(placeId = "p1", name = "Cafe", formattedAddress = "Bengaluru", latitude = 12.97, longitude = 77.59),
        var failure: Throwable? = null,
    ) : PlacesGateway {
        val newSessions = mutableListOf<FakeHandle>()
        val autocompleteQueries = mutableListOf<String>()
        val autocompleteSessions = mutableListOf<PlacesSessionHandle>()
        val fetchPlaceIds = mutableListOf<String>()
        val fetchSessions = mutableListOf<PlacesSessionHandle>()

        override fun newSession(): PlacesSessionHandle = FakeHandle().also { newSessions += it }

        override suspend fun autocomplete(
            query: String,
            session: PlacesSessionHandle,
        ): List<PlacePredictionDto> {
            autocompleteQueries += query
            autocompleteSessions += session
            failure?.let { throw it }
            return predictions
        }

        override suspend fun fetchPlace(
            placeId: String,
            session: PlacesSessionHandle,
        ): PlaceDetailsDto {
            fetchPlaceIds += placeId
            fetchSessions += session
            failure?.let { throw it }
            return details
        }
    }

    private fun query(text: String = "bengaluru cafe") = assertNotNull(DestinationQuery.from(text))

    private fun suggestion(id: String = "p1") = DestinationSuggestion(id = id, primaryText = "Cafe", secondaryText = "Bengaluru")

    @Test
    fun `consecutive searches reuse one typing session`() =
        runTest {
            val gateway = FakeGateway()
            val search = GooglePlacesDestinationSearch(gateway)

            search.search(query("first query"))
            search.search(query("second query"))

            assertEquals(1, gateway.newSessions.size, "typing is one session, not one per keystroke")
            assertEquals(2, gateway.autocompleteSessions.size)
            assertEquals(gateway.autocompleteSessions[0], gateway.autocompleteSessions[1], "both queries share the session")
        }

    @Test
    fun `predictions map to suggestions with real provider ids`() =
        runTest {
            val gateway =
                FakeGateway(
                    predictions =
                        listOf(
                            PlacePredictionDto(placeId = "abc", primaryText = "Cafe A", secondaryText = "Bengaluru"),
                            PlacePredictionDto(placeId = "def", primaryText = "Cafe B", secondaryText = "Bengaluru"),
                        ),
                )
            val result = GooglePlacesDestinationSearch(gateway).search(query())

            val suggestions = result.getOrThrow()
            assertEquals(listOf("abc", "def"), suggestions.map { it.id })
            assertEquals("Cafe A", suggestions[0].primaryText)
        }

    @Test
    fun `an empty provider answer is success not an error`() =
        runTest {
            val result = GooglePlacesDestinationSearch(FakeGateway(predictions = emptyList())).search(query())
            assertTrue(result.isSuccess)
            assertTrue(result.getOrThrow().isEmpty(), "no matches is a real, non-error outcome")
        }

    @Test
    fun `resolve concludes the session so the next search starts fresh`() =
        runTest {
            val gateway = FakeGateway()
            val search = GooglePlacesDestinationSearch(gateway)

            search.search(query())
            val resolved = search.resolve(suggestion()).getOrThrow()
            assertEquals("p1", resolved.id)
            assertEquals(1, gateway.newSessions.size)
            assertEquals(gateway.newSessions[0], gateway.fetchSessions[0], "resolve continues the typing session")

            search.search(query())
            assertEquals(2, gateway.newSessions.size, "a resolve concludes the session; the next search opens a new one")
        }

    @Test
    fun `endSession abandons the typing session`() =
        runTest {
            val gateway = FakeGateway()
            val search = GooglePlacesDestinationSearch(gateway)

            search.search(query())
            search.endSession()
            search.search(query())

            assertEquals(2, gateway.newSessions.size, "dismissal abandons the session; the next search opens a new one")
        }

    @Test
    fun `a resolve with no open session still succeeds with a fresh one`() =
        runTest {
            // e.g. process restore: the session is gone but the place id is not.
            val gateway = FakeGateway()
            val search = GooglePlacesDestinationSearch(gateway)

            val resolved = search.resolve(suggestion()).getOrThrow()

            assertEquals("p1", resolved.id)
            assertEquals(1, gateway.newSessions.size, "a fresh token keeps the details call working")
        }

    @Test
    fun `null coordinates are a typed LocationUnavailable never a guessed point`() =
        runTest {
            val gateway =
                FakeGateway(
                    details =
                        PlaceDetailsDto(
                            placeId = "p1",
                            name = "Cafe",
                            formattedAddress = "Bengaluru",
                            latitude = null,
                            longitude = null,
                        ),
                )
            val result = GooglePlacesDestinationSearch(gateway).resolve(suggestion())

            assertTrue(result.isFailure)
            assertIs<DestinationError.LocationUnavailable>(result.exceptionOrNull())
        }

    @Test
    fun `half-null coordinates are also LocationUnavailable`() =
        runTest {
            val gateway =
                FakeGateway(
                    details =
                        PlaceDetailsDto(
                            placeId = "p1",
                            name = "Cafe",
                            formattedAddress = "Bengaluru",
                            latitude = 12.97,
                            longitude = null,
                        ),
                )
            val result = GooglePlacesDestinationSearch(gateway).resolve(suggestion())

            assertIs<DestinationError.LocationUnavailable>(result.exceptionOrNull())
        }

    @Test
    fun `every gateway status maps to its typed destination error`() =
        runTest {
            val expected: Map<PlacesGatewayException, (Throwable?) -> Boolean> =
                mapOf(
                    PlacesGatewayException(PlacesGatewayStatus.Network) to { it is DestinationError.NetworkError },
                    PlacesGatewayException(PlacesGatewayStatus.Timeout) to { it is DestinationError.Timeout },
                    PlacesGatewayException(PlacesGatewayStatus.QuotaExceeded) to { it is DestinationError.QuotaExceeded },
                    PlacesGatewayException(PlacesGatewayStatus.Configuration) to { it is DestinationError.ConfigurationError },
                    PlacesGatewayException(PlacesGatewayStatus.InvalidArgument) to { it is DestinationError.InvalidQuery },
                    PlacesGatewayException(PlacesGatewayStatus.NotFound) to { it is DestinationError.NoResults },
                    PlacesGatewayException(PlacesGatewayStatus.Cancelled) to { it is DestinationError.Cancelled },
                    PlacesGatewayException(PlacesGatewayStatus.Unknown) to { it is DestinationError.Unknown },
                )
            expected.forEach { (exception, predicate) ->
                val gateway = FakeGateway(failure = exception)
                val error = GooglePlacesDestinationSearch(gateway).search(query()).exceptionOrNull()
                assertTrue(predicate(error), "status ${exception.status} mapped to $error")
            }
        }

    @Test
    fun `not-configured maps to an actionable setup message`() =
        runTest {
            val gateway = FakeGateway(failure = PlacesGatewayException(PlacesGatewayStatus.NotConfigured))
            val error = GooglePlacesDestinationSearch(gateway).search(query()).exceptionOrNull()

            val notConfigured = assertIs<DestinationError.NotConfigured>(error)
            assertTrue(notConfigured.reason.contains("secrets.properties"), "the message must tell the owner how to fix it")
        }

    @Test
    fun `an unexpected throwable becomes Unknown not a crash`() =
        runTest {
            val gateway = FakeGateway(failure = RuntimeException("unexpected"))
            val error = GooglePlacesDestinationSearch(gateway).search(query()).exceptionOrNull()
            assertIs<DestinationError.Unknown>(error)
        }

    @Test
    fun `cancellation propagates untouched`() =
        runTest {
            val gateway =
                object : PlacesGateway {
                    override fun newSession(): PlacesSessionHandle = FakeHandle()

                    override suspend fun autocomplete(
                        query: String,
                        session: PlacesSessionHandle,
                    ): List<PlacePredictionDto> = throw CancellationException("cancelled")

                    override suspend fun fetchPlace(
                        placeId: String,
                        session: PlacesSessionHandle,
                    ): PlaceDetailsDto = error("unreachable")
                }
            // Must not be swallowed or remapped: cancellation is control flow.
            assertFailsWith<CancellationException> { GooglePlacesDestinationSearch(gateway).search(query()) }
        }

    @Test
    fun `no payload appears in any mapped error message`() =
        runTest {
            val gateway = FakeGateway(failure = PlacesGatewayException(PlacesGatewayStatus.Unknown))
            val error = GooglePlacesDestinationSearch(gateway).search(query()).exceptionOrNull()

            assertNotNull(error)
            assertNull(error.message?.takeIf { it.contains("bengaluru") }, "query text must never reach an error message")
        }
}
