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
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotebookSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun awaitLabel(stage: String, text: String, visible: Boolean = true) {
        try {
            rule.waitUntil(timeoutMillis = 5_000) {
                rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() == visible
            }
        } catch (failure: Throwable) {
            throw AssertionError("Notebook stage failed: $stage (label '$text', visible=$visible)", failure)
        }
    }

    @Test
    fun noteWrittenInTheAppSurvivesTrashUndoAndActivityRecreation() {
        rule.onNodeWithContentDescription("New note").performClick()
        awaitLabel("create note", "Preview")
        val note = "# Emulator test\n/check keep this"
        rule.onNodeWithContentDescription("Markdown editor").performTextInput(note)
        rule.onNodeWithText("Preview").performClick()
        awaitLabel("Preview button", "Emulator test")
        rule.onNodeWithText("Emulator test").assertIsDisplayed()

        // Inject real strokes inside the controls, not from a system Back edge
        // or an adjacent toolbar button's touch target.
        val titleRegion = rule.onNodeWithTag("editor-title-swipe", useUnmergedTree = true)
        titleRegion.performTouchInput { swipe(percentOffset(0.12f, 0.5f), percentOffset(0.88f, 0.5f), 260) }
        rule.onNodeWithContentDescription("Markdown editor").assertIsDisplayed()
        titleRegion.performTouchInput { swipe(percentOffset(0.88f, 0.5f), percentOffset(0.12f, 0.5f), 260) }
        awaitLabel("title swipe into Preview", "Emulator test")
        rule.onNodeWithText("Emulator test").assertIsDisplayed()

        rule.onNodeWithContentDescription("Back to notes").performClick()
        awaitLabel("return to saved row", "# Emulator test")
        val noteRow = hasTestTag("note-row") and hasText("# Emulator test")
        val row = rule.onNode(noteRow)
        // Exercise the row controls well inside the new side-menu rails.
        // Revealing actions must leave the note in the notebook, not trash it.
        row.performTouchInput { swipe(percentOffset(0.78f, 0.5f), percentOffset(0.22f, 0.5f), 260) }
        rule.onNodeWithText("Move to Trash").assertIsDisplayed()
        row.assertIsDisplayed()
        row.performTouchInput { swipe(percentOffset(0.22f, 0.5f), percentOffset(0.78f, 0.5f), 260) }
        awaitLabel("close row actions", "Move to Trash", visible = false)
        row.assertIsDisplayed()
        // Buttons remain available without using any gesture.
        rule.onNode(
            hasContentDescription("Show actions for ", substring = true) and hasAnyAncestor(noteRow),
        ).performClick()
        rule.onNodeWithText("Move to Trash").performClick()
        awaitLabel("show Trash undo", "Undo")
        awaitLabel("row removed before Undo", "# Emulator test", visible = false)
        rule.onNodeWithText("Undo").performClick()
        awaitLabel("restored row", "# Emulator test")
        row.assertIsDisplayed()
        rule.activityRule.scenario.recreate()
        awaitLabel("recreated notebook", "# Emulator test")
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
