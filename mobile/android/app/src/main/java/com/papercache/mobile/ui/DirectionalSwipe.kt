package com.papercache.mobile.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * A modest, non-destructive swipe on a caller-selected region. Compose's horizontal
 * detector waits for axis-specific touch slop, leaving taps and vertical scrolling alone.
 * No system-gesture exclusion: Android still owns the display edges.
 */
@Composable
internal fun Modifier.paperSwipe(onForward: () -> Unit, onBackward: () -> Unit): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    val forward by rememberUpdatedState(onForward)
    val backward by rememberUpdatedState(onBackward)

    return pointerInput(layoutDirection) {
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onHorizontalDrag = { _, delta -> distance += delta },
            onDragCancel = { distance = 0f },
            onDragEnd = {
                val threshold = (size.width * 0.22f).coerceIn(24.dp.toPx(), 44.dp.toPx())
                when (paperSwipeDirection(distance, threshold, layoutDirection == LayoutDirection.Rtl)) {
                    PaperSwipeDirection.FORWARD -> forward()
                    PaperSwipeDirection.BACKWARD -> backward()
                    null -> Unit
                }
            },
        )
    }
}

internal enum class PaperSwipeDirection { FORWARD, BACKWARD }

internal fun paperSwipeDirection(distance: Float, threshold: Float, rtl: Boolean): PaperSwipeDirection? {
    val logicalDistance = if (rtl) -distance else distance
    return when {
        logicalDistance <= -threshold -> PaperSwipeDirection.FORWARD
        logicalDistance >= threshold -> PaperSwipeDirection.BACKWARD
        else -> null
    }
}
