package com.blarkov.game.raid

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Words
import com.blarkov.game.ui.itemEffects
import com.blarkov.game.ui.itemKind
import com.blarkov.game.ui.itemSubtitle
import com.blarkov.game.ui.itemWeight
import com.blarkov.game.ui.itemWorth
import com.blarkov.game.ui.label
import com.blarkov.game.ui.theme.EnamelButton
import com.blarkov.game.ui.theme.Feedback
import com.blarkov.game.ui.theme.GridTray
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.ItemTile
import com.blarkov.game.ui.theme.LocalFeedback
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.ProvideFeedback
import com.blarkov.game.ui.theme.Sheet
import com.blarkov.game.ui.theme.TideGauge
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.rememberItemIcon
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.floor
import kotlin.math.roundToInt

/** Where a dragged item came from. */
private sealed class Src {
    object Container : Src()
    object Body : Src()
    class Mine(val tray: String?) : Src()
}

/** A tray the drop logic can find: where it is on screen and what is already in it. */
private class TrayInfo(val name: String, val mine: Boolean, var grid: UiGrid, var origin: Offset = Offset.Zero, var cellPx: Float = 1f, var cellDp: Float = 36f)

private class Drag(val stack: ItemStack, val src: Src, val grab: Offset, var pos: Offset, var rotated: Boolean)

private const val MaxCellDp = 44f
private const val MinCellDp = 28f

/**
 * Loot screen over the raid (the raid keeps running underneath). Two plates, two trays side by side: what you are
 * searching on the left, your own kit on the right. Tap moves an item across, drag places it (a second finger turns
 * it), a long press opens the sheet that says what it is, what it is worth and what it does.
 * [feedback] carries the sound hooks: tick on pick-up, thunk on drop, rustle on moving across.
 */
