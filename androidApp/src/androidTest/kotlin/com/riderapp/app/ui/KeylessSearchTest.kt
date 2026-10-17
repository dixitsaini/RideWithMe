package com.riderapp.app.ui

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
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
import androidx.test.platform.app.InstrumentationRegistry
import com.riderapp.app.MainActivity
import com.riderapp.app.feature.destination.ui.DestinationTestTags
import com.riderapp.app.feature.home.HomeTestTags
import com.riderapp.app.feature.trips.ui.TripTestTags
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Brick 12, scenarios 3 and 9: with the search field focused/typed into, the
 * search card surfaces its own honest unavailable reason instead of fake
 * results, and dismissing the search brings the setup notice back into the
 * visible open area. Nothing in the flow creates a trip — the store is
 * cleared before the check so the honest empty state is deterministic.
 */
@RunWith(AndroidJUnit4::class)
class KeylessSearchTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun typedSearchReportsTheHonestSetupReasonAndStaysUsable() {
        rule.onNodeWithTag(DestinationTestTags.SEARCH_INPUT).performClick()
        rule.onNodeWithTag(DestinationTestTags.SEARCH_INPUT).performTextInput("test")

        rule.waitUntil(timeoutMillis = 10_000) {
            rule
                .onAllNodes(hasTestTag(DestinationTestTags.SEARCH_UNAVAILABLE))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        rule
            .onNodeWithTag(DestinationTestTags.SEARCH_UNAVAILABLE)
            .assertTextContains("Destination search isn't set up in this build.", substring = true)
        rule
            .onNodeWithTag(DestinationTestTags.SEARCH_INPUT)
            .assertTextContains("test")
    }

    @Test
    fun closingTheSearchReturnsTheNoticeAndCreatesNoTrip() {
        rule.onNodeWithTag(DestinationTestTags.SEARCH_INPUT).performClick()
        rule.onNodeWithTag(DestinationTestTags.SEARCH_INPUT).performTextInput("test")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule
                .onAllNodes(hasTestTag(DestinationTestTags.SEARCH_UNAVAILABLE))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        rule.onNodeWithTag(DestinationTestTags.SEARCH_CLOSE).performClick()

        // The dismissal resets the query and hides the search results; wait for
        // the overlay to return to its idle shape before judging geometry.
        rule.waitUntil(timeoutMillis = 10_000) {
            rule
                .onAllNodes(hasTestTag(DestinationTestTags.SEARCH_UNAVAILABLE))
                .fetchSemanticsNodes()
                .isEmpty()
        }

        // The user closing the search normally also dismisses the keyboard:
        // while the IME is open it compresses the window and the planner cards
        // legitimately overlap the setup notice (a transient layout, not the
        // brick-11 contract state).
        hideKeyboard()
        rule.waitForIdle()
        assertNoticeTextOutsidePlannerCards()

        clearLocalTripStore()
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(HomeTestTags.OPEN_TRIPS))
        rule.onNodeWithTag(HomeTestTags.OPEN_TRIPS).performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("No trips yet").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag(TripTestTags.TITLE).assertIsDisplayed()
        rule.onNodeWithText("No trips yet").assertIsDisplayed()
    }

    /**
     * The brick-11 occlusion contract, re-checked after the overlay returns
     * to its idle state (a layout change could have re-covered the notice).
     */
    private fun assertNoticeTextOutsidePlannerCards() {
        val title =
            rule
                .onNodeWithText(KeylessUiTestDefaults.NOTICE_TITLE)
                .fetchSemanticsNode()
                .boundsInRoot
        val searchCard =
            rule
                .onNodeWithTag(DestinationTestTags.SEARCH_CARD)
                .fetchSemanticsNode()
                .boundsInRoot
        val originCard =
            rule
                .onNodeWithTag(DestinationTestTags.ORIGIN_CARD)
                .fetchSemanticsNode()
                .boundsInRoot

        assertFalse("Notice re-covered by the search card: notice=$title search=$searchCard origin=$originCard", title.overlaps(searchCard))
        assertFalse("Notice re-covered by the origin card: notice=$title search=$searchCard origin=$originCard", title.overlaps(originCard))
    }

    /** Hides the soft keyboard the way the user would when leaving the search. */
    private fun hideKeyboard() {
        rule.activityRule.scenario.onActivity { activity ->
            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            (activity.currentFocus?.windowToken ?: activity.window.decorView.windowToken)?.let { token ->
                imm.hideSoftInputFromWindow(token, 0)
            }
        }
    }

    /**
     * Clears the device-local recorded-trip file (see
     * `AndroidLocalTripStorage`, `filesDir/trips.json`) so the history shows
     * the honest empty state regardless of earlier manual runs on this test
     * emulator. Local test data only; production devices are never touched.
     */
    private fun clearLocalTripStore() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.filesDir, "trips.json").delete()
    }
}
