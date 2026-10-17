package com.riderapp.app.feature.map

import com.riderapp.app.feature.location.GeoPoint
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/**
 * Measured renderer viewport in physical pixels plus the insets an overlay may
 * cover (search entry at the top, status/preview surfaces at the bottom). The
 * shared [com.riderapp.app.feature.map.ui.MapSection] reports it on layout so
 * route preview can fit geometry without ever reading UI metrics itself.
 */
data class MapViewport(
    val widthPx: Int,
    val heightPx: Int,
    val paddingHorizontalPx: Int,
    val paddingVerticalPx: Int,
) {
    init {
        require(widthPx > 0) { "viewport width must be positive" }
        require(heightPx > 0) { "viewport height must be positive" }
        require(paddingHorizontalPx >= 0 && paddingVerticalPx >= 0) { "viewport padding must not be negative" }
    }

    /** Usable width after horizontal insets; at least a minimum strip must remain. */
    val usableWidthPx: Int get() = (widthPx - 2 * paddingHorizontalPx).coerceAtLeast(MIN_USABLE_PX)

    val usableHeightPx: Int get() = (heightPx - 2 * paddingVerticalPx).coerceAtLeast(MIN_USABLE_PX)

    override fun toString(): String = "MapViewport(${widthPx}x$heightPx, padding=$paddingHorizontalPx/$paddingVerticalPx)"

    companion object {
        /** Never attempt a fit into less than this strip. */
        const val MIN_USABLE_PX: Int = 64
    }
}

/**
 * Provider-neutral "fit these points into that viewport" math (brick 8 route
 * preview), so camera fitting stays testable without a map renderer and no
 * second camera authority is introduced — the result is applied through the
 * existing [MapCameraController.moveTo].
 *
 * Notes:
 * - Mercator world units are used for the fit, which is what slippy-map zoom
 *   levels are defined against, so the produced zoom matches provider cameras.
 * - Routes that cross the antimeridian are fitted on the wrapped span instead
 *   of the naive min/max, so the camera lands on the route rather than on the
 *   opposite side of the world.
 * - Every value is camera metadata (zoom/angles are non-identifying); the
 *   target point inherits [GeoPoint]'s coordinate redaction from
 *   [MapCameraPosition.toString].
 */
object MapCameraFit {
    /** Provider zoom ceiling: beyond this a fit stops being a meaningful fit. */
    const val MAX_ZOOM: Float = 20f

    /** Floor so a degenerate span never flips the camera to whole-world. */
    const val MIN_ZOOM: Float = 1f

    /** Street-level zoom used when a single point must simply be centred. */
    const val SINGLE_POINT_ZOOM: Float = 16f

    private const val TILE_SIZE = 256.0

    /**
     * Returns the camera position that shows every point inside [viewport]
     * with the given insets, or null when no fit is meaningful (empty input).
     */
    fun positionFor(
        points: List<GeoPoint>,
        viewport: MapViewport,
    ): MapCameraPosition? {
        if (points.isEmpty()) return null
        val first = points.first()
        if (points.size == 1) {
            return MapCameraPosition(target = first, zoom = SINGLE_POINT_ZOOM)
        }

        var minX = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        // Wrap detection: a naive min/max spans the wrong way once the points
        // sit on both sides of the antimeridian.
        val crossesAntimeridian = points.maxOf { it.longitude } - points.minOf { it.longitude } > 180.0
        points.forEach { point ->
            val longitude = if (crossesAntimeridian && point.longitude < 0.0) point.longitude + 360.0 else point.longitude
            val world = worldUnits(longitude, point.latitude)
            minX = min(minX, world.x)
            maxX = max(maxX, world.x)
            minY = min(minY, world.y)
            maxY = max(maxY, world.y)
        }

        val spanX = maxX - minX
        val spanY = maxY - minY
        val usableWidth = viewport.usableWidthPx.toDouble()
        val usableHeight = viewport.usableHeightPx.toDouble()

        val zoomX = if (spanX > 0.0) log2((usableWidth / spanX) / TILE_SIZE) else Double.MAX_VALUE
        val zoomY = if (spanY > 0.0) log2((usableHeight / spanY) / TILE_SIZE) else Double.MAX_VALUE
        val rawZoom = min(zoomX, zoomY)
        val zoom =
            when {
                rawZoom.isNaN() || rawZoom == Double.MAX_VALUE -> SINGLE_POINT_ZOOM
                rawZoom > MAX_ZOOM -> MAX_ZOOM
                rawZoom < MIN_ZOOM -> MIN_ZOOM
                else -> rawZoom.toFloat()
            }

        val center = geoPointFromWorld((minX + maxX) / 2.0, (minY + maxY) / 2.0, wraps = crossesAntimeridian)
        return MapCameraPosition(target = center, zoom = zoom)
    }

    private data class WorldPoint(
        val x: Double,
        val y: Double,
    )

    /** Web-Mercator normalised world units (x/y in [0, 1]). */
    private fun worldUnits(
        longitude: Double,
        latitude: Double,
    ): WorldPoint {
        val clampedLat = latitude.coerceIn(-85.05112878, 85.05112878)
        val latRad = clampedLat * PI / 180.0
        val x = (longitude + 180.0) / 360.0
        val y = 0.5 - ln(tan(PI / 4.0 + latRad / 2.0)) / (2.0 * PI)
        return WorldPoint(x, y)
    }

    private fun geoPointFromWorld(
        x: Double,
        y: Double,
        wraps: Boolean,
    ): GeoPoint {
        val normalisedX = if (wraps) (x % 1.0 + 1.0) % 1.0 else x.coerceIn(0.0, 1.0)
        val longitude = normalisedX * 360.0 - 180.0
        val latRad = 2.0 * atan(exp((0.5 - y.coerceIn(0.0, 1.0)) * 2.0 * PI)) - PI / 2.0
        val latitude = (latRad * 180.0 / PI).coerceIn(-90.0, 90.0)
        return GeoPoint(latitude = latitude, longitude = longitude.coerceIn(-180.0, 180.0))
    }
}
