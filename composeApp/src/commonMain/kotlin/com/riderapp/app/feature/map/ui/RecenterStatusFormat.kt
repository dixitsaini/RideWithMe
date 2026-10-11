package com.riderapp.app.feature.map.ui

import com.riderapp.app.feature.location.FixAgeFormat
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.ui.formatAccuracy
import com.riderapp.app.feature.map.RecenterFailure
import com.riderapp.app.feature.map.RecenterState

/**
 * Presentation text for recenter states as pure, testable functions (no
 * composable, no clock, no formatting on the UI thread). Coordinates never
 * appear — only accuracy, freshness and typed reasons (D-019).
 */
object RecenterStatusFormat {
    /** Headline status, or null for [RecenterState.Idle] (nothing shown). */
    fun statusText(state: RecenterState): String? =
        when (state) {
            RecenterState.Idle -> {
                null
            }

            is RecenterState.NeedsPermission -> {
                "Allow location to recenter the map"
            }

            RecenterState.RequestingPermission -> {
                "Waiting for your response to the system prompt…"
            }

            RecenterState.Locating -> {
                "Finding your location…"
            }

            is RecenterState.Centered -> {
                if (state.recency == FixRecency.Current) {
                    "Centered on your location · accurate to about " +
                        "${formatAccuracy(state.accuracyMeters)} · " +
                        "updated ${FixAgeFormat.labelFromAge(state.ageMillis)}"
                } else {
                    "Centered on your last known location · updated " +
                        "${FixAgeFormat.labelFromAge(state.ageMillis)} · may be out of date"
                }
            }

            is RecenterState.Unavailable -> {
                failureText(state.failure)
            }
        }

    /** Whether the recenter control should be interactive for this state. */
    fun isActionAvailable(state: RecenterState): Boolean = state != RecenterState.RequestingPermission && state != RecenterState.Locating

    private fun failureText(failure: RecenterFailure): String =
        when (failure) {
            RecenterFailure.ServicesDisabled -> {
                "Device location is turned off. Turn it on, then try again."
            }

            RecenterFailure.PermissionBlocked -> {
                "Location permission is blocked for this app. Turn it on in system settings."
            }

            RecenterFailure.NoFix -> {
                "Couldn't get a location fix. Try again in the open, away from tall buildings."
            }

            RecenterFailure.PlatformLocationUnavailable -> {
                "Location isn't available in this build yet."
            }

            is RecenterFailure.ProviderError -> {
                "Couldn't get a location fix: ${failure.reason}. You can try again."
            }
        }
}
