package com.riderapp.app.feature.groups.domain

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.common.Data
import com.riderapp.app.core.logging.NoOpAppLogger
import com.riderapp.app.feature.auth.domain.AuthRepository
import com.riderapp.app.feature.auth.domain.AuthState
import com.riderapp.app.feature.auth.domain.FakeAuthRepository
import com.riderapp.app.feature.auth.domain.User
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Configurable [GroupRepository] fake that records every call. */
class FakeGroupRepository : GroupRepository {
    var createCalls = 0
        private set
    var leaveCalls = 0
        private set
    var lastCreateName: String? = null
        private set
    var lastCreateUid: String? = null
        private set
    var lastLeaveGroupId: String? = null
        private set

    var createResult: Result<RiderGroup> = Result.failure(GroupError.Unknown(debugDetails = "configure createResult"))
    var listResult: Result<Data<List<MyGroup>>> = Result.failure(GroupError.Unknown(debugDetails = "configure listResult"))
    var detailsResult: Result<Data<GroupDetails>> = Result.failure(GroupError.Unknown(debugDetails = "configure detailsResult"))
    var leaveResult: Result<Unit> = Result.failure(GroupError.Unknown(debugDetails = "configure leaveResult"))

    override suspend fun createGroup(
        name: String,
        ownerUid: String,
        ownerDisplayName: String?,
    ): Result<RiderGroup> {
        createCalls++
        lastCreateName = name
        lastCreateUid = ownerUid
        return createResult
    }

    override suspend fun listMyGroups(uid: String): Result<Data<List<MyGroup>>> = listResult

    override suspend fun getGroupDetails(
        groupId: String,
        uid: String,
    ): Result<Data<GroupDetails>> = detailsResult

    override suspend fun leaveGroup(
        groupId: String,
        uid: String,
    ): Result<Unit> {
        leaveCalls++
        lastLeaveGroupId = groupId
        return leaveResult
    }
}

/** Configurable [InvitationRepository] fake that records every call. */
class FakeInvitationRepository : InvitationRepository {
    var findActiveCalls = 0
        private set
    var createCalls = 0
        private set
    var redeemCalls = 0
        private set
    var revokeCalls = 0
        private set
    var lastGetCode: String? = null
        private set
    var lastRedeemCode: String? = null
        private set
    var lastRevokeCode: String? = null
        private set
    var lastCreateGroupId: String? = null
        private set
    var lastCreateExpiresAt: Instant? = null
        private set

    var findActiveResult: Result<Data<GroupInvitation?>> = Result.failure(GroupError.Unknown(debugDetails = "configure findActiveResult"))
    var createResult: Result<GroupInvitation> = Result.failure(GroupError.Unknown(debugDetails = "configure createResult"))
    var getResult: Result<Data<GroupInvitation>> = Result.failure(GroupError.Unknown(debugDetails = "configure getResult"))
    var redeemResult: Result<RiderGroup> = Result.failure(GroupError.Unknown(debugDetails = "configure redeemResult"))
    var revokeResult: Result<Unit> = Result.failure(GroupError.Unknown(debugDetails = "configure revokeResult"))

    override suspend fun createInvitation(
        groupId: String,
        invitedByUid: String,
        invitedByName: String?,
        expiresAt: Instant,
    ): Result<GroupInvitation> {
        createCalls++
        lastCreateGroupId = groupId
        lastCreateExpiresAt = expiresAt
        return createResult
    }

    override suspend fun findActiveInvitation(groupId: String): Result<Data<GroupInvitation?>> {
        findActiveCalls++
        return findActiveResult
    }

    override suspend fun getInvitation(code: String): Result<Data<GroupInvitation>> {
        lastGetCode = code
        return getResult
    }

    override suspend fun redeemInvitation(
        code: String,
        uid: String,
        displayName: String?,
    ): Result<RiderGroup> {
        redeemCalls++
        lastRedeemCode = code
        return redeemResult
    }

    override suspend fun revokeInvitation(code: String): Result<Unit> {
        revokeCalls++
        lastRevokeCode = code
        return revokeResult
    }
}

class GroupUseCasesTest {
    private val t0 = Instant.fromEpochMilliseconds(1_000L)
    private val fixedClock = AppClock { 1_000L }
    private val groupRepo = FakeGroupRepository()
    private val inviteRepo = FakeInvitationRepository()

    private val user =
        User(
            uid = "test-uid",
            email = "test@example.com",
            displayName = "Test User",
            emailVerified = true,
            createdAt = t0,
            updatedAt = t0,
        )

    private fun useCases(authRepository: AuthRepository) =
        GroupUseCases(authRepository, groupRepo, inviteRepo, fixedClock, logger = NoOpAppLogger)

    private val signedIn = useCases(FakeAuthRepository(initialState = AuthState.SignedIn(user), user = user))
    private val signedOut = useCases(FakeAuthRepository(initialState = AuthState.SignedOut, user = null))

    private fun group(id: String = "g1") = RiderGroup(id, "Morning Ride", "test-uid", t0)

