package com.riderapp.app.feature.navigation.domain

import com.riderapp.app.feature.location.GeoPoint
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

// Client-side route-progress algorithm (brick 9, blueprint 04).
//
// Honesty boundary (D-044): this is NOT authoritative turn-by-turn guidance.
// It projects the device's fix onto the route polyline the provider already
// calculated and derives remaining distance, the current step, off-route
// offset and a linear-fraction ETA from that projection. It does not snap to
// roads, does not re-route, does not model traffic and does not claim the
// accuracy of the provider's own navigation engine. The UI labels the ETA as
// an estimate derived from the provider's duration.
//
// Pure values + pure functions: no clock, no provider, no storage. Every
// threshold is a named constant so the behavior is unit-testable with fixed
// points, and every input is real data (a route the provider calculated, a
// fix the platform produced). Nothing here fabricates geometry.

/** Result of projecting one fix onto a route polyline. */
data class RouteProjection(
    /** Index of the polyline segment start the projection landed on. */
    val segmentIndex: Int,
    /** The closest point on the polyline to the fix (never the raw fix). */
    val snappedPoint: GeoPoint,
    /** Geodesic distance along the route from the start to [snappedPoint]. */
    val distanceAlongRouteMeters: Double,
    /** Great-circle offset of the fix from the polyline. */
    val offRouteMeters: Double,
) {
    init {
        require(segmentIndex >= 0) { "segmentIndex must not be negative" }
        require(distanceAlongRouteMeters >= 0) { "distance along route must not be negative" }
        require(offRouteMeters >= 0) { "offset must not be negative" }
    }

    override fun toString(): String =
        "RouteProjection(segmentIndex=$segmentIndex, snappedPoint=GeoPoint(<redacted>), " +
            "distanceAlongRouteMeters=$distanceAlongRouteMeters, offRouteMeters=$offRouteMeters)"
}

