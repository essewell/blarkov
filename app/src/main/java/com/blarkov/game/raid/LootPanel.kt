package com.blarkov.game.raid

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.Equipment
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Words
import com.blarkov.game.ui.DragLayer
import com.blarkov.game.ui.DragState
import com.blarkov.game.ui.DropTarget
import com.blarkov.game.ui.GridItem
import com.blarkov.game.ui.PaperSheet
import com.blarkov.game.ui.SlipBody
import com.blarkov.game.ui.SlotTarget
import com.blarkov.game.ui.TrayGrid
import com.blarkov.game.ui.TrayHost
import com.blarkov.game.ui.TrayView
import com.blarkov.game.ui.itemEffects
import com.blarkov.game.ui.itemKind
import com.blarkov.game.ui.itemWeight
import com.blarkov.game.ui.label
import com.blarkov.game.ui.rememberTrayHost
import com.blarkov.game.ui.theme.EnamelButton
import com.blarkov.game.ui.theme.Glyph
import com.blarkov.game.ui.theme.GridTray
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.LocalFeedback
import com.blarkov.game.ui.theme.Paper
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.TideGauge
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.rememberItemIcon
import com.blarkov.game.ui.theme.rememberReduceMotion
import kotlinx.coroutines.delay

/** Where a lifted or tapped item lives, which decides what the slip offers. */
private sealed class Src {
    object Container : Src()
    object Body : Src()
    class Mine(val tray: String?) : Src()
}

private val CELL = 48.dp
private val SLOT = 56.dp
private val CELL_MIN = 40.dp
private val COMPACT_CELL = 40.dp
private val BOX_W = 264.dp
/** Below this width (1920x1080 is 731 dp) the box narrows and your things go into one scrolling column. */
private val COMPACT_BELOW = 800.dp
private val BOX_W_COMPACT = 216.dp
private const val TRAY_H = 324
private const val NOTE_MS = 2000L

/** What an equipment slot would take. Only the rule, never the state. */
private val SLOT_RULES = Equipment()

/**
 * The loot screen (docs/SCREENS.md 12): the raid dimmed to 55% with its middle and top left bare, two trays on the foot of the
 * screen. The box, body or ground on the left, yours on the right. Tap moves, hold lifts (a second finger turns it), hold
 * without moving opens the slip, drop on a slot wears it, drop on a matching stack joins them. Tapping the world above is Done.
 */
@Composable
fun LootPanel(loot: LootState, session: RaidSession, hud: HudState) {
    val fb = LocalFeedback.current
    val inventoryOnly = loot.title == "Inventory"
    val isBody = loot.bodyGrids.isNotEmpty()
    var sheet by remember { mutableStateOf<Pair<ItemStack, Src>?>(null) }
    var note by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var noteId by remember { mutableIntStateOf(0) }
    // The world only says "No room"; the panel knows which thing was being moved.
    var tried by remember { mutableStateOf("") }
    val say: (String) -> Unit = { note = (if (it == "No room" && tried.isNotEmpty()) "No room for the $tried." else it) to ++noteId }
    val host = rememberTrayHost(acceptsSlot = { slot, st -> SLOT_RULES.accepts(slot, st) }) { d, t -> tried = d.stack.def.name; dropped(d, t, session, fb, say) }
    val setTried: (String) -> Unit = { tried = it }

    LaunchedEffect(loot.version, loot.notice) { loot.notice?.let(say) }
    LaunchedEffect(note) { if (note != null) { delay(NOTE_MS); note = null } }

    val close = { session.send(Cmd.CloseLoot) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The room at 55%. Taking a tap here is how you say Done without reaching for the key.
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { close() } })

        val trayH = minOf(TRAY_H.dp, maxHeight * 0.78f)
        val compact = maxWidth < COMPACT_BELOW
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp).height(trayH),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BoxTray(loot, host, inventoryOnly, isBody, session, fb, { sheet = it }, setTried, coachLine(hud.coach), Modifier.width(if (compact) BOX_W_COMPACT else BOX_W).fillMaxHeight())
            YoursTray(loot, hud, host, inventoryOnly, isBody, session, fb, { sheet = it }, setTried, close, compact, note?.first, Modifier.weight(1f).fillMaxHeight())
        }

        DragLayer(host)

        sheet?.let { (st, src) -> ItemSlip(st, src, inventoryOnly, loot, session, setTried, onClose = { sheet = null }) }
    }
}

/** A tray you cannot tap through: touches that land on it are its own, not "Done". */
private fun Modifier.absorbs() = pointerInput(Unit) { detectTapGestures { } }

