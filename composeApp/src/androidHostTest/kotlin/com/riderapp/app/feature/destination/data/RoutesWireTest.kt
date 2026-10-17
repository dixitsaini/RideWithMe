package com.riderapp.app.feature.destination.data

import com.riderapp.app.feature.destination.domain.RouteError
import com.riderapp.app.feature.destination.domain.TravelMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Routes API wire contract (brick 8 §4). Fixed payloads, no network: the
 * mapping rules are what could silently break a live integration later.
 */
class RoutesWireTest {
    /** A valid two-point polyline for the fixture endpoints. */
    private val twoPointPolyline = "_p~iF~ps|U_ulLnnqC"

    private fun routeJson(
        polyline: String? = twoPointPolyline,
        distanceMeters: Long? = 5_000,
        duration: String? = "900s",
    ): String =
        buildString {
            append("{\"routes\":[{\"distanceMeters\":")
            append(distanceMeters ?: "null")
            append(",\"duration\":\"")
            append(duration)
            append("\",\"polyline\":{\"encodedPolyline\":\"")
            append(polyline)
            append("\"}}]}")
        }

    // --- travel modes ---------------------------------------------------------

    @Test
    fun `walking maps to the API's WALK enum not WALKING`() {
        assertEquals("WALK", RoutesWire.wireTravelMode(TravelMode.Walking))
    }

    @Test
    fun `every travel mode maps to its documented wire name`() {
        assertEquals("DRIVE", RoutesWire.wireTravelMode(TravelMode.Drive))
        assertEquals("TWO_WHEELER", RoutesWire.wireTravelMode(TravelMode.TwoWheeler))
        assertEquals("BICYCLE", RoutesWire.wireTravelMode(TravelMode.Bicycle))
    }

    // --- request body ---------------------------------------------------------

    @Test
    fun `request body carries both endpoints the mode and the alternatives flag`() {
        val body = RoutesWire.buildRequestBody(12.90, 77.50, 13.00, 77.65, TravelMode.Walking, computeAlternatives = true)

        assertTrue(body.contains("\"travelMode\":\"WALK\""))
        assertTrue(body.contains("\"latitude\":12.9"))
        assertTrue(body.contains("\"longitude\":77.65"), "destination coordinates must be sent")
        assertTrue(body.contains("\"computeAlternativeRoutes\":true"))
    }

    @Test
    fun `alternatives flag is omitted when not requested`() {
        val body = RoutesWire.buildRequestBody(12.90, 77.50, 13.00, 77.65, TravelMode.Drive, computeAlternatives = false)

        assertFalse(body.contains("computeAlternativeRoutes"), "the flag must be absent, not false")
    }

    @Test
    fun `field mask requests preview geometry and navigation steps`() {
        // Regression guard: a wrong field name here yields an empty geometry
        // array that looks like "no route" rather than a decode error. Brick 9
        // extends the brick-8 mask with the step fields navigation needs, in
        // the SAME calculation, so the previewed route and the navigated route
        // are the same geometry — never a second request that could diverge.
        assertEquals(
            "routes.distanceMeters,routes.duration,routes.polyline.encodedPolyline," +
                "routes.legs.steps.distanceMeters,routes.legs.steps.staticDuration," +
                "routes.legs.steps.polyline.encodedPolyline,routes.legs.steps.navigationInstruction",
            RoutesWire.FIELD_MASK,
        )
    }

    // --- response parsing -----------------------------------------------------

    @Test
    fun `parses distance duration and decoded geometry`() {
        val options = RoutesWire.parseRoutes(routeJson(), TravelMode.Walking)

        assertEquals(1, options.size)
        val option = options.single()
        assertEquals(5_000L, option.distanceMeters)
        assertEquals(900L, option.durationSeconds)
        assertEquals(TravelMode.Walking, option.travelMode)
        assertTrue(option.points.size >= 2, "a parsed route must have real geometry")
    }

    @Test
    fun `multiple routes preserve provider order`() {
        val body =
            """
            {"routes":[
              {"polyline":{"encodedPolyline":"$twoPointPolyline"}},
              {"polyline":{"encodedPolyline":"$twoPointPolyline"}}
            ]}
            """.trimIndent()

        val options = RoutesWire.parseRoutes(body, TravelMode.Drive)

        assertEquals(2, options.size)
        assertEquals("route-0", options[0].id, "index 0 is the primary")
        assertEquals("route-1", options[1].id)
    }

