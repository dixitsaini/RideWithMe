package com.riderapp.app.feature.trips.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Brick 10: pure Android share spec decisions (the handoff glue itself is
 * device-step covered). Same discipline as the brick 2
 * AndroidLocationMappersTest — nothing android.*, everything host-testable.
 */
class AndroidTripShareSpecTest {
    private fun content(
        mime: String,
        containsPath: Boolean,
    ) = TripExportContent(
        fileName = "trip.gpx",
        mimeType = mime,
        body = "body",
        format = TripExportFormat.Gpx,
        containsPath = containsPath,
    )

    @Test
    fun `summary content travels through the text extras`() {
        val spec =
            AndroidTripShareSpecs.of(
                content(
                    mime = "text/plain",
                    containsPath = false,
                ).copy(format = TripExportFormat.Summary, fileName = "trip-summary.txt"),
            )
        assertEquals("text/plain", spec.mimeType)
        assertEquals(AndroidTripShareSpecs.SHARE_SUBJECT, spec.subject)
        assertTrue(spec.usesTextExtras, "summary → EXTRA_TEXT, no file write")
    }

    @Test
    fun `gpx content travels through the file stream`() {
        val spec = AndroidTripShareSpecs.of(content(mime = "application/gpx+xml", containsPath = true))
        assertEquals("application/gpx+xml", spec.mimeType)
        assertFalse(spec.usesTextExtras, "GPX → exports-cache file via a FileProvider URI")
    }

    @Test
    fun `the spec never carries the body into its representation`() {
        val spec = AndroidTripShareSpecs.of(content(mime = "application/gpx+xml", containsPath = true))
        val rendered = spec.toString()
        assertFalse(rendered.contains("body"), "toString stays redacted (D-019)")
        assertTrue(rendered.contains("application/gpx+xml"))
    }
}
