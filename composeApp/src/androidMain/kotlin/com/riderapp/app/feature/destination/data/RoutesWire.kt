package com.riderapp.app.feature.destination.data

import com.riderapp.app.feature.destination.domain.RouteError
import com.riderapp.app.feature.destination.domain.RouteManeuver
import com.riderapp.app.feature.destination.domain.RouteOption
import com.riderapp.app.feature.destination.domain.RouteStep
import com.riderapp.app.feature.destination.domain.TravelMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Wire shapes for the Routes API `computeRoutes` call, kept out of the
 * provider class so every mapping rule is unit-testable with fixed payloads
 * (brick 8).
 *
 * Privacy (D-019): the request body embeds the trip's origin/destination and
 * the response embeds its geometry. Nothing in this file logs either, and every
 * failure message is static — a payload never appears in an exception string.
 */
internal object RoutesWire {
    const val COMPUTE_ROUTES_URL: String = "https://routes.googleapis.com/directions/v2:computeRoutes"

    /**
     * Google's own recommended production mask plus the turn-by-turn step
     * fields navigation needs (brick 9). Distance, duration and the encoded
     * polyline serve the preview; the leg/step fields serve the navigation
     * session. Requesting them in the same calculation means the previewed
     * route and the navigated route are byte-for-byte the same geometry —
     * never a second request that could return a different route.
     *
     * Traffic-aware fields are still not requested: this app computes its own
     * progress and does not claim provider traffic data.
     */
    const val FIELD_MASK: String =
        "routes.distanceMeters,routes.duration,routes.polyline.encodedPolyline," +
            "routes.legs.steps.distanceMeters,routes.legs.steps.staticDuration," +
            "routes.legs.steps.polyline.encodedPolyline,routes.legs.steps.navigationInstruction"

    const val API_KEY_HEADER: String = "X-Goog-Api-Key"
    const val FIELD_MASK_HEADER: String = "X-Goog-FieldMask"
    const val ANDROID_PACKAGE_HEADER: String = "X-Android-Package"
    const val ANDROID_CERT_HEADER: String = "X-Android-Cert"

    private const val MAX_RESPONSE_ROUTES: Int = 5
    private val durationPattern = Regex("^(\\d+)(?:\\.\\d+)?s$")

    /** Provider-independent mode → the API's `RouteTravelMode` wire name. */
    fun wireTravelMode(travelMode: TravelMode): String =
        when (travelMode) {
            TravelMode.Drive -> "DRIVE"
            TravelMode.TwoWheeler -> "TWO_WHEELER"
            TravelMode.Walking -> "WALK"
            TravelMode.Bicycle -> "BICYCLE"
        }

    /** Request body. Alternatives are requested so the preview can offer a real choice. */
    fun buildRequestBody(
        originLat: Double,
        originLng: Double,
        destinationLat: Double,
        destinationLng: Double,
        travelMode: TravelMode,
        computeAlternatives: Boolean,
    ): String =
        buildString {
            append('{')
            append("\"origin\":{\"location\":{\"latLng\":{\"latitude\":")
            append(originLat)
            append(",\"longitude\":")
            append(originLng)
            append("}}},")
            append("\"destination\":{\"location\":{\"latLng\":{\"latitude\":")
            append(destinationLat)
            append(",\"longitude\":")
            append(destinationLng)
            append("}}},")
            append("\"travelMode\":\"")
            append(wireTravelMode(travelMode))
            append('"')
            if (computeAlternatives) append(",\"computeAlternativeRoutes\":true")
            append('}')
        }

    /**
     * Decodes a successful response into real, coordinate-validated route
     * options in the provider's own order (first = primary).
     *
     * @throws RouteError.MalformedResponse when the payload is not the shape
     *   this mask asked for, or when a route's geometry cannot be decoded — a
     *   half-readable payload never becomes a half-drawn route.
     */
    fun parseRoutes(
        body: String,
        travelMode: TravelMode,
    ): List<RouteOption> {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull()
        val routes =
            (root as? JsonObject)?.get("routes") as? JsonArray
                ?: throw RouteError.MalformedResponse(debugDetails = "response missing routes array")
        if (routes.size > MAX_RESPONSE_ROUTES) {
            throw RouteError.MalformedResponse(debugDetails = "response exceeded route budget")
        }
        if (routes.isEmpty()) {
            // The API returns an empty array only when nothing connects the
            // endpoints; that is a real "no route", not a decode failure.
            throw RouteError.NoRouteFound()
        }
        return routes.mapIndexed { index, element -> parseRoute(index, element, travelMode) }
    }

    /**
     * Maps an error response to a typed failure. Uses the documented
     * `error.status` enum when present and falls back to the HTTP status.
     * Never echoes the provider's message (it may echo addresses).
     */
    fun errorFrom(
        statusCode: Int,
        body: String,
    ): RouteError {
        val status = errorStatusName(body)
        return when (status) {
            "INVALID_ARGUMENT",
            "FAILED_PRECONDITION",
            -> {
                RouteError.InvalidRequest()
            }

            "NOT_FOUND" -> {
                RouteError.NoRouteFound()
            }

            "UNAUTHENTICATED",
            "PERMISSION_DENIED",
            -> {
                RouteError.ConfigurationError()
            }

            "RESOURCE_EXHAUSTED" -> {
                RouteError.QuotaExceeded()
            }

            "UNAVAILABLE" -> {
                RouteError.NetworkError()
            }

            else -> {
                when (statusCode) {
                    400, 404 -> RouteError.InvalidRequest()
                    401, 403 -> RouteError.ConfigurationError()
                    429 -> RouteError.QuotaExceeded()
                    in 500..599 -> RouteError.NetworkError()
                    else -> RouteError.Unknown(debugDetails = "http $statusCode")
                }
            }
        }
    }

