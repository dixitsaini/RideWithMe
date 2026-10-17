package com.riderapp.app.feature.trips.export

import com.riderapp.app.feature.navigation.ui.formatDuration
import com.riderapp.app.feature.navigation.ui.formatMeters
import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripNameRules.MAX_LENGTH
import com.riderapp.app.feature.trips.domain.TripOutcome
import kotlin.math.roundToLong

/*
 * Brick 10 trip export (owner decision: local export through the OS share
 * sheet only — no hosted links, no Firestore, no backend in this brick).
 *
 * Formats:
 * - Summary: plain text, metadata only. It NEVER contains coordinates — the
 *   privacy default (D-045). Every line states a fact the trip genuinely
 *   holds; unavailable values are omitted, never fabricated.
 * - GPX track: the actual recorded GPS path with fix timestamps and the
 *   platform's accuracy metadata. Generated only on explicit user opt-in.
 *
 * Privacy guard rails (D-019/D-015):
 * - [TripExportContent.toString] redacts the body — a GPX body is a raw GPS
 *   trace, the most sensitive data the app holds, so it must never reach a
 *   log or error message.
 * - Export failures (if any) surface through the share flow, not through
 *   thrown coordinate-bearing strings.
 */

/** The two vetted export formats (brick 10, owner decision). */
enum class TripExportFormat(
    val fileNameSuffix: String,
) {
    /** Metadata-only plain text — the privacy default. */
    Summary(fileNameSuffix = "-summary.txt"),

    /** GPX 1.1 track with the full recorded path — explicit opt-in only. */
    Gpx(fileNameSuffix = ".gpx"),
}

/**
 * A fully rendered export ready for the platform share handoff. The body is
 * user-shareable content; [toString] deliberately reports only lengths.
 */
data class TripExportContent(
    /** The suggested file name for the handoff. Content-free beyond the id. */
    val fileName: String,
    /** RFC media type for the platform share sheet. */
    val mimeType: String,
    /** The rendered content. Never logged (contains the path for GPX). */
    val body: String,
    val format: TripExportFormat,
    /**
     * True only for exports that embed the recorded path (coordinates) —
     * i.e. the GPX opt-in. Serves as a guard: the handoff/UI can assert the
     * privacy default is just an absent path, not a stripped one.
     */
    val containsPath: Boolean,
) {
    init {
        require(fileName.isNotBlank()) { "file name must not be blank" }
        require(mimeType.isNotBlank()) { "mime type must not be blank" }
        require(body.isNotEmpty()) { "body must not be empty" }
    }

    /** Redacted on purpose: the body may contain a raw GPS trace (D-019). */
    override fun toString(): String =
        "TripExportContent(format=$format, fileName=$fileName, mimeType=$mimeType, " +
            "body=${body.length} chars, containsPath=$containsPath)"
}

/**
 * Pure content builders for the vetted export formats. No storage, no
 * platform calls, no clock other than the trip's own recorded timestamps —
 * fully unit-testable (TripExporterTest).
 */
object TripExporter {
    /** Media types for the share handoff; typed constants, not interpolated. */
    private const val MIME_TEXT_PLAIN: String = "text/plain"
    private const val MIME_GPX: String = "application/gpx+xml"

    /** Export file-token ceiling (tests reference it; = [MAX_LENGTH]). */
    internal const val MAX_EXPORT_TOKEN_LENGTH: Int = MAX_LENGTH

    /**
     * The share sheet explains this where the content is created — the rider
     * confirms an explicit send; whichever app receives the content may keep
     * an unrevocable copy. This goes into every exported body as a footer so
     * the warning also survives when the content is forwarded elsewhere.
     */
    internal const val PRIVACY_NOTE: String =
        "A shared copy can be kept by the receiver and cannot be revoked remotely."

    /** Summary: genuinely available trip facts only. No coordinates, ever. */
    fun summary(trip: RecordedTrip): TripExportContent {
        val builder = StringBuilder()
        builder.appendLine(titleOf(trip))
        builder.appendLine("Route: ${trip.originName} → ${trip.destinationName}")
        builder.appendLine("Travel mode: ${trip.travelMode.label}")
        builder.appendLine(outcomeLine(trip))
        builder.appendLine("Recorded: ${formatMeters(trip.distanceMeters)} · ${formatDuration(trip.durationSeconds)} (moving)")
        builder.appendLine("Started: ${utcTimestamp(trip.startedAtMillis)} (UTC)")
        builder.appendLine("Ended: ${utcTimestamp(trip.endedAtMillis)} (UTC)")
        builder.appendLine("Recorded points: ${trip.path.size}")
        if (trip.plannedDistanceMeters != null || trip.plannedDurationSeconds != null) {
            builder.appendLine(
                "Planned (at start): " +
                    when (trip.plannedDistanceMeters) {
                        null -> "—"
                        else -> formatMeters(trip.plannedDistanceMeters.toDouble())
                    } +
                    " · " +
                    when (trip.plannedDurationSeconds) {
                        null -> "—"
                        else -> "${formatDuration(trip.plannedDurationSeconds)}"
                    },
            )
        }
        builder.appendLine("The summary contains no location data. A GPX export with the full recorded path can be shared instead.")
        builder.append(PRIVACY_NOTE)
        return TripExportContent(
            fileName = fileNameOf(trip, TripExportFormat.Summary),
            mimeType = MIME_TEXT_PLAIN,
            body = builder.toString(),
            format = TripExportFormat.Summary,
            containsPath = false,
        )
    }

