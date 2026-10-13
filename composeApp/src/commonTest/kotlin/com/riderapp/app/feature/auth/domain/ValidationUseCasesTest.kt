package com.riderapp.app.feature.auth.domain

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ValidateEmailUseCaseTest {
    private val validateEmail = ValidateEmailUseCase()

    @Test
    fun `valid email formats return true`() {
        val validEmails =
            listOf(
                "test@example.com",
                "user.name@domain.org",
                "user+tag@example.co.uk",
                "user123@test-domain.com",
                "a@b.co",
            )
        validEmails.forEach { email ->
            assertTrue(validateEmail(email), "Email '$email' should be valid")
        }
    }

    @Test
    fun `invalid email formats return false`() {
        val invalidEmails =
            listOf(
                "notanemail",
                "@nodomain.com",
                "noatsign.com",
                "spaces in@email.com",
                "missing@tld",
                "double@@sign.com",
            )
        invalidEmails.forEach { email ->
            assertFalse(validateEmail(email), "Email '$email' should be invalid")
        }
    }
}

class ValidatePasswordUseCaseTest {
    private val validatePassword = ValidatePasswordUseCase()

    @Test
    fun `passwords with 6+ characters return true`() {
        val validPasswords =
            listOf(
                "123456",
                "password",
                "verylongpassword123",
                "P@ssw0rd!",
            )
        validPasswords.forEach { password ->
            assertTrue(validatePassword(password), "Password '$password' should be valid")
        }
    }

    @Test
    fun `passwords with less than 6 characters return false`() {
        val invalidPasswords =
            listOf(
                "",
                "1",
                "12",
                "123",
                "1234",
                "12345",
            )
        invalidPasswords.forEach { password ->
            assertFalse(validatePassword(password), "Password '$password' should be invalid")
        }
    }
}

class ValidateDisplayNameUseCaseTest {
    private val validateDisplayName = ValidateDisplayNameUseCase()

    @Test
    fun `valid display names return true`() {
        val validNames =
            listOf(
                "John",
                "John Doe",
                "A",
                "A".repeat(50),
                "User Name 123",
            )
        validNames.forEach { name ->
            assertTrue(validateDisplayName(name), "Display name '$name' should be valid")
        }
    }

    @Test
    fun `invalid display names return false`() {
        val invalidNames =
            listOf<String?>(
                null,
                "",
                "   ",
                "A".repeat(51),
            )
        invalidNames.forEach { name ->
            assertFalse(validateDisplayName(name), "Display name '$name' should be invalid")
        }
    }
}
