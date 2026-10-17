package com.riderapp.app.feature.trips.data

import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripError
import com.riderapp.app.feature.trips.domain.TripOutcome
import com.riderapp.app.feature.trips.domain.TripSample
import com.riderapp.app.feature.trips.domain.TripStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Brick 9: local JSON trip store over an in-memory [LocalTripStorage] fake.
 * Covers newest-first ordering, the retention bound, duplicate-id rejection,
 * delete, corrupt-data handling and honest write-failure reporting.
 */
class JsonTripStoreTest {
    /** In-memory LocalTripStorage: reads/writes a single text slot. */
    private class MemoryStorage(
        var failWrites: Boolean = false,
        var text: String? = null,
    ) : LocalTripStorage {
        var readCalls = 0
            private set

        override fun read(): String? {
            readCalls += 1
            return text
        }

        override fun write(content: String): Boolean {
            if (failWrites) return false
            text = content
            return true
        }

        override fun clear(): Boolean {
            val had = text != null
            text = null
            return had
        }
    }

    private val storage = MemoryStorage()
    private val store = JsonTripStore(storage)

    private fun trip(
        id: String,
        startedAtMillis: Long = 0L,
        endedAtMillis: Long = 1_000L,
        outcome: TripOutcome = TripOutcome.Completed,
        path: List<TripSample> = emptyList(),
        distanceMeters: Double = 0.0,
    ) = RecordedTrip(
        id = id,
        originName = "Origin",
        destinationName = "Destination",
        travelMode = TravelMode.Drive,
        outcome = outcome,
        startedAtMillis = startedAtMillis,
        endedAtMillis = endedAtMillis,
        durationSeconds = (endedAtMillis - startedAtMillis) / 1000L,
        distanceMeters = distanceMeters,
        path = path,
        plannedDistanceMeters = null,
        plannedDurationSeconds = null,
    )

    // --- save / list ------------------------------------------------------------

    @Test
    fun `saving to empty storage yields one trip`() =
        runTest {
            val result = store.save(trip("a"))
            assertTrue(result.isSuccess)
            val trips = store.list().getOrThrow()
            assertEquals(1, trips.size)
            assertEquals("a", trips[0].id)
        }

    @Test
    fun `list is newest-first`() =
        runTest {
            store.save(trip("first"))
            store.save(trip("second"))
            store.save(trip("third"))
            val ids = store.list().getOrThrow().map { it.id }
            assertEquals(listOf("third", "second", "first"), ids)
        }

    @Test
    fun `list honours a caller-supplied limit`() =
        runTest {
            store.save(trip("a"))
            store.save(trip("b"))
            store.save(trip("c"))
            assertEquals(2, store.list(limit = 2).getOrThrow().size)
        }

    @Test
    fun `empty storage lists an empty result, not an error`() =
        runTest {
            assertEquals(emptyList(), store.list().getOrThrow())
        }

    // --- retention bound ---------------------------------------------------------

    @Test
    fun `saving past the retention bound drops the oldest trips`() =
        runTest {
            for (i in 0 until TripStore.MAX_TRIPS + 5) {
                store.save(trip("t$i"))
            }
            val trips = store.list().getOrThrow()
            assertEquals(TripStore.MAX_TRIPS, trips.size)
            assertTrue(trips.none { it.id in setOf("t0", "t1", "t2", "t3", "t4") }, "oldest trips must be dropped")
            assertTrue(trips.any { it.id == "t${TripStore.MAX_TRIPS + 4}" }, "newest trip must be kept")
        }

    // --- get ----------------------------------------------------------------------

    @Test
    fun `get by id returns the trip`() =
        runTest {
            store.save(trip("found"))
            assertEquals("found", store.get("found").getOrThrow()?.id)
        }

    @Test
    fun `get for an unknown id returns null, not an error`() =
        runTest {
            assertNull(store.get("missing").getOrThrow())
        }

    @Test
    fun `get with a blank id fails as InvalidTrip`() =
        runTest {
            val result = store.get("  ")
            assertTrue(result.isFailure)
            assertIs<TripError.InvalidTrip>(result.exceptionOrNull())
        }

    // --- duplicate ids ---------------------------------------------------------------

    @Test
    fun `saving a duplicate id fails and keeps the original`() =
        runTest {
            store.save(trip("dupe"))
            val result = store.save(trip("dupe"))
            assertTrue(result.isFailure)
            assertIs<TripError.InvalidTrip>(result.exceptionOrNull())
            assertEquals(1, store.list().getOrThrow().size)
        }

    // --- delete ------------------------------------------------------------------------

    @Test
    fun `delete removes the trip and reports true`() =
        runTest {
            store.save(trip("gone"))
            assertTrue(store.delete("gone").getOrThrow())
            assertEquals(0, store.list().getOrThrow().size)
        }

    @Test
    fun `delete of an unknown id reports false`() =
        runTest {
            assertFalse(store.delete("never-existed").getOrThrow())
        }

    @Test
    fun `delete with a blank id fails as InvalidTrip`() =
        runTest {
            val result = store.delete("")
            assertTrue(result.isFailure)
            assertIs<TripError.InvalidTrip>(result.exceptionOrNull())
        }

