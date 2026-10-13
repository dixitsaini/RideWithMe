package com.riderapp.app.feature.auth.domain

import com.riderapp.app.core.common.AppClock
import kotlinx.datetime.Instant

/**
 * Domain-level user identity. Keeps Firebase UID as the canonical identifier
 * for the current Firebase project. No Firebase SDK types leak into domain.
 */
data class User(
    val uid: String,
    val email: String?,
    val displayName: String?,
    val emailVerified: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant,
)

/**
 * Authentication state exposed to UI. No Firebase SDK objects.
 * Mirrors the signed-out / restoring / signed-in / error lifecycle.
 */
sealed interface AuthState {
    /** No authenticated session; user must sign in or register. */
    data object SignedOut : AuthState

    /** Restoring session from persisted Firebase auth state (app startup). */
    data object Restoring : AuthState

    /** Authenticated session with a valid user. */
    data class SignedIn(
        val user: User,
    ) : AuthState

    /** An authentication operation is in flight (sign in, register, reset, etc.). */
    data class Loading(
        val message: String,
    ) : AuthState

    /** Recoverable authentication error with a user-safe message. */
    data class Error(
        val message: String,
    ) : AuthState
}

/**
 * Authentication-specific errors mapped from provider failures.
 * Kept separate from [AppError] to allow auth-specific handling in UI.
 * Extends Exception to work with Kotlin's Result.failure().
 */
sealed class AuthError(
    message: String,
    open val debugDetails: String? = null,
    override val cause: Throwable? = null,
) : Exception(message, cause) {
    /** Invalid email/password or user not found. */
    class InvalidCredentials(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : AuthError("Invalid credentials", debugDetails, cause)

    /** Email already in use for another account. */
    class EmailAlreadyInUse(
        override val debugDetails: String? = null,
    ) : AuthError("Email already in use", debugDetails, null)

    /** Weak password (does not meet Firebase requirements). */
    class WeakPassword(
        override val debugDetails: String? = null,
    ) : AuthError("Weak password", debugDetails, null)

    /** Network unavailable or request timeout. */
    class NetworkError(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : AuthError("Network error", debugDetails, cause)

    /** Too many requests; Firebase throttling. */
    class TooManyRequests(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : AuthError("Too many requests", debugDetails, cause)

    /** Firebase configuration missing or invalid. */
    class ConfigurationError(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : AuthError("Configuration error", debugDetails, cause)

    /** Email not verified (for operations requiring verification). */
    class EmailNotVerified(
        override val debugDetails: String? = null,
    ) : AuthError("Email not verified", debugDetails, null)

    /** User disabled by admin. */
    class UserDisabled(
        override val debugDetails: String? = null,
    ) : AuthError("User disabled", debugDetails, null)

    /** Operation cancelled by user. */
    class Cancelled(
        override val debugDetails: String? = null,
    ) : AuthError("Cancelled", debugDetails, null)

    /** Unknown/unmapped failure. */
    class Unknown(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : AuthError("Unknown error", debugDetails, cause)

    /** Short, safe-to-display message. No sensitive data. */
    fun toUserMessage(): String =
        when (this) {
            is InvalidCredentials -> "Invalid email or password. Please try again."
            is EmailAlreadyInUse -> "An account with this email already exists."
            is WeakPassword -> "Password is too weak. Use at least 6 characters."
            is NetworkError -> "Network error. Check your connection and try again."
            is TooManyRequests -> "Too many attempts. Please try again later."
            is ConfigurationError -> "Authentication is not configured. Contact support."
            is EmailNotVerified -> "Please verify your email address first."
            is UserDisabled -> "This account has been disabled. Contact support."
            is Cancelled -> "The operation was cancelled."
            is Unknown -> "Something went wrong. Please try again."
        }

    override fun toString(): String = "${this::class.simpleName}: ${toUserMessage()}"
}

/**
 * Minimum user profile stored in Firestore.
 * Uses the authenticated Firebase UID as the document ID.
 */
data class UserProfile(
    val uid: String,
    val displayName: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    companion object {
        fun create(
            uid: String,
            displayName: String?,
            clock: AppClock,
        ): UserProfile {
            val now = Instant.fromEpochMilliseconds(clock.nowMillis())
            return UserProfile(
                uid = uid,
                displayName = displayName,
                createdAt = now,
                updatedAt = now,
            )
        }
    }
}
