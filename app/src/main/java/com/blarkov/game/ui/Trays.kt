package com.blarkov.game.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Slot
import com.blarkov.game.ui.theme.GridTray
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.ItemTile
import com.blarkov.game.ui.theme.LocalFeedback
import com.blarkov.game.ui.theme.SteelWell
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * The trays the stash screen and the loot panel share: a steel grid you tap, hold and drag items in. One copy of the gesture,
 * the drop-cell maths and the lifted item, so both screens feel the same. What a drop DOES is the screen's business.
 */

/** A grid as shown: [name] is whatever the screen's logic calls it. */
@Stable
class TrayGrid(val name: String, val w: Int, val h: Int, val items: List<GridItem>)

/** The item under a finger and where its top left corner is inside the thing that holds it, in pixels. */
class ItemHit(val stack: ItemStack, val topLeft: Offset)

/** An item that has been lifted. [pos] is the finger in root pixels. */
@Stable
class DragState(val stack: ItemStack, val fromKey: String, val grab: Offset, val cellDp: Float, pos: Offset, rotated: Boolean) {
    var pos by mutableStateOf(pos)
    var rotated by mutableStateOf(rotated)
}

/** A tray that can take drops. [origin] and [cellPx] are filled in when it is laid out. */
class TrayInfo(val key: String) {
    var grid: TrayGrid = TrayGrid("", 0, 0, emptyList())
    var origin: Offset = Offset.Zero
    var cellPx: Float = 1f
    var cellDp: Float = 36f
    /** Whether items may be dropped here at all (the loot panel's box takes nothing: items only leave it). */
    var accepts: Boolean = true
}

/** An equipment slot that can take drops. */
class SlotInfo(val key: String, val slot: Slot) {
    var rect: Rect = Rect.Zero
}

sealed class DropTarget {
    class Cell(val tray: TrayInfo, val x: Int, val y: Int, val free: Boolean) : DropTarget()
    class OnSlot(val info: SlotInfo, val fits: Boolean) : DropTarget()
}

/**
 * Holds the trays and slots of one screen, the item being dragged and what happens when it lands. [onDrop] gets the target
 * (null if it landed on nothing). Everything is in root pixels; [lift] is how far above the finger the item rides.
 */
@Stable
class TrayHost(private val onDropState: () -> ((DragState, DropTarget?) -> Unit), private val acceptsSlot: (Slot, ItemStack) -> Boolean = { _, _ -> true }) {
    val trays = HashMap<String, TrayInfo>()
    val slots = HashMap<String, SlotInfo>()
    var drag by mutableStateOf<DragState?>(null)
    var rootOrigin = Offset.Zero
    var liftPx = 0f

    fun centre(d: DragState): Offset = d.pos - Offset(0f, liftPx)

    fun targetFor(d: DragState): DropTarget? {
        val c = centre(d)
        slots.values.firstOrNull { it.rect.contains(c) }?.let { return DropTarget.OnSlot(it, acceptsSlot(it.slot, d.stack)) }
        val iw = if (d.rotated) d.stack.def.h else d.stack.def.w
        val ih = if (d.rotated) d.stack.def.w else d.stack.def.h
        for (t in trays.values) {
            if (!t.accepts) continue
            val r = Rect(t.origin, Size(t.grid.w * t.cellPx, t.grid.h * t.cellPx))
            if (!r.inflate(t.cellPx * 0.4f).contains(c)) continue
            val tl = c - t.origin - Offset(iw * t.cellPx / 2f, ih * t.cellPx / 2f)
            val x = (tl.x / t.cellPx).roundToInt().coerceIn(0, (t.grid.w - iw).coerceAtLeast(0))
            val y = (tl.y / t.cellPx).roundToInt().coerceIn(0, (t.grid.h - ih).coerceAtLeast(0))
            val over = t.grid.items.firstOrNull { it.stack !== d.stack && x < it.x + it.stack.w && x + iw > it.x && y < it.y + it.stack.h && y + ih > it.y }
            val free = iw <= t.grid.w && ih <= t.grid.h && (over == null || mergeable(d.stack, over.stack) && t.grid.items.count { o -> o.stack !== d.stack && x < o.x + o.stack.w && x + iw > o.x && y < o.y + o.stack.h && y + ih > o.y } == 1)
            return DropTarget.Cell(t, x, y, free)
        }
        return null
    }