    private fun invitation(
        status: InvitationStatus = InvitationStatus.PENDING,
        expiresAt: Instant = Instant.fromEpochMilliseconds(1_000L + GroupPolicy.INVITATION_TTL_MILLIS),
    ) = GroupInvitation(
        code = "0123456789AB",
        groupId = "g1",
        groupName = "Morning Ride",
        invitedByUid = "test-uid",
        invitedByName = "Test User",
        status = status,
        createdAt = t0,
        expiresAt = expiresAt,
        redeemedBy = null,
    )

    // --- createGroup ----------------------------------------------------------

    @Test
    fun `createGroup rejects empty name without touching storage`() =
        runTest {
            val result = signedIn.createGroup("   ")
            assertIs<GroupError.InvalidGroupName>(result.exceptionOrNull())
            assertEquals(0, groupRepo.createCalls)
        }

    @Test
    fun `createGroup rejects name over the storage bound`() =
        runTest {
            val result = signedIn.createGroup("x".repeat(GROUP_NAME_MAX_LENGTH + 1))
            assertIs<GroupError.InvalidGroupName>(result.exceptionOrNull())
            assertEquals(0, groupRepo.createCalls)
        }

    @Test
    fun `createGroup trims the name before storing`() =
        runTest {
            groupRepo.createResult = Result.success(group())
            val result = signedIn.createGroup("  Morning Ride  ")
            assertTrue(result.isSuccess)
            assertEquals("Morning Ride", groupRepo.lastCreateName)
            assertEquals("test-uid", groupRepo.lastCreateUid)
        }

    @Test
    fun `createGroup fails without a signed-in user`() =
        runTest {
            val result = signedOut.createGroup("Morning Ride")
            assertIs<GroupError.NotAuthenticated>(result.exceptionOrNull())
            assertEquals(0, groupRepo.createCalls)
        }

    // --- leaveGroup -----------------------------------------------------------

    @Test
    fun `owner cannot leave`() =
        runTest {
            val result = signedIn.leaveGroup("g1", MembershipRole.OWNER)
            assertIs<GroupError.OwnerCannotLeave>(result.exceptionOrNull())
            assertEquals(0, groupRepo.leaveCalls)
        }

    @Test
    fun `member leave reaches the repository`() =
        runTest {
            groupRepo.leaveResult = Result.success(Unit)
            val result = signedIn.leaveGroup("g1", MembershipRole.MEMBER)
            assertTrue(result.isSuccess)
            assertEquals(1, groupRepo.leaveCalls)
            assertEquals("g1", groupRepo.lastLeaveGroupId)
        }

    @Test
    fun `leaveGroup fails without a signed-in user even with a member role`() =
        runTest {
            val result = signedOut.leaveGroup("g1", MembershipRole.MEMBER)
            assertIs<GroupError.NotAuthenticated>(result.exceptionOrNull())
            assertEquals(0, groupRepo.leaveCalls)
        }

    // --- owner-only invitation gates -------------------------------------------

    @Test
    fun `members cannot show create or revoke invitations`() =
        runTest {
            assertIs<GroupError.NotAuthorized>(signedIn.showInvitation("g1", MembershipRole.MEMBER).exceptionOrNull())
            assertIs<GroupError.NotAuthorized>(signedIn.createInvitation("g1", MembershipRole.MEMBER).exceptionOrNull())
            assertIs<GroupError.NotAuthorized>(signedIn.revokeInvitation("0123456789AB", MembershipRole.MEMBER).exceptionOrNull())
            assertIs<GroupError.NotAuthorized>(signedIn.activeInvitation("g1", MembershipRole.MEMBER).exceptionOrNull())
            assertEquals(0, inviteRepo.createCalls)
            assertEquals(0, inviteRepo.revokeCalls)
            assertEquals(0, inviteRepo.findActiveCalls)
        }

    @Test
    fun `signed-out user cannot mint an invitation even as owner`() =
        runTest {
            val result = signedOut.createInvitation("g1", MembershipRole.OWNER)
            assertIs<GroupError.NotAuthenticated>(result.exceptionOrNull())
            assertEquals(0, inviteRepo.createCalls)
        }

    // --- showInvitation --------------------------------------------------------

    @Test
    fun `showInvitation reuses the active code without minting another`() =
        runTest {
            val active = invitation()
            inviteRepo.findActiveResult = Result.success(Data(active, fromCache = false))
            val result = signedIn.showInvitation("g1", MembershipRole.OWNER)
            assertTrue(result.isSuccess)
            assertEquals("0123456789AB", result.getOrThrow().code)
            assertEquals(1, inviteRepo.findActiveCalls)
            assertEquals(0, inviteRepo.createCalls)
        }

    @Test
    fun `showInvitation mints a fresh code when none is active`() =
        runTest {
            inviteRepo.findActiveResult = Result.success(Data(null, fromCache = false))
            inviteRepo.createResult = Result.success(invitation())
            val result = signedIn.showInvitation("g1", MembershipRole.OWNER)
            assertTrue(result.isSuccess)
            assertEquals(1, inviteRepo.createCalls)
            assertEquals("g1", inviteRepo.lastCreateGroupId)
        }