@Composable
fun LootPanel(loot: LootState, session: RaidSession, feedback: Feedback = Feedback()) {
    ProvideFeedback(feedback) { LootContent(loot, session) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LootContent(loot: LootState, session: RaidSession) {
    val fb = LocalFeedback.current
    val inventoryOnly = loot.title == "Inventory"
    var secureMode by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Pair<ItemStack, Src>?>(null) }
    var drag by remember { mutableStateOf<Drag?>(null) }
    var panelOrigin by remember { mutableStateOf(Offset.Zero) }
    val trays = remember { HashMap<String, TrayInfo>() }

    // The overlay takes every touch so the raid's sticks underneath stop reacting.
    Box(
        Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 0.72f)) }
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
            .onGloballyPositioned { panelOrigin = it.positionInRoot() },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp)) {
        // One cell size for every tray, so an item keeps its size when it crosses over: as large as the width allows.
        val rigW = loot.player.grids.firstOrNull { it.name == "Rig" }?.w ?: 0
        val bagW = loot.player.grids.firstOrNull { it.name == "Backpack" }?.w ?: 0
        val rightW = (maxWidth - 8.dp).value * 1.7f / 2.45f - 28f
        val cell = ((rightW - 40f) / (4.5f + maxOf(rigW, 2) + bagW)).coerceIn(MinCellDp, MaxCellDp).dp
        val slotSize = cell * 1.5f
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // ── Left: what you are looting ─────────────────────────────────
            Plate(Modifier.weight(0.75f).fillMaxHeight(), contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(loot.title, style = Type.Heading)
                    when {
                        inventoryOnly -> InventoryNotes(loot, secureMode) { secureMode = it }
                        loot.bodySlots.isNotEmpty() || loot.bodyGrids.isNotEmpty() -> {
                            Text("Tap to take. Hold for details.", style = Type.Small)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (chunk in loot.bodySlots.chunked(3)) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    for ((slot, st) in chunk) SlotTile(
                                        slot.label(), st, slotSize,
                                        onTap = { fb.rustle(); session.send(Cmd.Take(st)) }, onHold = { sheet = st to Src.Body },
                                    )
                                }
                            }
                            for (g in loot.bodyGrids) {
                                Text(g.name, style = Type.Small)
                                LootTray("body:" + g.name, false, trays, g, cell, Src.Body, { drag = it }, { drag }, { d -> finishDrag(d, trays, session, fb, panelOrigin) { drag = null } },
                                    { s -> fb.rustle(); session.send(Cmd.Take(s)) }, { s -> sheet = s to Src.Body }, panelOrigin)
                            }
                        }
                        else -> {
                            val state = when {
                                loot.searching -> "Searching, ${loot.searchTotal - loot.searchDone} still hidden"
                                loot.containerItems.isEmpty() -> "Nothing here"
                                else -> "Tap to take. Drag to place. Hold for details."
                            }
                            Text(state, style = Type.Small)
                            if (loot.searching) TideGauge(
                                if (loot.searchTotal == 0) 0f else loot.searchDone / loot.searchTotal.toFloat(),
                                Modifier.fillMaxWidth().height(14.dp),
                            )
                            val g = UiGrid(loot.title, loot.containerW, loot.containerH, loot.containerItems)
                            LootTray("container", false, trays, g, cell, Src.Container, { drag = it }, { drag }, { d -> finishDrag(d, trays, session, fb, panelOrigin) { drag = null } },
                                { s -> fb.rustle(); session.send(Cmd.Take(s)) }, { s -> sheet = s to Src.Container }, panelOrigin)
                        }
                    }
                }
            }

            // ── Right: your kit ────────────────────────────────────────────
            Plate(Modifier.weight(1.7f).fillMaxHeight(), contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("You", style = Type.Heading)
                        Column(Modifier.weight(1f)) {
                            Text("%.1f kg carried".format(java.util.Locale.ROOT, loot.player.weight), style = Type.Label)
                            Text("${Words.marks(loot.player.atRisk)} at risk. The lockbox is kept if you die.", style = Type.Small, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        EnamelButton("Done", { session.send(Cmd.CloseLoot) }, primary = true)
                    }
                    val onMine: (ItemStack) -> Unit = { st ->
                        fb.rustle()
                        when {
                            inventoryOnly && secureMode -> session.send(Cmd.Secure(st))
                            inventoryOnly && st.def.med != null -> session.send(Cmd.Use(st))
                            else -> session.send(Cmd.Put(st))
                        }
                    }
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        fun mine(name: String) = loot.player.grids.firstOrNull { it.name == name }
                        // Three tall columns, so nothing needs scrolling at 16:9 and the thumb reaches all of it.
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (chunk in listOf(listOf(Slot.PRIMARY, Slot.HOLSTER, Slot.ARMOR), listOf(Slot.HELMET, Slot.RIG, Slot.BACKPACK))) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    for (s in chunk) SlotTile(s.label(), loot.player.slots[s], slotSize, onTap = onMine, onHold = { st -> sheet = st to Src.Mine(null) })
                                }
                            }
                            mine("Pockets")?.let { MyTray(it, trays, cell, drag, panelOrigin, session, fb, onMine, { d -> drag = d }, { drag = null }) { sheet = it } }
                        }
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            mine("Rig")?.let { MyTray(it, trays, cell, drag, panelOrigin, session, fb, onMine, { d -> drag = d }, { drag = null }) { sheet = it } }
                            mine("Secure")?.let { MyTray(it, trays, cell, drag, panelOrigin, session, fb, onMine, { d -> drag = d }, { drag = null }) { sheet = it } }
                        }
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            mine("Backpack")?.let { MyTray(it, trays, cell, drag, panelOrigin, session, fb, onMine, { d -> drag = d }, { drag = null }) { sheet = it } }
                        }
                    }
                }
            }
        }
        }

        // ── What just happened, or why it did not. The HUD's own messages are hidden behind this panel.
        loot.notice?.let { Plate(Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp), deep = true, fixings = false) { Text(it, style = Type.Label) } }

        // ── The dragged item and where it would land ───────────────────────
        drag?.let { d -> DragLayer(d, trays, cellForDrag(d, trays), panelOrigin) }

        // ── Item sheet ─────────────────────────────────────────────────────
        sheet?.let { (st, src) ->
            ItemSheet(st, src, inventoryOnly, secureMode, loot, session, onClose = { sheet = null })
        }
    }
}