    internal fun finish(d: DragState) {
        val t = targetFor(d)
        drag = null
        onDropState()(d, t)
    }

    private fun mergeable(a: ItemStack, b: ItemStack) = a.def === b.def && a.def.maxStack > 1 && a.foundInRaid == b.foundInRaid
}

/** Makes a [TrayHost] whose drop callback is always the latest one. */
@Composable
fun rememberTrayHost(acceptsSlot: (Slot, ItemStack) -> Boolean = { _, _ -> true }, onDrop: (DragState, DropTarget?) -> Unit): TrayHost {
    val drop = rememberUpdatedState(onDrop)
    val lift = with(LocalDensity.current) { LIFT.toPx() }
    return remember { TrayHost({ drop.value }, acceptsSlot) }.also { it.liftPx = lift }
}

private val LIFT = 28.dp

/**
 * Tap, hold without moving, or drag. Lives on one element ([fromKey]) whose [hit] says which item is under a point.
 * A swipe that arrives with its own release is still a drag, not a tap: on a slow frame the first event can hold both.
 */
@Composable
private fun Modifier.itemGestures(
    host: TrayHost, fromKey: String, origin: () -> Offset, cellDp: () -> Float, hit: (Offset) -> ItemHit?,
    onTap: (ItemStack) -> Unit, onHold: (ItemStack) -> Unit, canDrag: Boolean,
): Modifier {
    val fb = LocalFeedback.current
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val hitL by rememberUpdatedState(hit)
    val dragOk by rememberUpdatedState(canDrag)
    return pointerInput(host, fromKey) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val h = hitL(down.position) ?: return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            var outcome = 0 // 1 up, 2 moved, 0 held
            var endedAt: Offset? = null
            val timedOut = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: run { outcome = 1; return@withTimeoutOrNull true }
                    if ((ch.position - down.position).getDistance() > slop) { outcome = 2; endedAt = if (ch.pressed) null else ch.position; return@withTimeoutOrNull true }
                    if (!ch.pressed) { outcome = 1; return@withTimeoutOrNull true }
                }
                @Suppress("UNREACHABLE_CODE") true
            }
            if (timedOut == null) {
                fb.tick(); hold(h.stack)
                while (true) { val ev = awaitPointerEvent(); if (ev.changes.none { it.pressed }) break; ev.changes.forEach { it.consume() } }
                return@awaitEachGesture
            }
            if (outcome == 1) { tap(h.stack); return@awaitEachGesture }
            if (!dragOk) return@awaitEachGesture
            fb.tick()
            val d = DragState(h.stack, fromKey, down.position - h.topLeft, cellDp(), origin() + down.position, h.stack.rotated)
            endedAt?.let { d.pos = origin() + it }
            host.drag = d
            while (endedAt == null) {
                val ev = awaitPointerEvent(PointerEventPass.Main)
                if (ev.changes.any { it.id != down.id && it.changedToDown() }) { d.rotated = !d.rotated; fb.tick(); ev.changes.forEach { it.consume() }; continue }
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                d.pos = origin() + ch.position
                ch.consume()
                if (!ch.pressed) break
            }
            host.finish(d)
        }
    }
}

/**
 * One grid. [dim] items are drawn faded (a filter that does not match); [onHold] opens the screen's slip for the item.
 * The tray registers itself in [host] under [key], so drops can find it.
 */
