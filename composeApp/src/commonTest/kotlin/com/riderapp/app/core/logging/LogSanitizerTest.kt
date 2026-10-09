package com.riderapp.app.core.logging

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LogSanitizerTest {
    @Test
    fun `sensitive keys are detected`() {
        val sensitiveKeys =
            listOf(
                "token",
                "authToken",
                "password",
                "secret",
                "apiKey",
                "api_key",
                "latitude",
                "lat",
                "longitude",
                "lon",
                "lng",
                "coordinates",
                "gps",
                "position",
                "location",
                "address",
                "altitude",
                "accuracy",
                "bearing",
                "message",
                "body",
                "email",
                "phone",
                "otp",
                "pin",
                "authorization",
                "bearer",
                "emergencyContact",
                "sos",
                "cardNumber",
                "paymentToken",
                "sessionCookie",
            )
        sensitiveKeys.forEach { key ->
            assertTrue(LogSanitizer.isSensitiveKey(key), "expected '$key' to be sensitive")
        }
    }

    @Test
    fun `non-sensitive keys are not detected`() {
        val safeKeys =
            listOf(
                "screen",
                "destination",
                "rideId",
                "groupId",
                "count",
                "durationMs",
                "route",
                "vehicleType",
                "retryAttempt",
                "errorCode",
            )
        safeKeys.forEach { key ->
            assertFalse(LogSanitizer.isSensitiveKey(key), "expected '$key' to be safe")
        }
    }

    @Test
    fun `sanitizeParams redacts sensitive values and keeps safe ones`() {
        val input =
            mapOf(
                "token" to "abc123",
                "screen" to "home",
                "latitude" to "12.9716",
                "groupId" to "g-42",
                "message" to null,
            )
        val result = LogSanitizer.sanitizeParams(input)

        assertEquals(LogSanitizer.REDACTED, result["token"])
        assertEquals(LogSanitizer.REDACTED, result["latitude"])
        assertEquals("home", result["screen"])
        assertEquals("g-42", result["groupId"])
        assertEquals(null, result["message"])
    }

    @Test
    fun `sanitizeMessage strips key=value pairs with sensitive keys`() {
        val message = "login ok token=abc123 screen=login latitude=1.23 lon=4.56"
        val sanitized = LogSanitizer.sanitizeMessage(message)

        assertFalse(sanitized.contains("abc123"))
        assertFalse(sanitized.contains("1.23"))
        assertFalse(sanitized.contains("4.56"))
        assertTrue(sanitized.contains("screen=login"))
        assertTrue(sanitized.contains("token=${LogSanitizer.REDACTED}"))
    }

    @Test
    fun `sanitizeMessage produces exact expected output`() {
        assertEquals(
            "login ok token=${LogSanitizer.REDACTED} screen=login " +
                "latitude=${LogSanitizer.REDACTED} lon=${LogSanitizer.REDACTED}",
            LogSanitizer.sanitizeMessage("login ok token=abc123 screen=login latitude=1.23 lon=4.56"),
        )
    }

    @Test
    fun `sanitizeMessage handles quoted values`() {
        val sanitized = LogSanitizer.sanitizeMessage("""password: "hunter2" user=bob""")
        assertFalse(sanitized.contains("hunter2"))
        assertTrue(sanitized.contains("user=bob"))
        assertEquals("password: ${LogSanitizer.REDACTED} user=bob", sanitized)
    }

    @Test
    fun `sanitizeMessage handles JSON payloads without partial leaks`() {
        val sanitized = LogSanitizer.sanitizeMessage("""{"token":"abc123","latitude":12.9,"screen":"home"}""")
        assertFalse(sanitized.contains("abc123"))
        assertFalse(sanitized.contains("12.9"))
        assertTrue(sanitized.contains("screen"))
        assertTrue(sanitized.contains("home"))
    }

    @Test
    fun `sanitizeMessage redacts multi-part coordinate values whole`() {
        val sanitized = LogSanitizer.sanitizeMessage("""latitude: "37.7749, -122.4194" """)
        assertFalse(sanitized.contains("37.7749"))
        assertFalse(sanitized.contains("-122.4194"))
        assertTrue(sanitized.contains(LogSanitizer.REDACTED))
    }

    @Test
    fun `sanitizeMessage does not corrupt keys with inner groups`() {
        assertEquals(
            "latitude=${LogSanitizer.REDACTED}",
            LogSanitizer.sanitizeMessage("latitude=1.23"),
        )
        assertEquals(
            "longitude=${LogSanitizer.REDACTED}",
            LogSanitizer.sanitizeMessage("longitude=77.595"),
        )
    }
}
