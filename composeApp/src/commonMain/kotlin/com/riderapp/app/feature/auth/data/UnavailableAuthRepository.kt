package com.riderapp.app.feature.auth.data

import com.riderapp.app.feature.auth.domain.AuthError
import com.riderapp.app.feature.auth.domain.AuthRepository
import com.riderapp.app.feature.auth.domain.AuthState
import com.riderapp.app.feature.auth.domain.User
import com.riderapp.app.feature.auth.domain.UserProfile
import com.riderapp.app.feature.auth.domain.UserProfileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Default reason used when no platform-specific message is supplied (tests).
 * Platform composition roots pass their own message — see the `*UNAVAILABLE_REASON`
 * constants in `InitKoin.desktop.kt` / `InitKoin.ios.kt`.
 */
internal const val AUTH_UNAVAILABLE_REASON =
    "Auth is not available on this platform in this build."

internal const val PROFILE_UNAVAILABLE_REASON =
    "User profiles are not available on this platform in this build."

/**
 * Honest "not implemented on this platform yet" [AuthRepository].
 *
 * Lives in commonMain alongside [com.riderapp.app.feature.location.UnavailableLocationProvider]
 * and [com.riderapp.app.feature.map.UnavailableMapPlatformSupport] so shared tests can
 * bind the contract on every target; the Android composition root binds the real
 * Firebase implementation instead (brick 4).
 */
internal class UnavailableAuthRepository(
    private val reason: String = AUTH_UNAVAILABLE_REASON,
) : AuthRepository {
    private val _authState = MutableStateFlow<AuthState>(AuthState.SignedOut)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    override suspend fun register(
        email: String,
        password: String,
        displayName: String?,
    ): Result<User> = Result.failure(AuthError.ConfigurationError(reason))

    override suspend fun signIn(
        email: String,
        password: String,
    ): Result<User> = Result.failure(AuthError.ConfigurationError(reason))

    override suspend fun signOut(): Result<Unit> {
        _authState.value = AuthState.SignedOut
        return Result.success(Unit)
    }

    override suspend fun sendPasswordResetEmail(email: String): Result<Unit> = Result.failure(AuthError.ConfigurationError(reason))

    override suspend fun sendEmailVerification(): Result<Unit> = Result.failure(AuthError.ConfigurationError(reason))

    override suspend fun reloadCurrentUser(): Result<User> = Result.failure(AuthError.ConfigurationError(reason))

    override fun getCurrentUser(): User? = null

    override suspend fun updateDisplayName(displayName: String): Result<User> = Result.failure(AuthError.ConfigurationError(reason))
}

/**
 * Honest "not implemented on this platform yet" [UserProfileRepository].
 * See [UnavailableAuthRepository] for why this lives in commonMain.
 */
internal class UnavailableUserProfileRepository(
    private val reason: String = PROFILE_UNAVAILABLE_REASON,
) : UserProfileRepository {
    override fun observeProfile(uid: String): StateFlow<UserProfile?> = MutableStateFlow(null).asStateFlow()

    override suspend fun createProfileIfMissing(
        uid: String,
        displayName: String?,
    ): Result<UserProfile> = Result.failure(IllegalStateException(reason))

    override suspend fun getProfile(uid: String): Result<UserProfile> = Result.failure(IllegalStateException(reason))

    override suspend fun updateDisplayName(
        uid: String,
        displayName: String,
    ): Result<UserProfile> = Result.failure(IllegalStateException(reason))
}