/** Mutable progress tracker for one session. Not thread-safe; one session, one collector. */
class RouteProgressTracker(
    private val route: List<GeoPoint>,
) {
    init {
        require(route.size >= MINIMUM_ROUTE_POINTS) {
            "a route needs at least $MINIMUM_ROUTE_POINTS points"
        }
    }

    /** Cumulative geodesic distance to each route point; index 0 is 0.0. */
    private val cumulativeMeters: DoubleArray = DoubleArray(route.size)

    init {
        for (i in 1 until route.size) {
            cumulativeMeters[i] = cumulativeMeters[i - 1] + haversineMeters(route[i - 1], route[i])
        }
    }

    /** Total length of the route, meters. */
    val totalDistanceMeters: Double get() = cumulativeMeters[route.size - 1]

    /**
     * Last accepted projection's segment index. The next projection searches
     * a window around it first (the device moves continuously), falling back
     * to a full search when the window cannot explain the fix — which is what
     * happens after a GPS discontinuity or when the user rejoins the route
     * far from where they left it.
     */
    private var lastSegmentIndex: Int = 0

    private var lastProjection: RouteProjection? = null

    /**
     * Whether the most recent projection was reported off-route. Hysteresis
     * state for [isOffRoute]; updated by [isOffRoute] itself, never by
     * callers, so the enter/exit band cannot flap on GPS jitter.
     */
    private var offRouteLatched: Boolean = false

    /**
     * Projects [fix] onto the route and returns the projection.
     *
     * Search strategy: a ±[SEARCH_WINDOW_SEGMENTS] window around the last
     * segment first; if the best in-window offset exceeds
     * [FULL_SEARCH_FALLBACK_OFFSET_METERS], a full search runs so a genuine
     * rejoin (or a discontinuity) is still found rather than being reported
     * as off-route forever.
     */
    fun project(fix: GeoPoint): RouteProjection {
        val windowed =
            bestProjectionIn(
                from = max(0, lastSegmentIndex - SEARCH_WINDOW_SEGMENTS),
                untilExclusive = min(route.size - 1, lastSegmentIndex + SEARCH_WINDOW_SEGMENTS + 1),
                fix = fix,
            )
        val best =
            if (windowed == null || windowed.offRouteMeters > FULL_SEARCH_FALLBACK_OFFSET_METERS) {
                bestProjectionIn(from = 0, untilExclusive = route.size - 1, fix = fix) ?: windowed
            } else {
                windowed
            }
                ?: error("route has no segments to project onto")

        lastSegmentIndex = best.segmentIndex
        lastProjection = best
        return best
    }

    /** The most recent projection, or null before the first [project]. */
    fun currentProjection(): RouteProjection? = lastProjection

    /**
     * Whether [projection] should be treated as off-route. Hysteresis: a fix
     * counts as off-route past [OFF_ROUTE_ENTER_METERS] and only rejoins once
     * it drops below [OFF_ROUTE_EXIT_METERS], so jitter near the threshold
     * cannot flap the guidance state.
     */
    fun isOffRoute(projection: RouteProjection): Boolean {
        offRouteLatched =
            if (offRouteLatched) {
                projection.offRouteMeters > OFF_ROUTE_EXIT_METERS
            } else {
                projection.offRouteMeters > OFF_ROUTE_ENTER_METERS
            }
        return offRouteLatched
    }

    /** Whether the projection is within the arrival radius of the destination. */
    fun hasArrived(projection: RouteProjection): Boolean = remainingDistanceMeters(projection) <= ARRIVAL_RADIUS_METERS

    /** Meters left along the route from [projection] to the destination. */
    fun remainingDistanceMeters(projection: RouteProjection): Double =
        (totalDistanceMeters - projection.distanceAlongRouteMeters).coerceAtLeast(0.0)

    /**
     * Index of the step covering [projection], or -1 when the route carries no
     * step data. Steps are located by their start index into the route point
     * list; the active step is the last one whose start is at or before the
     * projection's segment.
     */
    fun activeStepIndex(
        projection: RouteProjection,
        stepStartIndices: IntArray,
    ): Int {
        if (stepStartIndices.isEmpty()) return -1
        var found = -1
        for (i in stepStartIndices.indices) {
            if (stepStartIndices[i] <= projection.segmentIndex) found = i else break
        }
        return found
    }

    /**
     * Meters left along the route to the end of the step that ends at
     * [stepRouteEndIndex]; null when the index is out of range. Pass the
     * route-point index of the step's END (the next step's start, or the
     * last route point for the final step) — not the step's start.
     */
    fun distanceToStepEndMeters(
        projection: RouteProjection,
        stepRouteEndIndex: Int,
    ): Double? {
        if (stepRouteEndIndex !in cumulativeMeters.indices) return null
        return (cumulativeMeters[stepRouteEndIndex] - projection.distanceAlongRouteMeters).coerceAtLeast(0.0)
    }

    /**
     * Honest linear-fraction ETA: the provider's own duration scaled by the
     * fraction of the route still ahead. Null when the provider returned no
     * duration or the route length is degenerate — a missing ETA is shown as
     * "—", never invented from a made-up speed. This is an estimate, and the
     * UI must label it as one.
     */
    fun estimatedRemainingSeconds(
        projection: RouteProjection?,
        providerDurationSeconds: Long?,
    ): Long? {
        if (projection == null || providerDurationSeconds == null) return null
        if (providerDurationSeconds <= 0) return null
        val total = totalDistanceMeters
        if (total <= 0.0) return null
        val remaining = remainingDistanceMeters(projection)
        return (providerDurationSeconds * (remaining / total)).roundToLong().coerceAtLeast(0L)
    }

    /**
     * Whether two consecutive samples are a discontinuity: a jump larger than
     * [DISCONTINUITY_JUMP_METERS] in a single step. Real travel cannot cover
     * that much ground between two accepted fixes, so the later sample is a
     * GPS glitch (tunnel exit, spoofing, cold start) and must not be recorded
     * into the trip distance.
     */
    fun isDiscontinuity(
        previous: GeoPoint?,
        current: GeoPoint,
    ): Boolean {
        if (previous == null) return false
        return haversineMeters(previous, current) > DISCONTINUITY_JUMP_METERS
    }

    private fun bestProjectionIn(
        from: Int,
        untilExclusive: Int,
        fix: GeoPoint,
    ): RouteProjection? {
        var best: RouteProjection? = null
        for (i in from until untilExclusive) {
            val candidate = projectOnSegment(route[i], route[i + 1], fix, i) ?: continue
            val withDistance =
                candidate.copy(distanceAlongRouteMeters = cumulativeMeters[i] + candidate.distanceAlongRouteMeters)
            if (best == null || withDistance.offRouteMeters < best.offRouteMeters) {
                best = withDistance
            }
        }
        return best
    }

    companion object {
        /** A route line needs a start and an end; a single point is not a route. */
        const val MINIMUM_ROUTE_POINTS: Int = 2

        /**
         * Segments searched around the last projection before falling back to
         * a full search. Large enough to follow a normal fix stream, small
         * enough that a rejoin far down the route triggers the fallback.
         */
        const val SEARCH_WINDOW_SEGMENTS: Int = 24

        /**
         * When the best in-window offset exceeds this, the fix is probably
         * not near the window at all (discontinuity / rejoin) and a full
         * search runs.
         */
        const val FULL_SEARCH_FALLBACK_OFFSET_METERS: Double = 150.0

        /** Offset at which a fix first counts as off-route (hysteresis enter). */
        const val OFF_ROUTE_ENTER_METERS: Double = 60.0

        /** Offset below which an off-route fix counts as back on route. */
        const val OFF_ROUTE_EXIT_METERS: Double = 30.0

        /** Remaining distance at or below which the destination is reached. */
        const val ARRIVAL_RADIUS_METERS: Double = 25.0

        /**
         * A jump larger than this between two samples cannot be real travel,
         * so the later sample is dropped from the trip recording.
         */
        const val DISCONTINUITY_JUMP_METERS: Double = 200.0
    }
}

