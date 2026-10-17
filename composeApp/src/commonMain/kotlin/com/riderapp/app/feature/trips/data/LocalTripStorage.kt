package com.riderapp.app.feature.trips.data

/**
 * Minimal local text-storage seam the trip store persists through (brick 9,
 * D-044). Platform modules provide a real file-backed implementation (app
 * private storage); this interface keeps the store itself fully testable
 * with an in-memory fake and keeps every platform path out of commonMain.
 *
 * Contract:
 * - Device-local only: implementations must never write to a network, a
 *   cloud database, or shared/external storage.
 * - [read] returns the full stored text, or null when nothing is stored yet
 *   (a real "empty" state, not a failure).
 * - [write] returns false when the write did not land durably — callers must
 *   surface that as an honest failure, never as a silent success.
 */
interface LocalTripStorage {
    /** Full stored text, or null when nothing is stored yet. */
    fun read(): String?

    /** Writes the full stored text. False when the write did not land. */
    fun write(content: String): Boolean

    /** Removes the stored text. True when something was actually removed. */
    fun clear(): Boolean
}

/**
 * Explicit "no local storage on this platform yet" storage (used where the
 * platform module has not wired a real file path). Reads report empty;
 * writes report failure so the caller surfaces an honest error instead of
 * pretending a trip was saved.
 */
class UnavailableLocalTripStorage(
    private val reason: String,
) : LocalTripStorage {
    override fun read(): String? = null

    override fun write(content: String): Boolean = false

    override fun clear(): Boolean = false

    override fun toString(): String = "UnavailableLocalTripStorage(reason=${reason.length} chars)"
}
