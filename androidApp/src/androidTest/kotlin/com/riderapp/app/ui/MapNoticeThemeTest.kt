package com.riderapp.app.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.riderapp.app.MainActivity
import com.riderapp.app.feature.destination.ui.DestinationTestTags
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Brick 12, scenario 8: the theme flip (system night mode) must keep the
 * honest setup notice readable and outside the planner's opaque cards. The
 * activity handles `uiMode` config changes in place, so the same instance
 * recomposes; the test flips the device mode via the instrumentation's shell
 * access and resets it afterwards.
 */
@RunWith(AndroidJUnit4::class)
class MapNoticeThemeTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @After
    fun resetNightMode() {
        executeShellCommand("cmd uimode night no")
    }

    @Test
    fun darkThemeKeepsTheSetupNoticeReadableAndUnobscured() {
        assertNoticeReadableAndOutsideCards()

        executeShellCommand("cmd uimode night yes")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText(KeylessUiTestDefaults.NOTICE_TITLE).fetchSemanticsNodes().isNotEmpty()
        }
        assertNoticeReadableAndOutsideCards()
    }

    private fun assertNoticeReadableAndOutsideCards() {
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

        assertFalse("Notice covered by the search card", title.overlaps(searchCard))
        assertFalse("Notice covered by the origin card", title.overlaps(originCard))
    }

    private fun executeShellCommand(command: String) {
        val result = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        android.os.ParcelFileDescriptor
            .AutoCloseInputStream(result)
            .readBytes()
        result.close()
    }
}
