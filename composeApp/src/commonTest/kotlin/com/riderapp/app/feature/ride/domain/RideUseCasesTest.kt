package com.riderapp.app.feature.ride.domain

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
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Configurable [RideRepository] fake that records every call. */
class FakeRideRepository : RideRepository {
    var getActiveCalls = 0
        private set
    var startCalls = 0
        private set
    var endCalls = 0
        private set
    var lastGetGroupId: String? = null
        private set
    var lastStartGroupId: String? = null
        private set
    var lastStartUid: String? = null
        private set
    var lastStartName: String? = null
        private set
    var lastNameWasSet: Boolean = false
        private set
    var lastEndGroupId: String? = null
        private set

    var getActiveResult: Result<Data<ActiveRide?>> = Result.failure(RideError.Unknown(debugDetails = "configure getActiveResult"))
    var startResult: Result<RideStartResult> = Result.failure(RideError.Unknown(debugDetails = "configure startResult"))
    var endResult: Result<ActiveRide?> = Result.failure(RideError.Unknown(debugDetails = "configure endResult"))

    override suspend fun getActiveRide(groupId: String): Result<Data<ActiveRide?>> {
        getActiveCalls++
        lastGetGroupId = groupId
        return getActiveResult
    }

    override suspend fun startRide(
        groupId: String,
        uid: String,
        startedByName: String?,
    ): Result<RideStartResult> {
        startCalls++
        lastStartGroupId = groupId
        lastStartUid = uid
        lastStartName = startedByName
        lastNameWasSet = true
        return startResult
    }

    override suspend fun endRide(groupId: String): Result<ActiveRide?> {
        endCalls++
        lastEndGroupId = groupId
        return endResult
    }
}

class RideUseCasesTest {
    private val t0 = Instant.fromEpochMilliseconds(1_000L)
    private val ride = ActiveRide(groupId = "g1", startedBy = "test-uid", startedByName = "Test User", startedAt = t0)
    private val rideRepo = FakeRideRepository()

    private val user =
        User(
            uid = "test-uid",
            email = "test@example.com",
            displayName = "Test User",
            emailVerified = true,
            createdAt = t0,
            updatedAt = t0,
        )
    private val userWithoutName = user.copy(displayName = null)

    private fun useCases(authRepository: AuthRepository) = RideUseCases(authRepository, rideRepo, logger = NoOpAppLogger)

    private val signedIn = useCases(FakeAuthRepository(initialState = AuthState.SignedIn(user), user = user))
    private val signedOut = useCases(FakeAuthRepository(initialState = AuthState.SignedOut, user = null))
    private val signedInNoName = useCases(FakeAuthRepository(initialState = AuthState.SignedIn(userWithoutName), user = userWithoutName))

    // --- groupId validation (before any storage call) --------------------------

    @Test
    fun `blank groupId is rejected before touching storage`() =
        runTest {
            assertIs<RideError.InvalidGroupId>(signedIn.getActiveRide("   ").exceptionOrNull())
            assertIs<RideError.InvalidGroupId>(signedIn.startRide("").exceptionOrNull())
            assertIs<RideError.InvalidGroupId>(signedIn.endRide("   ").exceptionOrNull())
            assertEquals(0, rideRepo.getActiveCalls)
            assertEquals(0, rideRepo.startCalls)
            assertEquals(0, rideRepo.endCalls)
        }

    @Test
    fun `groupId over the bound is rejected`() =
        runTest {
            val long = "g".repeat(RIDE_GROUP_ID_MAX_LENGTH + 1)
            assertIs<RideError.InvalidGroupId>(signedIn.getActiveRide(long).exceptionOrNull())
            assertEquals(0, rideRepo.getActiveCalls)
        }

    @Test
    fun `groupId with a path separator is rejected`() =
        runTest {
            assertIs<RideError.InvalidGroupId>(signedIn.getActiveRide("g1/../../users").exceptionOrNull())
            assertIs<RideError.InvalidGroupId>(signedIn.startRide("a/b").exceptionOrNull())
            assertEquals(0, rideRepo.getActiveCalls)
            assertEquals(0, rideRepo.startCalls)
        }

