package com.papercache.mobile.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag as semanticsTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

internal data class SideAction(val id: String, val label: String, val icon: ImageVector, val select: (() -> Unit)?)

internal enum class MenuEdge {
    LEFT, RIGHT;

    fun inward(deltaX: Float): Float = if (this == LEFT) deltaX else -deltaX
}

internal fun menuEdgeAt(x: Float, width: Float, left: Float, right: Float, band: Float): MenuEdge? = when {
    width <= left + right + band * 2 -> null
    x >= left && x < left + band -> MenuEdge.LEFT
    width - x >= right && width - x < right + band -> MenuEdge.RIGHT
    else -> null
}

internal fun activeRailWidth(y: Float, centerY: Float, halfGripHeight: Float, narrow: Float, wide: Float): Float =
    if (abs(y - centerY) <= halfGripHeight) wide else narrow

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun notebookKeyboardVisible(): Boolean =
    // A floating IME may be visible with no bottom overlap. Keep the inset
    // check as well until the keyboard finishes its exit animation.
    WindowInsets.isImeVisible || WindowInsets.ime.getBottom(LocalDensity.current) > 0

internal fun canScrubFrom(y: Float, top: Float, bottom: Float, above: Int, below: Int, step: Float): Boolean =
    y >= top + above * step && y <= bottom - below * step

/** A relative detent with hysteresis so a thumb paused at a boundary does not buzz. */
internal fun scrubbedIndex(
    deltaY: Float,
    aboveStep: Float,
    belowStep: Float,
    originIndex: Int,
    previous: Int,
    lastIndex: Int,
): Int {
    val step = if (deltaY < 0) aboveStep else belowStep
    val position = (originIndex + deltaY / step).coerceIn(0f, lastIndex.toFloat())
    return when {
        position >= previous + 0.64f -> floor(position + 0.36f).toInt()
        position <= previous - 0.64f -> ceil(position - 0.36f).toInt()
        else -> previous
    }.coerceIn(0, lastIndex)
}

private data class ScrubMenu(
    val edge: MenuEdge,
    val originY: Float,
    val aboveStep: Float,
    val belowStep: Float,
    val width: Dp,
    val left: Int,
    val top: Int,
    val selected: Int,
)

private val Cancel = SideAction("cancel", "Cancel", Icons.Filled.Close, null)
private val HeaderHeight = 32.dp
private val FooterHeight = 28.dp

@Composable
internal fun SideMenuToolbarButton(enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(Icons.Filled.MoreVert, contentDescription = "Side menu")
    }
}

/**
 * Only intercept an inward-first drag beginning just inside the OS Back area.
 * Claim at touch slop in the Initial pass before ordinary page/row swipes can
 * claim the same stroke. Do not consume the down, taps, holds or vertical drags.
 */
