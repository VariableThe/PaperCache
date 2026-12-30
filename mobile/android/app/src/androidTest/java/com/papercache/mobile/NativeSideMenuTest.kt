package com.papercache.mobile

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import kotlin.math.roundToInt

/** Inject via Android's InputDispatcher, not Compose's direct-to-View test injection. */
@RunWith(AndroidJUnit4::class)
class NativeSideMenuTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val active get() = rule.onNodeWithTag("side-menu-active", useUnmergedTree = true)
    private val newNote get() = rule.onNodeWithContentDescription("New note")
    private val recovery get() = rule.onNodeWithTag("recovery-page", useUnmergedTree = true)

    @Test
    fun appHandlesWorkWithNativeFingerWhileBackRemainsWithAndroid() {
        val mode = InstrumentationRegistry.getArguments().getString("papercacheNativeNavMode")?.toIntOrNull()
        assumeTrue("Run explicitly for each Android navigation mode", mode == 0 || mode == 2)
        assertEquals("This system input fixture targets API 35", 35, Build.VERSION.SDK_INT)
        assertEquals(
            "Run against the isolated test notebook",
            "com.papercache.mobile.sidemenu.inputpreview",
            rule.activity.packageName,
        )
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
                back.right,
                bars.left,
                bars.right,
            )
        }
        if (mode == 2) {
            assertTrue("Gesture Back insets missing", window.gestureBackLeft > 0 && window.gestureBackRight > 0)
        }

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
        // Reset using the dialog's actual button; OS Back is tested separately below.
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
        recovery.assertIsDisplayed()
        rule.onNodeWithContentDescription("Back to notes").assertIsDisplayed().performClick()
        newNote.assertIsDisplayed()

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
            recovery.assertDoesNotExist()
            rule.onNodeWithTag("side-menu-action-new").assertDoesNotExist()
            newNote.assertIsDisplayed()
        }

        // Both left and right must commit a highlighted destination using native UP.
        fromRightWhileHighlighted { finger, _ -> finger.release() }
        recovery.assertIsDisplayed()
        rule.onNodeWithContentDescription("Back to notes").assertIsDisplayed().performClick()
        stillInNotebook()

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
        // Separate platform gate: the app handles have already proved both native
        // releases and cancellation paths. Toolbar resets are not Back evidence.
        for ((index, side) in listOf("left", "right").withIndex()) {
            rule.onNodeWithTag("side-grip-" + side).performClick()
            rule.onNodeWithTag("side-menu-action-recovery").performClick()
            recovery.assertIsDisplayed()
            active.assertDoesNotExist()
            val gesture = mode == 2
            val route = if (gesture) side + " system edge" else "system navbar button"
            var stage = "waiting for a focused Recovery with Back enabled and IME hidden"
            try {
                rule.waitUntil(5_000) { backReadiness().ready }
                if (gesture) {
                    stage = "sending the system edge stroke"
                    // The gutter at the strip's y is outside both the app grip
                    // and Recovery's body swipe area. Use screen coordinates.
                    val fromLeft = side == "left"
                    val y = grip(side, 0.5f, 0.5f).y.roundToInt()
                    val edge = if (fromLeft) window.gestureBackLeft else window.gestureBackRight
                    val inside = minOf(dp(3), (edge - 1) / 2f).roundToInt()
                    assertTrue("No usable coordinate inside the Back gutter", inside in 1 until edge)
                    val x = window.screenOffset.x.roundToInt() +
                        (if (fromLeft) inside else window.right - 1 - inside)
                    val travel = minOf(dp(180), window.right * 0.44f).roundToInt()
                    assertTrue("Insufficient space for a native edge stroke", travel >= dp(64))
                    val endX = x + (if (fromLeft) travel else -travel)
                    val displayId = rule.runOnIdle { checkNotNull(decor.display).displayId }
                    swipeSystemEdge(displayId, x, y, endX)
                } else {
                    stage = "locating and tapping the SystemUI Back button"
                    // Tap the measured SystemUI widget, not an injected key or
                    // an app toolbar action. There is no alternate success path.
                    press(threeButtonBackCenter())
                }
                stage = "waiting for the notebook after platform Back"
                rule.waitUntil(5_000) {
                    rule.onAllNodesWithContentDescription("New note").fetchSemanticsNodes().isNotEmpty()
                }
                stillInNotebook()
            } catch (failure: ComposeTimeoutException) {
                val case = index + 1
                val ready = runCatching { backReadiness().toString() }.getOrDefault("unavailable")
                val onRecovery = runCatching {
                    rule.onAllNodesWithTag("recovery-page", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                }.getOrNull()
                val system = systemBackDiagnostics()
                throw AssertionError(
                    "Platform Back via $route (case $case in mode $mode) timed out while $stage; " +
                        "recovery=$onRecovery, app=$ready, system=$system",
                    failure,
                )
            }
        }
    }

    private fun assertHighlight(label: String) = active.assertIsDisplayed().assert(
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label),
    )

    private data class BackReadiness(val focused: Boolean, val keyboardHidden: Boolean, val callback: Boolean) {
        val ready get() = focused && keyboardHidden && callback
    }

    private fun backReadiness() = rule.runOnIdle {
        val decor = rule.activity.window.decorView
        val insets = ViewCompat.getRootWindowInsets(decor)
        val ime = WindowInsetsCompat.Type.ime()
        BackReadiness(
            focused = decor.hasWindowFocus(),
            keyboardHidden = insets != null && !insets.isVisible(ime) && insets.getInsets(ime).bottom == 0,
            callback = rule.activity.onBackPressedDispatcher.hasEnabledCallbacks(),
        )
    }

    private fun swipeSystemEdge(displayId: Int, x: Int, y: Int, endX: Int) {
        // Let Android's InputShellCommand time DOWN/MOVE/UP in one invocation.
        // UiAutomation can wait for WM transactions before dispatching DOWN,
        // making hand-built timestamps exceed the system's long-press deadline.
        val command = "/system/bin/toybox timeout -k 1 5 /system/bin/input touchscreen -d $displayId swipe $x $y $endX $y 300"
        val output = instrumentation.uiAutomation.executeShellCommand(command)
        val quiet = ParcelFileDescriptor.AutoCloseInputStream(output).use { it.read() == -1 }
        assertTrue("Unexpected output from the API 35 touchscreen swipe command", quiet)
        // Silence from input does not establish success; the caller still requires
        // Recovery to disappear and the notebook to return.
    }

    private fun threeButtonBackCenter(): Offset {
        val automation = instrumentation.uiAutomation
        val info = checkNotNull(automation.serviceInfo)
        val originalFlags = info.flags
        info.flags = originalFlags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
            AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        automation.serviceInfo = info
        try {
            val nav = rule.runOnIdle {
                val decor = rule.activity.window.decorView
                val location = IntArray(2).also(decor::getLocationOnScreen)
                val bars = checkNotNull(ViewCompat.getRootWindowInsets(decor))
                    .getInsets(WindowInsetsCompat.Type.navigationBars())
                check(bars.bottom > 0 && decor.height > decor.width) { "Expected a portrait software navbar" }
                val bottom = location[1] + decor.height
                Rect(location[0], bottom - bars.bottom, location[0] + decor.width, bottom)
            }
            var target: Rect? = null
            rule.waitUntil(5_000) {
                target = automation.windows.asSequence()
                    .filter { it.type == AccessibilityWindowInfo.TYPE_SYSTEM }
                    .mapNotNull { it.root }
                    .flatMap { it.findAccessibilityNodeInfosByViewId("com.android.systemui:id/back").asSequence() }
                    .filter { it.isVisibleToUser && it.isEnabled }
                    .map { node -> Rect().also(node::getBoundsInScreen) }
                    .firstOrNull { !it.isEmpty && nav.contains(it.centerX(), it.centerY()) }
                target != null
            }
            val bounds = checkNotNull(target)
            return Offset(bounds.exactCenterX(), bounds.exactCenterY())
        } catch (missing: ComposeTimeoutException) {
            // Some API 35 SystemUI builds don't expose a view ID for a navigation
            // key. Locate the rendered Back triangle instead. Never inject KEYCODE_BACK
            // or fall back to app coordinates. No image leaves the disposable fixture.
            return renderedBackCenter()
        } finally {
            info.flags = originalFlags
            automation.serviceInfo = info
        }
    }

    private fun renderedBackCenter(): Offset {
        val bottomInset = rule.runOnIdle {
            val decor = rule.activity.window.decorView
            checkNotNull(ViewCompat.getRootWindowInsets(decor))
                .getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
        }
        val frame = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        val screenshot = try {
            checkNotNull(frame.copy(android.graphics.Bitmap.Config.ARGB_8888, false))
        } finally {
            frame.recycle()
        }
        try {
            val bottom = screenshot.height
            val top = bottom - bottomInset
            val width = screenshot.width
            check(bottomInset in 20..(bottom / 6) && bottom > width)
            // Pixel 6, stock English three-button navigation. In the left third of
            // the system bar the only glyph should be the left-pointing triangle.
            fun luma(x: Int, y: Int): Int {
                val c = screenshot.getPixel(x, y)
                return (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10
            }
            val counts = IntArray(width / 3)
            val bounds = Rect()
            for (y in top + bottomInset / 8 until bottom - bottomInset / 8) {
                val base = luma(width / 30, y)
                for (x in width / 12 until counts.size) {
                    if (kotlin.math.abs(luma(x, y) - base) > 80) {
                        counts[x]++
                        bounds.union(x, y, x + 1, y + 1)
                    }
                }
            }
            check(bounds.width() in bottomInset / 6..bottomInset && bounds.height() in bottomInset / 6..bottomInset) {
                "Could not isolate a system Back glyph: width=${bounds.width()}, height=${bounds.height()}, bar=$bottomInset"
            }
            val half = bounds.centerX()
            val leftMass = (bounds.left until half).sumOf { counts[it] }
            val rightMass = (half until bounds.right).sumOf { counts[it] }
            check(leftMass > 0 && rightMass * 2 > leftMass * 3) { "Not a left-facing three-button Back glyph" }
            return Offset(bounds.exactCenterX(), bounds.exactCenterY())
        } finally {
            screenshot.recycle()
        }
    }

    private fun systemBackDiagnostics(): String = runCatching {
        // Read-only on the synthetic emulator after a timeout. Report just
        // allowlisted flags and widths; never a dump, titles, or coordinates.
        val dump = instrumentation.uiAutomation.executeShellCommand(
            "/system/bin/toybox timeout -k 1 4 /system/bin/dumpsys activity service com.android.systemui/.SystemUIService",
        )
        ParcelFileDescriptor.AutoCloseInputStream(dump).bufferedReader().useLines { lines ->
            val edge = lines.map { it.trim() }.dropWhile { it != "EdgeBackGestureHandler:" }.drop(1).take(65).toList()
            val allowed = Regex("(?:mIsEnabled|mIsBackGestureAllowed|mAllowGesture|mInRejectedExclusion|" +
                "mUsingThreeButtonNav|mEdgeWidthLeft|mEdgeWidthRight|mGestureBlockingActivityRunning|" +
                "mDisabledForQuickstep)=(?:true|false|[0-9]{1,4})")
            val flags = edge.filter(allowed::matches).take(9)
            val last = edge.dropWhile { !it.startsWith("mGestureLogInsideInsets=") }
                .takeWhile { !it.startsWith("mGestureLogOutsideInsets=") }.lastOrNull { "Gesture [" in it }
            val lastDown = last?.let { line ->
                Regex("(?:alw|backAlw|qsDisbld|blkdAct)=(?:true|false)", RegexOption.IGNORE_CASE)
                    .findAll(line).map { it.value }.take(4).joinToString(",")
            }
            (flags + listOfNotNull(lastDown?.takeIf { it.isNotEmpty() }?.let { "lastEdgeDown=$it" }))
                .joinToString(",").ifEmpty { "no edge-monitor status" }
        }
    }.getOrDefault("unavailable")

    private data class WindowGeometry(
        val screenOffset: Offset,
        val right: Int,
        val gestureBackLeft: Int,
        val gestureBackRight: Int,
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
