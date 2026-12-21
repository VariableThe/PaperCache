package com.papercache.mobile

import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** Changing text can show the real IME; page drags are only a shortcut after it is dismissed. */
internal fun AndroidComposeTestRule<*, MainActivity>.hideKeyboardForGestureTest() {
    runOnIdle {
        val window = activity.window
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
    }
    waitUntil(5_000) {
        runOnIdle {
            val ime = WindowInsetsCompat.Type.ime()
            val insets = ViewCompat.getRootWindowInsets(activity.window.decorView)
            insets == null || (!insets.isVisible(ime) && insets.getInsets(ime).bottom == 0)
        }
    }
}
