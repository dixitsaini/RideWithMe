package com.riderapp.app.feature.ride.data

import com.google.firebase.firestore.FirebaseFirestore
import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.common.Data
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.ride.domain.ActiveRide
import com.riderapp.app.feature.ride.domain.RideError
import com.riderapp.app.feature.ride.domain.RideRepository
import com.riderapp.app.feature.ride.domain.RideStartResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.datetime.Instant

/**
 * Firestore-backed [RideRepository] (brick 6). Isolated in androidMain —
 * no Firebase types leak into commonMain.
 *
 * Reads may be served from the offline cache; the resulting [Data.fromCache]
 * flag is propagated so the UI can label stale data honestly. Writes complete
 * only when Firestore acknowledges them.
 *
 * Start and end run inside [FirebaseFirestore.runTransaction] so the client
 * re-reads authoritative state immediately before writing: a retry after an
 * uncertain network response resolves against the real document, never a
 * guess. The security rules independently prevent overwrites (update is
 * always denied) and unauthorized creation/deletion — the transaction is a
 * concurrency mechanism, not the authorization boundary (ADR-013).
 */
internal class FirebaseRideRepository(
    private val firestore: FirebaseFirestore,
    private val clock: AppClock,
    private val logger: AppLogger,
) : RideRepository {
    override suspend fun getActiveRide(groupId: String): Result<Data<ActiveRide?>> =
        runCatching {
            val snap =
                firestore
                    .collection(ACTIVE_RIDES)
                    .document(groupId)
                    .get()
                    .await()
            val ride =
                if (snap.exists()) {
                    RideFirestoreMaps.rideFromMap(snap.id, snap.data ?: emptyMap())
                } else {
                    null
                }
            Data(ride, snap.metadata.isFromCache)
        }.mapFailure()

    override suspend fun startRide(
        groupId: String,
        uid: String,
        startedByName: String?,
    ): Result<RideStartResult> =
        runCatching {
            val rideRef = firestore.collection(ACTIVE_RIDES).document(groupId)
            val outcome =
                firestore
                    .runTransaction { tx ->
                        val snap = tx.get(rideRef)
                        if (snap.exists()) {
                            // Idempotent retry: an active ride already exists —
                            // return it, do not create a second one, never
                            // overwrite the starter or timestamp.
                            val existing = RideFirestoreMaps.rideFromMap(snap.id, snap.data ?: emptyMap())
                            return@runTransaction StartOutcome.Existing(existing)
                        }
                        val ride =
                            ActiveRide(
                                groupId = groupId,
                                startedBy = uid,
                                startedByName = startedByName,
                                startedAt = Instant.fromEpochMilliseconds(clock.nowMillis()),
                            )
                        tx.set(rideRef, RideFirestoreMaps.rideToMap(ride))
                        StartOutcome.Created(ride)
                    }.await()
            when (outcome) {
                is StartOutcome.Existing -> {
                    logger.info("Ride start resolved to existing ride", mapOf("groupId" to groupId, "uid" to uid))
                    RideStartResult(ride = outcome.ride, created = false)
                }

                is StartOutcome.Created -> {
                    logger.info("Ride created", mapOf("groupId" to groupId, "uid" to uid))
                    RideStartResult(ride = outcome.ride, created = true)
                }
            }
        }.mapFailure()

    override suspend fun endRide(groupId: String): Result<ActiveRide?> =
        runCatching {
            val rideRef = firestore.collection(ACTIVE_RIDES).document(groupId)
            val outcome =
                firestore
                    .runTransaction { tx ->
                        val snap = tx.get(rideRef)
                        if (!snap.exists()) {
                            // Already ended (or never started): idempotent no-op —
                            // no second destructive operation, no false success.
                            return@runTransaction EndOutcome.AlreadyEnded
                        }
                        val ride = RideFirestoreMaps.rideFromMap(snap.id, snap.data ?: emptyMap())
                        tx.delete(rideRef)
                        EndOutcome.Ended(ride)
                    }.await()
            when (outcome) {
                EndOutcome.AlreadyEnded -> {
                    logger.info("Ride end resolved: no active ride", mapOf("groupId" to groupId))
                    null
                }

                is EndOutcome.Ended -> {
                    logger.info("Ride ended", mapOf("groupId" to groupId))
                    outcome.ride
                }
            }
        }.mapFailure()

    private fun <T> Result<T>.mapFailure(): Result<T> =
        fold(
            onSuccess = { Result.success(it) },
            onFailure = { error ->
                if (error is CancellationException) {
                    throw error
                }
                val mapped =
                    when (error) {
                        is RideError -> error
                        else -> RideFirestoreMaps.mapFirestoreException(error)
                    }
                if (mapped is RideError.Unknown || mapped is RideError.NetworkError) {
                    logger.warn("Ride storage operation failed", mapOf("error" to (mapped::class.simpleName ?: "unknown")))
                }
                Result.failure(mapped)
            },
        )

    private sealed interface StartOutcome {
        data class Existing(
            val ride: ActiveRide,
        ) : StartOutcome

        data class Created(
            val ride: ActiveRide,
        ) : StartOutcome
    }

    private sealed interface EndOutcome {
        data object AlreadyEnded : EndOutcome

        data class Ended(
            val ride: ActiveRide,
        ) : EndOutcome
    }

    private companion object {
        const val ACTIVE_RIDES = "activeRides"
    }
}
