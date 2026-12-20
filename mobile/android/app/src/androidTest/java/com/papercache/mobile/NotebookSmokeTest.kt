package com.papercache.mobile

import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotebookSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun noteWrittenInTheAppSurvivesTrashUndoAndActivityRecreation() {
        rule.onNodeWithContentDescription("New note").performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("Preview").fetchSemanticsNodes().isNotEmpty()
        }
        val note = "# Emulator test\n/check keep this"
        rule.onNodeWithContentDescription("Markdown editor").performTextInput(note)
        rule.onNodeWithText("Preview").performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("Emulator test").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Emulator test").assertIsDisplayed()

        // These are real touch events, not direct calls to the swipe callbacks.
        val titleRegion = rule.onNodeWithTag("editor-title-swipe", useUnmergedTree = true)
        titleRegion.performTouchInput { swipeRight() }
        rule.onNodeWithContentDescription("Markdown editor").assertIsDisplayed()
        titleRegion.performTouchInput { swipeLeft() }
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("Emulator test").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Emulator test").assertIsDisplayed()

        rule.onNodeWithContentDescription("Back to notes").performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("# Emulator test").fetchSemanticsNodes().isNotEmpty()
        }
        val noteRow = hasTestTag("note-row") and hasText("# Emulator test")
        val row = rule.onNode(noteRow)
        // Revealing actions must leave the note in the notebook, not trash it.
        row.performTouchInput { swipeLeft() }
        rule.onNodeWithText("Move to Trash").assertIsDisplayed()
        row.assertIsDisplayed()
        row.performTouchInput { swipeRight() }
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("Move to Trash").fetchSemanticsNodes().isEmpty()
        }
        row.assertIsDisplayed()
        // Buttons remain available without using any gesture.
        rule.onNode(
            hasContentDescription("Show actions for ", substring = true) and hasAnyAncestor(noteRow),
        ).performClick()
        rule.onNodeWithText("Move to Trash").performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Undo").performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("# Emulator test").fetchSemanticsNodes().isNotEmpty()
        }
        rule.activityRule.scenario.recreate()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("# Emulator test").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("# Emulator test").assertIsDisplayed()
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun standardAndRoundLaunchersUseAdaptiveArtwork() {
        rule.activityRule.scenario.onActivity { activity ->
            val info = activity.applicationInfo
            assertTrue(activity.getDrawable(info.icon) is AdaptiveIconDrawable)
            assertTrue(activity.getDrawable(R.mipmap.papercache_launcher_round) is AdaptiveIconDrawable)
        }
    }
}
