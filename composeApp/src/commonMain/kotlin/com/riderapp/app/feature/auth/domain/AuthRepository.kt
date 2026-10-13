package com.riderapp.app.feature.auth.domain

import kotlinx.coroutines.flow.StateFlow

/**
 * Domain contract for authentication operations.
 * Implementation lives in the data layer (Firebase-backed).
 * No Firebase SDK types in the interface.
 */
interface AuthRepository {
    /**
     * Current authentication state as a StateFlow.
     * Emits [AuthState.Restoring] on startup, then [AuthState.SignedIn] or [AuthState.SignedOut].
     */
    val authState: StateFlow<AuthState>

    /**
     * Creates a new account with email and password.
     * On success, the authState will emit [AuthState.SignedIn].
     * Also creates a minimal user profile in Firestore.
     */
    suspend fun register(
        email: String,
        password: String,
        displayName: String?,
    ): Result<User>

    /**
     * Signs in an existing account with email and password.
     * On success, the authState will emit [AuthState.SignedIn].
     * Ensures a user profile exists in Firestore (idempotent create).
     */
    suspend fun signIn(
        email: String,
        password: String,
    ): Result<User>

    /**
     * Signs out the current user.
     * The authState will emit [AuthState.SignedOut].
     */
    suspend fun signOut(): Result<Unit>

    /**
     * Sends a password reset email to the given address.
     */
    suspend fun sendPasswordResetEmail(email: String): Result<Unit>

    /**
     * Sends an email verification link to the current user.
     * Returns success if the email was sent (or already verified).
     */
    suspend fun sendEmailVerification(): Result<Unit>

    /**
     * Reloads the current user's profile from the auth provider
     * (e.g. to pick up email verification status changes).
     */
    suspend fun reloadCurrentUser(): Result<User>

    /**
     * Returns the currently signed-in user, or null if signed out.
     * Does not trigger a state change; use [authState] for reactive UI.
     */
    fun getCurrentUser(): User?

    /**
     * Updates the current user's display name.
     * Also updates the Firestore profile.
     */
    suspend fun updateDisplayName(displayName: String): Result<User>
}

/**
 * Domain contract for user profile operations (Firestore-backed).
 * Keeps profile data separate from auth state.
 */
interface UserProfileRepository {
    /**
     * Creates a profile for the given UID if it doesn't exist.
     * Idempotent: safe to call after every successful sign-in/register.
     */
    suspend fun createProfileIfMissing(
        uid: String,
        displayName: String?,
    ): Result<UserProfile>

    /**
     * Fetches the profile for the given UID.
     */
    suspend fun getProfile(uid: String): Result<UserProfile>

    /**
     * Updates the profile's display name.
     */
    suspend fun updateDisplayName(
        uid: String,
        displayName: String,
    ): Result<UserProfile>

    /**
     * Observes the profile for the given UID as a StateFlow.
     * Emits null if the profile doesn't exist.
     */
    fun observeProfile(uid: String): StateFlow<UserProfile?>
}