@Composable
fun TrayView(
    host: TrayHost, key: String, grid: TrayGrid, cell: Dp,
    onTap: (ItemStack) -> Unit, onHold: (ItemStack) -> Unit,
    modifier: Modifier = Modifier, dim: (ItemStack) -> Boolean = { false }, selected: ItemStack? = null,
    canDrag: Boolean = true, acceptsDrops: Boolean = true, marked: (ItemStack) -> Boolean = { false },
    /** Drawn in cell units under the items and out of the way of touches: what a search has not uncovered yet. */
    underlay: @Composable BoxScope.() -> Unit = {},
) {
    val info = remember(key) { TrayInfo(key).also { host.trays[key] = it } }
    info.grid = grid; info.cellDp = cell.value; info.accepts = acceptsDrops
    DisposableEffect(key) { onDispose { host.trays.remove(key) } }
    val dragging = host.drag
    GridTray(grid.w, grid.h, cell, modifier) {
        underlay()
        for (it in grid.items) {
            if (dragging != null && dragging.stack === it.stack) continue
            val s = it.stack
            // The finger gestures sit on one sheet over the tray, which a screen reader cannot press: each item answers for itself.
            ItemTile(
                s, itemSubtitle(s),
                Modifier.offset(cell * it.x, cell * it.y).size(cell * s.w, cell * s.h).alpha(if (dim(s)) 0.3f else 1f)
                    .clearAndSetSemantics { contentDescription = spoken(s); role = Role.Button; onClick { onTap(s); true }; onLongClick("Details") { onHold(s); true } },
                selected = s === selected,
            )
            if (marked(s)) Box(Modifier.offset(cell * (it.x + s.w) - 22.dp, cell * it.y + 2.dp).size(20.dp).background(Ink.Signal, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)).semantics { contentDescription = "Marked" }, contentAlignment = androidx.compose.ui.Alignment.Center) {
                com.blarkov.game.ui.theme.Glyph("done", size = 14.dp, tint = Ink.Soot)
            }
        }
        Box(
            Modifier.size(cell * grid.w, cell * grid.h)
                .onGloballyPositioned { info.origin = it.positionInRoot(); info.cellPx = it.size.width / grid.w.coerceAtLeast(1).toFloat() }
                .itemGestures(host, key, { info.origin }, { info.cellDp }, { p ->
                    val c = info.cellPx
                    val cx = floor(p.x / c).toInt(); val cy = floor(p.y / c).toInt()
                    info.grid.items.firstOrNull { cx >= it.x && cx < it.x + it.stack.w && cy >= it.y && cy < it.y + it.stack.h }?.let { ItemHit(it.stack, Offset(it.x * c, it.y * c)) }
                }, onTap, onHold, canDrag),
        )
    }
}

/** One equipment slot: a steel square under its label, taking drops, tap and hold like a tray cell. */
@Composable
fun SlotTarget(
    host: TrayHost, key: String, slot: Slot, label: String, stack: ItemStack?, width: Dp, height: Dp = width,
    onTap: (ItemStack) -> Unit, onHold: (ItemStack) -> Unit, modifier: Modifier = Modifier, dim: Boolean = false,
    /** False for a slot that is only there to be taken from: a body's. */
    acceptsDrops: Boolean = true,
) {
    val info = remember(key) { SlotInfo(key, slot).also { if (acceptsDrops) host.slots[key] = it } }
    DisposableEffect(key) { onDispose { host.slots.remove(key) } }
    val dragging = host.drag
    val hovered = dragging?.let { d -> (host.targetFor(d) as? DropTarget.OnSlot)?.takeIf { it.info === info } }
    var origin by remember { mutableStateOf(Offset.Zero) }
    SteelWell(modifier.size(width, height).semantics {
        contentDescription = if (stack == null) "$label, empty" else "$label, ${spoken(stack)}"
        if (stack != null) { role = Role.Button; onClick { onTap(stack); true }; onLongClick("Details") { onHold(stack); true } }
    }
        .drawBehind {
            if (hovered != null) drawRect(if (hovered.fits) Ink.Chalk.copy(alpha = 0.22f) else Ink.Oxide.copy(alpha = 0.3f))
        }) {
        if (stack != null && !(dragging != null && dragging.stack === stack)) ItemTile(stack, itemSubtitle(stack), Modifier.fillMaxSize().alpha(if (dim) 0.3f else 1f))
        else if (stack == null) EmptySlotMark(slot, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize()
                .onGloballyPositioned { info.rect = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat())); origin = it.positionInRoot() }
                .itemGestures(host, key, { origin }, { width.value }, { stack?.let { ItemHit(it, Offset.Zero) } }, onTap, onHold, canDrag = true),
        )
    }
}

