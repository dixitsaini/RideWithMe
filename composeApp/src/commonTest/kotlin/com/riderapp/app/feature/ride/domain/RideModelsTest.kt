package com.riderapp.app.feature.ride.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Brick 6 model tests: value semantics and log/display-safe errors. */
class RideModelsTest {
    private val t0 = Instant.fromEpochMilliseconds(1_000L)
    private val ride = ActiveRide(groupId = "g1", startedBy = "uid-1", startedByName = "Sam", startedAt = t0)

    @Test
    fun activeRideIsAValue() {
        assertEquals(ride, ride.copy())
        assertNotEquals(ride, ride.copy(startedBy = "uid-2"))
        assertEquals("g1", ride.groupId)
        assertEquals("uid-1", ride.startedBy)
        assertEquals("Sam", ride.startedByName)
        assertEquals(t0, ride.startedAt)
    }

    @Test
    fun startedByNameMayBeNullAndIsNeverFabricated() {
        val unnamed = ride.copy(startedByName = null)
        assertEquals(null, unnamed.startedByName)
    }

    @Test
    fun startResultDistinguishesNewFromExisting() {
        val created = RideStartResult(ride = ride, created = true)
        val existing = RideStartResult(ride = ride, created = false)
        assertTrue(created.created)
        assertFalse(existing.created)
        assertEquals(ride, created.ride)
        assertEquals(ride, existing.ride)
    }

    @Test
    fun userMessagesAreHumanAndFreeOfDebugDetails() {
        val errors =
            listOf(
                RideError.NotAuthenticated(debugDetails = "startRide requires a signed-in user"),
                RideError.InvalidGroupId(debugDetails = "groupId length 0"),
                RideError.NotAuthorized(debugDetails = "PERMISSION_DENIED"),
                RideError.NetworkError(debugDetails = "UNAVAILABLE"),
                RideError.PlatformUnavailable("Rides are not available for the desktop target in this build."),
                RideError.Unknown(debugDetails = "IllegalStateException"),
            )
        for (error in errors) {
            assertTrue(error.toUserMessage().isNotBlank(), "${error::class.simpleName} must have a user message")
            // toString is the log path: class name + user message only.
            assertTrue(error.toString().contains(error::class.simpleName ?: ""), "toString must name the class")
            for (error2 in errors) {
                if (error2.debugDetails != null) {
                    assertFalse(error.toUserMessage().contains(error2.debugDetails!!), "user message must not carry debugDetails")
                    assertFalse(error.toString().contains(error2.debugDetails!!), "toString must not carry debugDetails")
                }
            }
        }
    }

    @Test
    fun platformUnavailableSurfacesItsHonestReason() {
        val reason = "Rides are not available for the desktop target in this build."
        val error = RideError.PlatformUnavailable(reason)
        assertEquals(reason, error.toUserMessage())
        assertEquals(reason, error.reason)
    }

    @Test
    fun groupIdBoundIsDocumented() {
        assertEquals(128, RIDE_GROUP_ID_MAX_LENGTH)
    }
}
