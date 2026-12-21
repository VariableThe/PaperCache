package com.papercache.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PreviewIdentityTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Suppress("DEPRECATION")
    @Test
    fun isolatedPreviewStartsWithItsOwnNotebookBesideTheLegacyApp() {
        val args = InstrumentationRegistry.getArguments()
        // This check uses only the separate legacy fixture set up by CI.
        assumeTrue(args.getString("papercachePreviewIsolation") == "1")
        val sentinel = checkNotNull(args.getString("legacySentinel"))
        assertTrue(sentinel.endsWith("/com.papercache.mobile.preview/files/papercache-legacy-only.txt"))

        rule.activityRule.scenario.onActivity { app ->
            assertEquals("com.papercache.mobile.sidemenu.preview", app.packageName)
            assertEquals("PaperCache Side Menu Preview", app.applicationInfo.loadLabel(app.packageManager).toString())
            assertEquals("0.2.0-side-menu-preview", app.packageManager.getPackageInfo(app.packageName, 0).versionName)
            assertTrue(app.dataDir.name == app.packageName)
            assertFalse("preview can read a file private to the old package", File(sentinel).canRead())
            assertFalse(File(app.filesDir, "papercache-legacy-only.txt").exists())
        }
        rule.onNodeWithText("SIDE MENU PREVIEW").assertIsDisplayed()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("A blank notebook.").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("A blank notebook.").assertIsDisplayed()
        rule.onNodeWithText("ON THIS DEVICE  /  0").assertIsDisplayed()
    }
}
