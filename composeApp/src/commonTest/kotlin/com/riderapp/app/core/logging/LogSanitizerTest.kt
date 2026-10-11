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

    // --- Regression: partial-redaction caveats found in the hardening review ---

    @Test
    fun `sanitizeMessage redacts bearer scheme credential that follows a sensitive key`() {
        val sanitized = LogSanitizer.sanitizeMessage("Authorization: Bearer fakeJwtAbc123 screen=home")
        assertFalse(sanitized.contains("fakeJwtAbc123"), "credential leaked: $sanitized")
        assertTrue(sanitized.contains("screen=home"), "diagnostic context lost: $sanitized")
        assertTrue(sanitized.contains(LogSanitizer.REDACTED))
    }

    @Test
    fun `sanitizeMessage redacts comma separated coordinate list without quotes`() {
        val sanitized = LogSanitizer.sanitizeMessage("lat=1.1111, 2.2222")
        assertFalse(sanitized.contains("1.1111"), "first coordinate leaked: $sanitized")
        assertFalse(sanitized.contains("2.2222"), "second coordinate leaked: $sanitized")
    }

    @Test
    fun `sanitizeMessage redacts space separated coordinate list without quotes`() {
        val sanitized = LogSanitizer.sanitizeMessage("gps: 1.1111 2.2222")
        assertFalse(sanitized.contains("1.1111"), "first coordinate leaked: $sanitized")
        assertFalse(sanitized.contains("2.2222"), "second coordinate leaked: $sanitized")
    }

    @Test
    fun `sanitizeMessage keeps later pairs when a sensitive value is a multi word list`() {
        val sanitized = LogSanitizer.sanitizeMessage("token: Bearer fakeTokenZx9 screen=login errorCode=401")
        assertFalse(sanitized.contains("fakeTokenZx9"), "credential leaked: $sanitized")
        assertTrue(sanitized.contains("screen=login"), "diagnostic context lost: $sanitized")
        assertTrue(sanitized.contains("errorCode=401"), "diagnostic context lost: $sanitized")
    }

    @Test
    fun `sanitizeParams scrubs sensitive pairs embedded in non-sensitive values`() {
        val input =
            mapOf(
                "detail" to "token=fakeTokenQq7",
                "screen" to "home",
            )
        val result = LogSanitizer.sanitizeParams(input)

        assertFalse(result["detail"].orEmpty().contains("fakeTokenQq7"), "embedded secret leaked: ${result["detail"]}")
        assertTrue(result["detail"].orEmpty().contains(LogSanitizer.REDACTED))
        assertEquals("home", result["screen"])
    }

    @Test
    fun `sanitizeMessage does not redact unrelated non sensitive content`() {
        val sanitized = LogSanitizer.sanitizeMessage("route replan attempt=2 screen=home durationMs=840")
        assertEquals("route replan attempt=2 screen=home durationMs=840", sanitized)
    }

    @Test
    fun `sanitizeMessage stops at end of line instead of swallowing later lines`() {
        val sanitized = LogSanitizer.sanitizeMessage("token=fakeTokenMn4\nscreen=home")
        assertEquals("token=${LogSanitizer.REDACTED}\nscreen=home", sanitized)
    }

    @Test
    fun `sanitizeMessage redacts an unterminated quoted value to the end of its line`() {
        val sanitized = LogSanitizer.sanitizeMessage("location: \"1.1111, 2.2222\nscreen=home")
        assertFalse(sanitized.contains("1.1111"), "coordinate leaked: $sanitized")
        assertFalse(sanitized.contains("2.2222"), "coordinate leaked: $sanitized")
        assertTrue(sanitized.contains("screen=home"), "diagnostic context lost: $sanitized")
    }

    @Test
    fun `sanitizeMessage redacts sensitive pairs nested inside JSON objects`() {
        val sanitized = LogSanitizer.sanitizeMessage("""{"user":{"token":"fakeTokenVv3","screen":"home"}}""")
        assertFalse(sanitized.contains("fakeTokenVv3"), "nested credential leaked: $sanitized")
        assertTrue(sanitized.contains("\"screen\":\"home\""), "diagnostic context lost: $sanitized")
    }

    @Test
    fun `sanitizeMessage redacts sensitive values inside URL query strings`() {
        val sanitized =
            LogSanitizer.sanitizeMessage("route url=https://maps.example.test/r?lat=1.1111&lon=2.2222")
        assertFalse(sanitized.contains("1.1111"), "coordinate leaked: $sanitized")
        assertFalse(sanitized.contains("2.2222"), "coordinate leaked: $sanitized")
        assertTrue(sanitized.contains(LogSanitizer.REDACTED))
    }
}
