package com.riderapp.app.feature.liveLocation.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.riderapp.app.core.common.Data
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.liveLocation.domain.LiveLocationError
import com.riderapp.app.feature.liveLocation.domain.LiveLocationRepository
import com.riderapp.app.feature.liveLocation.domain.SharedRiderLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Firestore-backed [LiveLocationRepository] (brick 7). Isolated in
 * androidMain — no Firebase types leak into commonMain.
 *
 * - Publish upserts `activeRides/{groupId}/locations/{uid}` with
 *   `updatedAt` = server timestamp (rules enforce exact `request.time`
 *   equality and a 5 s write rate-limit; the client never chooses the
 *   server-side `updatedAt`).
 * - Observe is a snapshot listener over the generation-filtered query
 *   (rules additionally require the query to filter by the ride's
 *   `startedAt`; we pass it here so the client and rules agree).
 * - Stop-sharing deletes only the caller's own document (rules enforce
 *   `request.auth.uid == uid`); deleting an absent doc is success.
 * - Reads may be served from the offline cache; [Data.fromCache] is
 *   propagated so the UI can label stale data honestly.
 */
internal class FirebaseLiveLocationRepository(
    private val firestore: FirebaseFirestore,
    private val logger: AppLogger,
) : LiveLocationRepository {
    override suspend fun publish(
        groupId: String,
        location: SharedRiderLocation,
    ): Result<Unit> =
        runCatching {
            locations(groupId)
                .document(location.uid)
                .set(
                    LiveLocationFirestoreMaps.locationToMap(location) +
                        mapOf("updatedAt" to FieldValue.serverTimestamp()),
                ).await()
            logger.info(
                "Live location published",
                mapOf("groupId" to groupId, "uid" to location.uid),
            )
        }.mapFailure()

    override fun observe(
        groupId: String,
        rideStartedAtMillis: Long,
    ): Flow<Result<Data<List<SharedRiderLocation>>>> =
        callbackFlow {
            var registration: ListenerRegistration? = null
            try {
                registration =
                    locations(groupId)
                        .whereEqualTo("rideStartedAt", rideStartedAtMillis.toTimestamp())
                        .addSnapshotListener { snapshot, error ->
                            if (error != null) {
                                trySend(Result.failure(LiveLocationFirestoreMaps.mapFirestoreException(error)))
                                return@addSnapshotListener
                            }
                            if (snapshot == null) return@addSnapshotListener
                            val mapped =
                                runCatching {
                                    snapshot.documents.map { doc ->
                                        LiveLocationFirestoreMaps.locationFromMap(doc.id, doc.data ?: emptyMap())
                                    }
                                }
                            val result =
                                mapped.fold(
                                    onSuccess = {
                                        Result.success(
                                            Data(it, snapshot.metadata.isFromCache),
                                        )
                                    },
                                    onFailure = { e ->
                                        if (e is CancellationException) throw e
                                        Result.failure(
                                            LiveLocationError.Unknown(
                                                debugDetails = e::class.simpleName,
                                                cause = e,
                                            ),
                                        )
                                    },
                                )
                            trySend(result)
                        }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                trySend(Result.failure(LiveLocationFirestoreMaps.mapFirestoreException(e)))
            }
            awaitClose { registration?.remove() }
        }

    override suspend fun stopSharing(groupId: String): Result<Unit> =
        runCatching {
            val uid = currentUid()
            if (uid == null) {
                return Result.failure(LiveLocationError.NotAuthenticated())
            }
            // Delete is idempotent: an absent document is success. Only the
            // caller's own doc may be deleted (rules enforce path uid ==
            // request.auth.uid), so this cleanup also works after the ride
            // ended or membership was lost.
            locations(groupId).document(uid).delete().await()
            logger.info("Live location sharing stopped", mapOf("groupId" to groupId, "uid" to uid))
        }.mapFailure()

    private fun locations(groupId: String) =
        firestore
            .collection(ACTIVE_RIDES)
            .document(groupId)
            .collection(LOCATIONS)

    private fun currentUid(): String? = FirebaseAuth.getInstance().currentUser?.uid

    private fun Long.toTimestamp(): Timestamp =
        Timestamp(
            this / 1_000,
            ((this % 1_000) * 1_000_000).toInt(),
        )

    private fun <T> Result<T>.mapFailure(): Result<T> =
        fold(
            onSuccess = { Result.success(it) },
            onFailure = { error ->
                if (error is CancellationException) {
                    throw error
                }
                val mapped =
                    when (error) {
                        is LiveLocationError -> error
                        else -> LiveLocationFirestoreMaps.mapFirestoreException(error)
                    }
                if (mapped is LiveLocationError.Unknown || mapped is LiveLocationError.NetworkError) {
                    logger.warn(
                        "Live location storage operation failed",
                        mapOf("error" to (mapped::class.simpleName ?: "unknown")),
                    )
                }
                Result.failure(mapped)
            },
        )

    private companion object {
        const val ACTIVE_RIDES = "activeRides"
        const val LOCATIONS = "locations"
    }
}
