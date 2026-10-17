package com.riderapp.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.riderapp.app.MainActivity
import com.riderapp.app.feature.auth.ui.AuthTestTags
import com.riderapp.app.feature.groups.ui.GroupTestTags
import com.riderapp.app.feature.home.HomeTestTags
import com.riderapp.app.feature.shell.ShellInfoTestTags
import com.riderapp.app.feature.trips.ui.TripTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Brick 12, scenarios 5/6/7 and the accessibility/back check from §7: About
 * reports the current development status (the brick-11 stale wording stays
 * gone), Trips shows the real empty state, sign-in reports the unconfigured
 * failure honestly — the friendly message only, never leaking the developer
 * setup guidance or any key material — and system Back returns to Home.
 */
@RunWith(AndroidJUnit4::class)
class KeylessScreensTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun aboutReportsTheDevelopmentStatusInsteadOfStaleWording() {
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(HomeTestTags.OPEN_SHELL_INFO))
        rule.onNodeWithTag(HomeTestTags.OPEN_SHELL_INFO).performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodes(hasTestTag(ShellInfoTestTags.HEADING)).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag(ShellInfoTestTags.HEADING).assertIsDisplayed()
        rule.onNodeWithText("in early development", substring = true).assertIsDisplayed()
        rule.onNodeWithText("owner configuration", substring = true).assertIsDisplayed()
        rule.onNodeWithText("are connected yet", substring = true).assertDoesNotExist()
    }

    @Test
    fun tripsShowTheRealEmptyStateWithoutAnyRecordedTrip() {
        clearLocalTripStore()
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(HomeTestTags.OPEN_TRIPS))
        rule.onNodeWithTag(HomeTestTags.OPEN_TRIPS).performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodes(hasTestTag(TripTestTags.TITLE)).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag(TripTestTags.TITLE).assertIsDisplayed()
        rule.onNodeWithText("No trips yet").assertIsDisplayed()
        rule.onNodeWithText("never uploaded", substring = true).assertIsDisplayed()
    }

    @Test
    fun signInWithoutConfigurationReportsAnHonestTypedFailure() {
        rule.onNodeWithTag(HomeTestTags.OPEN_GROUPS).performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("Sign in to see your groups").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag(GroupTestTags.SIGN_IN_CTA).performClick()

        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("Welcome Back").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Welcome Back").assertIsDisplayed()

        rule.onNodeWithTag(AuthTestTags.EMAIL_FIELD).performClick()
        rule.onNodeWithTag(AuthTestTags.EMAIL_FIELD).performTextInput(KeylessUiTestDefaults.TEST_EMAIL)
        rule.onNodeWithTag(AuthTestTags.PASSWORD_FIELD).performClick()
        rule.onNodeWithTag(AuthTestTags.PASSWORD_FIELD).performTextInput(KeylessUiTestDefaults.TEST_PASSWORD)
        rule.onNodeWithTag(AuthTestTags.SIGN_IN_BUTTON).performClick()

        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodes(hasTestTag(AuthTestTags.ERROR_MESSAGE)).fetchSemanticsNodes().isNotEmpty()
        }
        rule
            .onNodeWithTag(AuthTestTags.ERROR_MESSAGE)
            .assertTextEquals("Authentication is not configured. Contact support.")

        rule.onNodeWithTag(AuthTestTags.EMAIL_FIELD).assertIsDisplayed()
        rule.onNodeWithTag(AuthTestTags.PASSWORD_FIELD).assertIsDisplayed()
    }

    @Test
    fun systemBackReturnsFromTripsToHome() {
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(HomeTestTags.OPEN_TRIPS))
        rule.onNodeWithTag(HomeTestTags.OPEN_TRIPS).performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodes(hasTestTag(TripTestTags.TITLE)).fetchSemanticsNodes().isNotEmpty()
        }
        rule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodes(hasTestTag(HomeTestTags.OPEN_GROUPS)).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag(HomeTestTags.OPEN_GROUPS).assertIsDisplayed()
    }

    /**
     * Clears the device-local recorded-trip file (see `AndroidLocalTripStorage`,
     * `filesDir/trips.json`) so the history shows the honest empty state
     * regardless of earlier manual runs on this test emulator. Local test
     * data only; production devices are never touched.
     */
    private fun clearLocalTripStore() {
        val context =
            androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation()
                .targetContext
        File(context.filesDir, "trips.json").delete()
    }
}
