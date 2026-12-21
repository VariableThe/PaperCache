package com.papercache.mobile

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotebookGestureTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val page get() = rule.onNodeWithTag("note-page", useUnmergedTree = true)
    private val editor get() = rule.onNodeWithContentDescription("Markdown editor")

    private fun waitFor(text: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun newNote(text: String) {
        rule.onNodeWithContentDescription("New note").performClick()
        waitFor("Preview")
        if (text.isNotEmpty()) {
            editor.performTextInput(text)
            rule.hideKeyboardForGestureTest()
        }
    }

    // Start and finish inside the page, well away from the toolbar and system Back edges.
    private fun SemanticsNodeInteraction.drag(from: Float, to: Float) = performTouchInput {
        swipe(percentOffset(from, 0.55f), percentOffset(to, 0.55f), 260)
    }

    // An inset animation can finish after the Compose input target is
    // reattached. Wait for the on-screen grip before a permitted page swipe.
    private fun swipeReadyPage(from: Float, to: Float) {
        rule.hideKeyboardForGestureTest()
        rule.awaitSideGrip()
        page.drag(from, to)
    }

    @Test
    fun readEditAndReturnUsingThePageNotTheToolbar() {
        newNote("# Page swipe\n/check Keep the change")
        swipeReadyPage(0.78f, 0.22f)
        waitFor("Page swipe")
        rule.onNodeWithContentDescription("Task: Keep the change").performTouchInput {
            down(center)
            up()
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Keep the change").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Task: Keep the change").assertIsOn()
        swipeReadyPage(0.22f, 0.78f)
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Markdown editor").fetchSemanticsNodes().isNotEmpty() }
        editor.assertIsDisplayed()
        rule.onNodeWithText("# Page swipe\n/checked Keep the change").assertIsDisplayed()
        swipeReadyPage(0.22f, 0.78f)
        waitFor("# Page swipe")
        val row = rule.onNode(hasTestTag("note-row") and hasText("# Page swipe"))
        row.assertIsDisplayed().drag(0.22f, 0.78f)
        waitFor("Page swipe")
        rule.onNodeWithContentDescription("Task: Keep the change").assertIsOn()
        rule.onNodeWithText("Edit").assertIsDisplayed()
        rule.onNodeWithContentDescription("Note actions").performClick()
        rule.onNodeWithText("Export note bundle").assertIsDisplayed()
    }

    @Test
    fun draggingWithinTheTrashButtonOnlyClosesTheRowActions() {
        newNote("# Safe row gesture")
        rule.onNodeWithContentDescription("Back to notes").performClick()
        waitFor("# Safe row gesture")
        val row = rule.onNode(hasTestTag("note-row") and hasText("# Safe row gesture"))
        row.assertIsDisplayed().drag(0.78f, 0.22f)
        waitFor("Move to Trash")
        // Finish the strip's enter transition before locating the button hit area.
        rule.mainClock.advanceTimeBy(420)
        rule.onNodeWithText("Move to Trash").assertIsDisplayed().drag(0.10f, 0.90f)
        // Wait for the actual exit transition, not for a change to just its alpha.
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Move to Trash").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithText("Move to Trash").assertDoesNotExist()
        rule.onNodeWithText("Undo").assertDoesNotExist()
        row.assertIsDisplayed()
    }

    @Test
    fun previewTaskKeepsTheCursorAfterTheSameText() {
        newNote("/check hello\nsuffix")
        swipeReadyPage(0.78f, 0.22f)
        waitFor("hello")
        rule.onNodeWithContentDescription("Task: hello").performClick()
        waitFor("hello")
        rule.onNodeWithContentDescription("Task: hello").assertIsOn()
        swipeReadyPage(0.22f, 0.78f)
        editor.performTextInput("!")
        rule.onNodeWithText("/checked hello\nsuffix!").assertIsDisplayed()
    }

    @Test
    fun selectionAndCancelledOrReversedDragsDoNotNavigate() {
        newNote("Preserve selection")
        editor.performSemanticsAction(SemanticsActions.SetSelection) { it(0, 8, false) }
        rule.hideKeyboardForGestureTest()
        editor.assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(0, 8)))
        page.drag(0.78f, 0.22f)
        editor.assertIsDisplayed()
        editor.performSemanticsAction(SemanticsActions.SetSelection) { it(8, 8, false) }
        rule.hideKeyboardForGestureTest()
        editor.assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(8)))
        rule.awaitSideGrip()
        page.performTouchInput {
            down(percentOffset(0.8f, 0.6f))
            moveTo(percentOffset(0.3f, 0.6f))
            cancel()
        }
        editor.assertIsDisplayed()
        page.performTouchInput {
            down(percentOffset(0.8f, 0.6f))
            moveTo(percentOffset(0.3f, 0.6f))
            moveTo(percentOffset(0.8f, 0.6f))
            up()
        }
        editor.assertIsDisplayed()
        page.performTouchInput {
            down(0, percentOffset(0.8f, 0.6f))
            down(1, percentOffset(0.7f, 0.4f))
            moveTo(0, percentOffset(0.2f, 0.6f))
            up(1)
            up(0)
        }
        editor.assertIsDisplayed()
        // A press that was handled as text input may show the IME again.
        swipeReadyPage(0.78f, 0.22f)
        rule.onNodeWithText("Edit").assertIsDisplayed()
    }

    @Test
    fun previewStillScrollsVerticallyAndKeepsItsPlace() {
        newNote((1..120).joinToString("\n") { "Paragraph number $it" })
        swipeReadyPage(0.78f, 0.22f)
        waitFor("Paragraph number 1")
        page.performTouchInput {
            swipe(percentOffset(0.35f, 0.85f), percentOffset(0.65f, 0.15f), 450)
        }
        rule.onNodeWithText("Edit").assertIsDisplayed()
        rule.onNodeWithText("Paragraph number 1").assertDoesNotExist()
        swipeReadyPage(0.22f, 0.78f)
        editor.assertIsDisplayed()
        swipeReadyPage(0.78f, 0.22f)
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasText("Paragraph number ", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Paragraph number 1").assertDoesNotExist()
    }

    @Test
    fun emptyPagesStillNavigateAndFallbackControlsAreReachable() {
        newNote("")
        swipeReadyPage(0.78f, 0.22f)
        rule.onNodeWithText("Nothing to preview yet.").assertIsDisplayed()
        swipeReadyPage(0.22f, 0.78f)
        editor.assertIsDisplayed()
        swipeReadyPage(0.22f, 0.78f)
        for ((item, tag) in listOf("Trash" to "trash-page", "Recovery drafts" to "recovery-page")) {
            rule.onNodeWithContentDescription("Notebook actions").performClick()
            rule.onNodeWithText(item).performClick()
            rule.onNodeWithTag(tag, useUnmergedTree = true).drag(0.22f, 0.78f)
            rule.onNodeWithContentDescription("New note").assertIsDisplayed()
        }
        rule.onNodeWithContentDescription("Notebook actions").performClick()
        rule.onNodeWithText("Preview note bundle").assertIsDisplayed()
        rule.onNodeWithText("Gestures").performClick()
        rule.onNodeWithText("Got it").performClick()
        rule.onNodeWithContentDescription("New note").assertIsDisplayed()
    }
}
