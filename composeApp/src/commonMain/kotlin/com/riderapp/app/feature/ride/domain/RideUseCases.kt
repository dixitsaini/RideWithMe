package com.riderapp.app.feature.ride.domain

import com.riderapp.app.core.common.Data
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.auth.domain.AuthRepository
import com.riderapp.app.feature.auth.domain.AuthState
import kotlinx.coroutines.flow.StateFlow

/**
 * Validates a group id before any ride operation touches storage: trimmed,
 * non-empty, at most [RIDE_GROUP_ID_MAX_LENGTH] characters, and free of
 * path separators (Firestore document ids never contain '/'). This is a
 * friendly pre-check only — the storage rules are the authority.
 */
class ValidateGroupIdUseCase {
    operator fun invoke(groupId: String): Boolean {
        val trimmed = groupId.trim()
        return trimmed.isNotEmpty() &&
            trimmed.length <= RIDE_GROUP_ID_MAX_LENGTH &&
            !trimmed.contains('/')
    }
}

/**
 * Active-ride lifecycle use cases (brick 6): input validation, the
 * signed-in-user gate, and privacy-safe logging. Authoritative enforcement
 * stays in the storage rules; nothing here may claim success the storage
 * layer did not confirm. Domain logic never depends on Firebase, Firestore,
 * or platform UI classes.
 */
class RideUseCases(
    private val authRepository: AuthRepository,
    private val rideRepository: RideRepository,
    private val validateGroupId: ValidateGroupIdUseCase = ValidateGroupIdUseCase(),
    private val logger: AppLogger,
) {
    /** Reactive auth state so screens can gate on signed-in/out without polling. */
    val authState: StateFlow<AuthState> = authRepository.authState

    /**
     * The group's current active ride, or null when there is none.
     * Opening this read never starts a ride (D-007).
     */
    suspend fun getActiveRide(groupId: String): Result<Data<ActiveRide?>> {
        if (!validateGroupId(groupId)) {
            logger.warn("Active-ride lookup rejected: invalid group id", mapOf("groupIdLength" to groupId.trim().length.toString()))
            return Result.failure(RideError.InvalidGroupId(debugDetails = "groupId length ${groupId.trim().length}"))
        }
        val uid = currentUid() ?: return notAuthenticated("getActiveRide")
        val result = rideRepository.getActiveRide(groupId)
        logOutcome("Active ride loaded", "Loading active ride failed", uid, result, groupId)
        return result
    }

    /**
     * Starts the group's ride as an explicit user action, with the
     * authenticated user as the initiator. A retry that finds an existing
     * ride returns it with [RideStartResult.created] = false — the UI must
     * say the ride was already running, never claim a second start.
     */
    suspend fun startRide(groupId: String): Result<RideStartResult> {
        if (!validateGroupId(groupId)) {
            logger.warn("Ride start rejected: invalid group id", mapOf("groupIdLength" to groupId.trim().length.toString()))
            return Result.failure(RideError.InvalidGroupId(debugDetails = "groupId length ${groupId.trim().length}"))
        }
        val uid = currentUid() ?: return notAuthenticated("startRide")
        val displayName = authRepository.getCurrentUser()?.displayName
        val result = rideRepository.startRide(groupId, uid, displayName)
        logOutcome("Ride start resolved", "Ride start failed", uid, result, groupId)
        return result
    }

    /**
     * Ends the group's active ride (any current member may — the initiator
     * may have left the group). Returns the ended ride, or null when it had
     * already ended; the screen must not claim a success storage did not
     * confirm.
     */
    suspend fun endRide(groupId: String): Result<ActiveRide?> {
        if (!validateGroupId(groupId)) {
            logger.warn("Ride end rejected: invalid group id", mapOf("groupIdLength" to groupId.trim().length.toString()))
            return Result.failure(RideError.InvalidGroupId(debugDetails = "groupId length ${groupId.trim().length}"))
        }
        val uid = currentUid() ?: return notAuthenticated("endRide")
        val result = rideRepository.endRide(groupId)
        logOutcome("Ride end resolved", "Ride end failed", uid, result, groupId)
        return result
    }

    private fun currentUid(): String? = authRepository.getCurrentUser()?.uid

    private fun notAuthenticated(operation: String): Result<Nothing> {
        logger.warn("Ride operation rejected: no signed-in user", mapOf("operation" to operation))
        return Result.failure(RideError.NotAuthenticated(debugDetails = "$operation requires a signed-in user"))
    }

    private fun <T> logOutcome(
        successMessage: String,
        failureMessage: String,
        uid: String,
        result: Result<T>,
        groupId: String? = null,
    ) {
        if (result.isSuccess) {
            val params =
                buildMap {
                    put("uid", uid)
                    if (groupId != null) put("groupId", groupId)
                }
            logger.info(successMessage, params)
            return
        }
        val params =
            buildMap {
                put("uid", uid)
                put("error", errorDetail(result.exceptionOrNull()))
                if (groupId != null) put("groupId", groupId)
            }
        logger.warn(failureMessage, params)
    }

    /** Log-safe failure description: class/user-message only, never the raw payload. */
    private fun errorDetail(error: Throwable?): String =
        when (error) {
            null -> "none"
            is RideError -> error.toString()
            else -> error::class.simpleName ?: "unknown"
        }
}