    private fun errorStatusName(body: String): String? {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val error = root.get("error") as? JsonObject ?: return null
        return (error.get("status") as? JsonPrimitive)?.contentOrNull
    }

    private fun parseRoute(
        index: Int,
        element: JsonElement,
        travelMode: TravelMode,
    ): RouteOption {
        val route =
            element as? JsonObject
                ?: throw RouteError.MalformedResponse(debugDetails = "route entry is not an object")
        val encodedPolyline =
            polylineEncoded(route)
                ?: throw RouteError.MalformedResponse(debugDetails = "route missing encoded polyline")
        val points =
            try {
                PolylineCodec.decode(encodedPolyline)
            } catch (e: PolylineDecodeException) {
                throw RouteError.MalformedResponse(debugDetails = "route polyline undecodable")
            }
        return RouteOption(
            id = "route-$index",
            points = points,
            distanceMeters = longField(route, "distanceMeters"),
            durationSeconds = durationSeconds(route),
            travelMode = travelMode,
            steps = parseSteps(route),
        )
    }

    /**
     * Decodes the route's turn-by-turn steps (brick 9). Legs are flattened in
     * order; a step missing its geometry is skipped rather than rendered as a
     * zero-length maneuver — a step the app cannot locate on the map is worse
     * than no step at all. A route with no steps at all is valid (navigation
     * degrades to distance-only guidance, never a fabricated instruction).
     */
    private fun parseSteps(route: JsonObject): List<RouteStep> {
        val legs = route["legs"] as? JsonArray ?: return emptyList()
        val steps = mutableListOf<RouteStep>()
        var stepIndex = 0
        for (legElement in legs) {
            val leg = legElement as? JsonObject ?: continue
            val legSteps = leg["steps"] as? JsonArray ?: continue
            for (stepElement in legSteps) {
                val stepObject = stepElement as? JsonObject ?: continue
                val thisIndex = stepIndex
                stepIndex += 1
                val encoded = polylineEncoded(stepObject) ?: continue
                val stepPoints =
                    try {
                        PolylineCodec.decode(encoded)
                    } catch (e: PolylineDecodeException) {
                        continue
                    }
                steps +=
                    RouteStep(
                        id = "step-$thisIndex",
                        instruction = instructionText(stepObject),
                        maneuver = maneuverOf(stepObject),
                        distanceMeters = longField(stepObject, "distanceMeters"),
                        points = stepPoints,
                    )
            }
        }
        return steps
    }

    /** Provider instruction text; null when absent or blank. */
    private fun instructionText(step: JsonObject): String? {
        val navigation = step["navigationInstruction"] as? JsonObject ?: return null
        return (navigation["instructions"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }

    /**
     * Maps the provider's `Maneuver` enum to the app's provider-independent
     * [RouteManeuver]. An unrecognized value maps to [RouteManeuver.Unknown]
     * — never guessed into a near-miss icon (blueprint: never fabricate).
     */
    private fun maneuverOf(step: JsonObject): RouteManeuver {
        val navigation = step["navigationInstruction"] as? JsonObject ?: return RouteManeuver.Unknown
        val raw = (navigation["maneuver"] as? JsonPrimitive)?.contentOrNull ?: return RouteManeuver.Unknown
        return when (raw) {
            "DEPART" -> RouteManeuver.Depart
            "STRAIGHT" -> RouteManeuver.Straight
            "TURN_SLIGHT_LEFT" -> RouteManeuver.TurnSlightLeft
            "TURN_LEFT" -> RouteManeuver.TurnLeft
            "TURN_SHARP_LEFT" -> RouteManeuver.TurnSharpLeft
            "TURN_SLIGHT_RIGHT" -> RouteManeuver.TurnSlightRight
            "TURN_RIGHT" -> RouteManeuver.TurnRight
            "TURN_SHARP_RIGHT" -> RouteManeuver.TurnSharpRight
            "UTURN_LEFT" -> RouteManeuver.UTurnLeft
            "UTURN_RIGHT" -> RouteManeuver.UTurnRight
            "ROUNDABOUT_LEFT", "ROUNDABOUT_RIGHT" -> RouteManeuver.Roundabout
            "MERGE" -> RouteManeuver.Merge
            "FORK_LEFT", "FORK_RIGHT" -> RouteManeuver.Fork
            "RAMP_LEFT", "RAMP_RIGHT" -> RouteManeuver.Ramp
            "FERRY" -> RouteManeuver.Ferry
            "ARRIVE" -> RouteManeuver.Arrive
            else -> RouteManeuver.Unknown
        }
    }

    private fun polylineEncoded(route: JsonObject): String? {
        val polyline = route.get("polyline") as? JsonObject ?: return null
        return (polyline.get("encodedPolyline") as? JsonPrimitive)?.contentOrNull
    }

    private fun longField(
        route: JsonObject,
        key: String,
    ): Long? {
        val primitive = route.get(key) as? JsonPrimitive ?: return null
        return primitive.longOrNull ?: primitive.contentOrNull?.toLongOrNull()
    }

    /** Protobuf Duration string ("165s"); null when absent or unreadable. */
    private fun durationSeconds(route: JsonObject): Long? {
        val raw = (route.get("duration") as? JsonPrimitive)?.contentOrNull ?: return null
        val match = durationPattern.matchEntire(raw) ?: return null
        return match.groupValues[1].toLongOrNull()
    }
}
