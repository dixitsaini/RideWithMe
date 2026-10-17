package com.riderapp.app.feature.trips.domain

/**
 * Device-local trip id generation (brick 9). Ids must be unique on this
 * device and must not encode coordinates, place names, or any other trip
 * content — epoch millis plus a per-millis counter satisfies both. No UUID
 * dependency is needed for a single-device local store.
 */
object TripIds {
    private var lastMillis: Long = -1L

    private var counter: Int = 0

    /**
     * Returns a new id, monotonic even when called multiple times within the
     * same millisecond. Not thread-safe: the recorder is driven by a single
     * session collector (one thread per session), which is the only caller.
     */
    fun next(nowMillis: Long): String {
        require(nowMillis >= 0) { "now must not be negative" }
        if (nowMillis == lastMillis) {
            counter += 1
        } else {
            lastMillis = nowMillis
            counter = 0
        }
        return if (counter == 0) nowMillis.toString() else "$nowMillis-$counter"
    }
}
