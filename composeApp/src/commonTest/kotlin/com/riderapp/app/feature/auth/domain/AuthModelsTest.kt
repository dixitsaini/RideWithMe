package com.riderapp.app.feature.auth.domain

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.common.AppError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AuthModelsTest {
    @Test
    fun `User model holds expected fields`() {
        val user =
            User(
                uid = "test-uid",
                email = "test@example.com",
                displayName = "Test User",
                emailVerified = true,
                createdAt =
                    kotlinx.datetime.Clock.System
                        .now(),
                updatedAt =
                    kotlinx.datetime.Clock.System
                        .now(),
            )
        assertEquals("test-uid", user.uid)
        assertEquals("test@example.com", user.email)
        assertEquals("Test User", user.displayName)
        assertTrue(user.emailVerified)
    }

    @Test
    fun `AuthState sealed interface has all expected cases`() {
        val states =
            listOf(
                AuthState.SignedOut,
                AuthState.Restoring,
                AuthState.Loading("test"),
                AuthState.Error("error"),
            )
        // Just verify they can be instantiated
        assertEquals(4, states.size)
    }

    @Test
    fun `AuthError user messages are non-empty and distinct`() {
        val errors =
            listOf(
                AuthError.InvalidCredentials(),
                AuthError.EmailAlreadyInUse(),
                AuthError.WeakPassword(),
                AuthError.NetworkError(),
                AuthError.TooManyRequests(),
                AuthError.ConfigurationError(),
                AuthError.EmailNotVerified(),
                AuthError.UserDisabled(),
                AuthError.Cancelled(),
                AuthError.Unknown(),
            )
        val messages = errors.map { it.toUserMessage() }
        assertTrue(messages.all { it.isNotBlank() })
        assertEquals(messages.size, messages.toSet().size, "user messages should be distinct")
    }

    @Test
    fun `AuthError toString never leaks debug details`() {
        val error = AuthError.InvalidCredentials(debugDetails = "email=test@example.com")
        assertFalse(error.toString().contains("test@example.com"))
        assertTrue(error.toString().contains("InvalidCredentials"))
    }

    @Test
    fun `UserProfile create sets timestamps correctly`() {
        val expectedEpochMillis = 1791830400000L // 2026-10-12T10:00:00Z
        val clock =
            object : AppClock {
                override fun nowMillis(): Long = expectedEpochMillis
            }
        val profile = UserProfile.create("test-uid", "Test User", clock)
        assertEquals("test-uid", profile.uid)
        assertEquals("Test User", profile.displayName)
        assertEquals(kotlinx.datetime.Instant.fromEpochMilliseconds(expectedEpochMillis), profile.createdAt)
        assertEquals(kotlinx.datetime.Instant.fromEpochMilliseconds(expectedEpochMillis), profile.updatedAt)
    }
}
