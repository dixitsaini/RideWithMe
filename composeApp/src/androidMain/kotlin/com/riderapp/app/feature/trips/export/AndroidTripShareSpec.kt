package com.riderapp.app.feature.trips.export

/**
 * Pure share decision logic for the Android handoff (brick 10, D-045) —
 * host-testable, no android.* types (same pattern as the brick 2
 * AndroidLocationMappers). The [AndroidTripShareHandoff] actual consumes
 * only this and stays thin glue covered by device steps.
 */
internal data class AndroidTripShareSpec(
    /** RFC media type for ACTION_SEND. */
    val mimeType: String,
    /** Content-free share sheet subject (never place names / payloads). */
    val subject: String,
    /**
     * true → the body travels through EXTRA_TEXT (summaries — no file
     * needed). false → the handoff writes an exports-cache file and shares
     * its URI through EXTRA_STREAM (GPX).
     */
    val usesTextExtras: Boolean,
) {
    /** Redacted: the caller never carries the body into logs (D-019). */
    override fun toString(): String = "AndroidTripShareSpec(mimeType=$mimeType, usesTextExtras=$usesTextExtras)"
}

internal object AndroidTripShareSpecs {
    const val TEXT_PLAIN_MIME: String = "text/plain"
    const val GPX_MIME: String = "application/gpx+xml"
    const val SHARE_SUBJECT: String = "Rider App trip"

    fun of(content: TripExportContent): AndroidTripShareSpec =
        AndroidTripShareSpec(
            mimeType = content.mimeType,
            subject = SHARE_SUBJECT,
            usesTextExtras = content.mimeType == TEXT_PLAIN_MIME,
        )
}
