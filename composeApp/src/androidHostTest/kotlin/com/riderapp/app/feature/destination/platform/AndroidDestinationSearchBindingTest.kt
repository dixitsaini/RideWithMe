package com.riderapp.app.feature.destination.platform

import com.riderapp.app.di.PLACES_SEARCH_UNAVAILABLE_REASON
import com.riderapp.app.di.destinationSearchRepository
import com.riderapp.app.feature.destination.data.UnavailableDestinationSearchRepository
import com.riderapp.app.feature.destination.domain.DestinationError
import com.riderapp.app.feature.destination.domain.DestinationQuery
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Brick 11 regression: the destination-search binding must never crash the
 * composition root (reproduced on the emulator: a keyless build died at first
 * Home render from `Places.createClient` on an uninitialized SDK).
 * A blank/missing key ⇒ the same honest unavailable repository the other
 * platforms bind, with a static payload-free reason; a build with a usable
 * key must construct the real gateway (and only then).
 */
class AndroidDestinationSearchBindingTest {
    private fun repositoryFor(key: String?) =
        destinationSearchRepository(placesApiKey = key) {
            error("the configured gateway must never run without a usable key")
        }

    private val query = DestinationQuery.from("marker")!!

    @Test
    fun `a missing key binds the unavailable repository without touching Places`() =
        runTest {
            val repo = assertIs<UnavailableDestinationSearchRepository>(repositoryFor(key = null))
            val result = repo.search(query)
            assertTrue(result.isFailure)
            val error = assertIs<DestinationError.PlatformUnavailable>(result.exceptionOrNull())
            assertEquals(PLACES_SEARCH_UNAVAILABLE_REASON, error.reason)
        }

    @Test
    fun `a blank key binds the unavailable repository`() {
        assertIs<UnavailableDestinationSearchRepository>(repositoryFor(key = "   "))
    }

    @Test
    fun `the unavailable reason never carries a key value or payload`() =
        runTest {
            for (key in listOf(null, "", " ")) {
                val repo = repositoryFor(key) as UnavailableDestinationSearchRepository
                val message = (repo.search(query).exceptionOrNull() as DestinationError.PlatformUnavailable).reason
                assertFalse(message.contains("YOUR_"), "the reason must not echo template values")
                assertTrue(message.contains("PLACES_API_KEY"), message)
                assertTrue(message.contains("secrets.properties.example"), message)
            }
        }

    @Test
    fun `a usable key still constructs the real gateway (and only that path)`() {
        var gatewayRuns = 0
        destinationSearchRepository(placesApiKey = "usable-test-key") {
            gatewayRuns += 1
            UnavailableDestinationSearchRepository("not actually used here")
        }
        assertEquals(1, gatewayRuns, "the usable branch must run the gateway exactly once")
    }
}
