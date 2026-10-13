package com.riderapp.app.feature.auth.domain

import com.riderapp.app.core.logging.AppLogger
import kotlinx.coroutines.flow.StateFlow

/**
 * Validates email format using a common regex (RFC 5322 simplified).
 * Requires at least one dot in the domain part.
 */
class ValidateEmailUseCase {
    private val emailRegex =
        Regex(
            """^[a-zA-Z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(?:\.[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)+$""",
        )

    operator fun invoke(email: String): Boolean = emailRegex.matches(email)
}

/**
 * Validates password strength (minimum 6 characters for Firebase).
 */
class ValidatePasswordUseCase {
    operator fun invoke(password: String): Boolean = password.length >= 6
}

/**
 * Validates display name (non-empty, reasonable length).
 */
class ValidateDisplayNameUseCase {
    operator fun invoke(displayName: String?): Boolean = displayName != null && displayName.isNotBlank() && displayName.length <= 50
}

/**
 * Authentication use cases that compose repository operations with validation.
 */
class AuthUseCases(
    private val authRepository: AuthRepository,
    private val profileRepository: UserProfileRepository,
    private val validateEmail: ValidateEmailUseCase = ValidateEmailUseCase(),
    private val validatePassword: ValidatePasswordUseCase = ValidatePasswordUseCase(),
    private val validateDisplayName: ValidateDisplayNameUseCase = ValidateDisplayNameUseCase(),
    private val logger: AppLogger,
) {
    /**
     * Current authentication state.
     */
    val authState: StateFlow<AuthState> = authRepository.authState

    /**
     * Registers a new user with email, password, and optional display name.
     * Validates inputs before calling the repository.
     */
    suspend fun register(
        email: String,
        password: String,
        displayName: String?,
    ): Result<User> {
        if (!validateEmail(email)) {
            logger.warn("Registration failed: invalid email format")
            return Result.failure(AuthError.InvalidCredentials(debugDetails = "Invalid email format: $email"))
        }
        if (!validatePassword(password)) {
            logger.warn("Registration failed: weak password")
            return Result.failure(AuthError.WeakPassword(debugDetails = "Password too short"))
        }
        if (displayName != null && !validateDisplayName(displayName)) {
            logger.warn("Registration failed: invalid display name")
            return Result.failure(AuthError.Unknown(debugDetails = "Invalid display name: $displayName"))
        }

        val result = authRepository.register(email.trim().lowercase(), password, displayName?.trim())
        if (result.isSuccess) {
            logger.info("User registered successfully", mapOf("uid" to result.getOrNull()?.uid))
        } else {
            logger.warn("Registration failed", mapOf("error" to result.exceptionOrNull()?.message))
        }
        return result
    }

    /**
     * Signs in an existing user with email and password.
     */
    suspend fun signIn(
        email: String,
        password: String,
    ): Result<User> {
        if (!validateEmail(email)) {
            logger.warn("Sign in failed: invalid email format")
            return Result.failure(AuthError.InvalidCredentials(debugDetails = "Invalid email format: $email"))
        }
        if (password.isBlank()) {
            logger.warn("Sign in failed: empty password")
            return Result.failure(AuthError.InvalidCredentials(debugDetails = "Empty password"))
        }

        val result = authRepository.signIn(email.trim().lowercase(), password)
        if (result.isSuccess) {
            logger.info("User signed in successfully", mapOf("uid" to result.getOrNull()?.uid))
        } else {
            logger.warn("Sign in failed", mapOf("error" to result.exceptionOrNull()?.message))
        }
        return result
    }

    /**
     * Signs out the current user.
     */
    suspend fun signOut(): Result<Unit> {
        val result = authRepository.signOut()
        if (result.isSuccess) {
            logger.info("User signed out successfully")
        }
        return result
    }

    /**
     * Sends a password reset email.
     */
    suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        if (!validateEmail(email)) {
            logger.warn("Password reset failed: invalid email format")
            return Result.failure(AuthError.InvalidCredentials(debugDetails = "Invalid email format: $email"))
        }

        val result = authRepository.sendPasswordResetEmail(email.trim().lowercase())
        if (result.isSuccess) {
            logger.info("Password reset email sent")
        } else {
            logger.warn("Password reset failed", mapOf("error" to result.exceptionOrNull()?.message))
        }
        return result
    }

    /**
     * Sends an email verification to the current user.
     */
    suspend fun sendEmailVerification(): Result<Unit> = authRepository.sendEmailVerification()

    /**
     * Reloads the current user (e.g. to check email verification status).
     */
    suspend fun reloadCurrentUser(): Result<User> = authRepository.reloadCurrentUser()

    /**
     * Updates the current user's display name.
     */
    suspend fun updateDisplayName(displayName: String): Result<User> {
        if (!validateDisplayName(displayName)) {
            logger.warn("Update display name failed: invalid name")
            return Result.failure(AuthError.Unknown(debugDetails = "Invalid display name: $displayName"))
        }
        return authRepository.updateDisplayName(displayName.trim())
    }

    /**
     * Returns the currently signed-in user without triggering a state change.
     */
    fun getCurrentUser(): User? = authRepository.getCurrentUser()
}

/**
 * Profile use cases for user profile operations.
 */
class ProfileUseCases(
    private val profileRepository: UserProfileRepository,
    private val logger: AppLogger,
) {
    /**
     * Observes the profile for the given UID.
     */
    fun observeProfile(uid: String): StateFlow<UserProfile?> = profileRepository.observeProfile(uid)

    /**
     * Creates a profile if missing (idempotent).
     */
    suspend fun createProfileIfMissing(
        uid: String,
        displayName: String?,
    ): Result<UserProfile> = profileRepository.createProfileIfMissing(uid, displayName)

    /**
     * Fetches the profile for the given UID.
     */
    suspend fun getProfile(uid: String): Result<UserProfile> = profileRepository.getProfile(uid)

    /**
     * Updates the profile's display name.
     */
    suspend fun updateDisplayName(
        uid: String,
        displayName: String,
    ): Result<UserProfile> = profileRepository.updateDisplayName(uid, displayName)
}