@Composable
private fun MyTray(
    g: UiGrid, trays: HashMap<String, TrayInfo>, cell: Dp, drag: Drag?, origin: Offset, session: RaidSession, fb: Feedback,
    onTap: (ItemStack) -> Unit, setDrag: (Drag?) -> Unit, endDrag: () -> Unit, onHold: (Pair<ItemStack, Src>) -> Unit,
) {
    Text(g.name, style = Type.Small)
    LootTray("mine:" + g.name, true, trays, g, cell, Src.Mine(g.name), setDrag, { drag }, { d -> finishDrag(d, trays, session, fb, origin) { endDrag() } }, onTap, { s -> onHold(s to Src.Mine(g.name)) }, origin)
}

/** Notes shown on the left when you open your bag with nothing to loot. */
@Composable
private fun InventoryNotes(loot: LootState, secureMode: Boolean, setSecure: (Boolean) -> Unit) {
    Text(
        if (secureMode) "Tap an item to move it in or out of the lockbox. Kept if you die."
        else "Tap a med to use it. Tap anything else to drop it on the ground.",
        style = Type.Body,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EnamelButton("Use or drop", { setSecure(false) }, primary = !secureMode)
        EnamelButton("Lockbox", { setSecure(true) }, primary = secureMode)
    }
    Text("Value ${Words.marks(loot.player.value)} in total", style = Type.Small)
}

/** An equipment slot: icon in a tray square under its name. Empty slots show the name alone. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SlotTile(label: String, stack: ItemStack?, size: Dp, onTap: (ItemStack) -> Unit, onHold: (ItemStack) -> Unit) {
    Column(Modifier.width(size)) {
        Text(label, style = Type.Small, maxLines = 1)
        GridTray(1, 1, size - 4.dp) {
            if (stack != null) ItemTile(
                stack, itemSubtitle(stack),
                Modifier.size(size - 4.dp).combinedClickable(onClick = { onTap(stack) }, onLongClick = { onHold(stack) }),
            ) else Box(Modifier.size(size - 4.dp).semantics { contentDescription = "$label, empty" })
        }
    }
}

/**
 * One grid with tap, long press and drag-to-place. Gestures live in one overlay so a drag keeps following the finger
 * after it leaves the tray.
 */
@Composable
private fun LootTray(
    key: String, mine: Boolean, registry: HashMap<String, TrayInfo>, grid: UiGrid, cell: Dp, src: Src,
    startDrag: (Drag) -> Unit, currentDrag: () -> Drag?, drop: (Drag) -> Unit,
    onTap: (ItemStack) -> Unit, onHold: (ItemStack) -> Unit, panelOrigin: Offset,
) {
    val fb = LocalFeedback.current
    val info = remember(key) { TrayInfo(grid.name, mine, grid).also { registry[key] = it } }
    info.grid = grid
    info.cellDp = cell.value
    DisposableEffect(key) { onDispose { registry.remove(key) } }
    val items by rememberUpdatedState(grid.items)
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val origin by rememberUpdatedState(panelOrigin)
    val startL by rememberUpdatedState(startDrag)
    val curL by rememberUpdatedState(currentDrag)
    val dropL by rememberUpdatedState(drop)
    val dragging = currentDrag()
    GridTray(grid.w, grid.h, cell) {
        for (it in grid.items) {
            if (dragging != null && dragging.stack === it.stack) continue
            ItemTile(it.stack, itemSubtitle(it.stack), Modifier.offset(cell * it.x, cell * it.y).size(cell * it.stack.w, cell * it.stack.h))
        }
        Box(
            Modifier.size(cell * grid.w, cell * grid.h)
                .onGloballyPositioned { info.origin = it.positionInRoot(); info.cellPx = it.size.width / grid.w.toFloat() }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val cellPx = size.width / info.grid.w.toFloat()
                        val cx = floor(down.position.x / cellPx).toInt(); val cy = floor(down.position.y / cellPx).toInt()
                        val hit = items.firstOrNull { cx >= it.x && cx < it.x + it.w && cy >= it.y && cy < it.y + it.h } ?: return@awaitEachGesture
                        val topLeft = Offset(hit.x * cellPx, hit.y * cellPx)
                        val slop = viewConfiguration.touchSlop
                        var outcome = 0 // 1 up, 2 moved, 0 long press
                        var endedAt: Offset? = null // set when the finger was already lifted by the time the move was seen
                        val timedOut = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: run { outcome = 1; return@withTimeoutOrNull true }
                                // Movement first: on a slow frame a whole swipe can arrive with its release, and that is not a tap.
                                if ((ch.position - down.position).getDistance() > slop) { outcome = 2; endedAt = if (ch.pressed) null else ch.position; return@withTimeoutOrNull true }
                                if (!ch.pressed) { outcome = 1; return@withTimeoutOrNull true }
                            }
                            @Suppress("UNREACHABLE_CODE") true
                        }
                        if (timedOut == null) {
                            fb.tick(); hold(hit.stack)
                            while (true) { val ev = awaitPointerEvent(); if (ev.changes.none { it.pressed }) break; ev.changes.forEach { it.consume() } }
                            return@awaitEachGesture
                        }
                        if (outcome == 1) { tap(hit.stack); return@awaitEachGesture }
                        // Drag
                        fb.tick()
                        val d = Drag(hit.stack, src, down.position - topLeft, info.origin - origin + down.position, hit.stack.rotated)
                        endedAt?.let { d.pos = info.origin - origin + it }
                        startL(d)
                        while (endedAt == null) {
                            val ev = awaitPointerEvent(PointerEventPass.Main)
                            if (ev.changes.any { it.id != down.id && it.changedToDown() }) { d.rotated = !d.rotated; fb.tick(); ev.changes.forEach { it.consume() }; startL(Drag(d.stack, d.src, d.grab, d.pos, d.rotated)); continue }
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) { d.pos = info.origin - origin + ch.position; startL(Drag(d.stack, d.src, d.grab, d.pos, d.rotated)); ch.consume(); break }
                            val moved = Drag(d.stack, d.src, d.grab, info.origin - origin + ch.position, d.rotated)
                            d.pos = moved.pos
                            startL(moved)
                            ch.consume()
                        }
                        dropL(if (endedAt != null) d else curL() ?: d)
                    }
                },
        )
    }
}