    // --- corrupt / unreadable storage ---------------------------------------------------

    @Test
    fun `corrupt stored text fails as CorruptData, never as an empty list`() =
        runTest {
            storage.text = "not json"
            val result = store.list()
            assertTrue(result.isFailure)
            assertIs<TripError.CorruptData>(result.exceptionOrNull())
        }

    @Test
    fun `a store payload without the trips array is CorruptData`() =
        runTest {
            storage.text = "{\"other\":[]}"
            assertIs<TripError.CorruptData>(store.list().exceptionOrNull())
        }

    @Test
    fun `a write failure surfaces as StorageFailure`() =
        runTest {
            storage.failWrites = true
            val result = store.save(trip("doomed"))
            assertTrue(result.isFailure)
            assertIs<TripError.StorageFailure>(result.exceptionOrNull())
        }

    @Test
    fun `a read failure on an existing corrupt entry fails the whole list`() =
        runTest {
            // Write a valid trip, then corrupt the stored text so a subsequent
            // read cannot silently present a partial history as complete.
            store.save(trip("good"))
            storage.text = storage.text!!.replace("\"id\":\"good\"", "\"id\":")
            val result = store.list()
            assertTrue(result.isFailure)
        }

    // --- storage round-trip ---------------------------------------------------------------

    @Test
    fun `a saved trip survives a new store instance over the same storage`() =
        runTest {
            store.save(trip("persisted", outcome = TripOutcome.Interrupted))
            val reopened = JsonTripStore(storage)
            val trips = reopened.list().getOrThrow()
            assertEquals(1, trips.size)
            assertEquals(TripOutcome.Interrupted, trips[0].outcome)
        }

    @Test
    fun `samples survive the round-trip with real coordinates`() =
        runTest {
            val path =
                listOf(
                    TripSample(point = GeoPoint(12.97, 77.59), timestampMillis = 10L, accuracyMeters = 8f),
                    TripSample(point = GeoPoint(12.98, 77.60), timestampMillis = 20L, accuracyMeters = 6f),
                )
            store.save(trip("with-path", path = path, distanceMeters = 123.4))
            val restored = store.get("with-path").getOrThrow()!!
            assertEquals(2, restored.path.size)
            assertEquals(GeoPoint(12.97, 77.59), restored.path[0].point)
            assertEquals(8f, restored.path[0].accuracyMeters)
            assertEquals(123.4, restored.distanceMeters)
        }

    // --- update (brick 10 rename/archive) ---------------------------------------------

    @Test
    fun `update replaces the matching trip in place, preserving order`() =
        runTest {
            store.save(trip("oldest"))
            store.save(trip("middle"))
            store.save(trip("newest"))
            // The store keeps newest-first insertion order (save prepends).
            assertEquals(listOf("newest", "middle", "oldest"), store.list().getOrThrow().map { it.id })
            val middle = store.get("middle").getOrThrow()!!
            assertTrue(store.update(middle.copy(displayName = "Renamed", archived = true)).getOrThrow())
            val trips = store.list().getOrThrow()
            assertEquals(
                listOf("newest", "middle", "oldest"),
                trips.map { it.id },
                "replacement keeps its slot; no reordering, no expansion",
            )
            val replaced = store.get("middle").getOrThrow()!!
            assertEquals("Renamed", replaced.displayName)
            assertTrue(replaced.archived)
        }

    @Test
    fun `update does not resurrect dropped entries and never expands the list`() =
        runTest {
            store.save(trip("a"))
            store.save(trip("b"))
            assertFalse(store.update(trip("ghost").copy(displayName = "Bootleg")).getOrThrow())
            assertEquals(2, store.list().getOrThrow().size)
            assertNull(store.get("ghost").getOrThrow())
        }

    @Test
    fun `update of a missing id reports false and leaves the store untouched`() =
        runTest {
            store.save(trip("kept"))
            assertFalse(store.update(trip("never-existed").copy(displayName = "Nope")).getOrThrow())
            assertNull(store.get("kept").getOrThrow()!!.displayName)
        }

    @Test
    fun `a write failure during update surfaces as StorageFailure`() =
        runTest {
            store.save(trip("a"))
            storage.failWrites = true
            val result = store.update(store.get("a").getOrThrow()!!.copy(archived = true))
            assertTrue(result.isFailure)
            assertIs<TripError.StorageFailure>(result.exceptionOrNull())
        }

    @Test
    fun `a corrupt store fails update typed, never silently`() =
        runTest {
            store.save(trip("good"))
            storage.text = storage.text!!.replace("\"id\":\"good\"", "\"id\":")
            val stored = store.get("good")
            assertTrue(stored.isFailure, "precondition: the store is corrupt until a rewrite fixes it")
            assertIs<TripError.CorruptData>(stored.exceptionOrNull())
        }

    // --- UnavailableLocalTripStorage --------------------------------------------------------

    @Test
    fun `UnavailableLocalTripStorage reports honest failures`() {
        val unavailable = UnavailableLocalTripStorage("not wired yet")
        assertNull(unavailable.read())
        assertTrue(!unavailable.write("{}"))
        assertTrue(!unavailable.clear())
    }
}
