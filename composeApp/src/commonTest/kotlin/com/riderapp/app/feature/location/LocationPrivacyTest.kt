package com.riderapp.app.feature.location

import com.riderapp.app.core.logging.LogSanitizer
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Privacy regressions for coordinate-bearing models (brick 2 §8, D-019):
 * accidental logging of a model or its string form must never expose raw
 * coordinates.
 */
class LocationPrivacyTest {
    private val lat = 12.345678
    private val lon = 98.765432

    @Test
    fun geoPointToStringRedactsCoordinates() {
        val point = GeoPoint(latitude = lat, longitude = lon)
        val text = point.toString()
        assertFalse(text.contains("12.34"), "latitude leaked via toString: $text")
        assertFalse(text.contains("98.76"), "longitude leaked via toString: $text")
        assertTrue(text.contains("<redacted>"), "expected explicit redaction marker: $text")
    }

    @Test
    fun locationFixToStringNeverExposesCoordinates() {
        val fix =
            LocationFix(
                point = GeoPoint(latitude = lat, longitude = lon),
                accuracyMeters = 12f,
                timestampMillis = 1_000L,
                source = FixSource.Fused,
                recency = FixRecency.Current,
            )
        val text = fix.toString()
        assertFalse(text.contains("12.34"), "latitude leaked via fix toString: $text")
        assertFalse(text.contains("98.76"), "longitude leaked via fix toString: $text")
    }

    @Test
    fun interpolatingAFixIntoALoggerParamStaysSanitized() {
        val fix =
            LocationFix(
                point = GeoPoint(latitude = lat, longitude = lon),
                accuracyMeters = 12f,
                timestampMillis = 1_000L,
                source = FixSource.Gps,
                recency = FixRecency.LastKnown,
            )
        // Worst case: a developer passes a coordinate-bearing model's string
        // form through the logger's sensitive param path.
        val sanitized = LogSanitizer.sanitizeParams(mapOf("lastFix" to fix.toString()))
        val rendered = sanitized.entries.joinToString(" ") { "${it.key}=${it.value}" }
        assertFalse(rendered.contains("12.34"), "latitude leaked through logger params: $rendered")
        assertFalse(rendered.contains("98.76"), "longitude leaked through logger params: $rendered")
    }

    @Test
    fun keyedCoordinateValuesAreSanitized() {
        // Documented sanitizer contract: coordinate values behind a sensitive
        // key (including unquoted comma/space lists) are redacted. Bare
        // keyless numbers are a documented limitation — models redact their
        // own toString instead (the tests above).
        val message = "user moved to location=12.345678, 98.765432"
        val sanitized = LogSanitizer.sanitizeMessage(message)
        assertFalse(sanitized.contains("12.345678"), "coordinate survived sanitizer: $sanitized")
        assertFalse(sanitized.contains("98.765432"), "coordinate survived sanitizer: $sanitized")
    }
}
