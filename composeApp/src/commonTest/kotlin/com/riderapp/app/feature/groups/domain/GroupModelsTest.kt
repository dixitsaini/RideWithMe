package com.riderapp.app.feature.groups.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GroupModelsTest {
    private val t0 = Instant.fromEpochMilliseconds(1_000_000)
    private val later = Instant.fromEpochMilliseconds(1_000_000 + 7 * 24 * 60 * 60 * 1000)

    private fun invitation(
        status: InvitationStatus = InvitationStatus.PENDING,
        redeemedBy: String? = null,
        expiresAt: Instant = later,
    ) = GroupInvitation(
        code = "0123456789AB",
        groupId = "group-1",
        groupName = "Morning Ride",
        invitedByUid = "owner-uid",
        invitedByName = "Owner",
        status = status,
        createdAt = t0,
        expiresAt = expiresAt,
        redeemedBy = redeemedBy,
    )

    @Test
    fun `pending invitation before deadline is redeemable and displays pending`() {
        val inv = invitation()
        assertTrue(inv.isRedeemableAt(t0))
        assertFalse(inv.isExpiredAt(t0))
        assertEquals(InvitationDisplayStatus.PENDING, inv.displayStatusAt(t0))
    }

    @Test
    fun `pending invitation past deadline is expired and not redeemable`() {
        val inv = invitation(expiresAt = t0)
        assertFalse(inv.isRedeemableAt(t0))
        assertTrue(inv.isExpiredAt(t0))
        assertEquals(InvitationDisplayStatus.EXPIRED, inv.displayStatusAt(t0))
    }

    @Test
    fun `accepted invitation is never redeemable and displays accepted`() {
        val inv = invitation(status = InvitationStatus.ACCEPTED, redeemedBy = "someone")
        assertFalse(inv.isRedeemableAt(t0))
        assertEquals(InvitationDisplayStatus.ACCEPTED, inv.displayStatusAt(t0))
    }

    @Test
    fun `revoked invitation displays revoked`() {
        val inv = invitation(status = InvitationStatus.REVOKED)
        assertEquals(InvitationDisplayStatus.REVOKED, inv.displayStatusAt(t0))
        assertFalse(inv.isRedeemableAt(t0))
    }

    @Test
    fun `owner role can invite but cannot leave`() {
        assertTrue(MembershipRole.OWNER.canInvite)
        assertFalse(MembershipRole.OWNER.canLeave)
    }

    @Test
    fun `member role cannot invite but can leave`() {
        assertFalse(MembershipRole.MEMBER.canInvite)
        assertTrue(MembershipRole.MEMBER.canLeave)
    }

    @Test
    fun `group details member count derives from member list`() {
        val group = RiderGroup("g1", "Ride", "owner", t0)
        val members =
            listOf(
                GroupMember("g1", "owner", MembershipRole.OWNER, null, t0, null),
                GroupMember("g1", "u2", MembershipRole.MEMBER, "Sam", t0, "0123456789AB"),
            )
        val details = GroupDetails(group, members, MembershipRole.OWNER)
        assertEquals(2, details.memberCount)
    }

    @Test
    fun `every group error maps to a non-empty user message`() {
        val errors: List<GroupError> =
            listOf(
                GroupError.NotAuthenticated(),
                GroupError.InvalidGroupName(),
                GroupError.InvalidInvitationCode(),
                GroupError.GroupNotFound(),
                GroupError.NotAuthorized(),
                GroupError.InvitationNotFound(),
                GroupError.InvitationExpired(),
                GroupError.InvitationAlreadyUsed(),
                GroupError.InvitationRevoked(),
                GroupError.AlreadyMember(),
                GroupError.OwnerCannotLeave(),
                GroupError.NetworkError(),
                GroupError.PlatformUnavailable("Not here"),
                GroupError.Unknown(),
            )
        for (error in errors) {
            assertTrue(error.toUserMessage().isNotBlank(), "${error::class.simpleName} needs a message")
        }
    }

    @Test
    fun `user messages never echo codes or uids`() {
        val messages =
            listOf(
                GroupError.InvitationNotFound().toUserMessage(),
                GroupError.NotAuthorized().toUserMessage(),
            )
        for (message in messages) {
            assertFalse(message.contains("0123456789AB"))
            assertFalse(message.contains("owner-uid"))
        }
    }

    // --- GroupPolicy ----------------------------------------------------------

    @Test
    fun `redemption fails when invitation is missing`() {
        val failure = GroupPolicy.redemptionFailure(null, t0, isAlreadyMember = false)
        assertIs<GroupError.InvitationNotFound>(failure)
    }

    @Test
    fun `redemption fails when caller is already a member`() {
        val failure = GroupPolicy.redemptionFailure(invitation(), t0, isAlreadyMember = true)
        assertIs<GroupError.AlreadyMember>(failure)
    }

    @Test
    fun `redemption fails for accepted invitation`() {
        val failure =
            GroupPolicy.redemptionFailure(
                invitation(status = InvitationStatus.ACCEPTED),
                t0,
                isAlreadyMember = false,
            )
        assertIs<GroupError.InvitationAlreadyUsed>(failure)
    }

    @Test
    fun `redemption fails for revoked invitation`() {
        val failure =
            GroupPolicy.redemptionFailure(
                invitation(status = InvitationStatus.REVOKED),
                t0,
                isAlreadyMember = false,
            )
        assertIs<GroupError.InvitationRevoked>(failure)
    }

    @Test
    fun `redemption fails for expired invitation`() {
        val failure =
            GroupPolicy.redemptionFailure(
                invitation(expiresAt = t0),
                t0,
                isAlreadyMember = false,
            )
        assertIs<GroupError.InvitationExpired>(failure)
    }

    @Test
    fun `redemption succeeds for fresh pending invitation`() {
        assertNull(GroupPolicy.redemptionFailure(invitation(), t0, isAlreadyMember = false))
    }

    @Test
    fun `owner cannot leave but member can`() {
        assertNotNull(GroupPolicy.leaveFailure(MembershipRole.OWNER))
        assertIs<GroupError.OwnerCannotLeave>(GroupPolicy.leaveFailure(MembershipRole.OWNER))
        assertNull(GroupPolicy.leaveFailure(MembershipRole.MEMBER))
    }

    @Test
    fun `only owner may invite`() {
        assertNotNull(GroupPolicy.inviteFailure(MembershipRole.MEMBER))
        assertNull(GroupPolicy.inviteFailure(MembershipRole.OWNER))
    }
}
