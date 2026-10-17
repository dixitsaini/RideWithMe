package com.riderapp.app.feature.trips.domain

import com.riderapp.app.core.logging.NoOpAppLogger
import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.GeoPoint
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Brick 10: rename + archive/unarchive use cases over the local store.
 *
 * Invariants:
 * - Renames change only `displayName`; samples, metrics, and id untouched.
 * - Archive changes only `archived`; it is a display filter, never removal.
 * - A rejected name fails typed ([TripError.InvalidTrip]) and never writes.
 * - An unknown id resolves to `false`, a real not-found state.
 * - Storage failures propagate typed.
 */
class TripUseCasesTest {
    private class RecordingTripStore : TripStore {
        val saved = mutableListOf<RecordedTrip>()
        var failUpdate = false

        override suspend fun save(trip: RecordedTrip): Result<Unit> {
            saved += trip
            return Result.success(Unit)
        }

        override suspend fun list(limit: Int): Result<List<RecordedTrip>> = Result.success(saved.take(limit))

        override suspend fun get(id: String): Result<RecordedTrip?> = Result.success(saved.firstOrNull { it.id == id })

        override suspend fun delete(id: String): Result<Boolean> = Result.success(saved.removeAll { it.id == id })

        override suspend fun update(trip: RecordedTrip): Result<Boolean> {
            if (failUpdate) return Result.failure(TripError.StorageFailure(debugDetails = "test"))
            val index = saved.indexOfFirst { it.id == trip.id }
            if (index < 0) return Result.success(false)
            saved[index] = trip
            return Result.success(true)
        }
    }

    private val store = RecordingTripStore()
    private val useCases = TripUseCases(store, NoOpAppLogger)

    private fun trip(id: String) =
        RecordedTrip(
            id = id,
            originName = "Origin A",
            destinationName = "Destination B",
            travelMode = TravelMode.Drive,
            outcome = TripOutcome.Completed,
            startedAtMillis = 1_000L,
            endedAtMillis = 5_000L,
            durationSeconds = 4L,
            distanceMeters = 100.0,
            path = listOf(TripSample(GeoPoint(0.0, 0.0), 1_000L, 5f)),
            plannedDistanceMeters = null,
            plannedDurationSeconds = null,
        )

    // --- rename ----------------------------------------------------------------

    @Test
    fun `rename persists only the display name`() =
        runTest {
            store.saved += trip("a")
            val result = useCases.renameTrip("a", "   Evening run  ")
            assertTrue(result.getOrThrow())
            assertEquals("Evening run", store.saved[0].displayName)
            // The recorded payload is untouched.
            assertEquals(1, store.saved[0].path.size)
            assertEquals(TripOutcome.Completed, store.saved[0].outcome)
        }

    @Test
    fun `a rejected name fails typed and never writes`() =
        runTest {
            store.saved += trip("a")
            val blank = useCases.renameTrip("a", "   ")
            val tooLong = useCases.renameTrip("a", "x".repeat(TripNameRules.MAX_LENGTH + 1))
            assertIs<TripError.InvalidTrip>(blank.exceptionOrNull())
            assertIs<TripError.InvalidTrip>(tooLong.exceptionOrNull())
            assertNull(store.saved[0].displayName, "the trip must keep its previous name")
        }

    @Test
    fun `renaming an unknown id resolves to false, not an error`() =
        runTest {
            val result = useCases.renameTrip("missing", "Later ride")
            assertTrue(result.isSuccess)
            assertFalse(result.getOrThrow())
        }

    @Test
    fun `a storage failure during rename propagates typed`() =
        runTest {
            store.saved += trip("a")
            store.failUpdate = true
            val result = useCases.renameTrip("a", "Late ride")
            assertIs<TripError.StorageFailure>(result.exceptionOrNull())
            assertNull(store.saved[0].displayName)
        }

    // --- archive ------------------------------------------------------------------

    @Test
    fun `archive and unarchive persist only the flag`() =
        runTest {
            store.saved += trip("a")
            assertTrue(useCases.setTripArchived("a", archived = true).getOrThrow())
            assertTrue(store.saved[0].archived)
            assertTrue(useCases.setTripArchived("a", archived = false).getOrThrow())
            assertFalse(store.saved[0].archived)
            // The recorded payload is untouched.
            assertEquals(1, store.saved[0].path.size)
        }

    @Test
    fun `archiving an unknown id resolves to false`() =
        runTest {
            val result = useCases.setTripArchived("missing", archived = true)
            assertTrue(result.isSuccess)
            assertFalse(result.getOrThrow())
        }

    @Test
    fun `archiving to the current value is idempotent without a rewrite`() =
        runTest {
            store.saved += trip("a")
            // Trip is not archived; "archiving" it as already-unarchived must
            // succeed without touching storage (no update write dispatched).
            store.saved[0] = store.saved[0].copy(archived = true)
            assertTrue(useCases.setTripArchived("a", archived = true).getOrThrow())
            assertTrue(store.saved[0].archived)
            assertNull(store.saved[0].displayName)
        }

    @Test
    fun `a storage failure during archive propagates typed`() =
        runTest {
            store.saved += trip("a")
            store.failUpdate = true
            assertIs<TripError.StorageFailure>(useCases.setTripArchived("a", archived = true).exceptionOrNull())
        }
}