/** Works out the cell under the dragged item, and whether it is free. */
private fun targetFor(d: Drag, trays: Map<String, TrayInfo>, panelOrigin: Offset): Triple<TrayInfo, IntOffset, Boolean>? {
    val rootPos = d.pos + panelOrigin
    for (t in trays.values) {
        val w = t.grid.w * t.cellPx; val h = t.grid.h * t.cellPx
        val r = Rect(t.origin, Size(w, h))
        if (!r.inflate(t.cellPx * 0.4f).contains(rootPos)) continue
        val iw = if (d.rotated) d.stack.def.h else d.stack.def.w
        val ih = if (d.rotated) d.stack.def.w else d.stack.def.h
        val tl = rootPos - t.origin - Offset(iw * t.cellPx / 2f, ih * t.cellPx / 2f)
        val x = (tl.x / t.cellPx).roundToInt().coerceIn(0, (t.grid.w - iw).coerceAtLeast(0))
        val y = (tl.y / t.cellPx).roundToInt().coerceIn(0, (t.grid.h - ih).coerceAtLeast(0))
        val free = iw <= t.grid.w && ih <= t.grid.h && t.grid.items.none {
            it.stack !== d.stack && x < it.x + it.stack.w && x + iw > it.x && y < it.y + it.stack.h && y + ih > it.y
        }
        return Triple(t, IntOffset(x, y), free)
    }
    return null
}

private fun finishDrag(d: Drag, trays: Map<String, TrayInfo>, session: RaidSession, fb: Feedback, panelOrigin: Offset, done: () -> Unit) {
    val hit = targetFor(d, trays, panelOrigin)
    done()
    if (hit == null) return
    val (t, at, _) = hit
    when {
        t.mine && d.src is Src.Body -> { fb.rustle(); session.send(Cmd.Take(d.stack)) }
        // Sent even when the spot is taken: the world has the last word, and says why when it refuses.
        t.mine -> { fb.thunk(); session.send(Cmd.Place(d.stack, t.name, at.x, at.y, d.rotated)) }
        !t.mine && d.src is Src.Mine -> { fb.thunk(); session.send(Cmd.Put(d.stack)) }
    }
}

/** The dragged item is drawn at the size of the tray it was lifted from. */
private fun cellForDrag(d: Drag, trays: Map<String, TrayInfo>): androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(trays.values.firstOrNull { t -> t.grid.items.any { it.stack === d.stack } }?.cellDp ?: 36f)

