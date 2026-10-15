package com.riderapp.app.feature.ride.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import com.riderapp.app.feature.ride.domain.ActiveRide
import com.riderapp.app.feature.ride.domain.RideError
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.Instant
import java.io.IOException

/**
 * Explicit map encoding for the brick-6 `activeRides/{groupId}` schema
 * (ADR-013). Deliberately not POJO/POCO mapping — same rationale as
 * [com.riderapp.app.feature.groups.data.GroupFirestoreMaps]: only
 * primitives and [Timestamp] values are written, so what the security
 * rules validate is exactly what the SDK sends.
 */
internal object RideFirestoreMaps {
    // --- encoder ---------------------------------------------------------------

    fun rideToMap(ride: ActiveRide): Map<String, Any?> =
        mapOf(
            "groupId" to ride.groupId,
            "startedBy" to ride.startedBy,
            "startedByName" to ride.startedByName,
            "startedAt" to ride.startedAt.toTimestamp(),
        )

    // --- decoder ---------------------------------------------------------------

    /**
     * Decode an active-ride document. The document id is authoritative (never
     * a stored `id` field that could disagree with the path). Missing or
     * wrong-typed required fields throw — corrupted documents surface as an
     * error, never as silently defaulted data.
     */
    fun rideFromMap(
        groupId: String,
        data: Map<String, Any?>,
    ): ActiveRide =
        ActiveRide(
            groupId = groupId,
            startedBy = requiredString(data, "startedBy"),
            startedByName = data["startedByName"] as? String,
            startedAt = requiredTimestamp(data, "startedAt"),
        )

    // --- error mapping ---------------------------------------------------------

    /**
     * Storage failure → [RideError]. Never copies `Throwable.message` into
     * [RideError.debugDetails]: Firestore messages embed document paths
     * (D-015/D-037). Only enum/class names are carried over.
     */
    fun mapFirestoreException(e: Throwable): RideError {
        if (e is CancellationException) {
            throw e
        }
        val firestoreError = e as? FirebaseFirestoreException
        val codeName = firestoreError?.code?.name
        if (firestoreError == null) {
            return when (e) {
                is IOException -> RideError.NetworkError(debugDetails = e::class.simpleName, cause = e)
                else -> RideError.Unknown(debugDetails = e::class.simpleName ?: "unknown", cause = e)
            }
        }
        return when (firestoreError.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> RideError.NotAuthorized(debugDetails = codeName, cause = e)

            FirebaseFirestoreException.Code.UNAUTHENTICATED -> RideError.NotAuthenticated(debugDetails = codeName, cause = e)

            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
            FirebaseFirestoreException.Code.ABORTED,
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
            -> RideError.NetworkError(debugDetails = codeName, cause = e)

            else -> RideError.Unknown(debugDetails = codeName, cause = e)
        }
    }

    // --- internals -------------------------------------------------------------

    private fun Instant.toTimestamp(): Timestamp = Timestamp(epochSeconds, nanosecondsOfSecond)

    private fun requiredString(
        data: Map<String, Any?>,
        key: String,
    ): String = data[key] as? String ?: throw IllegalStateException("Missing required string field: $key")

    private fun requiredTimestamp(
        data: Map<String, Any?>,
        key: String,
    ): Instant {
        val timestamp = data[key] as? Timestamp ?: throw IllegalStateException("Missing required timestamp field: $key")
        return Instant.fromEpochSeconds(timestamp.seconds, timestamp.nanoseconds)
    }
}
