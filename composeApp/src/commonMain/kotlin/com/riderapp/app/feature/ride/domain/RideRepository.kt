package com.riderapp.app.feature.ride.domain

import com.riderapp.app.core.common.Data

/**
 * Domain contract for the active-ride lifecycle (brick 6, ADR-013).
 * Implementation lives in the data layer (Firestore-backed on Android);
 * no storage SDK types appear in this interface.
 *
 * The single invariant: a group has at most one active ride, and the
 * existence of that ride's document is the authoritative active state.
 * Reads return [Data] so the UI can label cached (possibly stale) results
 * honestly; write outcomes are only reported once storage confirms them.
 */
interface RideRepository {
    /**
     * The group's current active ride, or null when there is none.
     * A missing document is authoritative "no active ride" — never an error.
     * Fails with [RideError.NotAuthorized] when the caller is not a member.
     */
    suspend fun getActiveRide(groupId: String): Result<Data<ActiveRide?>>

    /**
     * Starts the group's ride, atomically: if a ride already exists the
     * existing one is returned with [RideStartResult.created] = false
     * (idempotent retry); a new document is created only when none exists,
     * and [RideStartResult.created] = true is reported only after storage
     * confirms that create. Concurrent starts are decided once, by storage.
     *
     * [uid] must be the authenticated caller (storage rules re-check);
     * [startedByName] is the caller's display name or null — never
     * fabricated by this layer.
     */
    suspend fun startRide(
        groupId: String,
        uid: String,
        startedByName: String?,
    ): Result<RideStartResult>

    /**
     * Ends the group's active ride by deleting its document. Returns the
     * ride that was ended, or null when the document was already absent
     * (idempotent — no second destructive operation, no false success).
     * Only a current group member may end the ride (storage rules are the
     * authority); the starter does not have to be the ender.
     */
    suspend fun endRide(groupId: String): Result<ActiveRide?>
}
