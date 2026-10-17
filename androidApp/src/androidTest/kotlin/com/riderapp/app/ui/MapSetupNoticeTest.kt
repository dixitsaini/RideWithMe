package com.riderapp.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.riderapp.app.MainActivity
import com.riderapp.app.feature.destination.ui.DestinationTestTags
import com.riderapp.app.feature.home.HomeTestTags
import com.riderapp.app.feature.map.MapViewModel
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Brick 12, scenarios 1/2/4 (docs/VERIFICATION_RESULTS_BRICK12.md): the
 * keyless baseline boots without a crash, the honest "Map setup required"
 * notice is on screen — and, the brick-11 regression — its text stays
 * geometrically outside the planner's opaque cards. Navigating to Groups
 * with no Firebase configuration must not eagerly initialize Firebase
 * (before the brick-11 binding fix this threw
 * `IllegalStateException: Default FirebaseApp is not initialized`, seen on
 * the emulator).
 */
@RunWith(AndroidJUnit4::class)
class MapSetupNoticeTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun keylessBaselineBootsIntoHonestHome() {
        rule.onNodeWithTag(HomeTestTags.TITLE).assertIsDisplayed()
        rule.onNodeWithText(KeylessUiTestDefaults.NOTICE_TITLE).assertIsDisplayed()
        rule.onNodeWithText(MapViewModel.SETUP_REQUIRED_MESSAGE).assertIsDisplayed()
    }

    @Test
    fun setupNoticeTextStaysOutsideThePlannersOpaqueCards() {
        val title =
            rule
                .onNodeWithText(KeylessUiTestDefaults.NOTICE_TITLE)
                .fetchSemanticsNode()
                .boundsInRoot
        val body =
            rule
                .onNodeWithText(MapViewModel.SETUP_REQUIRED_MESSAGE)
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

        assertFalse(
            "Notice title covered again (brick-11 regression): it must not intersect the search card",
            title.overlaps(searchCard),
        )
        assertFalse(
            "Notice body covered again (brick-11 regression): it must not intersect the search card",
            body.overlaps(searchCard),
        )
        assertFalse(
            "Notice title covered again (brick-11 regression): it must not intersect the origin card",
            title.overlaps(originCard),
        )
        assertFalse(
            "Notice body covered again (brick-11 regression): it must not intersect the origin card",
            body.overlaps(originCard),
        )
    }

    @Test
    fun navigatingToGroupsStaysHonestWithoutFirebaseConfiguration() {
        rule.onNodeWithTag(HomeTestTags.OPEN_GROUPS).performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule
                .onAllNodesWithText("Sign in to see your groups")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        rule.onNodeWithText("Sign in to see your groups").assertIsDisplayed()
    }
}
