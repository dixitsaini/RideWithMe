package com.riderapp.app.feature.location

/**
 * Provider-independent location contract (blueprint 02 §5, blueprint D-002
 * provider boundaries at boundaries). Domain/presentation code depends only
 * on this interface; platform adapters implement it.
 *
 * Contract rules:
 * - Foreground permission only. [requestForegroundPermission] must be driven
 *   by an explicit user action (never on app open).
 * - Fix acquisition ([currentFix]/[lastKnownFix]) is on-demand; this brick
 *   never starts continuous tracking and never creates ride/navigation state.
 * - Never fabricates coordinates: every failure path returns a typed
 *   [LocationError]. A stale last-known fix is returned as a fix with
 *   [FixRecency.LastKnown] — never as [FixRecency.Current].
 * - Raw coordinates must never be logged by implementations.
 */
interface LocationProvider {
    /** Current foreground permission state. Cheap; safe to call any time. */
    suspend fun permissionStatus(): PermissionStatus

    /**
     * Shows the platform permission prompt (via the platform bridge) and
     * returns the resulting state. Call only after user education/consent.
     */
    suspend fun requestForegroundPermission(): PermissionStatus

    /** Whether device-level location services are enabled. */
    suspend fun servicesStatus(): LocationServicesStatus

    /**
     * Requests a current (fresh) fix. On [LocationError.Timeout] or
     * [LocationError.NoFixAvailable] callers may fall back to [lastKnownFix].
     */
    suspend fun currentFix(): LocationResult

    /**
     * Last known fix, honestly marked [FixRecency.LastKnown] with its original
     * timestamp. [LocationResult.Failure(LocationError.NoFixAvailable)] when
     * the platform has none.
     */
    suspend fun lastKnownFix(): LocationResult
}

/**
 * Platform bridge for opening system Settings screens (permission recovery
 * and location-services recovery). Returns false when the platform could not
 * perform it — callers must not pretend it succeeded.
 */
interface SettingsOpener {
    /** App-specific settings page (permission recovery). */
    fun openAppSettings(): Boolean

    /** Device location-services settings page. */
    fun openLocationSettings(): Boolean
}

/**
 * Explicit, documented "not implemented on this platform yet" provider
 * (blueprint 02 §7 honesty, brick-2 iOS/desktop). Returns typed
 * [LocationError.PlatformUnavailable] for fixes and [PermissionStatus.NotSupported]
 * for permission — never fake coordinates or a fake granted state.
 */
class UnavailableLocationProvider(
    private val reason: String,
) : LocationProvider {
    override suspend fun permissionStatus(): PermissionStatus = PermissionStatus.NotSupported(reason)

    override suspend fun requestForegroundPermission(): PermissionStatus = PermissionStatus.NotSupported(reason)

    override suspend fun servicesStatus(): LocationServicesStatus = LocationServicesStatus.Unknown

    override suspend fun currentFix(): LocationResult = LocationResult.Failure(LocationError.PlatformUnavailable(reason))

    override suspend fun lastKnownFix(): LocationResult = LocationResult.Failure(LocationError.PlatformUnavailable(reason))
}

/** Settings opener for platforms without a Settings bridge yet. Honest false. */
object UnavailableSettingsOpener : SettingsOpener {
    override fun openAppSettings(): Boolean = false

    override fun openLocationSettings(): Boolean = false
}
