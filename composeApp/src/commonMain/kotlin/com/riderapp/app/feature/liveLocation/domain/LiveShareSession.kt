package com.riderapp.app.feature.liveLocation.domain

import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationError
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationResult
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.LocationStreamProvider
import com.riderapp.app.feature.location.PermissionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.concurrent.Volatile

/**
 * Events emitted by [LiveShareSession.share]. Pure domain vocabulary —
 * no platform types. The ViewModel maps these to UI state.
 */
sealed interface ShareEvent {
    /** First fix of the session was accepted by storage. */
    data object SessionStarted : ShareEvent

    /** A fix was published under the [LiveLocationPolicy] rules. */
    data class Published(
        val location: SharedRiderLocation,
    ) : ShareEvent

    /** Sharing stopped cleanly (user request or stream ended after start). */
    data object Stopped : ShareEvent

    /** Terminal failure; the session must not be resumed without action. */
    data class Failed(
        val error: LiveLocationError,
    ) : ShareEvent
}

/**
 * Orchestrates one foreground-only live-share session (brick 7, D-042).
 *
 * Responsibilities:
 * - Pre-check permission + device services before subscribing to the
 *   platform stream (failures are typed, never silent).
 * - Collect the platform [LocationStreamProvider], gate each fix through
 *   [LiveLocationPolicy.shouldPublish], and publish accepted fixes through
 *   [LiveLocationRepository].
 * - Stop on: explicit [stop], stream completion/failure, a typed publish
 *   failure (e.g. ride ended / membership lost), or the caller cancelling
 *   collection (typically ViewModel scope / lifecycle ON_STOP) — the last
 *   is a silent abort, since the collector is already gone.
 *
 * Not in scope: background execution, history, notifications, or any UI.
 * The session is a cold [Flow]: collection is the "start" signal, so the
 * caller owns the coroutine scope and lifetime (no internal scope).
 */
class LiveShareSession(
    private val locationProvider: LocationProvider,
    private val streamProvider: LocationStreamProvider,
    private val repository: LiveLocationRepository,
) {
    /**
     * Set by [stop] (any thread); observed between stream items by the
     * collecting coroutine. Kotlin 2.x common [Volatile].
     */
    @Volatile
    private var stopRequested: Boolean = false

    /**
     * Requests a clean stop. Safe to call from any thread; the in-flight
     * [share] flow observes it between items and emits [ShareEvent.Stopped]
     * then completes. Calling before a session starts only arms the next
     * session's initial check — [share] clears the flag on start.
     */
    fun stop() {
        stopRequested = true
    }

    /**
     * Runs one share session for [groupId] / the caller's [uid] /
     * the active ride's [rideStartedAtMillis]. Cold: nothing happens until
     * collected; cancelling the collecting coroutine is an immediate,
     * silent abort (no terminal event — the collector is gone).
     *
     * Always emits exactly one terminal event ([ShareEvent.Stopped] or
     * [ShareEvent.Failed]) unless collection is cancelled. Intermediate
     * [ShareEvent.Published] events appear after each accepted write, and
     * [ShareEvent.SessionStarted] precedes the first publish.
     */
    fun share(
        groupId: String,
        uid: String,
        rideStartedAtMillis: Long,
    ): Flow<ShareEvent> =
        flow {
            stopRequested = false

            // --- pre-checks (before any stream subscription) -----------------
            val permission = locationProvider.permissionStatus()
            if (permission !is PermissionStatus.Granted) {
                emit(
                    ShareEvent.Failed(
                        when (permission) {
                            is PermissionStatus.NotSupported -> {
                                LiveLocationError.PlatformUnavailable(permission.reason)
                            }

                            else -> {
                                LiveLocationError.PermissionDenied()
                            }
                        },
                    ),
                )
                return@flow
            }
            if (locationProvider.servicesStatus() == LocationServicesStatus.Disabled) {
                emit(ShareEvent.Failed(LiveLocationError.ServicesDisabled()))
                return@flow
            }

            // --- publish loop ------------------------------------------------
            var lastPublishedAtMillis: Long? = null
            var lastPublishedPoint: GeoPoint? = null
            var started = false

            try {
                streamProvider.fixStream().collect { result ->
                    if (stopRequested) throw Terminal(ShareEvent.Stopped)
                    when (result) {
                        is LocationResult.Failure -> {
                            throw Terminal(ShareEvent.Failed(result.error.toLiveLocationError()))
                        }

                        is LocationResult.Success -> {
                            val fix = result.fix
                            val should =
                                LiveLocationPolicy.shouldPublish(
                                    lastPublishedAtMillis = lastPublishedAtMillis,
                                    lastPublishedPoint = lastPublishedPoint,
                                    nowMillis = fix.timestampMillis,
                                    fix = fix,
                                )
                            if (!should) return@collect

                            val candidate =
                                SharedRiderLocation(
                                    uid = uid,
                                    point = fix.point,
                                    accuracyMeters = fix.accuracyMeters,
                                    updatedAtMillis = fix.timestampMillis,
                                    rideStartedAtMillis = rideStartedAtMillis,
                                )
                            val publishResult = repository.publish(groupId, candidate)
                            val publishError = publishResult.exceptionOrNull()
                            if (publishResult.isFailure) {
                                throw Terminal(
                                    ShareEvent.Failed(
                                        publishError as? LiveLocationError
                                            ?: LiveLocationError.Unknown(
                                                debugDetails = publishError?.let { it::class.simpleName },
                                                cause = publishError,
                                            ),
                                    ),
                                )
                            }
                            lastPublishedAtMillis = fix.timestampMillis
                            lastPublishedPoint = fix.point
                            if (!started) {
                                started = true
                                emit(ShareEvent.SessionStarted)
                            }
                            emit(ShareEvent.Published(candidate))
                        }
                    }
                }
                // Stream completed without failure (platform ended tracking).
                if (stopRequested || started) {
                    emit(ShareEvent.Stopped)
                } else {
                    // Stream produced no items at all — surface honestly.
                    emit(ShareEvent.Failed(LiveLocationError.ProviderFailure("No location updates received")))
                }
            } catch (e: Terminal) {
                emit(e.event)
            } catch (e: Exception) {
                // Any non-Terminal exception escaping the stream is an honest
                // terminal failure — never a silent session death.
                if (e is kotlin.coroutines.cancellation.CancellationException) throw e
                emit(
                    ShareEvent.Failed(
                        LiveLocationError.Unknown(
                            debugDetails = e::class.simpleName,
                            cause = e,
                        ),
                    ),
                )
            }
        }

    /** Internal control-flow signal; never crosses the public boundary. */
    private class Terminal(
        val event: ShareEvent,
    ) : Exception()
}

/** Platform [LocationError] → domain [LiveLocationError]. */
private fun LocationError.toLiveLocationError(): LiveLocationError =
    when (this) {
        LocationError.PermissionDenied -> LiveLocationError.PermissionDenied()
        LocationError.PermissionDeniedForever -> LiveLocationError.PermissionDenied()
        LocationError.ServicesDisabled -> LiveLocationError.ServicesDisabled()
        LocationError.Timeout -> LiveLocationError.ProviderFailure("Timeout")
        LocationError.NoFixAvailable -> LiveLocationError.ProviderFailure("NoFixAvailable")
        is LocationError.ProviderFailure -> LiveLocationError.ProviderFailure(reason, debugDetails = reason)
        is LocationError.PlatformUnavailable -> LiveLocationError.PlatformUnavailable(reason)
    }