/**
 * Geodesic (haversine) distance in meters on the WGS-84 mean-radius sphere.
 * Real geometry only — both inputs are validated GeoPoints.
 */
fun haversineMeters(
    a: GeoPoint,
    b: GeoPoint,
): Double {
    val lat1 = a.latitude * DEGREES_TO_RADIANS
    val lat2 = b.latitude * DEGREES_TO_RADIANS
    val dLat = (b.latitude - a.latitude) * DEGREES_TO_RADIANS
    val dLon = (b.longitude - a.longitude) * DEGREES_TO_RADIANS
    val sinLat = sin(dLat / 2)
    val sinLon = sin(dLon / 2)
    val h = sinLat * sinLat + cos(lat1) * cos(lat2) * sinLon * sinLon
    return 2.0 * EARTH_RADIUS_METERS * atan2(sqrt(h), sqrt(1.0 - h))
}

/**
 * Projects [fix] onto the segment [a]→[b] in a local equirectangular frame
 * and returns the projection with [RouteProjection.distanceAlongRouteMeters]
 * set to the distance along THIS segment only (the caller adds the route
 * prefix it owns). Null never occurs for validated GeoPoints; the signature
 * keeps the segment loop uniform.
 */
internal fun projectOnSegment(
    a: GeoPoint,
    b: GeoPoint,
    fix: GeoPoint,
    segmentIndex: Int,
): RouteProjection? {
    val midLat = (a.latitude + b.latitude) / 2.0
    val mLat = METERS_PER_DEGREE_LATITUDE
    val mLon = METERS_PER_DEGREE_EQUATOR * cos(midLat * DEGREES_TO_RADIANS)

    // Local frame: x east, y north, origin at a.
    val bx = (b.longitude - a.longitude) * mLon
    val by = (b.latitude - a.latitude) * mLat
    val fx = (fix.longitude - a.longitude) * mLon
    val fy = (fix.latitude - a.latitude) * mLat

    val segmentLengthSquared = bx * bx + by * by
    if (segmentLengthSquared <= 0.0) {
        // Degenerate segment: the projection is point a itself.
        return RouteProjection(
            segmentIndex = segmentIndex,
            snappedPoint = a,
            distanceAlongRouteMeters = 0.0,
            offRouteMeters = sqrt(fx * fx + fy * fy),
        )
    }

    // Parameter t of the closest point on the infinite line, clamped to the segment.
    val t = (((fx * bx) + (fy * by)) / segmentLengthSquared).coerceIn(0.0, 1.0)

    val snappedLocalX = t * bx
    val snappedLocalY = t * by
    val dx = fx - snappedLocalX
    val dy = fy - snappedLocalY
    val offset = sqrt(dx * dx + dy * dy)

    val snapped =
        GeoPoint(
            latitude = a.latitude + snappedLocalY / mLat,
            longitude = a.longitude + snappedLocalX / mLon,
        )

    // Along-segment distance is computed geodesically so cumulative route
    // distance stays consistent with the total length.
    val alongSegment = haversineMeters(a, snapped)

    return RouteProjection(
        segmentIndex = segmentIndex,
        snappedPoint = snapped,
        distanceAlongRouteMeters = alongSegment,
        offRouteMeters = offset,
    )
}

// Sphere parameters shared by every distance helper in this file. Declared
// once so the cumulative table, the projection and the discontinuity check
// can never drift apart.
private const val DEGREES_TO_RADIANS: Double = 0.017453292519943295
private const val METERS_PER_DEGREE_EQUATOR: Double = 111_319.49
private const val METERS_PER_DEGREE_LATITUDE: Double = 111_319.49

/** WGS-84 mean earth radius, meters. */
private const val EARTH_RADIUS_METERS: Double = 6_371_008.8