@Composable
private fun DragLayer(d: Drag, trays: Map<String, TrayInfo>, cell: Dp, panelOrigin: Offset) {
    val density = LocalDensity.current.density
    val iw = if (d.rotated) d.stack.def.h else d.stack.def.w
    val ih = if (d.rotated) d.stack.def.w else d.stack.def.h
    val target = targetFor(d, trays, panelOrigin)
    Box(Modifier.fillMaxSize().drawBehind {
        if (target != null) {
            val (t, at, free) = target
            val tl = t.origin - panelOrigin + Offset(at.x * t.cellPx, at.y * t.cellPx)
            val dash = if (free) null else PathEffect.dashPathEffect(floatArrayOf(8f * density, 5f * density))
            drawRect(if (free) Ink.Chalk.copy(alpha = 0.18f) else Ink.Oxide.copy(alpha = 0.25f), tl, Size(iw * t.cellPx, ih * t.cellPx))
            drawRect(if (free) Ink.Chalk else Ink.Oxide, tl, Size(iw * t.cellPx, ih * t.cellPx), style = Stroke(2.dp.toPx(), pathEffect = dash))
        }
    }) {
        val shown = d.stack
        val wDp = cell * iw; val hDp = cell * ih
        val px = with(LocalDensity.current) { IntOffset((d.pos.x - wDp.toPx() / 2f).roundToInt(), (d.pos.y - hDp.toPx() / 2f - 14.dp.toPx()).roundToInt()) }
        Box(Modifier.offset { px }.size(wDp, hDp)) {
            // Show the item turned the way it would land.
            val saved = shown.rotated
            shown.rotated = d.rotated
            ItemTile(shown, "", Modifier.fillMaxSize(), lifted = true)
            shown.rotated = saved
        }
    }
}

/** The long-press sheet: what it is, what it is worth, what it does, and the moves that make sense right now. */
@Composable
private fun ItemSheet(st: ItemStack, src: Src, inventoryOnly: Boolean, secureMode: Boolean, loot: LootState, session: RaidSession, onClose: () -> Unit) {
    val icon = rememberItemIcon(st.def.id)
    Sheet(onDismiss = onClose, width = 420.dp) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(84.dp)) {
                    GridTray(1, 1, 80.dp) { if (icon != null) Image(icon, st.def.name, Modifier.size(80.dp).padding(4.dp), contentScale = ContentScale.Fit) }
                }
                Column(Modifier.weight(1f)) {
                    Text(st.def.name, style = Type.Heading, maxLines = 2)
                    Text(itemKind(st.def) + if (st.foundInRaid) ", found in raid" else "", style = Type.Small)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 4.dp)) {
                        Column { Text("Worth", style = Type.Small); Text(itemWorth(st), style = Type.Label) }
                        Column { Text("Weight", style = Type.Small); Text(itemWeight(st), style = Type.Label) }
                        Column { Text("Size", style = Type.Small); Text("${st.def.w} by ${st.def.h}", style = Type.Label) }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { for (line in itemEffects(st)) Text(line, style = Type.Body) }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                EnamelButton("Close", onClose)
                val act = { c: Cmd -> session.send(c); onClose() }
                if (st.w != st.h) {
                    val mine = src as? Src.Mine
                    val g = loot.player.grids.firstOrNull { gr -> gr.items.any { it.stack === st } }
                    val at = g?.items?.firstOrNull { it.stack === st }
                    if (mine != null && g != null && at != null) EnamelButton("Turn", { act(Cmd.Place(st, g.name, at.x, at.y, !st.rotated)) })
                }
                when (src) {
                    Src.Container, Src.Body -> EnamelButton("Take", { act(Cmd.Take(st)) }, primary = true)
                    is Src.Mine -> when {
                        inventoryOnly && st.def.med != null -> EnamelButton("Use", { act(Cmd.Use(st)) }, primary = true)
                        inventoryOnly -> EnamelButton(if (secureMode || src.tray == "Secure") "Move lockbox" else "Drop", { act(if (secureMode || src.tray == "Secure") Cmd.Secure(st) else Cmd.Put(st)) }, primary = true)
                        else -> EnamelButton("Leave here", { act(Cmd.Put(st)) }, primary = true)
                    }
                }
            }
        }
    }
}
