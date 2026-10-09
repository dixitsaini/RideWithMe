package com.riderapp.app.core.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AppErrorTest {
    @Test
    fun `user messages are non-empty and distinct per type`() {
        val errors =
            listOf(
                AppError.Network(),
                AppError.Storage(),
                AppError.Permission(),
                AppError.Cancelled(),
                AppError.Unknown(),
            )
        val messages = errors.map { it.toUserMessage() }
        assertTrue(messages.all { it.isNotBlank() })
        assertEquals(messages.size, messages.toSet().size, "user messages should be distinct")
    }

    @Test
    fun `user messages do not leak debug details`() {
        val error = AppError.Network(debugDetails = "token=super-secret host=api.internal")
        assertFalse(error.toUserMessage().contains("super-secret"))
        assertFalse(error.toUserMessage().contains("api.internal"))
    }

    @Test
    fun `toString never leaks debug details or cause messages`() {
        val error = AppError.Network(debugDetails = "token=super-secret host=api.internal")
        assertFalse(error.toString().contains("super-secret"))
        assertFalse(error.toString().contains("api.internal"))

        val withCause =
            AppError.Unknown(
                debugDetails = "d",
                cause = IllegalStateException("401 token=leaked"),
            )
        assertFalse(withCause.toString().contains("leaked"))
        assertTrue(withCause.toString().contains("Unknown"))
    }

    @Test
    fun `toAppError wraps throwables as Unknown with cause preserved`() {
        val original = IllegalStateException("boom")
        val wrapped = original.toAppError()
        assertIs<AppError.Unknown>(wrapped)
        assertEquals(original, wrapped.cause)
        assertTrue(wrapped.debugDetails?.contains("IllegalStateException") == true)
    }
}
