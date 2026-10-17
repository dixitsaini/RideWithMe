package com.riderapp.app.feature.destination.data

import com.riderapp.app.feature.location.GeoPoint

/**
 * Thrown when an encoded polyline cannot be decoded safely.
 * The message is always static: an encoded string IS the route geometry
 * (D-019 — travel history), so it must never reach logs or crash reports.
 */
class PolylineDecodeException(
    message: String,
) : Exception(message)

/**
 * Decoder for the Google "Encoded Polyline Algorithm Format" (the encoding the
 * Routes API returns in `polyline.points`), living in the shared data layer
 * because the format itself is provider-neutral.
 *
 * Safety contract (brick 8 §6):
 * - Malformed input never produces a partial result: anything unexpected
 *   throws [PolylineDecodeException] and the caller maps it to
 *   [com.riderapp.app.feature.destination.domain.RouteError.MalformedResponse].
 * - Every decoded point goes through the single [GeoPoint] coordinate boundary
 *   (finite, lat ∈ [-90, 90], lon ∈ [-180, 180]) — an out-of-range payload is
 *   rejected instead of silently rendering somewhere else.
 * - Decoding is bounded by [maxPoints] so a hostile/erroneous payload cannot
 *   exhaust memory.
 * - No encoded string, decoded coordinate, or point value ever appears in an
 *   exception message.
 */
object PolylineCodec {
    /** Upper bound on decoded vertices for one route line. */
    const val DEFAULT_MAX_POINTS: Int = 50_000

    private const val ASCII_OFFSET = 63
    private const val CONTINUATION_BIT = 0x20
    private const val CHUNK_MASK = 0x1f
    private const val PRECISION = 100_000.0

    /**
     * Decodes [encoded] into real coordinates.
     *
     * @throws PolylineDecodeException on truncated input, invalid characters,
     * out-of-range coordinates, or a payload exceeding [maxPoints].
     */
    fun decode(
        encoded: String,
        maxPoints: Int = DEFAULT_MAX_POINTS,
    ): List<GeoPoint> {
        if (encoded.isEmpty()) throw PolylineDecodeException("empty polyline")
        if (maxPoints < 2) throw PolylineDecodeException("maxPoints below route minimum")

        val points = ArrayList<GeoPoint>()
        var index = 0
        var latitude = 0
        var longitude = 0

        while (index < encoded.length) {
            var value = 0
            var shift = 0
            var byte: Int
            do {
                if (index >= encoded.length) throw PolylineDecodeException("truncated polyline")
                byte = encoded[index].code - ASCII_OFFSET
                if (byte < 0 || byte > 63) throw PolylineDecodeException("invalid polyline character")
                index++
                // Guard before shifting: Int shifts wrap at 32 bits, which would
                // silently corrupt an over-long delta instead of rejecting it.
                if (shift > 30) throw PolylineDecodeException("polyline integer overflow")
                value = value or ((byte and CHUNK_MASK) shl shift)
                shift += 5
            } while (byte >= CONTINUATION_BIT)

            latitude += if (value and 1 != 0) (value ushr 1).inv() else value ushr 1

            value = 0
            shift = 0
            do {
                if (index >= encoded.length) throw PolylineDecodeException("truncated polyline")
                byte = encoded[index].code - ASCII_OFFSET
                if (byte < 0 || byte > 63) throw PolylineDecodeException("invalid polyline character")
                index++
                // Guard before shifting: Int shifts wrap at 32 bits, which would
                // silently corrupt an over-long delta instead of rejecting it.
                if (shift > 30) throw PolylineDecodeException("polyline integer overflow")
                value = value or ((byte and CHUNK_MASK) shl shift)
                shift += 5
            } while (byte >= CONTINUATION_BIT)

            longitude += if (value and 1 != 0) (value ushr 1).inv() else value ushr 1

            points.add(
                pointFrom(
                    latitudeE5 = latitude,
                    longitudeE5 = longitude,
                ),
            )
            if (points.size > maxPoints) throw PolylineDecodeException("polyline exceeds point budget")
        }

        if (points.size < 2) throw PolylineDecodeException("polyline produced fewer than two points")
        return points
    }

    /** Scaling to the coordinate boundary; out-of-range data fails fast, with a static message. */
    private fun pointFrom(
        latitudeE5: Int,
        longitudeE5: Int,
    ): GeoPoint =
        try {
            GeoPoint(latitude = latitudeE5 / PRECISION, longitude = longitudeE5 / PRECISION)
        } catch (e: IllegalArgumentException) {
            throw PolylineDecodeException("decoded coordinate out of range")
        }
}