// ── The box, the body or the ground ───────────────────────────────────────

@Composable
private fun BoxTray(
    loot: LootState, host: TrayHost, inventoryOnly: Boolean, isBody: Boolean, session: RaidSession, fb: com.blarkov.game.ui.theme.Feedback,
    openSlip: (Pair<ItemStack, Src>) -> Unit, tried: (String) -> Unit, coach: String?, modifier: Modifier,
) {
    val takeables: List<ItemStack> = when {
        isBody -> loot.bodySlots.map { it.second } + loot.bodyGrids.flatMap { g -> g.items.map { it.stack } }
        inventoryOnly -> emptyList()
        else -> loot.containerItems.map { it.stack }
    }
    var sawItems by remember { mutableStateOf(false) }
    LaunchedEffect(loot.containerItems.size, loot.searchTotal) { if (loot.containerItems.isNotEmpty() || loot.searchTotal > 0) sawItems = true }
    val take = { s: ItemStack -> tried(s.def.name); fb.pick(s.def.id); session.send(Cmd.Take(s)) }
    val hold = { s: ItemStack -> openSlip(s to (if (isBody) Src.Body else Src.Container)) }

    Plate(modifier.absorbs(), texture = Tex.Steel, contentPadding = PaddingValues(10.dp)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isBody) NameTag(loot.title, Modifier.weight(1f))
                else Column(Modifier.weight(1f)) {
                    // The Coach's line is hidden by the open bags up in the middle, so it is said here.
                    val said = coach.takeIf { !inventoryOnly }
                    Text(
                        when { inventoryOnly || loot.title == "Ground" -> "On the ground"; else -> loot.title },
                        style = Type.Title, maxLines = if (said == null) 2 else 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (said != null) Text(said, style = Type.Note, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (!inventoryOnly) EnamelButton("Take all", { tried(takeables.singleOrNull()?.def?.name ?: "rest"); takeables.forEach { session.send(Cmd.Take(it)) } }, Modifier.height(48.dp), enabled = takeables.isNotEmpty(), texture = Tex.Steel, glyph = "take")
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    inventoryOnly -> {
                        Text("Hold an item to see it. Drop it here to leave it behind.", style = Type.Note, modifier = Modifier.width(CELL * 5))
                        TrayView(host, "ground", TrayGrid("Ground", 5, 2, emptyList()), CELL, {}, {}, canDrag = false)
                    }
                    isBody -> {
                        val gone = takeables.isEmpty()
                        if (gone) Text("Nothing left on him.", style = Type.Body)
                        val slots = loot.bodySlots
                        for (row in slots.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for ((slot, st) in row) SlotTarget(host, "bslot:${slot.name}", slot, slot.label(), st, SLOT, SLOT, take, hold, acceptsDrops = false)
                        }
                        for (g in loot.bodyGrids) {
                            Text(g.name, style = Type.Note)
                            TrayView(host, "body:" + g.name, g.asTray(), CELL, take, hold, acceptsDrops = false)
                        }
                    }
                    else -> {
                        val hiddenCount = loot.searchTotal - loot.searchDone
                        if (loot.searching) {
                            Text(if (hiddenCount == 1) "1 still hidden" else "$hiddenCount still hidden", style = Type.Note)
                            TideGauge(if (loot.searchTotal == 0) 0f else loot.searchDone / loot.searchTotal.toFloat(), Modifier.width(CELL * 5).height(10.dp))
                        } else if (loot.containerItems.isEmpty()) Text(if (sawItems) "That was all." else "Nothing here.", style = Type.Body)
                        TrayView(
                            host, "container", UiGrid(loot.title, loot.containerW, loot.containerH, loot.containerItems).asTray(), CELL, take, hold,
                            underlay = { for (h in loot.hidden) FoldedCloth(h) },
                        )
                    }
                }
            }
        }
    }
}

