package com.riderapp.app.feature.destination.data

import com.riderapp.app.feature.destination.domain.RouteError
import com.riderapp.app.feature.destination.domain.RouteOption
import com.riderapp.app.feature.destination.domain.RouteProvider
import com.riderapp.app.feature.destination.domain.RouteRequest
import com.riderapp.app.feature.destination.domain.TravelMode
import kotlinx.coroutines.CancellationException

/**
 * [RouteProvider] over the Google Routes API `computeRoutes` endpoint (brick 8).
 *
 * Security posture (D-043): the key travels in `X-Goog-Api-Key` from the
 * device, restricted in Google Cloud to this Android app (package + signing
 * SHA-1 via `X-Android-Package`/`X-Android-Cert`) *and* to the Routes API. The
 * provider refuses to call the endpoint until the build carries
 * `ROUTES_MOBILE_RESTRICTION_VERIFIED=true`, i.e. the owner has confirmed
 * Google rejects a request with the wrong Android identifiers — the check
 * Google's security best practices call out before any direct mobile call.
 * Until that confirmation the key would be an effectively unrestricted client
 * key, and this app never sends one.
 *
 * The live integration is intentionally untested: it needs a real key, a real
 * network and a real Android package/cert. It reports configured-or-not; it
 * is never claimed as verified-working.
 */
class GoogleRoutesRouteProvider(
    private val config: RoutesApiConfig,
    private val transport: RoutesTransport,
) : RouteProvider {
    override val supportedTravelModes: Set<TravelMode> = TravelMode.entries.toSet()

    override suspend fun calculateRoute(request: RouteRequest): Result<List<RouteOption>> {
        config.refuseReason()?.let { return Result.failure(RouteError.NotConfigured(reason = it)) }
        val response =
            try {
                transport.post(buildRequest(request))
            } catch (e: RoutesTransportException) {
                return Result.failure(
                    when (e.kind) {
                        // Transport failures never carry the URL, headers or
                        // payload: the typed error is the whole message.
                        RoutesTransportException.Kind.Timeout -> RouteError.Timeout()

                        RoutesTransportException.Kind.Network -> RouteError.NetworkError()
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return Result.failure(RouteError.Unknown(cause = e))
            }
        return mapResponse(response.statusCode, response.body, request.travelMode)
    }

    private fun buildRequest(request: RouteRequest): RoutesHttpRequest {
        val apiKey = requireNotNull(config.apiKey)
        val androidPackage = requireNotNull(config.androidPackage)
        val androidCert = requireNotNull(config.androidCertSha1)
        return RoutesHttpRequest(
            url = RoutesWire.COMPUTE_ROUTES_URL,
            headers =
                mapOf(
                    RoutesWire.API_KEY_HEADER to apiKey,
                    RoutesWire.FIELD_MASK_HEADER to RoutesWire.FIELD_MASK,
                    RoutesWire.ANDROID_PACKAGE_HEADER to androidPackage,
                    RoutesWire.ANDROID_CERT_HEADER to androidCert,
                ),
            body =
                RoutesWire.buildRequestBody(
                    originLat = request.origin.point.latitude,
                    originLng = request.origin.point.longitude,
                    destinationLat = request.destination.point.latitude,
                    destinationLng = request.destination.point.longitude,
                    travelMode = request.travelMode,
                    // Brick 8 offers a real choice between genuinely different
                    // routes; alternatives are never invented client-side.
                    computeAlternatives = true,
                ),
        )
    }

    private fun mapResponse(
        statusCode: Int,
        body: String,
        travelMode: TravelMode,
    ): Result<List<RouteOption>> {
        if (statusCode in 200..299) {
            return try {
                Result.success(RoutesWire.parseRoutes(body, travelMode))
            } catch (e: RouteError) {
                Result.failure(e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(RouteError.MalformedResponse(debugDetails = e::class.simpleName))
            }
        }
        return Result.failure(RoutesWire.errorFrom(statusCode, body))
    }
}
