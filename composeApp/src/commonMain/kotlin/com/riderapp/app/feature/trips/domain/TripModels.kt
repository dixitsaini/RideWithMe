package com.riderapp.app.feature.trips.domain

import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.GeoPoint

// Provider-independent recorded-trip models (brick 9, blueprint 04).
//
// Domain separation (D-044): a recorded trip is the durable local record of
// a navigation session the user explicitly ended (or confirmed arrived). It
// is NOT the navigation session (in-memory, live) and NOT the active ride
// (group-scoped Firestore state, brick 6). Opening the trip history creates
// nothing; only a finalized session produces a trip.
//
// Privacy invariant (D-019/D-037): trip samples are raw GPS traces — the
// most sensitive data this app holds. Every model embedding coordinates or
// place names overrides toString() with redactions, the store never logs
// samples, and nothing here is ever uploaded (local-only storage, D-044).

/** Why a trip's recording is shorter than the wall-clock session. */
enum class TripOutcome {
    /** The user confirmed End (including after a real arrival). */
    Completed,

    /**
     * The session was interrupted before the user confirmed End (process
     * death, permission revoked mid-stream, platform stream ended). The trip
     * still holds the samples that were genuinely recorded — it is never
     * presented as a completed ride.
     */
    Interrupted,
}

/**
 * One accepted location sample of a recorded trip. Carries the platform's
 * own accuracy so the trip detail can state precision honestly.
 */
data class TripSample(
    val point: GeoPoint,
    /** Wall-clock time of the fix (epoch millis). */
    val timestampMillis: Long,
    /** Horizontal accuracy radius in meters (platform-reported). */
    val accuracyMeters: Float,
) {
    init {
        require(timestampMillis >= 0) { "timestamp must not be negative" }
        require(accuracyMeters >= 0f) { "accuracy must not be negative" }
    }

    override fun toString(): String =
        "TripSample(point=GeoPoint(<redacted>), timestampMillis=$timestampMillis, accuracyMeters=$accuracyMeters)"
}

/**
 * A finalized, locally stored trip. [path] holds only the samples that were
 * genuinely accepted while recording was active (paused time excluded).
 */
data class RecordedTrip(
    /** Stable device-local id (epoch millis at creation + a counter). */
    val id: String,
    /** User-chosen origin label (or "My current location"). Never fabricated. */
    val originName: String,
    /** User-chosen destination label. Never fabricated. */
    val destinationName: String,
    val travelMode: TravelMode,
    val outcome: TripOutcome,
    /** Epoch millis at which recording started. */
    val startedAtMillis: Long,
    /** Epoch millis at which recording stopped (end, cancel-with-save, or interrupt). */
    val endedAtMillis: Long,
    /**
     * Pause-aware elapsed time, seconds. Paused intervals are excluded, so
     * this can be much smaller than (endedAt - startedAt) / 1000.
     */
    val durationSeconds: Long,
    /** Geodesic distance of the accepted path, meters. */
    val distanceMeters: Double,
    /** The accepted samples in time order. May be empty for a zero-length trip. */
    val path: List<TripSample>,
    /** Provider-reported route distance at session start, when known. */
    val plannedDistanceMeters: Long?,
    /** Provider-reported route duration at session start, when known. */
    val plannedDurationSeconds: Long?,
    /**
     * Optional user-chosen display name (brick 10). Null = untouched trip,
     * always rendered by its origin/destination labels. Never fabricated;
     * set only by an explicit rename. Trailing whitespace removed.
     */
    val displayName: String? = null,
    /**
     * Archived trips are hidden from the default history list (brick 10) —
     * the default list stays the useful unfiltered one; the archive is one
     * explicit filter switch away, and removal stays explicit (archive ≠
     * delete).
     */
    val archived: Boolean = false,
) {
    init {
        require(id.isNotBlank()) { "trip id must not be blank" }
        require(originName.isNotBlank()) { "origin name must not be blank" }
        require(destinationName.isNotBlank()) { "destination name must not be blank" }
        require(endedAtMillis >= startedAtMillis) { "endedAt must not precede startedAt" }
        require(durationSeconds >= 0) { "duration must not be negative" }
        require(distanceMeters >= 0) { "distance must not be negative" }
        require(plannedDistanceMeters == null || plannedDistanceMeters >= 0) {
            "planned distance must not be negative"
        }
        require(plannedDurationSeconds == null || plannedDurationSeconds >= 0) {
            "planned duration must not be negative"
        }
        require(displayName == null || displayName.isNotBlank()) { "display name must not be blank" }
    }

    override fun toString(): String =
        "RecordedTrip(id=$id, originName=${originName.length} chars, destinationName=${destinationName.length} chars, " +
            "travelMode=$travelMode, outcome=$outcome, startedAtMillis=$startedAtMillis, " +
            "endedAtMillis=$endedAtMillis, durationSeconds=$durationSeconds, " +
            "distanceMeters=$distanceMeters, path=${path.size}x TripSample(<redacted>), " +
            "plannedDistanceMeters=$plannedDistanceMeters, plannedDurationSeconds=$plannedDurationSeconds, " +
            "displayName=${displayName?.length ?: 0} chars, archived=$archived)"
}

