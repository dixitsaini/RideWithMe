package com.riderapp.app.feature.groups.domain

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.common.Data
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.auth.domain.AuthRepository
import com.riderapp.app.feature.auth.domain.AuthState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.Instant

/**
 * Validates a group name: trimmed, non-empty, at most
 * [GROUP_NAME_MAX_LENGTH] characters (the same bound the storage rules enforce).
 */
class ValidateGroupNameUseCase {
    operator fun invoke(name: String): Boolean {
        val trimmed = name.trim()
        return trimmed.isNotEmpty() && trimmed.length <= GROUP_NAME_MAX_LENGTH
    }
}

/**
 * Group, membership, and invitation use cases: input validation, the
 * signed-in-user gate, policy pre-checks ([GroupPolicy]) and privacy-safe
 * logging. Authoritative enforcement stays in the storage rules; nothing here
 * may claim success the storage layer did not confirm.
 */
class GroupUseCases(
    private val authRepository: AuthRepository,
    private val groupRepository: GroupRepository,
    private val invitationRepository: InvitationRepository,
    private val clock: AppClock,
    private val validateGroupName: ValidateGroupNameUseCase = ValidateGroupNameUseCase(),
    private val logger: AppLogger,
) {
    /** Reactive auth state so screens can gate on signed-in/out without polling. */
    val authState: StateFlow<AuthState> = authRepository.authState

    /** Creates a group owned by the signed-in user (group + owner membership, one batch). */
    suspend fun createGroup(name: String): Result<RiderGroup> {
        val trimmed = name.trim()
        if (!validateGroupName(trimmed)) {
            logger.warn("Group creation rejected: invalid name", mapOf("nameLength" to trimmed.length.toString()))
            return Result.failure(GroupError.InvalidGroupName(debugDetails = "name length ${trimmed.length}"))
        }
        val uid = currentUid() ?: return notAuthenticated("createGroup")
        val displayName = authRepository.getCurrentUser()?.displayName
        val result = groupRepository.createGroup(trimmed, uid, displayName)
        logOutcome("Group created", "Group creation failed", uid, result)
        return result
    }

    /** The signed-in user's groups, with roles and derived member counts. */
    suspend fun listMyGroups(): Result<Data<List<MyGroup>>> {
        val uid = currentUid() ?: return notAuthenticated("listMyGroups")
        val result = groupRepository.listMyGroups(uid)
        logOutcome("Groups loaded", "Loading groups failed", uid, result)
        return result
    }

    /** One group's details (members + viewer role) for the details screen. */
    suspend fun getGroupDetails(groupId: String): Result<Data<GroupDetails>> {
        val uid = currentUid() ?: return notAuthenticated("getGroupDetails")
        val result = groupRepository.getGroupDetails(groupId, uid)
        logOutcome("Group details loaded", "Loading group details failed", uid, result, groupId)
        return result
    }

    /**
     * Leaves a group. [role] is the role the screen last observed — a
     * convenience pre-check only; storage rules are the authority.
     */
    suspend fun leaveGroup(
        groupId: String,
        role: MembershipRole,
    ): Result<Unit> {
        GroupPolicy.leaveFailure(role)?.let {
            logger.warn("Leave rejected by policy", mapOf("reason" to it.toString()))
            return Result.failure(it)
        }
        val uid = currentUid() ?: return notAuthenticated("leaveGroup")
        val result = groupRepository.leaveGroup(groupId, uid)
        logOutcome("Left group", "Leaving group failed", uid, result, groupId)
        return result
    }

    /** The group's newest redeemable code, or null when none exists (owner only). */
    suspend fun activeInvitation(
        groupId: String,
        role: MembershipRole,
    ): Result<Data<GroupInvitation?>> {
        GroupPolicy.inviteFailure(role)?.let {
            logger.warn("Invitation lookup rejected by policy", mapOf("reason" to it.toString()))
            return Result.failure(it)
        }
        val uid = currentUid() ?: return notAuthenticated("activeInvitation")
        val result = invitationRepository.findActiveInvitation(groupId)
        logOutcome("Active invitation loaded", "Loading active invitation failed", uid, result, groupId)
        return result
    }

    /** Mints a fresh single-use code for a group the caller owns. */
    suspend fun createInvitation(
        groupId: String,
        role: MembershipRole,
    ): Result<GroupInvitation> {
        GroupPolicy.inviteFailure(role)?.let {
            logger.warn("Invitation creation rejected by policy", mapOf("reason" to it.toString()))
            return Result.failure(it)
        }
        val uid = currentUid() ?: return notAuthenticated("createInvitation")
        val expiresAt = Instant.fromEpochMilliseconds(clock.nowMillis() + GroupPolicy.INVITATION_TTL_MILLIS)
        val result = invitationRepository.createInvitation(groupId, uid, authRepository.getCurrentUser()?.displayName, expiresAt)
        // The code itself is a credential and is never logged.
        logOutcome("Invitation created", "Invitation creation failed", uid, result, groupId)
        return result
    }

    /** Reads one invitation for the preview step. Validates the entered code first. */
    suspend fun previewInvitation(rawCode: String): Result<Data<GroupInvitation>> {
        val code = normalizedCode(rawCode).getOrElse { return Result.failure(it) }
        val uid = currentUid() ?: return notAuthenticated("previewInvitation")
        val result = invitationRepository.getInvitation(code)
        logOutcome("Invitation previewed", "Invitation preview failed", uid, result)
        return result
    }

    /** Redeems a code: marks it spent and creates the caller's membership atomically. */
    suspend fun redeemInvitation(rawCode: String): Result<RiderGroup> {
        val code = normalizedCode(rawCode).getOrElse { return Result.failure(it) }
        val uid = currentUid() ?: return notAuthenticated("redeemInvitation")
        val displayName = authRepository.getCurrentUser()?.displayName
        val result = invitationRepository.redeemInvitation(code, uid, displayName)
        logOutcome("Invitation redeemed", "Invitation redemption failed", uid, result)
        return result
    }

    /**
     * Returns a redeemable code for the group (owner only): reuses the newest
     * still-valid pending code, or mints a fresh one when none is active.
     */
    suspend fun showInvitation(
        groupId: String,
        role: MembershipRole,
    ): Result<GroupInvitation> {
        GroupPolicy.inviteFailure(role)?.let {
            logger.warn("Show invitation rejected by policy", mapOf("reason" to it.toString()))
            return Result.failure(it)
        }
        val uid = currentUid() ?: return notAuthenticated("showInvitation")
        val active = invitationRepository.findActiveInvitation(groupId)
        val existing = active.getOrNull()?.value
        if (existing != null && existing.isRedeemableAt(now())) {
            logger.info("Active invitation reused", mapOf("uid" to uid, "groupId" to groupId))
            return active.map { existing }
        }
        if (active.isFailure) {
            // Storage refused the lookup (e.g. not the owner): creating a code would fail too.
            val error = active.exceptionOrNull() ?: GroupError.Unknown(debugDetails = "findActiveInvitation failed without an exception")
            logger.warn("Active invitation lookup failed", mapOf("error" to errorDetail(error)))
            return Result.failure(error)
        }
        val expiresAt = Instant.fromEpochMilliseconds(clock.nowMillis() + GroupPolicy.INVITATION_TTL_MILLIS)
        val created = invitationRepository.createInvitation(groupId, uid, authRepository.getCurrentUser()?.displayName, expiresAt)
        // The code itself is a credential and is never logged.
        logOutcome("Invitation created", "Invitation creation failed", uid, created, groupId)
        return created
    }

    /** Cancels a pending code (owner only; storage rules re-check). */
    suspend fun revokeInvitation(
        code: String,
        role: MembershipRole,
    ): Result<Unit> {
        GroupPolicy.inviteFailure(role)?.let {
            logger.warn("Revocation rejected by policy", mapOf("reason" to it.toString()))
            return Result.failure(it)
        }
        val uid = currentUid() ?: return notAuthenticated("revokeInvitation")
        val result = invitationRepository.revokeInvitation(code)
        logOutcome("Invitation revoked", "Invitation revocation failed", uid, result)
        return result
    }

    private fun currentUid(): String? = authRepository.getCurrentUser()?.uid

    private fun now(): Instant = Instant.fromEpochMilliseconds(clock.nowMillis())

    private fun notAuthenticated(operation: String): Result<Nothing> {
        logger.warn("Group operation rejected: no signed-in user", mapOf("operation" to operation))
        return Result.failure(GroupError.NotAuthenticated(debugDetails = "$operation requires a signed-in user"))
    }

    private fun normalizedCode(raw: String): Result<String> {
        val code = InvitationCodes.normalize(raw)
        if (!InvitationCodes.isValid(code)) {
            // Never log the entered value — only its (useless) length.
            logger.warn("Invitation rejected: malformed code", mapOf("codeLength" to code.length.toString()))
            return Result.failure(GroupError.InvalidInvitationCode(debugDetails = "code length ${code.length}"))
        }
        return Result.success(code)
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
            is GroupError -> error.toString()
            else -> error::class.simpleName ?: "unknown"
        }
}
