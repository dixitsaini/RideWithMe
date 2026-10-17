package com.riderapp.app.feature.trips.data

import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripError
import com.riderapp.app.feature.trips.domain.TripOutcome
import com.riderapp.app.feature.trips.domain.TripSample
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Manual JSON codec for locally stored trips (brick 9, D-044).
 *
 * Toolchain constraint: kotlinx-serialization's runtime is present but its
 * compiler plugin is NOT applied to this project, so `@Serializable` classes
 * are unavailable. This codec uses only `Json.parseToJsonElement` /
 * `buildJsonObject` primitives — runtime parsing, no code generation, no
 * toolchain change.
 *
 * Privacy (D-019): the payload contains raw GPS samples and place names.
 * Nothing in this file logs the payload, and every decode failure message is
 * static — a payload never appears in an exception string. A payload that
 * does not decode is rejected whole ([TripError.CorruptData]); it is never
 * partially rendered.
 */
internal object TripJsonCodec {
    /** Bump when the wire shape changes incompatibly. */
    private const val SCHEMA_VERSION: Int = 1

    private val json = Json { ignoreUnknownKeys = true }

    /** Encodes one trip to its stored JSON text. */
    fun encode(trip: RecordedTrip): String {
        val payload =
            buildJsonObject {
                put("v", SCHEMA_VERSION)
                put("id", trip.id)
                put("originName", trip.originName)
                put("destinationName", trip.destinationName)
                put("travelMode", trip.travelMode.name)
                put("outcome", trip.outcome.name)
                put("startedAtMillis", trip.startedAtMillis)
                put("endedAtMillis", trip.endedAtMillis)
                put("durationSeconds", trip.durationSeconds)
                put("distanceMeters", trip.distanceMeters)
                if (trip.plannedDistanceMeters != null) {
                    put("plannedDistanceMeters", trip.plannedDistanceMeters)
                }
                if (trip.plannedDurationSeconds != null) {
                    put("plannedDurationSeconds", trip.plannedDurationSeconds)
                }
                // Brick 10 additions (additive, tolerant): old build-9 builds
                // ignore unknown keys and keep reading; new builds read files
                // written before these keys existed as displayName=null /
                // archived=false. The schema version stays 1 — this is a
                // compatible extension, not an incompatible wire change.
                if (trip.displayName != null) {
                    put("displayName", trip.displayName)
                }
                if (trip.archived) {
                    put("archived", trip.archived)
                }
                put(
                    "path",
                    JsonArray(
                        trip.path.map { sample ->
                            buildJsonObject {
                                put("lat", sample.point.latitude)
                                put("lng", sample.point.longitude)
                                put("t", sample.timestampMillis)
                                put("acc", sample.accuracyMeters.toDouble())
                            }
                        },
                    ),
                )
            }
        return json.encodeToString(JsonElement.serializer(), payload)
    }

    /**
     * Decodes one stored trip.
     *
     * @throws TripError.CorruptData when the payload is not the shape this
     *   schema produced — never a partially decoded trip.
     */
    fun decode(raw: String): RecordedTrip {
        val root =
            runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                ?: throw TripError.CorruptData(debugDetails = "payload is not an object")
        val version = root.int("v")
        if (version != SCHEMA_VERSION) {
            throw TripError.CorruptData(debugDetails = "unsupported schema version")
        }
        val id = root.string("id") ?: throw TripError.CorruptData(debugDetails = "missing id")
        val originName = root.string("originName") ?: throw TripError.CorruptData(debugDetails = "missing originName")
        val destinationName =
            root.string("destinationName") ?: throw TripError.CorruptData(debugDetails = "missing destinationName")
        val travelMode =
            root.string("travelMode")?.let { name ->
                TravelMode.entries.firstOrNull { it.name == name }
            } ?: throw TripError.CorruptData(debugDetails = "missing travelMode")
        val outcome =
            root.string("outcome")?.let { name ->
                TripOutcome.entries.firstOrNull { it.name == name }
            } ?: throw TripError.CorruptData(debugDetails = "missing outcome")
        val startedAtMillis = root.long("startedAtMillis") ?: throw TripError.CorruptData(debugDetails = "missing startedAtMillis")
        val endedAtMillis = root.long("endedAtMillis") ?: throw TripError.CorruptData(debugDetails = "missing endedAtMillis")
        val durationSeconds = root.long("durationSeconds") ?: throw TripError.CorruptData(debugDetails = "missing durationSeconds")
        val distanceMeters = root.double("distanceMeters") ?: throw TripError.CorruptData(debugDetails = "missing distanceMeters")
        val path = decodePath(root["path"])

        return try {
            RecordedTrip(
                id = id,
                originName = originName,
                destinationName = destinationName,
                travelMode = travelMode,
                outcome = outcome,
                startedAtMillis = startedAtMillis,
                endedAtMillis = endedAtMillis,
                durationSeconds = durationSeconds,
                distanceMeters = distanceMeters,
                path = path,
                plannedDistanceMeters = root.long("plannedDistanceMeters"),
                plannedDurationSeconds = root.long("plannedDurationSeconds"),
                // Tolerant reads (brick 10): absent = untouched trip. A blank
                // or whitespace-only displayName reads back as null (falls
                // back to origin/destination labels) instead of failing the
                // whole store read — the encoded default is valid, and data
                // written correctly never hits this path.
                displayName = root.string("displayName")?.takeIf { it.isNotBlank() },
                archived = root.boolean("archived") ?: false,
            )
        } catch (e: IllegalArgumentException) {
            // Model invariants rejected the decoded values (negative distance,
            // out-of-range coordinates, …). Static message: no payload leak.
            throw TripError.CorruptData(debugDetails = e::class.simpleName)
        }
    }

    private fun decodePath(element: JsonElement?): List<TripSample> {
        val array = element as? JsonArray ?: throw TripError.CorruptData(debugDetails = "missing path")
        return array.map { item ->
            val obj =
                runCatching { item.jsonObject }.getOrNull()
                    ?: throw TripError.CorruptData(debugDetails = "path entry is not an object")
            val lat = obj.double("lat") ?: throw TripError.CorruptData(debugDetails = "sample missing lat")
            val lng = obj.double("lng") ?: throw TripError.CorruptData(debugDetails = "sample missing lng")
            val t = obj.long("t") ?: throw TripError.CorruptData(debugDetails = "sample missing t")
            val acc = obj.float("acc") ?: throw TripError.CorruptData(debugDetails = "sample missing acc")
            try {
                TripSample(point = GeoPoint(lat, lng), timestampMillis = t, accuracyMeters = acc)
            } catch (e: IllegalArgumentException) {
                throw TripError.CorruptData(debugDetails = e::class.simpleName)
            }
        }
    }

    private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

    private fun JsonObject.boolean(key: String): Boolean? = this[key]?.jsonPrimitive?.booleanOrNull

    private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull

    private fun JsonObject.long(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull

    private fun JsonObject.double(key: String): Double? = this[key]?.jsonPrimitive?.doubleOrNull

    private fun JsonObject.float(key: String): Float? = this[key]?.jsonPrimitive?.floatOrNull
}
