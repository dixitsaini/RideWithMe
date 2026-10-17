package com.riderapp.app.di

import com.riderapp.app.feature.auth.data.UnavailableAuthRepository
import com.riderapp.app.feature.auth.domain.AuthError
import com.riderapp.app.feature.groups.data.UnavailableGroupRepository
import com.riderapp.app.feature.groups.data.UnavailableInvitationRepository
import com.riderapp.app.feature.groups.domain.GroupError
import com.riderapp.app.feature.liveLocation.data.UnavailableLiveLocationRepository
import com.riderapp.app.feature.liveLocation.domain.LiveLocationError
import com.riderapp.app.feature.ride.data.UnavailableRideRepository
import com.riderapp.app.feature.ride.domain.RideError
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Brick 11 regression: Firebase-backed bindings must never crash the
 * composition root (reproduced on the emulator: on a build without Firebase
 * configuration, tapping Groups died with `FirebaseAuth.getInstance()`'s
 * `Default FirebaseApp is not initialized`). An unconfigured process ⇒ the
 * same honest unavailable repositories the other platforms bind, with static
 * payload-free reasons; a configured process must construct the real gateway
 * (and only then).
 */
class AndroidFirebaseBindingTest {
    @Test
    fun `an unconfigured process binds the unavailable auth repository`() =
        runTest {
            val repo =
                assertIs<UnavailableAuthRepository>(
                    firebaseDependent(
                        configured = false,
                        reason = FIREBASE_AUTH_UNAVAILABLE_REASON,
                        unavailable = ::UnavailableAuthRepository,
                    ) { error("Firebase must never be touched without configuration") },
                )
            val failure = repo.signIn(email = "nobody@example.com", password = "not used")
            val error = assertIs<AuthError.ConfigurationError>(failure.exceptionOrNull())
            assertEquals(FIREBASE_AUTH_UNAVAILABLE_REASON, error.debugDetails)
        }

    @Test
    fun `group bindings fail with typed platform-unavailable reasons`() =
        runTest {
            val group =
                assertIs<UnavailableGroupRepository>(
                    firebaseDependent(
                        configured = false,
                        reason = FIREBASE_GROUPS_UNAVAILABLE_REASON,
                        unavailable = ::UnavailableGroupRepository,
                    ) { error("Firebase must never be touched without configuration") },
                )
            val groups = group.listMyGroups(uid = "someone")
            assertEquals(
                FIREBASE_GROUPS_UNAVAILABLE_REASON,
                assertIs<GroupError.PlatformUnavailable>(groups.exceptionOrNull()).reason,
            )

            val invitations =
                assertIs<UnavailableInvitationRepository>(
                    firebaseDependent(
                        configured = false,
                        reason = FIREBASE_INVITATIONS_UNAVAILABLE_REASON,
                        unavailable = ::UnavailableInvitationRepository,
                    ) { error("Firebase must never be touched without configuration") },
                )
            assertEquals(
                FIREBASE_INVITATIONS_UNAVAILABLE_REASON,
                assertIs<GroupError.PlatformUnavailable>(invitations.getInvitation(code = "X").exceptionOrNull()).reason,
            )
        }

    @Test
    fun `ride and live bindings fail with typed platform-unavailable reasons`() =
        runTest {
            val ride =
                assertIs<UnavailableRideRepository>(
                    firebaseDependent(
                        configured = false,
                        reason = FIREBASE_RIDES_UNAVAILABLE_REASON,
                        unavailable = ::UnavailableRideRepository,
                    ) { error("Firebase must never be touched without configuration") },
                )
            assertEquals(
                FIREBASE_RIDES_UNAVAILABLE_REASON,
                assertIs<RideError.PlatformUnavailable>(ride.getActiveRide(groupId = "g").exceptionOrNull()).reason,
            )

            val live =
                assertIs<UnavailableLiveLocationRepository>(
                    firebaseDependent(
                        configured = false,
                        reason = FIREBASE_LIVE_UNAVAILABLE_REASON,
                        unavailable = ::UnavailableLiveLocationRepository,
                    ) { error("Firebase must never be touched without configuration") },
                )
            assertEquals(
                FIREBASE_LIVE_UNAVAILABLE_REASON,
                assertIs<LiveLocationError.PlatformUnavailable>(live.stopSharing(groupId = "g").exceptionOrNull()).reason,
            )
        }

    @Test
    fun `reasons are static and never echo identifiers`() {
        listOf(
            FIREBASE_AUTH_UNAVAILABLE_REASON,
            FIREBASE_PROFILE_UNAVAILABLE_REASON,
            FIREBASE_GROUPS_UNAVAILABLE_REASON,
            FIREBASE_INVITATIONS_UNAVAILABLE_REASON,
            FIREBASE_RIDES_UNAVAILABLE_REASON,
            FIREBASE_LIVE_UNAVAILABLE_REASON,
        ).forEach { reason ->
            assertFalse(
                reason.contains("YOUR_"),
                "the reason must not echo template values",
            )
            assertTrue(reason.contains("google-services.json"), reason)
        }
    }

    @Test
    fun `a configured process runs the real gateway exactly once`() {
        var gatewayRuns = 0
        val result =
            firebaseDependent(
                configured = true,
                reason = FIREBASE_GROUPS_UNAVAILABLE_REASON,
                unavailable = { error("the unavailable branch must never run with configuration") },
            ) {
                gatewayRuns += 1
                "binding"
            }
        assertEquals(1, gatewayRuns)
        assertEquals("binding", result)
    }
}
