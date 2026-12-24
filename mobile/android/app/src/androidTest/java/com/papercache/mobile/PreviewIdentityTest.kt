package com.papercache.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.core.content.pm.PackageInfoCompat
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
    fun inputPreviewHasItsOwnNotebookBesideBothPreviousPreviews() {
        val args = InstrumentationRegistry.getArguments()
        // Both paths name harmless files inside other synthetic emulator fixtures.
        assumeTrue(args.getString("papercachePreviewIsolation") == "1")
        val previous = listOf(
            "legacySentinel" to "com.papercache.mobile.preview",
            "sideMenuSentinel" to "com.papercache.mobile.sidemenu.preview",
        ).map { (argument, packageId) ->
            val sandbox = File(checkNotNull(args.getString(argument)))
            assertTrue(sandbox.path == "/data/user/0/$packageId/files/papercache-preview-identity.txt" ||
                sandbox.path == "/data/data/$packageId/files/papercache-preview-identity.txt")
            sandbox
        }

        rule.activityRule.scenario.onActivity { app ->
            assertEquals("com.papercache.mobile.sidemenu.inputpreview", app.packageName)
            assertEquals("PaperCache Input Preview", app.applicationInfo.loadLabel(app.packageManager).toString())
            val installed = app.packageManager.getPackageInfo(app.packageName, 0)
            assertEquals("0.2.0-input-preview", installed.versionName)
            assertEquals(3L, PackageInfoCompat.getLongVersionCode(installed))
            assertEquals(app.packageName, app.dataDir.name)
            previous.forEach { assertFalse("Input Preview can read a private file from an older app", it.canRead()) }
            assertFalse(File(app.filesDir, "papercache-preview-identity.txt").exists())
        }
        rule.onNodeWithText("INPUT PREVIEW · 03").assertIsDisplayed()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("A blank notebook.").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("A blank notebook.").assertIsDisplayed()
        rule.onNodeWithText("ON THIS DEVICE  /  0").assertIsDisplayed()
    }
}