/** Everything the player sees while an item is lifted: where it would land, and the item itself, larger, with its shadow. */
@Composable
fun DragLayer(host: TrayHost, modifier: Modifier = Modifier) {
    val d = host.drag
    Box(modifier.fillMaxSize().onGloballyPositioned { host.rootOrigin = it.positionInRoot() }) {
        if (d == null) return@Box
        val density = LocalDensity.current.density
        val iw = if (d.rotated) d.stack.def.h else d.stack.def.w
        val ih = if (d.rotated) d.stack.def.w else d.stack.def.h
        val target = host.targetFor(d)
        Box(Modifier.fillMaxSize().drawBehind {
            if (target is DropTarget.Cell) {
                val t = target.tray
                val tl = t.origin - host.rootOrigin + Offset(target.x * t.cellPx, target.y * t.cellPx)
                val sz = Size(iw * t.cellPx, ih * t.cellPx)
                if (target.free) {
                    drawRect(Ink.Chalk.copy(alpha = 0.2f), tl, sz)
                    drawRect(Ink.Chalk, tl, sz, style = Stroke(2.dp.toPx()))
                } else {
                    drawRect(Ink.Oxide.copy(alpha = 0.3f), tl, sz)
                    clipRect(tl.x, tl.y, tl.x + sz.width, tl.y + sz.height) {
                        var o = -sz.height
                        while (o < sz.width) { drawLine(Ink.Oxide, tl + Offset(o, sz.height), tl + Offset(o + sz.height, 0f), 1.5.dp.toPx()); o += 10.dp.toPx() }
                    }
                    drawRect(Ink.Oxide, tl, sz, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f * density, 5f * density))))
                    val m = 10.dp.toPx(); val c = tl + Offset(sz.width / 2, sz.height / 2)
                    drawLine(Ink.Chalk, c - Offset(m, m), c + Offset(m, m), 3.dp.toPx()); drawLine(Ink.Chalk, c - Offset(m, -m), c + Offset(m, -m), 3.dp.toPx())
                }
            }
        })
        val cell = d.cellDp.dp * LIFTED
        val wDp = cell * iw; val hDp = cell * ih
        val px = with(LocalDensity.current) {
            val c = host.centre(d) - host.rootOrigin
            IntOffset((c.x - wDp.toPx() / 2f).roundToInt(), (c.y - hDp.toPx() / 2f).roundToInt())
        }
        Box(Modifier.offset { px }.size(wDp, hDp).graphicsLayer { shadowElevation = 10.dp.toPx() }) {
            ItemTile(d.stack, "", Modifier.fillMaxSize(), lifted = true, rotated = d.rotated)
        }
    }
}

private const val LIFTED = 1.08f

/** The stencil of what goes in an empty slot: its name in small type, so an empty slot is never a blank. */
@Composable
private fun EmptySlotMark(slot: Slot, modifier: Modifier) {
    Box(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
        androidx.compose.material3.Text(slot.label(), style = com.blarkov.game.ui.theme.Type.Small.copy(color = Ink.PewterLight), maxLines = 1)
    }
}

/** What a screen reader says of an item: its name, how many, and the wax seal's meaning. */
fun spoken(s: ItemStack): String = s.def.name + (if (s.count > 1) ", ${s.count}" else "") + (if (s.foundInRaid) ", found in a raid" else "")
