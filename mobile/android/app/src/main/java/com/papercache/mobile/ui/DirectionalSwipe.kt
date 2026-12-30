package com.papercache.mobile.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal class SwipeAction(val label: String, val perform: () -> Unit)

/**
 * Only a deliberate, released one-finger swipe navigates. Observe the Main pass
 * after children so scrolling and text selection have priority. Never request
 * system gesture exclusions: Android may cancel us for an edge Back.
 */
@Composable
internal fun SwipeSurface(
    modifier: Modifier = Modifier,
    forward: SwipeAction? = null,
    backward: SwipeAction? = null,
    content: @Composable () -> Unit,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val next by rememberUpdatedState(forward)
    val previous by rememberUpdatedState(backward)
    var progress by remember { mutableFloatStateOf(0f) }
    val offset by animateFloatAsState(progress, label = "Swipe feedback")

    val touch = if (forward == null && backward == null) Modifier else {
        Modifier.pointerInput(rtl, forward?.label, backward?.label) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.type != PointerType.Touch) return@awaitEachGesture
                val threshold = (size.width * 0.22f).coerceIn(36.dp.toPx(), 64.dp.toPx())
                val slop = viewConfiguration.touchSlop
                var claimed = false
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        val delta = change.position - down.position
                        if (!change.pressed) {
                            if (claimed && change.changedToUp() && isHorizontal(delta.x, delta.y)) {
                                change.consume()
                                when (paperSwipeDirection(delta.x, threshold, rtl)) {
                                    PaperSwipeDirection.FORWARD -> next?.perform?.invoke()
                                    PaperSwipeDirection.BACKWARD -> previous?.perform?.invoke()
                                    null -> Unit
                                }
                            }
                            break
                        }
                        if (!claimed) {
                            if (change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                            if (delta.getDistance() < slop) continue
                            // Once a gesture starts vertically it can never become navigation.
                            if (!isHorizontal(delta.x, delta.y)) break
                            claimed = true
                        }
                        // Cancel pending clicks even when the user drags back to the starting point.
                        change.consume()
                        progress = if (isHorizontal(delta.x, delta.y)) {
                            (delta.x / threshold).coerceIn(-1f, 1f)
                        } else 0f
                    }
                } finally {
                    progress = 0f
                }
            }
        }
    }
    val toNext = if (rtl) progress > 0 else progress < 0
    val target = if (toNext) forward else backward
    Box(modifier.then(touch).clipToBounds()) {
        Box(Modifier.graphicsLayer { translationX = offset * 14.dp.toPx() }) { content() }
        // The cue is purely visual: every action also has a named, tappable control.
        if (progress != 0f && target != null) {
            Box(
                Modifier.matchParentSize(),
                contentAlignment = if (toNext) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Text(
                    target.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    maxLines = 1,
                    modifier = Modifier.clearAndSetSemantics {}
                        .graphicsLayer { alpha = 0.3f + 0.7f * abs(progress) }
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

internal fun isHorizontal(dx: Float, dy: Float) = abs(dx) > abs(dy) * 1.5f

internal enum class PaperSwipeDirection { FORWARD, BACKWARD }

internal fun paperSwipeDirection(distance: Float, threshold: Float, rtl: Boolean): PaperSwipeDirection? {
    val logicalDistance = if (rtl) -distance else distance
    return when {
        logicalDistance <= -threshold -> PaperSwipeDirection.FORWARD
        logicalDistance >= threshold -> PaperSwipeDirection.BACKWARD
        else -> null
    }
}
