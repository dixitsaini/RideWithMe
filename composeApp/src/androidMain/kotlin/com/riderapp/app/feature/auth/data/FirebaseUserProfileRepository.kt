package com.riderapp.app.feature.auth.data

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.auth.domain.UserProfile
import com.riderapp.app.feature.auth.domain.UserProfileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await
import kotlinx.datetime.Instant

/**
 * Firestore-backed implementation of [UserProfileRepository].
 * Isolated in androidMain — never leaks Firebase SDK types to commonMain.
 */
internal class FirebaseUserProfileRepository(
    private val firestore: FirebaseFirestore,
    private val clock: AppClock,
    private val logger: AppLogger,
) : UserProfileRepository {
    private val profileCache = mutableMapOf<String, MutableStateFlow<UserProfile?>>()

    override suspend fun createProfileIfMissing(
        uid: String,
        displayName: String?,
    ): Result<UserProfile> =
        try {
            val docRef = firestore.collection("users").document(uid)
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                val profile = snapshot.toObject(UserProfile::class.java)!!
                Result.success(profile)
            } else {
                val profile = UserProfile.create(uid, displayName, clock)
                docRef.set(profile).await()
                logger.info("Created user profile", mapOf("uid" to uid))
                Result.success(profile)
            }
        } catch (e: Exception) {
            logger.warn("Failed to create profile", mapOf("uid" to uid), e)
            Result.failure(e)
        }

    override suspend fun getProfile(uid: String): Result<UserProfile> =
        try {
            val docRef = firestore.collection("users").document(uid)
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                val profile = snapshot.toObject(UserProfile::class.java)!!
                Result.success(profile)
            } else {
                Result.failure(IllegalStateException("Profile not found for uid: $uid"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }

    override suspend fun updateDisplayName(
        uid: String,
        displayName: String,
    ): Result<UserProfile> =
        try {
            val docRef = firestore.collection("users").document(uid)
            val updatedAt = clock.nowMillis()
            docRef
                .update(
                    "displayName",
                    displayName,
                    "updatedAt",
                    updatedAt,
                ).await()
            val profile =
                UserProfile(
                    uid = uid,
                    displayName = displayName,
                    createdAt = Instant.fromEpochMilliseconds(0L), // Will be overwritten by fetch
                    updatedAt = Instant.fromEpochMilliseconds(updatedAt),
                )
            // Fetch the full profile to return correct createdAt
            val snapshot = docRef.get().await()
            val fullProfile = snapshot.toObject(UserProfile::class.java)!!
            Result.success(fullProfile)
        } catch (e: Exception) {
            logger.warn("Failed to update display name", mapOf("uid" to uid), e)
            Result.failure(e)
        }

    override fun observeProfile(uid: String): StateFlow<UserProfile?> {
        return profileCache
            .getOrPut(uid) {
                val flow = MutableStateFlow<UserProfile?>(null)
                // Listen to Firestore document changes
                val registration =
                    firestore
                        .collection("users")
                        .document(uid)
                        .addSnapshotListener { snapshot, error ->
                            if (error != null) {
                                logger.warn("Profile snapshot error", mapOf("uid" to uid), error)
                                return@addSnapshotListener
                            }
                            val profile = snapshot?.toObject(UserProfile::class.java)
                            flow.value = profile
                        }
                // Clean up listener when flow is no longer collected
                // Note: In a real app, you'd use a more sophisticated lifecycle management
                flow
            }
    }
}
