package com.riderapp.app.feature.map

import com.riderapp.app.feature.location.GeoPoint

// Provider-independent map models (blueprint 02 §5 `MapRenderer`,
// brick 3 scope). Google Maps types (`LatLng`, `CameraPosition`,
// `GMSMapView`, …) must never appear here — they live inside the platform
// adapters only.
//
// Privacy invariant (D-019/D-020): every model that embeds a GeoPoint
// overrides toString() to redact coordinates. Zoom/bearing/tilt are
// non-identifying camera metadata and may render.
//
// Coordinates are validated once at the GeoPoint construction boundary;
// map models validate their own structural rules (non-blank ids, non-empty
// geometry, sane camera ranges) so a provider adapter can never be fed
// degenerate input.

/**
 * Camera/viewport position in provider-neutral terms. Bearing is degrees
 * clockwise from north; tilt is degrees from straight down (0 = overhead).
 */
data class MapCameraPosition(
    val target: GeoPoint,
    val zoom: Float,
    val bearingDegrees: Float = 0f,
    val tiltDegrees: Float = 0f,
) {
    init {
        // Provider-neutral envelope: the Maps SDKs clamp beyond this; anything
        // outside is programmer error at the contract boundary.
        require(zoom.isFinite() && zoom >= 0f && zoom <= 25f) {
            "zoom must be finite and within [0, 25]"
        }
        require(bearingDegrees.isFinite()) { "bearingDegrees must be finite" }
        require(tiltDegrees.isFinite() && tiltDegrees >= 0f && tiltDegrees <= 90f) {
            "tiltDegrees must be finite and within [0, 90]"
        }
    }

    /** Redacted: the target is a coordinate (D-019); camera angles are not sensitive. */
    override fun toString(): String = "MapCameraPosition(target=$target, zoom=$zoom, bearing=$bearingDegrees, tilt=$tiltDegrees)"

    companion object {
        /**
         * Neutral world overview (whole world, low zoom) used before any
         * explicit camera command. The (0,0) center is a deliberate void —
         * it is NOT the user's location, a home region, or anything
         * fabricated about the user (blueprint 04: no invented camera).
         */
        val NEUTRAL_WORLD = MapCameraPosition(target = GeoPoint(0.0, 0.0), zoom = 2f)
    }
}

/** A typed map marker. Rendering capability only — no sample/demo markers exist. */
data class MapMarker(
    /** Stable identity for keyed recomposition and future upserts. */
    val id: String,
    val position: GeoPoint,
    val title: String? = null,
) {
    init {
        require(id.isNotBlank()) { "marker id must not be blank" }
    }

    override fun toString(): String = "MapMarker(id=$id, position=$position, title=$title)"
}

/**
 * Visual role of a polyline so the renderer can keep the selected route
 * distinguishable from its alternatives by more than colour alone (blueprint
 * 01 §3.C: colour + width + pattern, never colour only).
 */
enum class MapPolylineKind {
    /** The currently selected route: strongest weight and contrast. */
    Selected,

    /** A provider-returned alternative: lighter, thinner, dashed. */
    Alternative,
}

/**
 * A typed polyline. Rendering capability only — callers pass genuine route
 * geometry (brick 8); fabricated/demo polylines remain forbidden.
 */
data class MapPolyline(
    val id: String,
    val points: List<GeoPoint>,
    val kind: MapPolylineKind = MapPolylineKind.Selected,
) {
    init {
        require(id.isNotBlank()) { "polyline id must not be blank" }
        require(points.isNotEmpty()) { "polyline must have at least one point" }
    }

    override fun toString(): String = "MapPolyline(id=$id, kind=$kind, points=${points.size}x GeoPoint(<redacted>))"
}

/** Semantic light/dark map styling, chosen from the app theme (never per-screen duplication). */
enum class MapStyle { Light, Dark }

/**
 * Single theme → map style mapping so every screen switches styles the same
 * way and the rule is unit-testable without UI.
 */
fun mapStyleFor(isDarkTheme: Boolean): MapStyle = if (isDarkTheme) MapStyle.Dark else MapStyle.Light

/**
 * Why the camera moved, mapped from provider callback reasons. App commands
 * (our explicit recenter) keep their status; user gestures end "centered"
 * claims and, in the future, cancel follow mode (blueprint 04 follow-mode).
 */
enum class MapCameraMoveReason { UserGesture, AppCommand }

/**
 * Honest capability/limitation set of the selected provider on this platform,
 * surfaced for diagnostics and later feature gating — not a marketing claim.
 */
data class MapCapabilities(
    val providerName: String,
    val supportsTilt: Boolean,
    val supportsRotation: Boolean,
    val supportsDarkStyle: Boolean,
)
