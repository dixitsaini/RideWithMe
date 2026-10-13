package com.riderapp.app.feature.auth.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.auth.domain.AuthError
import com.riderapp.app.feature.auth.domain.AuthRepository
import com.riderapp.app.feature.auth.domain.AuthState
import com.riderapp.app.feature.auth.domain.User
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.datetime.Instant

/**
 * Firebase-backed implementation of [AuthRepository].
 * Isolated in androidMain — never leaks Firebase SDK types to commonMain.
 */
internal class FirebaseAuthRepository(
    private val firebaseAuth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val clock: AppClock,
    private val logger: AppLogger,
) : AuthRepository {
    private val _authState = MutableStateFlow<AuthState>(AuthState.Restoring)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val authStateListener = Channel<com.google.firebase.auth.FirebaseUser?>(Channel.UNLIMITED)

    init {
        // Attach the Firebase auth state listener
        firebaseAuth.addAuthStateListener { auth ->
            val user = auth.currentUser
            authStateListener.trySend(user)
        }
        // Process auth state changes
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            for (firebaseUser in authStateListener) {
                mapFirebaseUserToState(firebaseUser)
            }
        }
    }

    private fun mapFirebaseUserToState(firebaseUser: com.google.firebase.auth.FirebaseUser?) {
        if (firebaseUser == null) {
            _authState.value = AuthState.SignedOut
            return
        }
        val user = toDomainUser(firebaseUser)
        _authState.value = AuthState.SignedIn(user)
        // Ensure profile exists in Firestore (idempotent) — fire and forget from non-suspend context
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            ensureProfileExists(user)
        }
    }

    private suspend fun ensureProfileExists(user: User) {
        try {
            val docRef = firestore.collection("users").document(user.uid)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val profile =
                    com.riderapp.app.feature.auth.domain.UserProfile.create(
                        uid = user.uid,
                        displayName = user.displayName,
                        clock = clock,
                    )
                docRef.set(profile).await()
                logger.info("Created user profile", mapOf("uid" to user.uid))
            }
        } catch (e: Exception) {
            // Log but don't fail auth — profile creation is best-effort
            logger.warn("Failed to create/verify user profile", mapOf("uid" to user.uid), e)
        }
    }

    private fun toDomainUser(firebaseUser: com.google.firebase.auth.FirebaseUser): User =
        User(
            uid = firebaseUser.uid,
            email = firebaseUser.email,
            displayName = firebaseUser.displayName,
            emailVerified = firebaseUser.isEmailVerified,
            createdAt = Instant.fromEpochMilliseconds(firebaseUser.metadata?.creationTimestamp ?: 0L),
            updatedAt = Instant.fromEpochMilliseconds(firebaseUser.metadata?.lastSignInTimestamp ?: 0L),
        )

    override suspend fun register(
        email: String,
        password: String,
        displayName: String?,
    ): Result<User> {
        _authState.value = AuthState.Loading("Creating account…")
        return try {
            val result = firebaseAuth.createUserWithEmailAndPassword(email, password).await()
            val firebaseUser = result.user!!
            if (displayName != null && displayName.isNotBlank()) {
                val profileRequest =
                    UserProfileChangeRequest
                        .Builder()
                        .setDisplayName(displayName)
                        .build()
                firebaseUser.updateProfile(profileRequest).await()
            }
            val user = toDomainUser(firebaseUser)
            Result.success(user)
        } catch (e: Exception) {
            _authState.value = AuthState.SignedOut
            Result.failure(mapAuthException(e))
        }
    }

    override suspend fun signIn(
        email: String,
        password: String,
    ): Result<User> {
        _authState.value = AuthState.Loading("Signing in…")
        return try {
            val result = firebaseAuth.signInWithEmailAndPassword(email, password).await()
            val firebaseUser = result.user!!
            val user = toDomainUser(firebaseUser)
            Result.success(user)
        } catch (e: Exception) {
            _authState.value = AuthState.SignedOut
            Result.failure(mapAuthException(e))
        }
    }

    override suspend fun signOut(): Result<Unit> {
        _authState.value = AuthState.Loading("Signing out…")
        return try {
            firebaseAuth.signOut()
            _authState.value = AuthState.SignedOut
            Result.success(Unit)
        } catch (e: Exception) {
            _authState.value = AuthState.Error(mapAuthException(e).toUserMessage())
            Result.failure(mapAuthException(e))
        }
    }

    override suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        _authState.value = AuthState.Loading("Sending reset email…")
        return try {
            firebaseAuth.sendPasswordResetEmail(email).await()
            _authState.value = AuthState.SignedOut
            Result.success(Unit)
        } catch (e: Exception) {
            _authState.value = AuthState.Error(mapAuthException(e).toUserMessage())
            Result.failure(mapAuthException(e))
        }
    }

    override suspend fun sendEmailVerification(): Result<Unit> {
        val user = firebaseAuth.currentUser ?: return Result.failure(AuthError.ConfigurationError("No signed-in user"))
        return try {
            user.sendEmailVerification().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(mapAuthException(e))
        }
    }

    override suspend fun reloadCurrentUser(): Result<User> {
        val user = firebaseAuth.currentUser ?: return Result.failure(AuthError.ConfigurationError("No signed-in user"))
        return try {
            user.reload().await()
            Result.success(toDomainUser(user))
        } catch (e: Exception) {
            Result.failure(mapAuthException(e))
        }
    }

    override fun getCurrentUser(): User? = firebaseAuth.currentUser?.let { toDomainUser(it) }

    override suspend fun updateDisplayName(displayName: String): Result<User> {
        val user = firebaseAuth.currentUser ?: return Result.failure(AuthError.ConfigurationError("No signed-in user"))
        return try {
            val profileRequest =
                UserProfileChangeRequest
                    .Builder()
                    .setDisplayName(displayName)
                    .build()
            user.updateProfile(profileRequest).await()
            val updatedUser = toDomainUser(user)
            // Also update Firestore profile
            val profileRef = firestore.collection("users").document(user.uid)
            profileRef.update("displayName", displayName, "updatedAt", clock.nowMillis()).await()
            Result.success(updatedUser)
        } catch (e: Exception) {
            Result.failure(mapAuthException(e))
        }
    }

    private fun mapAuthException(e: Exception): AuthError =
        when (e) {
            is FirebaseAuthUserCollisionException -> {
                AuthError.EmailAlreadyInUse(e.message)
            }

            is FirebaseAuthWeakPasswordException -> {
                AuthError.WeakPassword(e.message)
            }

            is FirebaseAuthException -> {
                when (e.errorCode) {
                    "ERROR_NETWORK_REQUEST_FAILED" -> {
                        AuthError.NetworkError(e.message, e)
                    }

                    "ERROR_TOO_MANY_REQUESTS" -> {
                        AuthError.TooManyRequests(e.message, e)
                    }

                    "ERROR_INVALID_EMAIL", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND",
                    "ERROR_INVALID_CREDENTIAL",
                    -> {
                        AuthError.InvalidCredentials(e.message, e)
                    }

                    "ERROR_USER_DISABLED" -> {
                        AuthError.UserDisabled(e.message)
                    }

                    "ERROR_EMAIL_NOT_VERIFIED" -> {
                        AuthError.EmailNotVerified(e.message)
                    }

                    "ERROR_OPERATION_NOT_ALLOWED" -> {
                        AuthError.ConfigurationError(e.message, e)
                    }

                    "ERROR_INVALID_API_KEY", "ERROR_APP_NOT_AUTHORIZED" -> {
                        AuthError.ConfigurationError(e.message, e)
                    }

                    else -> {
                        AuthError.Unknown(e.message, e)
                    }
                }
            }

            else -> {
                AuthError.Unknown(e.message, e)
            }
        }
}
