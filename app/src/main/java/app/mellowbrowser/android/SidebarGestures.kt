package app.mellowbrowser.android

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.mellowbrowser.core.*
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class Area { SPACE, TILE, ROW, HEADER, REGULAR }

internal data class Target(val id: String, val area: Area)

/** Hit test the currently laid-out rows. The drag survives recycling of its original LazyColumn item. */
internal class SidebarGestures {
    val bounds = mutableMapOf<Target, Rect>()
    var origin = Offset.Zero
    var listBounds = Rect.Zero
    var stripBounds = Rect.Zero
    var pointer by mutableStateOf<Offset?>(null)
    var source by mutableStateOf<String?>(null)
    var preview by mutableStateOf<Drop?>(null)

    private fun hit(point: Offset) = bounds.entries.firstOrNull { (key, rect) ->
        !rect.isEmpty && rect.contains(point) &&
            (if (key.area == Area.SPACE) stripBounds else listBounds).contains(point)
    }

    fun sourceAt(point: Offset) = hit(point)?.key?.takeUnless { it.area == Area.HEADER || it.area == Area.REGULAR }?.id

    fun retarget(sidebar: Sidebar) {
        val point = pointer ?: return
        val from = source ?: return
        val entry = hit(point) ?: if (listBounds.contains(point)) {
            // Blank space below the last regular tab (or New Tab in an empty space) is also a target.
            bounds.entries.filter { it.key.area != Area.SPACE && !it.value.isEmpty }
                .maxByOrNull { it.value.bottom }?.takeIf {
                    point.y >= it.value.bottom && (it.key.area == Area.REGULAR || sidebar.items[it.key.id]?.regular == true)
                }
        } else null
        if (entry == null || entry.key.id == from) {
            preview = null
            return
        }
        val (key, rect) = entry
        val vertical = (point.y - rect.top) / rect.height
        val placement = when {
            key.area == Area.REGULAR -> Placement.REGULAR
            key.area == Area.HEADER -> if (sidebar.items[from]?.isTab == true) Placement.PINNED else Placement.INSIDE
            key.area == Area.SPACE && sidebar.items[from]?.kind != "space" -> Placement.INSIDE
            key.area == Area.TILE || key.area == Area.SPACE ->
                if (point.x < rect.center.x) Placement.BEFORE else Placement.AFTER
            sidebar.items[key.id]?.kind == "folder" && vertical in .22f.. .78f -> Placement.INSIDE
            vertical < .5f -> Placement.BEFORE
            else -> Placement.AFTER
        }
        val candidate = Drop(from, key.id, placement)
        if (preview != candidate) preview = candidate.takeIf { sidebar.drop(it) !== sidebar }
    }
}

@Composable
internal fun Modifier.dragTarget(gestures: SidebarGestures?, id: String, area: Area, hold: (() -> Unit)? = null): Modifier {
    if (gestures == null) return this
    val key = remember(id, area) { Target(id, area) }
    DisposableEffect(gestures, key) { onDispose { gestures.bounds.remove(key) } }
    return onGloballyPositioned { gestures.bounds[key] = it.boundsInRoot() }
        .semantics { if (hold != null) onLongClick("More actions") { hold(); true } }
        .drawWithContent {
            drawContent()
            val drop = gestures.preview
            if (gestures.source == id && area != Area.HEADER && area != Area.REGULAR) drawRect(Color.White.copy(alpha = .09f))
            if (drop?.target == id && when (drop.placement) {
                Placement.REGULAR -> area == Area.REGULAR
                Placement.PINNED -> area == Area.HEADER
                else -> area != Area.REGULAR && (area != Area.HEADER || drop.placement == Placement.INSIDE)
            }) {
                val stroke = 3.dp.toPx()
                val atEnd = drop.placement == Placement.AFTER || drop.placement == Placement.REGULAR || drop.placement == Placement.PINNED
                if (drop.placement == Placement.INSIDE) drawRect(Peach.copy(alpha = .25f))
                else if (area == Area.SPACE || area == Area.TILE) {
                    drawRect(Peach, Offset(if (atEnd) size.width - stroke else 0f, 0f), Size(stroke, size.height))
                } else drawRect(Peach, Offset(0f, if (atEnd) size.height - stroke else 0f), Size(size.width, stroke))
            }
        }
}

