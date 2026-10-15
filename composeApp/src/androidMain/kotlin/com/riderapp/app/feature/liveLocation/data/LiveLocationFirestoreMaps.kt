package com.riderapp.app.feature.liveLocation.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import com.riderapp.app.feature.liveLocation.domain.LiveLocationError
import com.riderapp.app.feature.liveLocation.domain.SharedRiderLocation
import com.riderapp.app.feature.location.GeoPoint
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.Instant
import java.io.IOException

/**
 * Explicit map encoding for the brick-7 `activeRides/{groupId}/locations/{uid}`
 * schema (D-042). Deliberately not POJO/POCO mapping — same rationale as
 * [com.riderapp.app.feature.ride.data.RideFirestoreMaps]: only primitives
 * and [Timestamp] values are written, so what the security rules validate
 * is exactly what the SDK sends.
 *
 * Field set (rules-enforced via `keys().hasOnly`):
 * `uid`, `latitude`, `longitude`, `accuracyMeters`, `updatedAt`,
 * `rideStartedAt`. `updatedAt` is written as
 * [com.google.firebase.firestore.FieldValue.serverTimestamp] on publish so
 * the server sets it to `request.time` (rules require exact equality).
 */
internal object LiveLocationFirestoreMaps {
    /**
     * Encoder for a publish, excluding `updatedAt` — the repository writes
     * `updatedAt` as [com.google.firebase.firestore.FieldValue.serverTimestamp]
     * so the server sets it to `request.time` (rules require exact equality).
     * The full on-disk key set is the returned keys plus `updatedAt`.
     */
    fun locationToMap(location: SharedRiderLocation): Map<String, Any?> =
        mapOf(
            "uid" to location.uid,
            "latitude" to location.point.latitude,
            "longitude" to location.point.longitude,
            "accuracyMeters" to location.accuracyMeters.toDouble(),
            "rideStartedAt" to location.rideStartedAtMillis.toTimestamp(),
        )

    /**
     * Decode a location document. The document id is authoritative for the
     * uid (never a stored `uid` field that could disagree with the path —
     * rules already enforce path == data.uid == auth.uid). Missing or
     * wrong-typed required fields throw — corrupted documents surface as an
     * error, never as silently defaulted data.
     */
    fun locationFromMap(
        docId: String,
        data: Map<String, Any?>,
    ): SharedRiderLocation =
        SharedRiderLocation(
            uid = docId,
            point =
                GeoPoint(
                    latitude = requiredDouble(data, "latitude"),
                    longitude = requiredDouble(data, "longitude"),
                ),
            accuracyMeters = requiredDouble(data, "accuracyMeters").toFloat(),
            updatedAtMillis = requiredTimestamp(data, "updatedAt").toEpochMilliseconds(),
            rideStartedAtMillis = requiredTimestamp(data, "rideStartedAt").toEpochMilliseconds(),
        )

    /**
     * Storage failure → [LiveLocationError]. Never copies
     * `Throwable.message` into [LiveLocationError.debugDetails]: Firestore
     * messages embed document paths (D-015/D-037). Only enum/class names
     * are carried over.
     */
    fun mapFirestoreException(e: Throwable): LiveLocationError {
        if (e is CancellationException) {
            throw e
        }
        val firestoreError = e as? FirebaseFirestoreException
        val codeName = firestoreError?.code?.name
        if (firestoreError == null) {
            return when (e) {
                is IOException -> LiveLocationError.NetworkError(debugDetails = e::class.simpleName, cause = e)
                else -> LiveLocationError.Unknown(debugDetails = e::class.simpleName ?: "unknown", cause = e)
            }
        }
        return when (firestoreError.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> LiveLocationError.NotAuthorized(debugDetails = codeName, cause = e)

            FirebaseFirestoreException.Code.UNAUTHENTICATED -> LiveLocationError.NotAuthenticated(debugDetails = codeName, cause = e)

            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
            FirebaseFirestoreException.Code.ABORTED,
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
            -> LiveLocationError.NetworkError(debugDetails = codeName, cause = e)

            else -> LiveLocationError.Unknown(debugDetails = codeName, cause = e)
        }
    }

    // --- internals -------------------------------------------------------------

    private fun Long.toTimestamp(): Timestamp =
        Timestamp(
            this / 1_000,
            ((this % 1_000) * 1_000_000).toInt(),
        )

    private fun requiredDouble(
        data: Map<String, Any?>,
        key: String,
    ): Double =
        (data[key] as? Number)?.toDouble()
            ?: throw IllegalStateException("Missing required numeric field: $key")

    private fun requiredTimestamp(
        data: Map<String, Any?>,
        key: String,
    ): Instant {
        val timestamp = data[key] as? Timestamp ?: throw IllegalStateException("Missing required timestamp field: $key")
        return Instant.fromEpochSeconds(timestamp.seconds, timestamp.nanoseconds)
    }
}
