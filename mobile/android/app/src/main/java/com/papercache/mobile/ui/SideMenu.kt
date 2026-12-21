package com.papercache.mobile.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.safeGestures
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag as semanticsTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt

internal data class SideAction(val id: String, val label: String, val icon: ImageVector, val select: (() -> Unit)?)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun notebookKeyboardVisible(): Boolean =
    // A floating IME may be visible with no bottom overlap. Keep the inset
    // check as well until the keyboard finishes its exit animation.
    WindowInsets.isImeVisible || WindowInsets.ime.getBottom(LocalDensity.current) > 0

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

private val HandleSize = 48.dp

private data class HandleSpace(
    val top: Float,
    val bottom: Float,
    val panelWidth: Dp,
    val panelLeft: Int,
    val panelHeight: Float,
)

// Transient only. No timestamps, touch coordinates, or session events are recorded.
private class HandleSession {
    private var next = 0L
    private var current: Long? = null
    private var multiple = false

    fun begin(): Long? {
        if (current != null || multiple) return null
        return (++next).also { current = it }
    }

    fun owns(token: Long) = current == token

    fun end(token: Long): Boolean {
        if (!owns(token)) return false
        current = null
        return true
    }

    fun cancel() { current = null }

    fun onPointers(count: Int): Boolean {
        if (count == 0) multiple = false
        if (count < 2) return false
        multiple = true
        val canceled = current != null
        cancel()
        return canceled
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SideMenuHost(
    actions: List<SideAction>,
    showButtons: Boolean,
    onDismissButtons: () -> Unit,
    gestureEnabled: Boolean = true,
    content: @Composable (sideControls: @Composable () -> Unit) -> Unit,
) {
    val originIndex = (actions.size + 1) / 2
    val items = actions.toMutableList().apply { add(originIndex, Cancel) }
    var menu by remember { mutableStateOf<ScrubMenu?>(null) }
    var buttonsFromHandle by remember { mutableStateOf(false) }
    val session = remember { HandleSession() }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val system = WindowInsets.systemGestures
    val safe = WindowInsets.safeDrawing
    val safeGestures = WindowInsets.safeGestures
    val keyboard = notebookKeyboardVisible()
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var hostTop by remember { mutableFloatStateOf(0f) }
    val rowHeight = (44 * density.fontScale.coerceIn(1f, 1.5f)).dp
    val leftMargin = maxOf(system.getLeft(density, direction), safe.getLeft(density, direction), safeGestures.getLeft(density, direction))
    val rightMargin = maxOf(system.getRight(density, direction), safe.getRight(density, direction), safeGestures.getRight(density, direction))
    val left = with(density) { maxOf(leftMargin.toFloat(), 20.dp.toPx()) + 8.dp.toPx() }
    val right = with(density) { maxOf(rightMargin.toFloat(), 20.dp.toPx()) + 8.dp.toPx() }
    val inset = with(density) { 8.dp.toPx() }
    val top = safe.getTop(density) + inset
    val bottom = viewport.height - safe.getBottom(density) - inset
    val width = viewport.width.toFloat()
    val panelHeight = with(density) { HeaderHeight.toPx() + items.size * rowHeight.toPx() + FooterHeight.toPx() }
    val panelWidth = with(density) { min(224.dp.toPx(), width - left - right - 2 * inset) }
    val buttons = showButtons || buttonsFromHandle
    val canPull = gestureEnabled && !keyboard && !buttons && actions.isNotEmpty() &&
        bottom - top >= panelHeight && panelWidth >= with(density) { 128.dp.toPx() }

    fun dismissButtons() {
        buttonsFromHandle = false
        if (showButtons) onDismissButtons()
    }

    BackHandler(enabled = menu != null) {
        session.cancel()
        menu = null
    }

    // Only intercept a second finger joining an existing handle press. This
    // cancels the tap as well as the drag, even when the second finger is outside
    // the handle. Ordinary page and editor input is never consumed here.
    val watchAdditionalPointers = Modifier.pointerInput(session) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var pressing: Int
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                pressing = event.changes.count { it.pressed }
                if (session.onPointers(pressing)) {
                    event.changes.forEach { it.consume() }
                    menu = null
                }
            } while (pressing > 0)
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { viewport = it }
            .onGloballyPositioned { hostTop = it.positionInRoot().y }
            .testTag("side-menu-host")
            .then(watchAdditionalPointers),
    ) {
        content {
            if (canPull) {
                Box(Modifier.fillMaxWidth().height(HandleSize)) {
                    val panePadding = with(density) { maxOf(left, right).toDp() + HandleSize + 8.dp }
                    if (width > with(density) { (panePadding * 2 + 82.dp).toPx() }) {
                        Text(
                            "Pull in or tap",
                            modifier = Modifier.align(Alignment.Center).padding(horizontal = panePadding),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    for (edge in MenuEdge.entries) {
                        val leftEdge = edge == MenuEdge.LEFT
                        val placement = Modifier
                            .align(if (leftEdge) AbsoluteAlignment.TopLeft else AbsoluteAlignment.TopRight)
                            .absoluteOffset { IntOffset((if (leftEdge) left else -right).roundToInt(), 0) }
                        SideGrip(
                            modifier = placement,
                            edge = edge,
                            space = HandleSpace(
                                top, bottom, with(density) { panelWidth.toDp() },
                                (if (leftEdge) left + inset else width - right - inset - panelWidth).roundToInt(),
                                panelHeight,
                            ),
                            hostTop = hostTop,
                            items = items,
                            originIndex = originIndex,
                            rowHeight = rowHeight,
                            session = session,
                            onMenu = { menu = it },
                            onClick = { if (menu == null) buttonsFromHandle = true },
                        )
                    }
                }
            }
        }
        menu?.takeIf { it.selected in items.indices }?.let { ScrubMenuPanel(it, items, rowHeight) }
    }
    if (buttons) {
        AlertDialog(
            onDismissRequest = ::dismissButtons,
            title = { Text("Side menu") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    for (action in actions) {
                        TextButton(
                            modifier = Modifier.fillMaxWidth().testTag("side-menu-action-${action.id}"),
                            onClick = {
                                dismissButtons()
                                action.select?.invoke()
                            },
                        ) { SideActionLabel(action, maxLines = 3) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = ::dismissButtons) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SideGrip(
    modifier: Modifier,
    edge: MenuEdge,
    space: HandleSpace,
    hostTop: Float,
    items: List<SideAction>,
    originIndex: Int,
    rowHeight: Dp,
    session: HandleSession,
    onMenu: (ScrubMenu?) -> Unit,
    onClick: () -> Unit,
) {
    val leftEdge = edge == MenuEdge.LEFT
    val side = if (leftEdge) "left" else "right"
    val description = if (leftEdge) "Open left side menu" else "Open right side menu"
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(13.dp)
    val view = LocalView.current
    val itemIds = items.map(SideAction::id)
    val currentItems by rememberUpdatedState(items)
    val updateMenu by rememberUpdatedState(onMenu)
    var gripTop by remember { mutableFloatStateOf(Float.NaN) }
    val currentGripOffset by rememberUpdatedState(gripTop - hostTop)

    Box(
        modifier
            .size(HandleSize)
            .onGloballyPositioned { gripTop = it.positionInRoot().y }
            .testTag("side-grip-" + side)
            .background(colors.primaryContainer)
            .border(1.dp, colors.primary.copy(alpha = 0.40f), shape)
            .pointerInput(edge, space, itemIds, rowHeight, view, session) {
                awaitEachGesture {
                    val start = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Initial)
                    if (start.type != PointerType.Touch && start.type != PointerType.Stylus) return@awaitEachGesture
                    val localTop = currentGripOffset
                    if (!localTop.isFinite()) return@awaitEachGesture
                    val token = session.begin()
                    if (token == null) {
                        start.consume()
                        return@awaitEachGesture
                    }

                    val h = rowHeight.toPx()
                    val slop = viewConfiguration.touchSlop
                    val openAt = maxOf(22.dp.toPx(), slop * 1.3f)
                    val endRoom = 20.dp.toPx()
                    val belowCount = itemIds.lastIndex - originIndex
                    var active: ScrubMenu? = null
                    var moved = false
                    try {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                            if (change.id != start.id || change.isConsumed) break
                            if (!session.owns(token)) {
                                change.consume()
                                break
                            }
                            val delta = change.position - start.position
                            val pull = edge.inward(delta.x)
                            val y = localTop + change.position.y
                            val previous = active
                            if (!change.pressed) {
                                val completed = change.changedToUp()
                                if (moved) change.consume()
                                if (previous != null && completed && pull > slop && y in space.top..space.bottom) {
                                    updateMenu(null)
                                    currentItems.getOrNull(previous.selected)
                                        ?.takeIf { it.id == itemIds[previous.selected] }?.select?.invoke()
                                }
                                break
                            }

                            // The clickable owns an ordinary tap. Once a drag leaves slop,
                            // never reinterpret it as a click even if the thumb comes back.
                            if (delta.getDistance() >= slop) moved = true
                            if (moved) change.consume()
                            if (previous == null) {
                                when (classifySidePull(pull, delta.y, slop, openAt)) {
                                    SidePull.AWAIT -> continue
                                    SidePull.REJECT -> break
                                    SidePull.OPEN -> Unit
                                }
                                if (!canScrubFrom(y, space.top, space.bottom, originIndex, belowCount, endRoom)) break
                                val above = min(h, (y - space.top) / originIndex.coerceAtLeast(1)).coerceAtLeast(endRoom)
                                val below = min(h, (space.bottom - y) / belowCount.coerceAtLeast(1)).coerceAtLeast(endRoom)
                                active = ScrubMenu(
                                    edge, y, above, below, space.panelWidth, space.panelLeft,
                                    (y - HeaderHeight.toPx() - (originIndex + 0.5f) * h)
                                        .coerceIn(space.top, space.bottom - space.panelHeight).roundToInt(),
                                    originIndex,
                                )
                                updateMenu(active)
                            } else {
                                if (pull <= slop || y !in space.top..space.bottom) break
                                val selected = scrubbedIndex(
                                    y - previous.originY,
                                    previous.aboveStep, previous.belowStep, originIndex, previous.selected, itemIds.lastIndex,
                                )
                                if (selected != previous.selected) {
                                    active = previous.copy(selected = selected)
                                    updateMenu(active)
                                    val tick = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                        HapticFeedbackConstants.SEGMENT_TICK
                                    } else HapticFeedbackConstants.CLOCK_TICK
                                    view.performHapticFeedback(tick)
                                }
                            }
                        }
                    } finally {
                        if (session.end(token)) updateMenu(null)
                    }
                }
            }
            .clickable(role = Role.Button, onClickLabel = "Open side menu", onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (leftEdge) Icons.Filled.KeyboardArrowRight else Icons.Filled.KeyboardArrowLeft,
            contentDescription = null,
            tint = colors.primary,
        )
    }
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
