package com.riderapp.app.feature.trips.data

import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripError
import com.riderapp.app.feature.trips.domain.TripStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject

/**
 * [TripStore] over a single local JSON file (brick 9, D-044).
 *
 * Storage shape: a JSON object `{"trips": [<trip>, …]}` with newest first.
 * The whole file is rewritten on each mutation — bounded by
 * [TripStore.MAX_TRIPS] trips, so the file stays small and the rewrite stays
 * cheap. A corrupt or unreadable file fails with [TripError.CorruptData]
 * rather than being silently replaced with an empty list (which would look
 * like data loss the user never caused).
 *
 * A mutex serializes mutations so concurrent saves cannot interleave
 * read-modify-write cycles. Never logs samples or place names.
 */
class JsonTripStore(
    private val storage: LocalTripStorage,
) : TripStore {
    private val mutex = Mutex()

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun save(trip: RecordedTrip): Result<Unit> =
        mutex.withLock {
            runCatching {
                val current = readAllLocked()
                if (current.any { it.id == trip.id }) {
                    // Ids are unique; a duplicate id means a caller bug, and
                    // overwriting would silently lose the existing trip.
                    throw TripError.InvalidTrip(debugDetails = "duplicate trip id")
                }
                val updated = (listOf(trip) + current).take(TripStore.MAX_TRIPS)
                writeAllLocked(updated)
                Unit
            }.recoverCatching { error -> throw error.toTripError() }
        }

    override suspend fun list(limit: Int): Result<List<RecordedTrip>> =
        mutex.withLock {
            runCatching {
                val all = readAllLocked()
                all.take(limit.coerceIn(0, TripStore.MAX_TRIPS))
            }.recoverCatching { error -> throw error.toTripError() }
        }

    override suspend fun get(id: String): Result<RecordedTrip?> =
        mutex.withLock {
            runCatching {
                if (id.isBlank()) throw TripError.InvalidTrip(debugDetails = "blank trip id")
                readAllLocked().firstOrNull { it.id == id }
            }.recoverCatching { error -> throw error.toTripError() }
        }

    override suspend fun delete(id: String): Result<Boolean> =
        mutex.withLock {
            runCatching {
                if (id.isBlank()) throw TripError.InvalidTrip(debugDetails = "blank trip id")
                val current = readAllLocked()
                val remaining = current.filterNot { it.id == id }
                if (remaining.size == current.size) return@runCatching false
                writeAllLocked(remaining)
                true
            }.recoverCatching { error -> throw error.toTripError() }
        }

    override suspend fun update(trip: RecordedTrip): Result<Boolean> =
        mutex.withLock {
            runCatching {
                if (trip.id.isBlank()) throw TripError.InvalidTrip(debugDetails = "blank trip id")
                val current = readAllLocked()
                val index = current.indexOfFirst { it.id == trip.id }
                if (index < 0) return@runCatching false
                // Replacement preserves every other entry and its order; a
                // rename/archive must never resurrect dropped entries or
                // re-trigger the retention bound.
                writeAllLocked(
                    current.subList(0, index) + listOf(trip) + current.subList(index + 1, current.size),
                )
                true
            }.recoverCatching { error -> throw error.toTripError() }
        }

    /** Reads and decodes every stored trip, newest first. */
    private fun readAllLocked(): List<RecordedTrip> {
        val raw = storage.read() ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        val root =
            runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                ?: throw TripError.CorruptData(debugDetails = "store payload is not an object")
        val trips = root["trips"] as? JsonArray ?: throw TripError.CorruptData(debugDetails = "store payload missing trips array")
        // A single unreadable entry fails the whole read: silently skipping it
        // would present an incomplete history as complete.
        return trips.map { element -> decodeElement(element) }
    }

    private fun decodeElement(element: JsonElement): RecordedTrip {
        // Round-trip through the codec so encode and decode stay in lockstep;
        // the codec owns the schema, the store owns the list envelope.
        val text = json.encodeToString(JsonElement.serializer(), element)
        return TripJsonCodec.decode(text)
    }

    private fun writeAllLocked(trips: List<RecordedTrip>) {
        val envelope =
            buildString {
                append("{\"trips\":[")
                trips.forEachIndexed { index, trip ->
                    if (index > 0) append(',')
                    append(TripJsonCodec.encode(trip))
                }
                append("]}")
            }
        if (!storage.write(envelope)) {
            throw TripError.StorageFailure(debugDetails = "local write reported failure")
        }
    }

    private fun Throwable.toTripError(): TripError =
        when (this) {
            is TripError -> this
            else -> TripError.StorageFailure(debugDetails = this::class.simpleName, cause = this)
        }
}
