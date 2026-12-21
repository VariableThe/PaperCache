package com.papercache.mobile

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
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
import androidx.core.graphics.Insets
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

    private data class Stroke(
        val right: Boolean, val heightFraction: Float, val insets: Insets, val wideGrip: Boolean, val gripCenter: Offset? = null,
    )

    private fun stroke(right: Boolean, heightFraction: Float = 0.5f, wideGrip: Boolean = false) = Stroke(right, heightFraction, rule.runOnIdle {
        ViewCompat.getRootWindowInsets(rule.activity.window.decorView)?.getInsets(
            WindowInsetsCompat.Type.systemGestures() or WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
        ) ?: Insets.NONE
    }, wideGrip)

    private fun strokeOnVisibleGrip(right: Boolean): Stroke {
        val side = if (right) "right" else "left"
        rule.awaitSideGrip(side)
        val grip = rule.onNodeWithTag("side-grip-" + side).fetchSemanticsNode().boundsInRoot.center
        return stroke(right).copy(gripCenter = grip - host.fetchSemanticsNode().boundsInRoot.topLeft)
    }

    // Recompute positions relative to the same host, accounting for tested device system insets.
    private fun TouchInjectionScope.start(stroke: Stroke): Offset {
        stroke.gripCenter?.let { return it }
        val inset = (if (stroke.right) stroke.insets.right else stroke.insets.left).toFloat()
        // The wider coordinate is outside the old 18dp rail. It is valid
        // only by the visible mid-screen grip, not above or below it.
        val x = maxOf(inset, 16.dp.toPx()) + (if (stroke.wideGrip) 27.dp else 10.dp).toPx()
        return Offset(if (stroke.right) width - x else x, height * stroke.heightFraction)
    }

    private fun TouchInjectionScope.inside(stroke: Stroke, dy: Int = 0): Offset =
        start(stroke) + Offset(if (stroke.right) -56.dp.toPx() else 56.dp.toPx(), dy.dp.toPx())

    private fun startPull(stroke: Stroke) {
        host.performTouchInput {
            val start = start(stroke)
            down(start)
            val direction = if (stroke.right) -1 else 1
            for (distance in listOf(2, 5, 10, 20, 35, 56)) {
                moveTo(start + Offset(direction * distance.dp.toPx(), 0f), delayMillis = 16)
            }
        }
    }

    private fun scrub(stroke: Stroke, dy: Int) {
        host.performTouchInput { moveTo(inside(stroke, dy), delayMillis = 90) }
    }

    private fun SemanticsNodeInteraction.highlight(label: String) =
        assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label))

    @Test
    fun leftPullStaysOpenWhileHeldScrubsDownAndOnlySelectsOnRelease() {
        val left = stroke(right = false, heightFraction = 0.36f)
        startPull(left)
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
        val right = stroke(right = true, heightFraction = 0.64f)
        startPull(right)
        active.highlight("Cancel")
        rule.onNodeWithContentDescription("Right side menu", useUnmergedTree = true).assertIsDisplayed()
        scrub(right, -38)
        active.highlight("Search notes")
        scrub(right, -85)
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
        host.performTouchInput { moveTo(start(left)); up() }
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
    }

    @Test
    fun verticalFirstAndOuterEdgeDoNotStartASideMenu() {
        val left = stroke(right = false, heightFraction = 0.40f)
        host.performTouchInput {
            down(start(left))
            moveTo(start(left) + Offset(0f, 94.dp.toPx()))
            moveTo(inside(left, 94))
        }
        active.assertDoesNotExist()
        host.performTouchInput { up() }

        val lower = stroke(right = false, heightFraction = 0.79f)
        host.performTouchInput {
            down(start(lower))
            moveTo(Offset(width * 0.93f, height - 1.dp.toPx()), delayMillis = 90)
        }
        active.assertDoesNotExist() // too near the system bar to reach all options
        host.performTouchInput { up() }

        host.performTouchInput {
            down(Offset(1.dp.toPx(), start(left).y))
            moveTo(inside(left))
        }
        active.assertDoesNotExist()
        host.performTouchInput { cancel() }
        newNote.assertIsDisplayed()
    }

    @Test
    fun editorPreviewUsesSameSideMenuAndAndroidBackDismissesAnActivePullFirst() {
        newNote.performClick()
        waitFor("Preview")
        val left = stroke(right = false)
        startPull(left)
        active.highlight("Cancel")
        scrub(left, -85)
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
    fun widenedGripsAndTapMenuAlsoNavigateTrashAndRecovery() {
        rule.onNodeWithTag("side-grip-left").assertIsDisplayed()
        rule.onNodeWithTag("side-grip-right").assertIsDisplayed()
        val left = stroke(right = false, wideGrip = true)
        startPull(left)
        active.highlight("Cancel")
        scrub(left, 82)
        active.highlight("Open Trash")
        host.performTouchInput { up() }
        rule.onNodeWithTag("trash-page", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("side-grip-right").assertIsDisplayed()

        val right = stroke(right = true, wideGrip = true)
        startPull(right)
        scrub(right, 38)
        active.highlight("Recovery drafts")
        host.performTouchInput { up() }
        rule.onNodeWithTag("recovery-page", useUnmergedTree = true).assertIsDisplayed()

        rule.onNodeWithContentDescription("Side menu").performClick()
        rule.onNodeWithTag("side-menu-action-notes").performClick()
        newNote.assertIsDisplayed()
    }

    @Test
    fun verticalScrollFromAGripKeepsReadingAndDoesNotOpenTheSideMenu() {
        newNote.performClick()
        waitFor("Preview")
        editor.performTextInput((1..90).joinToString("\n") { "Scroll sample $it" })
        rule.hideKeyboardForGestureTest()
        rule.onNodeWithText("Preview").performClick()
        waitFor("Scroll sample 1")
        val origin = stroke(right = false, wideGrip = true)
        host.performTouchInput {
            down(start(origin))
            for (step in 1..12) {
                moveTo(start(origin) - Offset(0f, (step * 15).dp.toPx()), delayMillis = 16)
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
        val left = strokeOnVisibleGrip(right = false)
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
        val left = stroke(right = false)
        startPull(left)
        active.assertDoesNotExist()
        host.performTouchInput { cancel() }
        editor.assertIsDisplayed()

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
