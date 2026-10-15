package com.riderapp.app.feature.location

import kotlinx.coroutines.flow.Flow

/**
 * Continuous foreground location stream (brick 7, D-042). Companion to the
 * one-shot [LocationProvider] — deliberately a separate seam so the
 * brick-2 one-shot contract stays untouched and live sharing opts in
 * explicitly.
 *
 * Contract rules:
 * - Foreground only: implementations must never register background
 *   listeners, never start a foreground service, and never request
 *   `ACCESS_BACKGROUND_LOCATION` (D-042).
 * - [fixStream] only produces fixes while the collector is active
 *   (typically the live-map screen is in the foreground); the stream ends
 *   or goes silent when the collector stops — it is not a background bus.
 * - Never fabricates coordinates: failures are [LocationResult.Failure]
 *   with a typed [LocationError]; a stale last-known fix (if any platform
 *   chooses to emit one at stream start) must carry
 *   [FixRecency.LastKnown].
 * - Implementations must honor rate/movement hints where the platform
 *   supports them, but the publish policy (5 s / 20 m / 30 s heartbeat)
 *   is enforced above this seam by the live-share session — this
 *   interface stays a raw fix stream.
 * - Raw coordinates must never be logged by implementations.
 */
interface LocationStreamProvider {
    /**
     * A cold stream of fixes. Collection starts platform tracking;
     * cancellation/exception stops it. The stream may complete normally
     * (e.g. permission revoked mid-stream surfaces as a final Failure
     * first). Emitting [LocationResult.Success] with
     * [FixRecency.LastKnown] is allowed for a bootstrap fix; subsequent
     * items should be [FixRecency.Current].
     */
    fun fixStream(): Flow<LocationResult>
}

/**
 * Explicit "not implemented on this platform yet" stream provider (desktop
 * and iOS in this build). Completes after a single typed
 * [LocationResult.Failure] — never fakes fixes.
 */
class UnavailableLocationStreamProvider(
    private val reason: String,
) : LocationStreamProvider {
    override fun fixStream(): Flow<LocationResult> =
        kotlinx.coroutines.flow.flow {
            emit(LocationResult.Failure(LocationError.PlatformUnavailable(reason)))
        }
}