    @Test
    fun `groupId is trimmed before storage only when valid`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(null, fromCache = false))
            val result = signedIn.getActiveRide("  g1  ")
            assertTrue(result.isSuccess)
            // The repository receives the raw argument (storage ids are exact);
            // validation trims only for the pre-check.
            assertEquals("  g1  ", rideRepo.lastGetGroupId)
        }

    // --- authentication gates --------------------------------------------------

    @Test
    fun `every operation fails signed-out without touching storage`() =
        runTest {
            assertIs<RideError.NotAuthenticated>(signedOut.getActiveRide("g1").exceptionOrNull())
            assertIs<RideError.NotAuthenticated>(signedOut.startRide("g1").exceptionOrNull())
            assertIs<RideError.NotAuthenticated>(signedOut.endRide("g1").exceptionOrNull())
            assertEquals(0, rideRepo.getActiveCalls)
            assertEquals(0, rideRepo.startCalls)
            assertEquals(0, rideRepo.endCalls)
        }

    // --- getActiveRide ---------------------------------------------------------

    @Test
    fun `no active ride resolves as null data, not an error`() =
        runTest {
            rideRepo.getActiveResult = Result.success(Data(null, fromCache = false))
            val result = signedIn.getActiveRide("g1")
            assertTrue(result.isSuccess)
            assertNull(result.getOrThrow().value)
            assertEquals(1, rideRepo.getActiveCalls)
        }

    @Test
    fun `restored active ride preserves cache metadata and value`() =
        runTest {
            val payload = Data(ride, fromCache = true)
            rideRepo.getActiveResult = Result.success(payload)
            val result = signedIn.getActiveRide("g1")
            assertEquals(payload, result.getOrThrow())
            assertEquals(ride, result.getOrThrow().value)
            assertTrue(result.getOrThrow().fromCache)
        }

    // --- startRide -------------------------------------------------------------

    @Test
    fun `new start reports created=true with the authenticated identity`() =
        runTest {
            rideRepo.startResult = Result.success(RideStartResult(ride, created = true))
            val result = signedIn.startRide("g1")
            assertTrue(result.isSuccess)
            assertTrue(result.getOrThrow().created)
            assertEquals("test-uid", rideRepo.lastStartUid)
            assertEquals("Test User", rideRepo.lastStartName)
            assertEquals("g1", rideRepo.lastStartGroupId)
        }

    @Test
    fun `idempotent retry reports created=false with the existing ride`() =
        runTest {
            rideRepo.startResult = Result.success(RideStartResult(ride, created = false))
            val result = signedIn.startRide("g1")
            assertTrue(result.isSuccess)
            assertFalse(result.getOrThrow().created)
            assertEquals(ride, result.getOrThrow().ride)
        }

    @Test
    fun `display name is never fabricated when the profile has none`() =
        runTest {
            rideRepo.startResult = Result.success(RideStartResult(ride.copy(startedByName = null), created = true))
            val result = signedInNoName.startRide("g1")
            assertTrue(result.isSuccess)
            assertTrue(rideRepo.lastNameWasSet)
            assertNull(rideRepo.lastStartName)
        }

    @Test
    fun `start failure propagates unchanged`() =
        runTest {
            rideRepo.startResult = Result.failure(RideError.NotAuthorized(debugDetails = "PERMISSION_DENIED"))
            val result = signedIn.startRide("g1")
            assertIs<RideError.NotAuthorized>(result.exceptionOrNull())
        }

    // --- endRide ---------------------------------------------------------------

    @Test
    fun `explicit end returns the ended ride`() =
        runTest {
            rideRepo.endResult = Result.success(ride)
            val result = signedIn.endRide("g1")
            assertTrue(result.isSuccess)
            assertEquals(ride, result.getOrThrow())
            assertEquals("g1", rideRepo.lastEndGroupId)
        }

    @Test
    fun `already-ended resolves as null without a false success ride`() =
        runTest {
            rideRepo.endResult = Result.success(null)
            val result = signedIn.endRide("g1")
            assertTrue(result.isSuccess)
            assertNull(result.getOrThrow())
        }

    @Test
    fun `end permission failure propagates unchanged`() =
        runTest {
            rideRepo.endResult = Result.failure(RideError.NotAuthorized(debugDetails = "PERMISSION_DENIED"))
            val result = signedIn.endRide("g1")
            assertIs<RideError.NotAuthorized>(result.exceptionOrNull())
        }

    // --- auth state and error safety -------------------------------------------

    @Test
    fun `authState comes from the auth repository`() {
        assertEquals(AuthState.SignedIn(user), signedIn.authState.value)
        assertEquals(AuthState.SignedOut, signedOut.authState.value)
    }

    @Test
    fun `repository failure user message never carries debugDetails`() =
        runTest {
            rideRepo.getActiveResult = Result.failure(RideError.NotAuthorized(debugDetails = "PERMISSION_DENIED"))
            val error = signedIn.getActiveRide("g1").exceptionOrNull() as RideError
            assertTrue(!error.toUserMessage().contains("PERMISSION_DENIED"))
            assertTrue(!error.toString().contains("PERMISSION_DENIED"))
        }

    // --- ValidateGroupIdUseCase -----------------------------------------------

    @Test
    fun `groupId validator accepts real Firestore-style ids`() {
        val validate = ValidateGroupIdUseCase()
        assertTrue(validate("g1"))
        assertTrue(validate("AbC123_-xYz")) // Firestore auto-id alphabet
        assertTrue(validate("x".repeat(RIDE_GROUP_ID_MAX_LENGTH)))
        assertTrue(!validate(""))
        assertTrue(!validate("     "))
        assertTrue(!validate("x".repeat(RIDE_GROUP_ID_MAX_LENGTH + 1)))
        assertTrue(!validate("a/b"))
    }
}
