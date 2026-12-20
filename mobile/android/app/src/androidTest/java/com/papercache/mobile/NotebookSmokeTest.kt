package com.papercache.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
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
        rule.onNodeWithContentDescription("Note actions").performClick()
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
}
