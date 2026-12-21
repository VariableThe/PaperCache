package com.papercache.mobile

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SideMenuTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val host get() = rule.onNodeWithTag("side-menu-host", useUnmergedTree = true)
    private val active get() = rule.onNodeWithTag("side-menu-active", useUnmergedTree = true)
    private val editor get() = rule.onNodeWithContentDescription("Markdown editor")
    private val newNote get() = rule.onNodeWithContentDescription("New note")

    private fun waitFor(text: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private data class Stroke(val right: Boolean, val start: Offset, val curved: Boolean)

    private fun stroke(right: Boolean, x: Float = 0.5f, y: Float = 0.5f, curved: Boolean = false): Stroke {
        val side = if (right) "right" else "left"
        rule.awaitSideGrip(side)
        val grip = rule.onNodeWithTag("side-grip-" + side).fetchSemanticsNode().boundsInRoot
        val origin = grip.topLeft + Offset(grip.width * x, grip.height * y)
        return Stroke(right, origin - host.fetchSemanticsNode().boundsInRoot.topLeft, curved)
    }

    private fun startPull(stroke: Stroke, holdBeforePull: Boolean = false) {
        host.performTouchInput {
            down(stroke.start)
            if (holdBeforePull) advanceEventTime(700)
            val direction = if (stroke.right) -1 else 1
            val offsets = if (stroke.curved) listOf(2 to 4, 5 to 8, 10 to 12, 20 to 14, 35 to 14, 56 to 14)
                else listOf(2 to 0, 5 to 0, 10 to 0, 20 to 0, 35 to 0, 56 to 0)
            for ((dx, dy) in offsets) {
                moveTo(stroke.start + Offset((direction * dx).dp.toPx(), dy.dp.toPx()), delayMillis = 20)
            }
        }
    }

    private fun scrub(stroke: Stroke, dy: Int) {
        host.performTouchInput {
            val dx = (if (stroke.right) -56 else 56).dp.toPx()
            val vertical = (dy + if (stroke.curved) 14 else 0).dp.toPx()
            moveTo(stroke.start + Offset(dx, vertical), delayMillis = 90)
        }
    }

    private fun scrubToFirst(stroke: Stroke) {
        val inset = rule.runOnIdle {
            ViewCompat.getRootWindowInsets(rule.activity.window.decorView)?.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )?.top ?: 0
        }
        host.performTouchInput {
            val dx = (if (stroke.right) -56 else 56).dp.toPx()
            moveTo(Offset(stroke.start.x + dx, inset + 11.dp.toPx()))
        }
    }

    private fun SemanticsNodeInteraction.highlight(label: String) =
        assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label))

    @Test
    fun leftPullStaysOpenWhileHeldScrubsDownAndOnlySelectsOnRelease() {
        val left = stroke(right = false, x = 0.18f, y = 0.26f, curved = true)
        startPull(left, holdBeforePull = true)
        active.highlight("Cancel")
        rule.onNodeWithContentDescription("Left side menu", useUnmergedTree = true).assertIsDisplayed()
        host.performTouchInput { advanceEventTime(700) }
        scrub(left, 38)
        active.highlight("Recovery drafts")
        newNote.assertIsDisplayed() // still on the notebook while holding
        host.performTouchInput { up() }
        active.assertDoesNotExist()
        rule.onNodeWithTag("recovery-page", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun rightPullScrubsUpThroughSearchToNewNoteWithTheSamePointer() {
        val right = stroke(right = true, x = 0.82f, y = 0.63f)
        startPull(right)
        active.highlight("Cancel")
        rule.onNodeWithContentDescription("Right side menu", useUnmergedTree = true).assertIsDisplayed()
        scrub(right, -38)
        active.highlight("Search notes")
        scrubToFirst(right)
        active.highlight("New note")
        newNote.assertIsDisplayed()
        host.performTouchInput { up() }
        waitFor("Preview")
        editor.assertIsDisplayed()
        active.assertDoesNotExist()
    }

    @Test
    fun reverseCancelTapOnlyAndTwoFingersNeverActivateADestination() {
        val left = stroke(right = false)
        startPull(left)
        active.highlight("Cancel")
        host.performTouchInput { up() }
        newNote.assertIsDisplayed()
        active.assertDoesNotExist()

        startPull(left)
        scrub(left, 82)
        active.highlight("Open Trash")
        host.performTouchInput { moveTo(left.start); up() }
        newNote.assertIsDisplayed()
        active.assertDoesNotExist()

        startPull(left)
        scrub(left, 82)
        host.performTouchInput { cancel() }
        newNote.assertIsDisplayed()
        active.assertDoesNotExist()

        startPull(left)
        scrub(left, 82)
        host.performTouchInput {
            down(1, center)
            up(1)
            up()
        }
        newNote.assertIsDisplayed()
        active.assertDoesNotExist()

        // Two fingers before crossing slop must not count as a short tap either.
        host.performTouchInput {
            down(left.start)
            down(1, left.start + Offset(0f, 3.dp.toPx()))
            up(1)
            up()
        }
        rule.onNodeWithText("Side menu").assertDoesNotExist()
        newNote.assertIsDisplayed()
    }

    @Test
    fun verticalFirstAndOuterEdgeDoNotStartASideMenu() {
        fun staysInNotebook() {
            active.assertDoesNotExist()
            rule.onNodeWithText("Side menu").assertDoesNotExist()
            newNote.assertIsDisplayed()
        }

        val left = stroke(right = false)
        host.performTouchInput {
            down(left.start)
            moveTo(left.start + Offset(1.dp.toPx(), 68.dp.toPx()))
            moveTo(left.start + Offset(56.dp.toPx(), 68.dp.toPx()))
            up()
        }
        staysInNotebook()

        // This stroke tests a neutral surface, not a row. On populated
        // notebooks a large right swipe on a row deliberately opens Preview.
        val summary = "ON THIS DEVICE"
        rule.waitUntil(5_000) { rule.onAllNodesWithText(summary, substring = true).fetchSemanticsNodes().isNotEmpty() }
        val summaryY = rule.onNodeWithText(summary, substring = true).fetchSemanticsNode().boundsInRoot.center.y -
            host.fetchSemanticsNode().boundsInRoot.top
        host.performTouchInput {
            down(Offset(left.start.x, summaryY))
            moveTo(Offset(width * 0.72f, summaryY))
            up()
        }
        staysInNotebook()

        host.performTouchInput {
            down(Offset(1.dp.toPx(), left.start.y))
            moveTo(left.start + Offset(56.dp.toPx(), 0f))
            cancel()
        }
        staysInNotebook()
    }

    @Test
    fun editorPreviewUsesSameSideMenuAndAndroidBackDismissesAnActivePullFirst() {
        newNote.performClick()
        waitFor("Preview")
        val left = stroke(right = false)
        startPull(left)
        active.highlight("Cancel")
        scrubToFirst(left)
        active.highlight("Preview")
        editor.assertIsDisplayed()
        host.performTouchInput { up() }
        rule.onNodeWithText("Nothing to preview yet.").assertIsDisplayed()

        val right = stroke(right = true)
        startPull(right)
        scrub(right, -38)
        active.highlight("Back to notes")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        active.assertDoesNotExist()
        host.performTouchInput { up() }
        rule.onNodeWithText("Nothing to preview yet.").assertIsDisplayed()
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        newNote.assertIsDisplayed()
    }

    @Test
    fun eachHandleAndBothMenuPathsNavigateTrashAndRecovery() {
        rule.onNodeWithTag("side-grip-left").assertIsDisplayed()
        rule.onNodeWithTag("side-grip-right").assertIsDisplayed()
        val left = stroke(right = false, x = 0.80f, y = 0.68f)
        startPull(left)
        active.highlight("Cancel")
        scrub(left, 82)
        active.highlight("Open Trash")
        host.performTouchInput { up() }
        rule.onNodeWithTag("trash-page", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("side-grip-right").assertIsDisplayed()

        val right = stroke(right = true, x = 0.24f, y = 0.42f)
        startPull(right)
        scrub(right, 38)
        active.highlight("Recovery drafts")
        host.performTouchInput { up() }
        rule.onNodeWithTag("recovery-page", useUnmergedTree = true).assertIsDisplayed()

        // The handle's accessibility action and physical tap expose buttons,
        // without choosing a destination.
        rule.onNodeWithContentDescription("Open right side menu").performClick()
        rule.onNodeWithTag("side-menu-action-notes").assertIsDisplayed().performClick()
        newNote.assertIsDisplayed()
        rule.onNodeWithTag("side-grip-left").performTouchInput { click(center) }
        rule.onNodeWithTag("side-menu-action-trash").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithTag("trash-page", useUnmergedTree = true).assertDoesNotExist()
        newNote.assertIsDisplayed()
    }

    @Test
    fun verticalScrollInsideThePageKeepsReadingAndDoesNotOpenTheSideMenu() {
        newNote.performClick()
        waitFor("Preview")
        editor.performTextInput((1..90).joinToString("\n") { "Scroll sample $it" })
        rule.hideKeyboardForGestureTest()
        rule.onNodeWithText("Preview").performClick()
        waitFor("Scroll sample 1")
        rule.onNodeWithTag("note-page", useUnmergedTree = true).performTouchInput {
            val start = Offset(width * 0.21f, height * 0.52f)
            down(start)
            for (step in 1..12) {
                moveTo(start - Offset(0f, (step * 15).dp.toPx()), delayMillis = 16)
            }
            up()
        }
        active.assertDoesNotExist()
        rule.onNodeWithText("Edit").assertIsDisplayed()
        rule.onNodeWithText("Scroll sample 1").assertDoesNotExist()
    }

    @Test
    fun searchUsesTheSameContextMenuAndBackClearsItsFilter() {
        fun search() {
            val field = rule.onNode(hasSetTextAction())
            field.performTextInput("unique absent search fixture")
            waitFor("No matching notes.")
            // Done leaves the filter active but returns touch and focus to the notebook.
            field.performImeAction()
            rule.awaitSideGrip()
        }

        search()
        val left = stroke(right = false)
        startPull(left)
        active.highlight("Cancel")
        scrub(left, -38)
        active.highlight("Clear search")
        host.performTouchInput { up() }
        rule.onNodeWithContentDescription("Back from search").assertDoesNotExist()
        newNote.assertIsDisplayed()

        search()
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithContentDescription("Back from search").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithContentDescription("Back from search").assertDoesNotExist()
        newNote.assertIsDisplayed()
    }

    @Test
    fun textSelectionDefersToEditorAndTheSameActionsHaveATapFallback() {
        newNote.performClick()
        waitFor("Preview")
        editor.performTextInput("Sample selection")
        rule.hideKeyboardForGestureTest()
        editor.performSemanticsAction(SemanticsActions.SetSelection) { it(0, 6, false) }
        rule.hideKeyboardForGestureTest()
        editor.assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(0, 6)))
        rule.onNodeWithTag("side-grip-left").assertDoesNotExist()
        host.performTouchInput {
            val start = Offset(width * 0.12f, height * 0.48f)
            down(start)
            moveTo(start + Offset(52.dp.toPx(), 1.dp.toPx()))
            cancel()
        }
        active.assertDoesNotExist()
        editor.assertIsDisplayed()
        editor.assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(0, 6)))

        rule.onNodeWithContentDescription("Note actions").performClick()
        rule.onNodeWithText("Side menu").performClick()
        rule.onNodeWithTag("side-menu-action-mode").performClick()
        waitFor("Sample selection")
        rule.onNodeWithText("Sample selection").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back to notes").performClick()
        newNote.assertIsDisplayed()
        rule.onNodeWithContentDescription("Notebook actions").performClick()
        rule.onNodeWithText("Side menu").performClick()
        rule.onNodeWithText("Open Trash").performClick()
        rule.onNodeWithTag("trash-page", useUnmergedTree = true).assertIsDisplayed()
    }
}