/** A name on a paper tag, tied to a body. */
@Composable
private fun NameTag(name: String, modifier: Modifier) {
    Plate(modifier.semantics { contentDescription = "Tag: $name" }, texture = Tex.Paper, fixings = false, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
        Text(name, style = Paper.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** What a search has not turned up yet: a dark folded cloth of the item's size. The one being searched breathes a little light. */
@Composable
private fun FoldedCloth(h: HiddenCell) {
    val reduce = rememberReduceMotion()
    val glow = if (h.searching && !reduce) rememberInfiniteTransition(label = "search").animateFloat(0.04f, 0.2f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "glow").value else if (h.searching) 0.12f else 0f
    Box(
        Modifier.offset(CELL * h.x, CELL * h.y).size(CELL * h.w, CELL * h.h).padding(3.dp)
            .semantics { contentDescription = if (h.searching) "Hidden, being searched" else "Hidden" }
            .drawBehind {
                val r = CornerRadius(3.dp.toPx())
                drawRoundRect(Color(0xFF1B1F22), cornerRadius = r)
                // two folds across, so it reads as cloth and not as an empty cell
                drawLine(Color.Black.copy(alpha = 0.6f), Offset(0f, size.height * 0.35f), Offset(size.width, size.height * 0.5f), 1.5.dp.toPx())
                drawLine(Color.Black.copy(alpha = 0.6f), Offset(size.width * 0.4f, 0f), Offset(size.width * 0.55f, size.height), 1.5.dp.toPx())
                drawLine(Ink.Pewter.copy(alpha = 0.18f), Offset(0f, size.height * 0.35f + 2.dp.toPx()), Offset(size.width, size.height * 0.5f + 2.dp.toPx()), 1.dp.toPx())
                if (glow > 0f) drawRoundRect(Ink.Chalk.copy(alpha = glow), cornerRadius = r)
                drawRoundRect(Ink.Pewter.copy(alpha = 0.35f), cornerRadius = r, style = Stroke(1.dp.toPx()))
            },
    )
}

// ── Yours ─────────────────────────────────────────────────────────────────

@Composable
private fun YoursTray(
    loot: LootState, hud: HudState, host: TrayHost, inventoryOnly: Boolean, isBody: Boolean, session: RaidSession,
    fb: com.blarkov.game.ui.theme.Feedback, openSlip: (Pair<ItemStack, Src>) -> Unit, tried: (String) -> Unit, done: () -> Unit,
    compact: Boolean, note: String?, modifier: Modifier,
) {
    val boxOpen = !inventoryOnly && !isBody
    /** A tap on something of yours: it goes across to the box, a med is used from the bag, the lockbox opens its things to you. */
    val onMine = { tray: String?, st: ItemStack ->
        tried(st.def.name)
        fb.rustle()
        when {
            tray == "Secure" -> session.send(Cmd.Secure(st))
            boxOpen -> session.send(Cmd.Put(st))
            inventoryOnly && st.def.med != null -> session.send(Cmd.Use(st))
            else -> openSlip(st to Src.Mine(tray))
        }
    }
    val hold = { tray: String?, st: ItemStack -> openSlip(st to Src.Mine(tray)) }
    fun mine(name: String) = loot.player.grids.firstOrNull { it.name == name }

    Plate(modifier.absorbs(), texture = Tex.Cloth, contentPadding = PaddingValues(10.dp)) {
      BoxWithConstraints(Modifier.fillMaxSize()) {
        val (cell, slot) = yoursCell(maxWidth, maxHeight, loot.player.grids.filter { it.name != "Pockets" }, compact)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("You", style = Type.Title)
                // A refusal is said here, in the header, not on a plate over the trays.
                if (note != null) Text(note, style = Type.Label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { contentDescription = note })
                else Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (hud.heavy) Glyph("weight", size = 16.dp)
                        Text("%.1f kg".format(java.util.Locale.ROOT, loot.player.weight) + if (hud.heavy) ", heavy" else "", style = Type.Label, maxLines = 1)
                    }
                    Text("${Words.marks(loot.player.atRisk)} at risk", style = Type.Note, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                EnamelButton("Done", done, Modifier.size(120.dp, 56.dp), texture = Tex.Steel)
            }
            if (compact) { CompactYours(loot, host, ::mine, onMine, hold); return@Column }
            // Pockets sit beside the worn slots: the lockbox then fits in the row below without scrolling sideways.
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (s in listOf(Slot.PRIMARY, Slot.HOLSTER, Slot.ARMOR, Slot.HELMET, Slot.RIG, Slot.BACKPACK)) {
                    SlotTarget(host, "slot:${s.name}", s, s.label(), loot.player.slots[s], slot, slot, { st -> onMine(null, st) }, { st -> hold(null, st) })
                }
                Spacer(Modifier.width(4.dp))
                mine("Pockets")?.let { g ->
                    Column {
                        Text(g.name, style = Type.Note)
                        TrayView(host, "mine:${g.name}", g.asTray(), cell, { st -> onMine(g.name, st) }, { st -> hold(g.name, st) })
                    }
                }
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (name in listOf("Rig", "Backpack")) mine(name)?.let { g ->
                    Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState())) {
                        Text(g.name, style = Type.Note)
                        TrayView(host, "mine:${g.name}", g.asTray(), cell, { st -> onMine(g.name, st) }, { st -> hold(g.name, st) })
                    }
                }
                mine("Secure")?.let { g ->
                    Column(
                        Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).border(2.dp, Ink.Pewter, RoundedCornerShape(5.dp)).padding(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Glyph("lockbox", size = 16.dp)
                            Text("Lockbox", style = Type.Note)
                        }
                        TrayView(host, "mine:Secure", g.asTray(), cell, { st -> onMine("Secure", st) }, { st -> hold("Secure", st) })
                        Text("Kept if you are lost", style = Type.Note.copy(color = Ink.PewterLight), modifier = Modifier.width(cell * g.w))
                    }
                }
            }
        }
      }
    }
}

