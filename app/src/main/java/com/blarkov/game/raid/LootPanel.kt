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
import com.blarkov.game.ui.DragLayer
import com.blarkov.game.ui.DragState
import com.blarkov.game.ui.DropTarget
import com.blarkov.game.ui.GridItem
import com.blarkov.game.ui.TrayGrid
import com.blarkov.game.ui.TrayHost
import com.blarkov.game.ui.TrayView
import com.blarkov.game.ui.rememberTrayHost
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
    val host = rememberTrayHost { d, t -> dropped(d, t, session, fb) }

    // The overlay takes every touch so the raid's sticks underneath stop reacting.
    Box(
        Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 0.72f)) }
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } },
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
                                TrayView(host, "body:" + g.name, g.asTray(), cell, { s -> fb.rustle(); session.send(Cmd.Take(s)) }, { s -> sheet = s to Src.Body })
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
                            TrayView(host, "container", g.asTray(), cell, { s -> fb.rustle(); session.send(Cmd.Take(s)) }, { s -> sheet = s to Src.Container })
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
                            mine("Pockets")?.let { MyTray(it, host, cell, onMine) { sheet = it } }
                        }
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            mine("Rig")?.let { MyTray(it, host, cell, onMine) { sheet = it } }
                            mine("Secure")?.let { MyTray(it, host, cell, onMine) { sheet = it } }
                        }
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            mine("Backpack")?.let { MyTray(it, host, cell, onMine) { sheet = it } }
                        }
                    }
                }
            }
        }
        }

        // ── What just happened, or why it did not. The HUD's own messages are hidden behind this panel.
        loot.notice?.let { Plate(Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp), deep = true, fixings = false) { Text(it, style = Type.Label) } }

        // ── The dragged item and where it would land ───────────────────────
        DragLayer(host)

        // ── Item sheet ─────────────────────────────────────────────────────
        sheet?.let { (st, src) ->
            ItemSheet(st, src, inventoryOnly, secureMode, loot, session, onClose = { sheet = null })
        }
    }
}

@Composable
private fun MyTray(g: UiGrid, host: TrayHost, cell: Dp, onTap: (ItemStack) -> Unit, onHold: (Pair<ItemStack, Src>) -> Unit) {
    Text(g.name, style = Type.Small)
    TrayView(host, "mine:" + g.name, g.asTray(), cell, onTap, { s -> onHold(s to Src.Mine(g.name)) })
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

private fun UiGrid.asTray() = TrayGrid(name, w, h, items.map { GridItem(it.stack, it.x, it.y) })

/**
 * What a drop does in the raid. Onto one of your trays it places the item, sent even when the spot is taken: the world has
 * the last word and says why when it refuses. From a body onto you it takes. From you onto the box it leaves it there.
 */
private fun dropped(d: DragState, t: DropTarget?, session: RaidSession, fb: Feedback) {
    val cell = t as? DropTarget.Cell ?: return
    val toMine = cell.tray.key.startsWith("mine:")
    when {
        toMine && d.fromKey.startsWith("body:") -> { fb.rustle(); session.send(Cmd.Take(d.stack)) }
        toMine -> { fb.thunk(); session.send(Cmd.Place(d.stack, cell.tray.grid.name, cell.x, cell.y, d.rotated)) }
        d.fromKey.startsWith("mine:") -> { fb.thunk(); session.send(Cmd.Put(d.stack)) }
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
