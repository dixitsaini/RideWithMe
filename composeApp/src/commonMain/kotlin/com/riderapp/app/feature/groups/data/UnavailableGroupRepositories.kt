package com.riderapp.app.feature.groups.data

import com.riderapp.app.core.common.Data
import com.riderapp.app.feature.groups.domain.GroupDetails
import com.riderapp.app.feature.groups.domain.GroupError
import com.riderapp.app.feature.groups.domain.GroupInvitation
import com.riderapp.app.feature.groups.domain.GroupRepository
import com.riderapp.app.feature.groups.domain.InvitationRepository
import com.riderapp.app.feature.groups.domain.MyGroup
import com.riderapp.app.feature.groups.domain.RiderGroup
import kotlinx.datetime.Instant

/**
 * Default reasons used when no platform-specific message is supplied (tests).
 * Platform composition roots pass their own message — see the `*UNAVAILABLE_REASON`
 * constants in `InitKoin.desktop.kt` / `InitKoin.ios.kt`.
 */
internal const val GROUP_UNAVAILABLE_REASON =
    "Groups are not available on this platform in this build."

internal const val INVITATION_UNAVAILABLE_REASON =
    "Invitations are not available on this platform in this build."

/**
 * Honest "not implemented on this platform yet" [GroupRepository].
 *
 * Lives in commonMain alongside [com.riderapp.app.feature.location.UnavailableLocationProvider]
 * and [com.riderapp.app.feature.auth.data.UnavailableAuthRepository] so shared tests can
 * bind the contract on every target; the Android composition root binds the real
 * Firestore implementation instead (brick 5).
 */
internal class UnavailableGroupRepository(
    private val reason: String = GROUP_UNAVAILABLE_REASON,
) : GroupRepository {
    override suspend fun createGroup(
        name: String,
        ownerUid: String,
        ownerDisplayName: String?,
    ): Result<RiderGroup> = Result.failure(GroupError.PlatformUnavailable(reason))

    override suspend fun listMyGroups(uid: String): Result<Data<List<MyGroup>>> = Result.failure(GroupError.PlatformUnavailable(reason))

    override suspend fun getGroupDetails(
        groupId: String,
        uid: String,
    ): Result<Data<GroupDetails>> = Result.failure(GroupError.PlatformUnavailable(reason))

    override suspend fun leaveGroup(
        groupId: String,
        uid: String,
    ): Result<Unit> = Result.failure(GroupError.PlatformUnavailable(reason))
}

/**
 * Honest "not implemented on this platform yet" [InvitationRepository].
 * See [UnavailableGroupRepository] for why this lives in commonMain.
 */
internal class UnavailableInvitationRepository(
    private val reason: String = INVITATION_UNAVAILABLE_REASON,
) : InvitationRepository {
    override suspend fun createInvitation(
        groupId: String,
        invitedByUid: String,
        invitedByName: String?,
        expiresAt: Instant,
    ): Result<GroupInvitation> = Result.failure(GroupError.PlatformUnavailable(reason))

    override suspend fun findActiveInvitation(groupId: String): Result<Data<GroupInvitation?>> =
        Result.failure(GroupError.PlatformUnavailable(reason))

    override suspend fun getInvitation(code: String): Result<Data<GroupInvitation>> = Result.failure(GroupError.PlatformUnavailable(reason))

    override suspend fun redeemInvitation(
        code: String,
        uid: String,
        displayName: String?,
    ): Result<RiderGroup> = Result.failure(GroupError.PlatformUnavailable(reason))

    override suspend fun revokeInvitation(code: String): Result<Unit> = Result.failure(GroupError.PlatformUnavailable(reason))
}