/**
 * The cell and the slot that fit the tray, never under 40 dp: the wide layout needs ten cells and 82 dp across for the slots and
 * pockets, and the tallest of rig, backpack and lockbox beside the header and the slot row. Touch snaps to whole cells.
 */
private fun yoursCell(w: Dp, h: Dp, grids: List<UiGrid>, compact: Boolean): Pair<Dp, Dp> {
    val cols = grids.sumOf { it.w }.coerceAtLeast(1)
    val rows = grids.maxOfOrNull { it.h }?.coerceAtLeast(1) ?: 1
    val byWidth = if (compact) CELL else minOf((w - 82.dp) / 10, (w - 36.dp) / cols)
    val byHeight = if (compact) CELL else (h - 56.dp - 66.dp - 28.dp) / rows
    val c = minOf(CELL, maxOf(CELL_MIN, minOf(byWidth, maxOf(byHeight, CELL_MIN))))
    return c to minOf(SLOT, c + 8.dp)
}

/** Narrow screens: slots in two rows of three, then rig, backpack, pockets and lockbox, two abreast where they fit, in one column that scrolls. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactYours(
    loot: LootState, host: TrayHost, mine: (String) -> UiGrid?, onMine: (String?, ItemStack) -> Unit, hold: (String?, ItemStack) -> Unit,
) {
    val small = COMPACT_CELL
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in listOf(Slot.PRIMARY, Slot.HOLSTER, Slot.ARMOR, Slot.HELMET, Slot.RIG, Slot.BACKPACK).chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (s in row) SlotTarget(host, "slot:${s.name}", s, s.label(), loot.player.slots[s], small, small, { st -> onMine(null, st) }, { st -> hold(null, st) })
            }
        }
        FlowRow(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (name in listOf("Rig", "Backpack", "Pockets")) mine(name)?.let { g ->
                Column {
                    Text(g.name, style = Type.Note)
                    TrayView(host, "mine:${g.name}", g.asTray(), small, { st -> onMine(g.name, st) }, { st -> hold(g.name, st) })
                }
            }
            mine("Secure")?.let { g ->
                Column(Modifier.border(2.dp, Ink.Pewter, RoundedCornerShape(5.dp)).padding(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Glyph("lockbox", size = 16.dp)
                        Text("Lockbox", style = Type.Note)
                    }
                    TrayView(host, "mine:Secure", g.asTray(), small, { st -> onMine("Secure", st) }, { st -> hold("Secure", st) })
                    Text("Kept if lost", style = Type.Note.copy(color = Ink.PewterLight), modifier = Modifier.width(small * g.w))
                }
            }
        }
    }
}

private fun UiGrid.asTray() = TrayGrid(name, w, h, items.map { GridItem(it.stack, it.x, it.y) })

// ── What a drop does ──────────────────────────────────────────────────────

/**
 * Onto a slot: it is worn, or it says it does not go there. Onto one of your trays: a matching stack joins, otherwise it is placed
 * at that cell (from a body, taken: the world picks the spot). Onto the box or the ground: left there. The world has the last
 * word and says why when it refuses.
 */