@Composable
internal fun GestureSidebar(
    sidebar: Sidebar, modifier: Modifier, list: LazyListState, strip: LazyListState,
    motion: SpaceMotion?, onSwipe: ((Boolean) -> Unit)?, actions: (String) -> Unit, commit: (Drop) -> Unit,
    outside: (String, Offset) -> Unit = { _, _ -> },
    hover: (String?, Offset?) -> Unit = { _, _ -> },
    content: @Composable ColumnScope.(SidebarGestures) -> Unit,
) {
    val gestures = remember { SidebarGestures() }
    val current by rememberUpdatedState(sidebar)
    val navigate by rememberUpdatedState(onSwipe)
    val openMenu by rememberUpdatedState(actions)
    val apply by rememberUpdatedState(commit)
    val across by rememberUpdatedState(outside)
    val preview by rememberUpdatedState(hover)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val edge = with(density) { 40.dp.toPx() }
    val speed = with(density) { 9.dp.toPx() }
    LaunchedEffect(gestures.source, list, strip) {
        if (gestures.source == null) return@LaunchedEffect
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        fun scrollAt(value: Float, start: Float, end: Float) = when {
            value < start + edge -> -speed * (1f - (value - start) / edge).coerceIn(0f, 1f)
            value > end - edge -> speed * (1f - (end - value) / edge).coerceIn(0f, 1f)
            else -> 0f
        }
        while (gestures.source != null) {
            withFrameNanos { }
            val at = gestures.pointer ?: continue
            val vertical = gestures.listBounds
            val horizontal = gestures.stripBounds
            if (vertical.contains(at)) {
                val dy = scrollAt(at.y, vertical.top, vertical.bottom)
                if (dy != 0f) list.scrollBy(dy)
            } else if (horizontal.contains(at)) {
                val dx = scrollAt(at.x, horizontal.left, horizontal.right)
                if (dx != 0f) strip.scrollBy(dx)
            }
            gestures.retarget(current)
        }
    }
    Box(modifier.fillMaxHeight().background(LocalAppearance.current.rail)
        .onGloballyPositioned { gestures.origin = it.positionInRoot() }
        .pointerInput(gestures, sidebar.current, motion, strip) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val point = gestures.origin + down.position
                if (!gestures.listBounds.contains(point) && !gestures.stripBounds.contains(point)) return@awaitEachGesture
                if (motion?.release != null) {
                    down.consume()
                    return@awaitEachGesture
                }
                val id = gestures.sourceAt(point)
                val velocity = VelocityTracker()
                velocity.addPosition(down.uptimeMillis, down.position)
                var swipe = false
                var holding = false
                var dragging = false
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        val delta = change.position - down.position
                        if (!holding && !swipe) {
                            if (id != null && change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) {
                                holding = true
                                gestures.source = id
                            } else if (!change.pressed) break
                            else if (abs(delta.y) >= viewConfiguration.touchSlop && abs(delta.y) >= abs(delta.x)) break
                            else if (abs(delta.x) > viewConfiguration.touchSlop && abs(delta.x) > 1.4f * abs(delta.y)) {
                                if (motion == null && navigate == null) break
                                if (gestures.stripBounds.contains(point) &&
                                    (strip.canScrollForward || strip.canScrollBackward)) break
                                swipe = true
                            }
                            else continue
                        }
                        change.consume()
                        if (swipe) {
                            motion?.drag(delta.x, gestures.listBounds.width)
                            velocity.addPosition(change.uptimeMillis, change.position)
                            if (change.pressed) continue
                            if (motion != null) motion.finish(velocity.calculateVelocity().x, density.density)
                            else if (abs(delta.x) > 48.dp.toPx()) navigate?.invoke(delta.x < 0)
                            break
                        }
                        if (id == null) break
                        if (delta.getDistance() > viewConfiguration.touchSlop) dragging = true
                        val at = gestures.origin + change.position
                        if (dragging) {
                            if (current.items[id]?.isTab == true) {
                                preview(id, if (change.position.x !in 0f..size.width.toFloat()) at else null)
                            }
                            gestures.pointer = at
                            gestures.retarget(current)
                        }
                        if (!change.pressed) {
                            val drop = gestures.preview
                            when {
                                !dragging -> openMenu(id)
                                drop != null -> apply(drop)
                                change.position.x !in 0f..size.width.toFloat() -> across(id, at)
                            }
                            break
                        }
                    }
                } finally {
                    if (swipe) motion?.cancel()
                    if (dragging) preview(null, null)
                    gestures.source = null
                    gestures.pointer = null
                    gestures.preview = null
                }
            }
        }) {
        Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) { content(gestures) }
        val item = sidebar.items[gestures.source]
        val point = gestures.pointer
        if (item != null && point != null) {
            Surface(modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 12.dp)
                .offset { IntOffset(0, (point.y - gestures.origin.y - 62.dp.toPx()).roundToInt().coerceAtLeast(0)) },
                shape = SmallCorner, color = Selected, shadowElevation = 12.dp,
                border = BorderStroke(1.dp, if (gestures.preview != null) Peach else Hairline)) {
                OneLine(item.label, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), Bright)
            }
        }
    }
}