/**
 * Local-only trip persistence contract (brick 9, D-044).
 *
 * Contract rules:
 * - Storage is device-local. Implementations must never call a network,
 *   never write to Firestore, and never share samples with any provider.
 * - [list] returns newest-first. An empty list is a real state, not an error.
 * - A store that cannot read (corrupt file, I/O failure) fails with
 *   [TripError.StorageFailure]; it never returns a fabricated empty list.
 * - Retention is bounded ([MAX_TRIPS]): saving past the bound drops the
 *   OLDEST trips, never the newest.
 */
interface TripStore {
    /** Saves [trip], enforcing the retention bound. Newest-first ordering. */
    suspend fun save(trip: RecordedTrip): Result<Unit>

    /** Newest-first list of at most [limit] trips. */
    suspend fun list(limit: Int = MAX_TRIPS): Result<List<RecordedTrip>>

    /** One trip by id, or null when it does not exist. */
    suspend fun get(id: String): Result<RecordedTrip?>

    /** Deletes one trip by id; true when a trip was actually removed. */
    suspend fun delete(id: String): Result<Boolean>

    /**
     * Replaces the stored trip with the same id by [trip] (brick 10 rename /
     * archive), preserving list order. True when a trip was replaced; false
     * when no trip with that id exists (a real not-found state, not an
     * error). Unlike [save], this never creates a new entry and never
     * re-applies the retention bound.
     */
    suspend fun update(trip: RecordedTrip): Result<Boolean>

    companion object {
        /**
         * Retention bound. Local storage is not infinite, and an unbounded GPS
         * trace store is a privacy liability; the oldest trips are dropped.
         */
        const val MAX_TRIPS: Int = 100
    }
}

/** Typed trip-persistence failures. No coordinates, no payloads. */
sealed class TripError(
    message: String,
    open val debugDetails: String? = null,
    override val cause: Throwable? = null,
) : Exception(message, cause) {
    /** Blank/invalid trip input. */
    class InvalidTrip(
        override val debugDetails: String? = null,
    ) : TripError("Invalid trip", debugDetails, null)

    /** Local storage could not be read or written. */
    class StorageFailure(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : TripError("Trip storage failed", debugDetails, cause)

    /** The stored payload exists but cannot be decoded — never partially shown. */
    class CorruptData(
        override val debugDetails: String? = null,
    ) : TripError("Stored trip data is unreadable", debugDetails, null)

    class Unknown(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : TripError("Trip operation failed", debugDetails, cause)

    /** Short, safe-to-display message. No coordinates, no payloads, no codes. */
    fun toUserMessage(): String =
        when (this) {
            is InvalidTrip -> "That trip can't be saved."
            is StorageFailure -> "Trips couldn't be read from this device. Try again."
            is CorruptData -> "Some stored trips couldn't be read and were skipped."
            is Unknown -> "Something went wrong. Please try again."
        }

    override fun toString(): String = "${this::class.simpleName}: ${toUserMessage()}"
}