@Composable
internal fun SideMenuHost(
    actions: List<SideAction>,
    showButtons: Boolean,
    onDismissButtons: () -> Unit,
    gestureEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val originIndex = (actions.size + 1) / 2
    val items = actions.toMutableList().apply { add(originIndex, Cancel) }
    val ids = items.map(SideAction::id)
    val currentItems by rememberUpdatedState(items)
    var menu by remember { mutableStateOf<ScrubMenu?>(null) }
    var cancelSignal by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val gestures = WindowInsets.systemGestures
    val safe = WindowInsets.safeDrawing
    val keyboard = notebookKeyboardVisible()
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val view = LocalView.current
    val rowHeight = (44 * density.fontScale.coerceIn(1f, 1.5f)).dp
    val leftMargin = maxOf(gestures.getLeft(density, direction), safe.getLeft(density, direction))
    val rightMargin = maxOf(gestures.getRight(density, direction), safe.getRight(density, direction))
    val topMargin = safe.getTop(density)
    val bottomMargin = safe.getBottom(density)

    val narrowBand = with(density) { 18.dp.toPx() }
    val left = with(density) { maxOf(leftMargin.toFloat(), 16.dp.toPx()) + 2.dp.toPx() }
    val right = with(density) { maxOf(rightMargin.toFloat(), 16.dp.toPx()) + 2.dp.toPx() }
    val inset = with(density) { 8.dp.toPx() }
    val top = topMargin + inset
    val bottom = viewport.height - bottomMargin - inset
    val width = viewport.width.toFloat()
    val center = (top + bottom) / 2
    val gripHalfHeight = with(density) { 42.dp.toPx() }
    // The visible middle grip is wider; elsewhere preserve the existing narrow rail.
    // Keep the extra width short of ordinary page/row swipe starts on narrow phones.
    val wideBand = with(density) { (width * 0.20f - maxOf(left, right)).coerceIn(narrowBand, 36.dp.toPx()) }
    val panelHeight = with(density) { HeaderHeight.toPx() + items.size * rowHeight.toPx() + FooterHeight.toPx() }
    val panelWidth = with(density) { min(224.dp.toPx(), width - left - right - 2 * inset) }
    val canPull = gestureEnabled && !keyboard && !showButtons && actions.isNotEmpty() &&
        bottom - top >= panelHeight && panelWidth >= with(density) { 128.dp.toPx() }

    BackHandler(enabled = menu != null) {
        cancelSignal++
        menu = null
    }

    val touch = if (!canPull) Modifier else {
        Modifier.pointerInput(ids, cancelSignal, view, rowHeight, leftMargin, rightMargin, topMargin, bottomMargin, viewport) {
            awaitEachGesture {
                val start = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (start.type != PointerType.Touch) return@awaitEachGesture
                val startedWithSignal = cancelSignal
                val band = activeRailWidth(start.position.y, center, gripHalfHeight, narrowBand, wideBand)
                val edge = menuEdgeAt(start.position.x, width, left, right, band)
                    ?: return@awaitEachGesture
                val belowCount = items.lastIndex - originIndex
                val h = rowHeight.toPx()
                val slop = viewConfiguration.touchSlop
                val openAt = maxOf(28.dp.toPx(), slop * 1.5f)
                val endRoom = 20.dp.toPx()
                if (!canScrubFrom(start.position.y, top + openAt / 1.5f, bottom - openAt / 1.5f, originIndex, belowCount, endRoom)) {
                    return@awaitEachGesture
                }

                var ownsDrag = false
                var active: ScrubMenu? = null
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (change.id != start.id || change.isConsumed || cancelSignal != startedWithSignal) break
                        val delta = change.position - start.position
                        val pull = edge.inward(delta.x)
                        if (!change.pressed) {
                            val selected = active?.selected
                            if (selected != null && change.changedToUp() && pull > slop && change.position.y in top..bottom) {
                                change.consume()
                                menu = null
                                currentItems.getOrNull(selected)?.takeIf { it.id == ids[selected] }?.select?.invoke()
                            }
                            break
                        }
                        if (!ownsDrag) {
                            if (change.uptimeMillis - start.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                            if (delta.getDistance() < slop) {
                                // Respect a child that already started selecting or scrolling.
                                val final = awaitPointerEvent(PointerEventPass.Final).changes.singleOrNull() ?: break
                                if (delta.getDistance() > 0 && final.isConsumed) break
                                continue
                            }
                            if (pull <= 0 || !isHorizontal(delta.x, delta.y)) break
                            ownsDrag = true
                        }
                        change.consume()
                        val previous = active
                        if (previous == null && !isHorizontal(delta.x, delta.y)) break
                        if (previous == null && pull >= openAt) {
                            val origin = change.position.y
                            // One fast event can overshoot the normal diagonal allowance.
                            if (!canScrubFrom(origin, top, bottom, originIndex, belowCount, endRoom)) break
                            // Keep every item reachable without requiring a drag into a system bar.
                            val above = min(h, (origin - top) / originIndex.coerceAtLeast(1)).coerceAtLeast(endRoom)
                            val below = min(h, (bottom - origin) / belowCount.coerceAtLeast(1)).coerceAtLeast(endRoom)
                            active = ScrubMenu(
                                edge, origin, above, below, panelWidth.toDp(),
                                (if (edge == MenuEdge.LEFT) left + inset else width - right - inset - panelWidth).roundToInt(),
                                (origin - HeaderHeight.toPx() - (originIndex + 0.5f) * h)
                                    .coerceIn(top, bottom - panelHeight).roundToInt(),
                                originIndex,
                            )
                            menu = active
                        } else if (previous != null) {
                            // Move the same thumb back toward its starting edge to cancel.
                            if (pull <= slop || change.position.y !in top..bottom) break
                            val selected = scrubbedIndex(
                                change.position.y - previous.originY,
                                previous.aboveStep, previous.belowStep, originIndex, previous.selected, items.lastIndex,
                            )
                            if (selected != previous.selected) {
                                active = previous.copy(selected = selected)
                                menu = active
                                val tick = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.SEGMENT_TICK
                                else HapticFeedbackConstants.CLOCK_TICK
                                view.performHapticFeedback(tick)
                            }
                        }
                    }
                } finally {
                    menu = null
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }.testTag("side-menu-host").then(touch)) {
        content()
        if (canPull && menu == null) {
            // Bias the visible target toward the app, well beyond the Back strip.
            val innerStart = wideBand * 0.75f
            SideGrip("left", left + innerStart, center)
            SideGrip("right", width - right - innerStart, center)
        }
        menu?.takeIf { it.selected in items.indices }?.let { ScrubMenuPanel(it, items, rowHeight) }
    }
    if (showButtons) {
        AlertDialog(
            onDismissRequest = onDismissButtons,
            title = { Text("Side menu") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    for (action in actions) {
                        TextButton(
                            modifier = Modifier.fillMaxWidth().testTag("side-menu-action-${action.id}"),
                            onClick = {
                                onDismissButtons()
                                action.select?.invoke()
                            },
                        ) { SideActionLabel(action, maxLines = 3) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismissButtons) { Text("Cancel") } },
        )
    }
}

/** Decorative only: clicks, long presses and vertical drags still reach the real controls. */
@Composable
private fun BoxScope.SideGrip(side: String, x: Float, y: Float) {
    val density = LocalDensity.current
    val gripSize = 4.dp
    val gripHeight = 40.dp
    val left = with(density) { (x - gripSize.toPx() / 2).roundToInt() }
    val top = with(density) { (y - gripHeight.toPx() / 2).roundToInt() }
    Box(
        modifier = Modifier.align(AbsoluteAlignment.TopLeft)
            .absoluteOffset { IntOffset(left, top) }
            .size(gripSize, gripHeight)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.84f), RoundedCornerShape(4.dp))
            .testTag("side-grip-" + side),
    )
}