    @Test
    fun `absent distance and duration become null not fabricated zeros`() {
        val options = RoutesWire.parseRoutes(routeJson(distanceMeters = null, duration = null), TravelMode.Drive)

        assertEquals(null, options.single().distanceMeters)
        assertEquals(null, options.single().durationSeconds)
    }

    @Test
    fun `empty routes array is NoRouteFound not a decode failure`() {
        val error = assertFailsWith<RouteError> { RoutesWire.parseRoutes("{\"routes\":[]}", TravelMode.Drive) }
        assertTrue(error is RouteError.NoRouteFound, "an empty answer is honest no-route, not malformed")
    }

    @Test
    fun `missing routes array is malformed not no-route`() {
        val error = assertFailsWith<RouteError> { RoutesWire.parseRoutes("{\"other\":1}", TravelMode.Drive) }
        assertTrue(error is RouteError.MalformedResponse)
    }

    @Test
    fun `undecodable polyline rejects the whole payload`() {
        // A single point is not a route; the codec refuses and so must the parser.
        val error = assertFailsWith<RouteError> { RoutesWire.parseRoutes(routeJson(polyline = "_p~iF~ps|U"), TravelMode.Drive) }
        assertTrue(error is RouteError.MalformedResponse, "bad geometry must never become a half-drawn route")
    }

    @Test
    fun `missing polyline is malformed`() {
        val error = assertFailsWith<RouteError> { RoutesWire.parseRoutes(routeJson(polyline = null), TravelMode.Drive) }
        assertTrue(error is RouteError.MalformedResponse)
    }

    @Test
    fun `route budget is enforced`() {
        val routes = (0..5).joinToString(",") { "{\"polyline\":{\"encodedPolyline\":\"$twoPointPolyline\"}}" }
        val error = assertFailsWith<RouteError> { RoutesWire.parseRoutes("{\"routes\":[$routes]}", TravelMode.Drive) }
        assertTrue(error is RouteError.MalformedResponse, "an oversized payload is refused, not partially parsed")
    }

    @Test
    fun `duration with a fractional second is truncated not rejected`() {
        val options = RoutesWire.parseRoutes(routeJson(duration = "900.5s"), TravelMode.Drive)
        assertEquals(900L, options.single().durationSeconds)
    }

    @Test
    fun `malformed duration is ignored rather than guessed`() {
        val options = RoutesWire.parseRoutes(routeJson(duration = "about 15 minutes"), TravelMode.Drive)
        assertEquals(null, options.single().durationSeconds, "an unreadable duration stays null")
    }

    // --- error mapping --------------------------------------------------------

    @Test
    fun `documented status enum takes precedence over the HTTP status`() {
        val body = "{\"error\":{\"code\":403,\"message\":\"denied\",\"status\":\"RESOURCE_EXHAUSTED\"}}"
        val error = RoutesWire.errorFrom(statusCode = 403, body = body)
        assertTrue(error is RouteError.QuotaExceeded, "the documented status is the authority")
    }

    @Test
    fun `unauthenticated and permission denied both mean misconfiguration`() {
        listOf("UNAUTHENTICATED", "PERMISSION_DENIED").forEach { status ->
            val body = "{\"error\":{\"status\":\"$status\"}}"
            assertTrue(RoutesWire.errorFrom(401, body) is RouteError.ConfigurationError, "$status must be ConfigurationError")
        }
    }

    @Test
    fun `unavailable maps to a retryable network error`() {
        val error = RoutesWire.errorFrom(503, "{\"error\":{\"status\":\"UNAVAILABLE\"}}")
        assertTrue(error is RouteError.NetworkError)
    }

    @Test
    fun `http status fallback applies when the body has no status enum`() {
        assertTrue(RoutesWire.errorFrom(429, "") is RouteError.QuotaExceeded)
        assertTrue(RoutesWire.errorFrom(401, "") is RouteError.ConfigurationError)
        assertTrue(RoutesWire.errorFrom(400, "") is RouteError.InvalidRequest)
        assertTrue(RoutesWire.errorFrom(500, "") is RouteError.NetworkError)
        assertTrue(RoutesWire.errorFrom(418, "") is RouteError.Unknown)
    }

