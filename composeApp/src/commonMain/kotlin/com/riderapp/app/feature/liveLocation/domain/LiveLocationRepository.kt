package com.riderapp.app.feature.liveLocation.domain

import com.riderapp.app.core.common.Data
import kotlinx.coroutines.flow.Flow

/**
 * Domain contract for live location sharing (brick 7, D-042).
 * Implementation lives in the data layer (Firestore-backed on Android);
 * no storage SDK types appear in this interface.
 *
 * Shape: one document per member per ride at
 * `activeRides/{groupId}/locations/{uid}` — latest-value-only, never a
 * history trail. [rideStartedAtMillis] is the generation key: rules force
 * it to equal the active ride's `startedAt`, so a previous ride's docs
 * are invisible to a current ride's query.
 */
interface LiveLocationRepository {
    /**
     * Publishes (upserts) the caller's latest location for the group's
     * current ride. Storage rules are the authority: signed-in current
     * member, path uid == auth uid, schema-validated fields,
     * `updatedAt` == server receive time, write rate-limit, and the
     * document's `rideStartedAt` must match the active ride's generation.
     * The caller's own UID is [SharedRiderLocation.uid] — never another
     * member's (no spoofing surface).
     */
    suspend fun publish(
        groupId: String,
        location: SharedRiderLocation,
    ): Result<Unit>

    /**
     * Observes all members' latest locations for the given ride generation.
     * Emits a full snapshot (not deltas) after the initial local/server
     * state and on every change. Emits an empty list legitimately when no
     * member has published yet. Fails with
     * [LiveLocationError.NotAuthorized] when the caller is not a member.
     * The caller must pass the *current* ride's started-at millis; docs
     * from other generations are filtered out by rules + query.
     */
    fun observe(
        groupId: String,
        rideStartedAtMillis: Long,
    ): Flow<Result<Data<List<SharedRiderLocation>>>>

    /**
     * Stops the caller sharing their own location for this ride by deleting
     * their document. Idempotent: deleting an absent document is success.
     * Only the caller's own document may be deleted (rules); the caller
     * cannot remove other members' pins from here.
     */
    suspend fun stopSharing(groupId: String): Result<Unit>
}