private fun dropped(d: DragState, t: DropTarget?, session: RaidSession, fb: com.blarkov.game.ui.theme.Feedback, say: (String) -> Unit) {
    when (t) {
        null -> return
        is DropTarget.OnSlot -> {
            if (!t.info.key.startsWith("slot:")) return
            if (t.fits) { fb.thunk(); session.send(Cmd.Equip(d.stack, t.info.slot)) } else say("Does not go there")
        }
        is DropTarget.Cell -> {
            val key = t.tray.key
            val iw = if (d.rotated) d.stack.def.h else d.stack.def.w
            val ih = if (d.rotated) d.stack.def.w else d.stack.def.h
            val fromMine = d.fromKey.startsWith("mine:") || d.fromKey.startsWith("slot:")
            when {
                key.startsWith("mine:") -> {
                    val over = t.tray.grid.items.filter { o -> o.stack !== d.stack && t.x < o.x + o.stack.w && t.x + iw > o.x && t.y < o.y + o.stack.h && t.y + ih > o.y }
                    val target = over.singleOrNull()?.stack
                    when {
                        target != null && target.def === d.stack.def && target.def.maxStack > 1 -> { fb.thunk(); session.send(Cmd.Merge(d.stack, target)) }
                        d.fromKey.startsWith("body:") || d.fromKey.startsWith("bslot:") -> { fb.pick(d.stack.def.id); session.send(Cmd.Take(d.stack)) }
                        else -> { fb.thunk(); session.send(Cmd.Place(d.stack, t.tray.grid.name, t.x, t.y, d.rotated)) }
                    }
                }
                (key == "container" || key == "ground") && fromMine -> { fb.drop(d.stack.def.id); session.send(Cmd.Put(d.stack)) }
                key.startsWith("body:") -> say("Nothing goes in there")
            }
        }
    }
}

// ── The slip ──────────────────────────────────────────────────────────────

/** The paper slip: what it is, what it is worth, what it does, and the moves that make sense right now. */
@Composable
private fun ItemSlip(st: ItemStack, src: Src, inventoryOnly: Boolean, loot: LootState, session: RaidSession, tried: (String) -> Unit, onClose: () -> Unit) {
    val icon = rememberItemIcon(st.def.id)
    val act = { c: Cmd -> tried(st.def.name); session.send(c); onClose() }
    val mine = src as? Src.Mine
    val home = loot.player.grids.firstOrNull { gr -> gr.items.any { it.stack === st } }
    val at = home?.items?.firstOrNull { it.stack === st }
    val inLockbox = home?.name == "Secure"
    PaperSheet(onClose, width = 320.dp) {
        SlipBody(facts = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(68.dp)) {
                    GridTray(1, 1, 64.dp) { if (icon != null) Image(icon, st.def.name, Modifier.size(64.dp).padding(4.dp), contentScale = ContentScale.Fit) }
                }
                Column(Modifier.weight(1f)) {
                    Text(st.def.name, style = Paper.Title, maxLines = 2)
                    Text(itemKind(st.def) + if (st.foundInRaid) ", found in raid" else "", style = Paper.Small)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column { Text("Worth", style = Paper.Small); Text(Words.marks(loot.worth[st.uid] ?: 0), style = Paper.Label) }
                Column { Text("Weight", style = Paper.Small); Text(itemWeight(st), style = Paper.Label) }
                Column { Text("Size", style = Paper.Small); Text("${st.def.w} by ${st.def.h}", style = Paper.Label) }
            }
            for (line in itemEffects(st)) Text(line, style = Paper.Body)
        }, keys = buildList {
            when (src) {
                Src.Container, Src.Body -> add { m -> EnamelButton("Take", { act(Cmd.Take(st)) }, m, primary = true, glyph = "take") }
                is Src.Mine -> {
                    if (st.def.ammo != null) add { m -> EnamelButton("Load", { act(Cmd.Use(st)) }, m, primary = true, glyph = "reload") }
                    if (st.def.med != null) add { m -> EnamelButton("Use", { act(Cmd.Use(st)) }, m, primary = true, glyph = "use") }
                    if (mine != null && st.w != st.h && home != null && at != null) add { m -> EnamelButton("Turn", { act(Cmd.Place(st, home.name, at.x, at.y, !st.rotated)) }, m, texture = Tex.Steel, glyph = "turn") }
                    if (inLockbox) add { m -> EnamelButton("Take out of the lockbox", { act(Cmd.Secure(st)) }, m, texture = Tex.Steel, glyph = "lockbox") }
                    else if (home != null) add { m -> EnamelButton("Put in the lockbox", { act(Cmd.Secure(st)) }, m, texture = Tex.Steel, glyph = "lockbox") }
                    if (!inLockbox) add { m -> EnamelButton(if (!inventoryOnly && loot.bodyGrids.isEmpty()) "Leave here" else "Drop", { act(Cmd.Put(st)) }, m, texture = Tex.Steel, glyph = "drop") }
                }
            }
            add { m -> EnamelButton("Close", onClose, m, texture = Tex.Steel) }
        })
    }
}