    @Test
    fun `error messages never echo the provider's message`() {
        val body = "{\"error\":{\"code\":400,\"message\":\"12.97 77.59 is not routable\",\"status\":\"INVALID_ARGUMENT\"}}"
        val error = RoutesWire.errorFrom(400, body)

        assertFalse(
            error.message.orEmpty().contains("12.97"),
            "the provider's message may echo addresses and must never surface",
        )
        assertFalse(error.message.orEmpty().contains("77.59"))
    }

    @Test
    fun `error toString is payload-free`() {
        val error = RoutesWire.errorFrom(400, "{\"error\":{\"message\":\"some private address\",\"status\":\"INVALID_ARGUMENT\"}}")
        assertFalse(error.toString().contains("private address"))
    }

    // --- turn-by-turn steps (brick 9) ----------------------------------------

    @Test
    fun `parses steps with maneuver instruction and geometry`() {
        val options = RoutesWire.parseRoutes(routeJsonWithSteps(), TravelMode.Drive)

        val steps = options.single().steps
        assertEquals(2, steps.size, "both steps must be parsed")

        val first = steps[0]
        assertEquals("step-0", first.id)
        assertEquals("Head north on Main St", first.instruction)
        assertEquals(com.riderapp.app.feature.destination.domain.RouteManeuver.Depart, first.maneuver)
        assertEquals(1_200L, first.distanceMeters)
        assertTrue(first.points.size >= 2, "a step must have real geometry")

        val second = steps[1]
        assertEquals("Turn right onto 2nd Ave", second.instruction)
        assertEquals(com.riderapp.app.feature.destination.domain.RouteManeuver.TurnRight, second.maneuver)
    }

    @Test
    fun `unmapped maneuver maps to Unknown never a guess`() {
        val options = RoutesWire.parseRoutes(routeJsonWithSteps(maneuver = "SOME_FUTURE_MANEUVER"), TravelMode.Drive)

        assertEquals(
            com.riderapp.app.feature.destination.domain.RouteManeuver.Unknown,
            options.single().steps[0].maneuver,
            "an unrecognized maneuver must map to Unknown, never a near-miss guess",
        )
    }

    @Test
    fun `step with undecodable polyline is skipped not rendered as zero-length`() {
        val options = RoutesWire.parseRoutes(routeJsonWithSteps(firstStepPolyline = "!!!not-a-polyline!!!"), TravelMode.Drive)

        // The second step still parses; the first is dropped rather than shown
        // as a zero-length maneuver the user cannot see on the map.
        assertEquals(1, options.single().steps.size)
        assertEquals("step-1", options.single().steps[0].id)
    }

    @Test
    fun `route without legs parses to empty steps not an error`() {
        val options = RoutesWire.parseRoutes(routeJson(), TravelMode.Walking)

        assertTrue(options.single().steps.isEmpty(), "a preview-only route has no steps and that is valid")
    }

    @Test
    fun `blank instruction is treated as absent`() {
        val options = RoutesWire.parseRoutes(routeJsonWithSteps(instruction = "   "), TravelMode.Drive)

        assertNull(options.single().steps[0].instruction)
    }

    private fun routeJsonWithSteps(
        maneuver: String = "DEPART",
        instruction: String? = "Head north on Main St",
        firstStepPolyline: String = twoPointPolyline,
    ): String =
        buildString {
            append("{\"routes\":[{\"distanceMeters\":5000,\"duration\":\"900s\",")
            append("\"polyline\":{\"encodedPolyline\":\"")
            append(twoPointPolyline)
            append("\"},")
            append("\"legs\":[{\"steps\":[")
            append(stepJson(maneuver, instruction, firstStepPolyline, 1200))
            append(",")
            append(stepJson("TURN_RIGHT", "Turn right onto 2nd Ave", twoPointPolyline, 800))
            append("]}]}]}")
        }

    private fun stepJson(
        maneuver: String,
        instruction: String?,
        polyline: String,
        distanceMeters: Long,
    ): String =
        buildString {
            append("{\"distanceMeters\":")
            append(distanceMeters)
            append(",\"polyline\":{\"encodedPolyline\":\"")
            append(polyline)
            append("\"},\"navigationInstruction\":{")
            append("\"maneuver\":\"")
            append(maneuver)
            append('"')
            if (instruction != null) {
                append(",\"instructions\":\"")
                append(instruction)
                append('"')
            }
            append("}}")
        }
}