    @Test
    fun `showInvitation uses the injected clock for the deadline`() =
        runTest {
            inviteRepo.findActiveResult = Result.success(Data(null, fromCache = false))
            inviteRepo.createResult = Result.success(invitation())
            signedIn.showInvitation("g1", MembershipRole.OWNER)
            assertEquals(
                Instant.fromEpochMilliseconds(1_000L + GroupPolicy.INVITATION_TTL_MILLIS),
                inviteRepo.lastCreateExpiresAt,
            )
        }

    @Test
    fun `showInvitation propagates a storage lookup failure instead of minting`() =
        runTest {
            inviteRepo.findActiveResult = Result.failure(GroupError.NotAuthorized(debugDetails = "storage refused"))
            val result = signedIn.showInvitation("g1", MembershipRole.OWNER)
            assertIs<GroupError.NotAuthorized>(result.exceptionOrNull())
            assertEquals(0, inviteRepo.createCalls)
        }

    // --- code validation before any network call --------------------------------

    @Test
    fun `malformed codes are rejected before any read`() =
        runTest {
            assertIs<GroupError.InvalidInvitationCode>(signedIn.previewInvitation("not-a-code").exceptionOrNull())
            assertIs<GroupError.InvalidInvitationCode>(signedIn.redeemInvitation("").exceptionOrNull())
            assertNull(inviteRepo.lastGetCode)
            assertEquals(0, inviteRepo.redeemCalls)
        }

    @Test
    fun `entered codes are normalized before hitting storage`() =
        runTest {
            inviteRepo.getResult = Result.success(Data(invitation(), fromCache = false))
            val result = signedIn.previewInvitation("  0123456789ab ")
            assertTrue(result.isSuccess)
            assertEquals("0123456789AB", inviteRepo.lastGetCode)
        }

    @Test
    fun `redeemed codes are normalized and reported on failure without the code`() =
        runTest {
            inviteRepo.redeemResult = Result.failure(GroupError.InvitationExpired(debugDetails = "past expiresAt"))
            val result = signedIn.redeemInvitation("0123456789ab")
            assertTrue(result.isFailure)
            assertEquals("0123456789AB", inviteRepo.lastRedeemCode)
            // The user-facing message never contains the debug payload.
            val error = result.exceptionOrNull() as GroupError
            assertTrue(!error.toUserMessage().contains(error.debugDetails.orEmpty()))
        }

    @Test
    fun `redeem succeeds and returns the joined group`() =
        runTest {
            inviteRepo.redeemResult = Result.success(group())
            val result = signedIn.redeemInvitation("0123456789ab")
            assertTrue(result.isSuccess)
            assertEquals("g1", result.getOrThrow().id)
            assertEquals(1, inviteRepo.redeemCalls)
        }

    @Test
    fun `signed-out user cannot redeem even with a valid code`() =
        runTest {
            val result = signedOut.redeemInvitation("0123456789AB")
            assertIs<GroupError.NotAuthenticated>(result.exceptionOrNull())
            assertEquals(0, inviteRepo.redeemCalls)
        }

    // --- reads -----------------------------------------------------------------

    @Test
    fun `group reads require a signed-in user`() =
        runTest {
            assertIs<GroupError.NotAuthenticated>(signedOut.listMyGroups().exceptionOrNull())
            assertIs<GroupError.NotAuthenticated>(signedOut.getGroupDetails("g1").exceptionOrNull())
        }

    @Test
    fun `listMyGroups returns the repository payload untouched`() =
        runTest {
            val payload = Data(listOf(MyGroup(group(), MembershipRole.OWNER, 3)), fromCache = true)
            groupRepo.listResult = Result.success(payload)
            val result = signedIn.listMyGroups()
            assertEquals(payload, result.getOrThrow())
        }

    @Test
    fun `repository failures propagate unchanged`() =
        runTest {
            groupRepo.detailsResult = Result.failure(GroupError.GroupNotFound(debugDetails = "missing"))
            val result = signedIn.getGroupDetails("gone")
            assertIs<GroupError.GroupNotFound>(result.exceptionOrNull())
        }

    @Test
    fun `active invitation lookup rejects members before reading`() =
        runTest {
            val result = signedIn.activeInvitation("g1", MembershipRole.MEMBER)
            assertIs<GroupError.NotAuthorized>(result.exceptionOrNull())
            assertEquals(0, inviteRepo.findActiveCalls)
        }

    @Test
    fun `authState comes from the auth repository`() =
        runTest {
            assertEquals(AuthState.SignedIn(user), signedIn.authState.value)
            assertEquals(AuthState.SignedOut, signedOut.authState.value)
        }

    // --- ValidateGroupNameUseCase ---------------------------------------------

    @Test
    fun `name validator accepts the storage bound exactly`() {
        val validate = ValidateGroupNameUseCase()
        assertTrue(validate("x".repeat(GROUP_NAME_MAX_LENGTH)))
        assertTrue(!validate(""))
        assertTrue(!validate("x".repeat(GROUP_NAME_MAX_LENGTH + 1)))
        // Trimming happens first: a name that is only spaces is empty.
        assertTrue(!validate("     "))
    }
}
