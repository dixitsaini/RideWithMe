package com.riderapp.app.feature.location

/**
 * Provider-independent location models (blueprint 02 §5 `LocationProvider`,
 * blueprint D-011 privacy). No Android/iOS/vendor types may appear here.
 *
 * Privacy invariant (D-019): [GeoPoint] and anything embedding it must never
 * expose raw coordinates through `toString()` — accidental logging of a model
 * is a supported-but-sanitized path, not a leak. Regression-tested in
 * `LocationPrivacyTest`.
 */
data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
) {
    init {
        // Range validation at the single coordinate boundary (brick 3 / D-020).
        // Every producer — platform fix mappers, the map renderer adapter,
        // future search/route data — constructs through here, so out-of-range
        // input fails fast as programmer error instead of rendering the wrong
        // place. Messages are static on purpose: an exception string must never
        // carry the coordinate values (D-019).
        require(latitude.isFinite() && latitude >= -90.0 && latitude <= 90.0) {
            "latitude must be finite and within [-90, 90]"
        }
        require(longitude.isFinite() && longitude >= -180.0 && longitude <= 180.0) {
            "longitude must be finite and within [-180, 180]"
        }
    }

    /** Deliberately redacts coordinates: generated toString would leak them. */
    override fun toString(): String = "GeoPoint(<redacted>)"
}

/** Precision level actually granted by the platform, when it distinguishes. */
enum class LocationPrecision { Precise, Approximate }

/**
 * Foreground location permission state. Kept separate from service state and
 * fix availability (blueprint 02 §7: never collapse into one Boolean).
 */
sealed interface PermissionStatus {
    /** No foreground request has been made yet in this install/session. */
    data object NotRequested : PermissionStatus

    data class Granted(
        val precision: LocationPrecision,
    ) : PermissionStatus

    /** Denied; the platform may still show the prompt again. */
    data object Denied : PermissionStatus

    /** Denied such that only system Settings can change it. */
    data object DeniedForever : PermissionStatus

    /**
     * This platform build has no location implementation yet (e.g. iOS in
     * brick 2). Never faked as granted or denied.
     */
    data class NotSupported(
        val reason: String,
    ) : PermissionStatus
}

/** Whether the *device* location services (GPS etc.) are on. Separate from permission. */
enum class LocationServicesStatus { Enabled, Disabled, Unknown }

/** Where a fix came from, mapped to provider-independent names. */
enum class FixSource { Gps, Network, Fused, Other, Unknown }

/** Current fix vs last-known fix — surfaced separately to the UI. */
enum class FixRecency { Current, LastKnown }

/**
 * A single location fix. Carries accuracy, timestamp, source and recency so
 * the UI can state freshness honestly. `toString` inherits the coordinate
 * redaction from [point]; accuracy/timestamp/source are not sensitive.
 */
data class LocationFix(
    val point: GeoPoint,
    /** Horizontal accuracy radius in meters (platform-reported). */
    val accuracyMeters: Float,
    /** Wall-clock time of the fix (epoch millis) from [com.riderapp.app.core.common.AppClock]-compatible time. */
    val timestampMillis: Long,
    val source: FixSource,
    val recency: FixRecency,
)

/** Location failures mapped to recoverable, honest outcomes. */
sealed interface LocationError {
    data object PermissionDenied : LocationError

    data object PermissionDeniedForever : LocationError

    /** Device location services are off. */
    data object ServicesDisabled : LocationError

    /** The current-fix request timed out with no fix. */
    data object Timeout : LocationError

    /** No fix exists (e.g. last-known is null, cold start with no GPS yet). */
    data object NoFixAvailable : LocationError

    /** Platform/provider failure (e.g. Google Play services unavailable). Recoverable via retry. */
    data class ProviderFailure(
        val reason: String,
    ) : LocationError

    /** Location contract resolved to an unavailable platform implementation. */
    data class PlatformUnavailable(
        val reason: String,
    ) : LocationError
}

/** Result of a fix request; failures carry a typed, non-sensitive reason. */
sealed interface LocationResult {
    data class Success(
        val fix: LocationFix,
    ) : LocationResult

    data class Failure(
        val error: LocationError,
    ) : LocationResult
}
