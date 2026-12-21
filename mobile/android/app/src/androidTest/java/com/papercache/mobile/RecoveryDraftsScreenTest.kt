package com.papercache.mobile

import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.papercache.mobile.data.RecoveryDraft
import com.papercache.mobile.ui.RecoveryDraftsScreen
import com.papercache.mobile.ui.RecoveryList
import com.papercache.mobile.ui.theme.PaperCacheTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecoveryDraftsScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun unavailableStorageDoesNotHideTheFallbackDraftOrItsActions() {
        val fallback = RecoveryDraft("test-draft", "test-original", "Fallback.md", "synthetic unsaved draft", 1)
        var retryCount = 0
        var saveRequested: String? = null
        // Replace the existing Activity content with this screen and two controlled conditions.
        rule.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                PaperCacheTheme {
                    RecoveryDraftsScreen(
                        state = RecoveryList(drafts = listOf(fallback), unavailable = true),
                        saving = emptySet(),
                        snackbar = remember { SnackbarHostState() },
                        onBack = {},
                        onOpenTrash = {},
                        onRetry = { retryCount++ },
                        onSaveCopy = { saveRequested = it },
                    )
                }
            }
        }

        rule.onNodeWithText("Could not load saved recovery drafts.").assertIsDisplayed()
        rule.onNodeWithText("Retry").assertIsDisplayed().performClick()
        rule.onNodeWithText("Fallback.md").assertIsDisplayed()
        rule.onNodeWithText("Review").assertIsDisplayed().performClick()
        rule.onNodeWithText("Save copy").assertIsDisplayed().performClick()
        rule.runOnIdle {
            assertEquals(1, retryCount)
            assertEquals(fallback.draftId, saveRequested)
        }
    }
}