@Composable
private fun BoxScope.ScrubMenuPanel(menu: ScrubMenu, items: List<SideAction>, rowHeight: Dp) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.align(AbsoluteAlignment.TopLeft)
            .absoluteOffset { IntOffset(menu.left, menu.top) }
            .width(menu.width)
            .clearAndSetSemantics {
                semanticsTag = "side-menu-active"
                contentDescription = if (menu.edge == MenuEdge.LEFT) "Left side menu" else "Right side menu"
                stateDescription = items[menu.selected].label
            },
        color = colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 8.dp,
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(HeaderHeight).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                Text("SIDE MENU", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            for ((index, item) in items.withIndex()) {
                val selected = menu.selected == index
                Box(
                    modifier = Modifier.fillMaxWidth().height(rowHeight).padding(horizontal = 6.dp)
                        .background(if (selected) colors.primary else Color.Transparent, RoundedCornerShape(9.dp))
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    SideActionLabel(item, if (selected) colors.onPrimary else colors.onSurface)
                }
            }
            Box(Modifier.height(FooterHeight).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                Text("Slide, then release", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SideActionLabel(action: SideAction, color: Color = MaterialTheme.colorScheme.onSurface, maxLines: Int = 1) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(action.icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = color)
        Text(action.label, style = MaterialTheme.typography.labelMedium, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}