    /**
     * GPX 1.1 track with the recorded path. The rider opts in explicitly; the
     * resulting file holds raw coordinates and is not revocable.
     *
     * A trip with no recorded points still exports (an honest empty track) —
     * the UI is expected to present that state honestly too.
     */
    fun gpxTrack(trip: RecordedTrip): TripExportContent {
        val builder = StringBuilder()
        builder.appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        builder.append(
            "<gpx version=\"1.1\" creator=\"Rider App\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n",
        )
        builder.appendLine("  <metadata>")
        builder.appendLine("    <name>${xmlEscaped(titleOf(trip))}</name>")
        builder.appendLine("    <time>${utcTimestamp(trip.startedAtMillis)}</time>")
        builder.appendLine("  </metadata>")
        builder.appendLine("  <trk>")
        builder.appendLine("    <name>${xmlEscaped(titleOf(trip))}</name>")
        builder.appendLine("    <trkseg>")
        trip.path.forEach { sample ->
            builder.appendLine(
                "      <trkpt lat=\"${fixedDecimal(sample.point.latitude)}\" lon=\"${fixedDecimal(sample.point.longitude)}\">",
            )
            builder.appendLine("        <time>${utcTimestamp(sample.timestampMillis)}</time>")
            builder.append(
                "        <extensions><accuracyMeters xmlns=\"urn:riderapp:trips:1\">" +
                    "${sample.accuracyMeters}</accuracyMeters></extensions>\n",
            )
            builder.appendLine("      </trkpt>")
        }
        builder.appendLine("    </trkseg>")
        builder.appendLine("  </trk>")
        builder.appendLine("</gpx>")
        return TripExportContent(
            fileName = fileNameOf(trip, TripExportFormat.Gpx),
            mimeType = MIME_GPX,
            body = builder.toString(),
            format = TripExportFormat.Gpx,
            containsPath = trip.path.isNotEmpty(),
        )
    }

    /** Device-local trip ids are epoch-millis digits + a counter; sanitized defensively anyway. */
    internal fun fileNameOf(
        trip: RecordedTrip,
        format: TripExportFormat,
    ): String = "trip-${fileToken(trip.id)}${format.fileNameSuffix}"

    internal fun fileToken(id: String): String {
        val sanitized =
            id
                .filter { it.isLetterOrDigit() || it == '-' || it == '_' }
                .take(MAX_LENGTH)
        return if (sanitized.isEmpty()) "trip" else sanitized
    }

    internal fun titleOf(trip: RecordedTrip): String = trip.displayName ?: "${trip.originName} → ${trip.destinationName}"

    private fun outcomeLine(trip: RecordedTrip): String =
        when (trip.outcome) {
            // The record states only what actually happened (D-044: an
            // interrupted session is never presented as completed).
            TripOutcome.Completed -> "Outcome: Completed"

            TripOutcome.Interrupted -> "Outcome: Recording interrupted"
        }

    /** UTC ISO-8601 with the trailing Z; GPX 1.1 requires xsd:dateTime (UTC). */
    internal fun utcTimestamp(millis: Long): String =
        kotlinx.datetime.Instant
            .fromEpochMilliseconds(millis)
            .toString()

    /**
     * The GPX lat/lon attributes are xsd:decimal — scientific notation is not
     * a valid rendering. Coordinates are emitted with a fixed 7-decimal scale
     * (≈1 cm, below every platform GPS accuracy), so the export preserves
     * recorded precision honestly without float artifacts.
     */
    internal fun fixedDecimal(value: Double): String {
        val scale = 10_000_000L // 10^7
        val raw = (value * scale).roundToLong()
        val sign = if (raw < 0) "-" else ""
        val abs = kotlin.math.abs(raw)
        val whole = abs / scale
        val digits = (abs % scale).toString().padStart(7, '0')
        // Trailing zeros are meaningless at this scale; strip them honestly.
        val trimmed = digits.trimEnd('0')
        return "$sign$whole${if (trimmed.isEmpty()) ".0" else ".$trimmed"}"
    }

    /** Minimal XML escaping for text nodes/attribute values. */
    internal fun xmlEscaped(text: String): String =
        buildString {
            text.forEach { ch ->
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&apos;")
                    else -> append(ch)
                }
            }
        }
}
