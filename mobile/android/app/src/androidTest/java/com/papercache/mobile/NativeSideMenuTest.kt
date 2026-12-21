package com.papercache.mobile

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Inject via Android's InputDispatcher, not Compose's direct-to-View test injection. */
@RunWith(AndroidJUnit4::class)
class NativeSideMenuTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val active get() = rule.onNodeWithTag("side-menu-active", useUnmergedTree = true)
    private val newNote get() = rule.onNodeWithContentDescription("New note")

    @Test
    fun appHandlesWorkWithNativeFingerWhileBackRemainsWithAndroid() {
        val mode = InstrumentationRegistry.getArguments().getString("papercacheNativeNavMode")?.toIntOrNull()
        assumeTrue("Run explicitly for each Android navigation mode", mode == 0 || mode == 2)
        val resources = rule.activity.resources
        val modeResource = resources.getIdentifier("config_navBarInteractionMode", "integer", "android")
        assertTrue("Navigation mode resource was not available", modeResource != 0)
        assertEquals("The emulator did not apply the requested navigation overlay", mode, resources.getInteger(modeResource))
        val density = resources.displayMetrics.density
        fun dp(value: Int) = value * density

        val decor = rule.activity.window.decorView
        val window = rule.runOnIdle {
            val screenLocation = IntArray(2).also(decor::getLocationOnScreen)
            val windowLocation = IntArray(2).also(decor::getLocationInWindow)
            val inset = checkNotNull(ViewCompat.getRootWindowInsets(decor))
            val back = inset.getInsets(WindowInsetsCompat.Type.systemGestures())
            val bars = inset.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.systemGestures() or
                    WindowInsetsCompat.Type.displayCutout(),
            )
            WindowGeometry(
                Offset((screenLocation[0] - windowLocation[0]).toFloat(), (screenLocation[1] - windowLocation[1]).toFloat()),
                windowLocation[0] + decor.width,
                back.left,
                bars.left,
                bars.right,
            )
        }
        if (mode == 2) assertTrue("Gesture Back inset missing", window.gestureBackLeft > 0)

        fun grip(side: String, x: Float, y: Float): Offset {
            rule.awaitSideGrip(side)
            val bounds = rule.onNodeWithTag("side-grip-" + side).fetchSemanticsNode().boundsInWindow
            assertTrue("Side handle smaller than its advertised touch target", bounds.width >= dp(48) - 1 && bounds.height >= dp(48) - 1)
            assertTrue("Handle overlaps a system navigation region",
                bounds.left >= window.safeLeft + dp(5) && bounds.right <= window.right - window.safeRight - dp(5))
            return window.screenOffset + bounds.topLeft + Offset(bounds.width * x, bounds.height * y)
        }

        fun press(point: Offset) {
            NativeFinger(point).use { it.release() }
        }

        // A real tap exposes the existing buttons and doesn't open or change a note.
        press(grip("left", 0.76f, 0.26f))
        rule.onNodeWithTag("side-menu-action-new").assertIsDisplayed()
        // Reset using the dialog's actual button; OS Back is tested separately
        // after entering Recovery with a continuous native pull.
        rule.onNodeWithText("Cancel").assertIsDisplayed().performTouchInput { click(center) }
        rule.onNodeWithTag("side-menu-action-new").assertDoesNotExist()
        newNote.assertIsDisplayed()

        val left = grip("left", 0.18f, 0.73f)
        NativeFinger(left).use { finger ->
            SystemClock.sleep(ViewConfiguration.getLongPressTimeout().toLong() + 60)
            for ((x, y) in listOf(3 to 5, 7 to 10, 14 to 13, 23 to 13, 37 to 13, 61 to 13)) {
                finger.move(left + Offset(dp(x), dp(y)))
            }
            assertHighlight("Cancel")
            finger.move(left + Offset(dp(61), dp(51)))
            assertHighlight("Recovery drafts")
            newNote.assertIsDisplayed()
            finger.release()
        }
        rule.onNodeWithTag("recovery-page", useUnmergedTree = true).assertIsDisplayed()

        fun backToNotebook() {
            if (mode == 2) {
                // Native edge, in the strip, outside both the app handle and body swipe area.
                val handleY = grip("left", 0.45f, 0.5f).y
                val edge = Offset(window.screenOffset.x + window.gestureBackLeft * 0.25f, handleY)
                NativeFinger(edge).use { finger ->
                    for (x in listOf(4, 13, 27, 48, 75, 106, 140)) finger.move(edge + Offset(dp(x), 0f))
                    finger.release()
                }
            } else {
                nativeBackKey()
            }
            rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("New note").fetchSemanticsNodes().isNotEmpty() }
            active.assertDoesNotExist()
        }

        backToNotebook()

        fun fromRightWhileHighlighted(useFinger: (NativeFinger, Offset) -> Unit) {
            val right = grip("right", 0.83f, 0.38f)
            NativeFinger(right).use { finger ->
                for ((x, y) in listOf(4 to -4, 9 to -6, 16 to -8, 28 to -10, 60 to -10)) {
                    finger.move(right + Offset(-dp(x), dp(y)))
                }
                assertHighlight("Cancel")
                finger.move(right + Offset(-dp(60), dp(27)))
                assertHighlight("Recovery drafts")
                newNote.assertIsDisplayed()
                useFinger(finger, right)
            }
        }

        fun stillInNotebook() {
            active.assertDoesNotExist()
            rule.onNodeWithTag("recovery-page", useUnmergedTree = true).assertDoesNotExist()
            rule.onNodeWithTag("side-menu-action-new").assertDoesNotExist()
            newNote.assertIsDisplayed()
        }

        // Both left and right must commit a highlighted destination using native UP.
        fromRightWhileHighlighted { finger, _ -> finger.release() }
        rule.onNodeWithTag("recovery-page", useUnmergedTree = true).assertIsDisplayed()
        backToNotebook()

        fromRightWhileHighlighted { finger, right ->
            finger.move(right)
            finger.release()
        }
        stillInNotebook()

        // An interrupted native stream cannot turn its last highlight into a selection.
        fromRightWhileHighlighted { finger, _ -> finger.cancel() }
        stillInNotebook()

        // A second contact on another control cancels the grip and cannot click that control.
        val secondTouch = window.screenOffset + newNote.fetchSemanticsNode().boundsInWindow.center
        fromRightWhileHighlighted { finger, _ ->
            finger.pressSecond(secondTouch)
            active.assertDoesNotExist()
            finger.releaseSecond()
            finger.release()
        }
        stillInNotebook()
    }

    private fun assertHighlight(label: String) = active.assertIsDisplayed().assert(
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label),
    )

    private fun nativeBackKey() {
        // The instrumentation API supplies the event time and keyboard source
        // before handing the key to Android's input dispatcher. The app's Back
        // callback is not called directly.
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
    }

    private data class WindowGeometry(
        val screenOffset: Offset,
        val right: Int,
        val gestureBackLeft: Int,
        val safeLeft: Int,
        val safeRight: Int,
    )

    private inner class NativeFinger(private var point: Offset) : AutoCloseable {
        private val startedAt = SystemClock.uptimeMillis()
        private val deviceId = InputDevice.getDeviceIds().firstOrNull {
            InputDevice.getDevice(it)?.supportsSource(InputDevice.SOURCE_TOUCHSCREEN) == true
        } ?: 0
        private var finished = false
        private var second: Offset? = null

        init { inject(MotionEvent.ACTION_DOWN) }

        fun move(next: Offset) {
            SystemClock.sleep(18)
            point = next
            inject(MotionEvent.ACTION_MOVE)
        }

        fun pressSecond(at: Offset) {
            check(second == null && !finished)
            second = at
            inject(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
        }

        fun releaseSecond() {
            check(second != null && !finished)
            inject(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
            second = null
        }

        fun release() {
            check(second == null && !finished)
            inject(MotionEvent.ACTION_UP)
            finished = true
        }

        fun cancel() {
            check(!finished)
            finished = true
            inject(MotionEvent.ACTION_CANCEL)
        }

        override fun close() {
            if (!finished) cancel()
        }

        private fun inject(action: Int) {
            val points = listOfNotNull(point, second)
            val masked = action and MotionEvent.ACTION_MASK
            val releasedIndex = if (masked == MotionEvent.ACTION_POINTER_UP) {
                action shr MotionEvent.ACTION_POINTER_INDEX_SHIFT
            } else {
                -1
            }
            val fingers = Array(points.size) { index ->
                MotionEvent.PointerProperties().apply {
                    id = index
                    toolType = MotionEvent.TOOL_TYPE_FINGER
                }
            }
            val coordinates = Array(points.size) { index ->
                MotionEvent.PointerCoords().apply {
                    x = points[index].x
                    y = points[index].y
                    pressure = if (masked == MotionEvent.ACTION_UP || masked == MotionEvent.ACTION_CANCEL || releasedIndex == index) 0f else 1f
                    size = 0.1f
                }
            }
            val event = MotionEvent.obtain(
                startedAt, SystemClock.uptimeMillis(), action, points.size, fingers, coordinates,
                0, 0, 1f, 1f, deviceId, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            try {
                assertTrue("Window Manager did not inject touchscreen action " + action, instrumentation.uiAutomation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
    }
}
