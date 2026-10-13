package com.riderapp.app.feature.auth.domain

import com.riderapp.app.core.common.AppError
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.core.logging.NoOpAppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Fake AuthRepository for testing AuthUseCases.
 */
class FakeAuthRepository(
    private val initialState: AuthState = AuthState.SignedOut,
    private val shouldSucceed: Boolean = true,
    private val error: AuthError? = null,
    private val user: User? =
        User(
            "test-uid",
            "test@example.com",
            "Test User",
            true,
            kotlinx.datetime.Instant.fromEpochMilliseconds(0),
            kotlinx.datetime.Instant.fromEpochMilliseconds(0),
        ),
) : AuthRepository {
    private val _authState = MutableStateFlow(initialState)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private var currentUser = user
    private var createProfileCalled = false

    override suspend fun register(
        email: String,
        password: String,
        displayName: String?,
    ): Result<User> {
        if (shouldSucceed) {
            _authState.value = AuthState.SignedIn(currentUser!!)
            return Result.success(currentUser!!)
        }
        return Result.failure(error!!)
    }

    override suspend fun signIn(
        email: String,
        password: String,
    ): Result<User> {
        if (shouldSucceed) {
            _authState.value = AuthState.SignedIn(currentUser!!)
            return Result.success(currentUser!!)
        }
        return Result.failure(error!!)
    }

    override suspend fun signOut(): Result<Unit> {
        _authState.value = AuthState.SignedOut
        currentUser = null
        return Result.success(Unit)
    }

    override suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        if (shouldSucceed) return Result.success(Unit)
        return Result.failure(error!!)
    }

    override suspend fun sendEmailVerification(): Result<Unit> {
        if (shouldSucceed) return Result.success(Unit)
        return Result.failure(error!!)
    }

    override suspend fun reloadCurrentUser(): Result<User> {
        if (shouldSucceed) return Result.success(currentUser!!)
        return Result.failure(error!!)
    }

    override fun getCurrentUser(): User? = currentUser

    override suspend fun updateDisplayName(displayName: String): Result<User> {
        if (shouldSucceed) {
            currentUser = currentUser?.copy(displayName = displayName)
            _authState.value = AuthState.SignedIn(currentUser!!)
            return Result.success(currentUser!!)
        }
        return Result.failure(error!!)
    }

    fun getCreateProfileCalled(): Boolean = createProfileCalled
}

/**
 * Fake UserProfileRepository for testing.
 */
class FakeProfileRepository : UserProfileRepository {
    private val profiles = mutableMapOf<String, UserProfile>()

    override suspend fun createProfileIfMissing(
        uid: String,
        displayName: String?,
    ): Result<UserProfile> {
        if (!profiles.containsKey(uid)) {
            val epoch = kotlinx.datetime.Instant.fromEpochMilliseconds(0)
            val profile = UserProfile(uid, displayName, epoch, epoch)
            profiles[uid] = profile
        }
        return Result.success(profiles[uid]!!)
    }

    override suspend fun getProfile(uid: String): Result<UserProfile> =
        profiles[uid]?.let {
            Result.success(it)
        } ?: Result.failure(IllegalStateException("Not found"))

    override suspend fun updateDisplayName(
        uid: String,
        displayName: String,
    ): Result<UserProfile> {
        val epoch = kotlinx.datetime.Instant.fromEpochMilliseconds(0)
        val profile =
            profiles[uid]?.copy(
                displayName = displayName,
                updatedAt = epoch,
            )
        profile?.let { profiles[uid] = it }
        return profile?.let { Result.success(it) } ?: Result.failure(IllegalStateException("Not found"))
    }

    override fun observeProfile(uid: String): StateFlow<UserProfile?> = MutableStateFlow(profiles[uid]).asStateFlow()
}

class AuthUseCasesTest {
    private val logger = NoOpAppLogger
    private val fakeAuthRepo = FakeAuthRepository()
    private val fakeProfileRepo = FakeProfileRepository()
    private val useCases = AuthUseCases(fakeAuthRepo, fakeProfileRepo, logger = logger)

    @Test
    fun `register succeeds with valid inputs`() =
        runTest {
            val result = useCases.register("test@example.com", "password123", "Test User")
            assertTrue(result.isSuccess)
            assertEquals("test-uid", result.getOrNull()?.uid)
            val state = useCases.authState.value
            assertTrue(state is AuthState.SignedIn)
        }

    @Test
    fun `register fails with invalid email`() =
        runTest {
            val result = useCases.register("invalid-email", "password123", "Test User")
            assertFalse(result.isSuccess)
            assertEquals(AuthState.SignedOut, useCases.authState.value)
        }

    @Test
    fun `register fails with weak password`() =
        runTest {
            val result = useCases.register("test@example.com", "123", "Test User")
            assertFalse(result.isSuccess)
            assertEquals(AuthState.SignedOut, useCases.authState.value)
        }

    @Test
    fun `register fails with invalid display name`() =
        runTest {
            val result = useCases.register("test@example.com", "password123", "A".repeat(51))
            assertFalse(result.isSuccess)
        }

    @Test
    fun `signIn succeeds with valid credentials`() =
        runTest {
            val result = useCases.signIn("test@example.com", "password123")
            assertTrue(result.isSuccess)
            val state = useCases.authState.value
            assertTrue(state is AuthState.SignedIn)
        }

    @Test
    fun `signIn fails with invalid email`() =
        runTest {
            val result = useCases.signIn("invalid-email", "password123")
            assertFalse(result.isSuccess)
        }

    @Test
    fun `signIn fails with empty password`() =
        runTest {
            val result = useCases.signIn("test@example.com", "")
            assertFalse(result.isSuccess)
        }

    @Test
    fun `signOut clears auth state`() =
        runTest {
            // First sign in
            useCases.signIn("test@example.com", "password123")
            val stateAfterSignIn = useCases.authState.value
            assertTrue(stateAfterSignIn is AuthState.SignedIn)

            // Then sign out
            val result = useCases.signOut()
            assertTrue(result.isSuccess)
            assertEquals(AuthState.SignedOut, useCases.authState.value)
            assertNull(useCases.getCurrentUser())
        }

    @Test
    fun `sendPasswordResetEmail succeeds with valid email`() =
        runTest {
            val result = useCases.sendPasswordResetEmail("test@example.com")
            assertTrue(result.isSuccess)
        }

    @Test
    fun `sendPasswordResetEmail fails with invalid email`() =
        runTest {
            val result = useCases.sendPasswordResetEmail("invalid-email")
            assertFalse(result.isSuccess)
        }

    @Test
    fun `updateDisplayName succeeds with valid name`() =
        runTest {
            // Sign in first
            useCases.signIn("test@example.com", "password123")
            val result = useCases.updateDisplayName("New Name")
            assertTrue(result.isSuccess)
            assertEquals("New Name", result.getOrNull()?.displayName)
        }

    @Test
    fun `updateDisplayName fails with invalid name`() =
        runTest {
            useCases.signIn("test@example.com", "password123")
            val result = useCases.updateDisplayName("A".repeat(51))
            assertFalse(result.isSuccess)
        }

    @Test
    fun `repository error is mapped to AuthError`() =
        runTest {
            val errorRepo = FakeAuthRepository(shouldSucceed = false, error = AuthError.InvalidCredentials())
            val useCasesWithError = AuthUseCases(errorRepo, fakeProfileRepo, logger = logger)
            val result = useCasesWithError.signIn("test@example.com", "password123")
            assertFalse(result.isSuccess)
            assertTrue(result.exceptionOrNull() is AuthError.InvalidCredentials)
        }
}
