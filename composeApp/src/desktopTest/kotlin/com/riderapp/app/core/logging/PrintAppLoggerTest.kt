package com.riderapp.app.core.logging

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PrintAppLoggerTest {
    @Test
    fun `output never contains raw sensitive values`() {
        val logger = PrintAppLogger()
        val originalOut = System.out
        val buffer = ByteArrayOutputStream()
        try {
            System.setOut(PrintStream(buffer))
            logger.info("fix acquired", mapOf("latitude" to "12.97", "token" to "secret-value"))
            logger.warn("retrying", mapOf("authToken" to "t-1"))
            logger.error("failed", mapOf("longitude" to "77.59"), IllegalStateException("boom"))
        } finally {
            System.setOut(originalOut)
        }
        val output = buffer.toString()
        assertFalse(output.contains("12.97"))
        assertFalse(output.contains("secret-value"))
        assertFalse(output.contains("t-1"))
        assertFalse(output.contains("77.59"))
        assertTrue(output.contains(LogSanitizer.REDACTED))
    }

    @Test
    fun `output never leaks secrets embedded in free form messages or param values`() {
        val logger = PrintAppLogger()
        val originalOut = System.out
        val buffer = ByteArrayOutputStream()
        try {
            System.setOut(PrintStream(buffer))
            logger.info(
                "Authorization: Bearer fakeJwtAbc123",
                mapOf("detail" to "latitude=1.1111, 2.2222", "screen" to "home"),
            )
        } finally {
            System.setOut(originalOut)
        }
        val output = buffer.toString()
        assertFalse(output.contains("fakeJwtAbc123"), "credential leaked: $output")
        assertFalse(output.contains("1.1111"), "coordinate leaked: $output")
        assertFalse(output.contains("2.2222"), "coordinate leaked: $output")
        assertTrue(output.contains("screen=home"), "diagnostic context lost: $output")
        assertTrue(output.contains(LogSanitizer.REDACTED))
    }
}
