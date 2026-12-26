package com.blarkov.game.ui

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Station
import com.blarkov.game.core.Traders
import com.blarkov.game.core.Words
import com.blarkov.game.ui.theme.BrassTab
import com.blarkov.game.ui.theme.EnamelButton
import com.blarkov.game.ui.theme.Glyph
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.ItemTile
import com.blarkov.game.ui.theme.LocalFeedback
import com.blarkov.game.ui.theme.LocalNotices
import com.blarkov.game.ui.theme.Paper
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.arrives
import kotlinx.coroutines.isActive
import androidx.compose.runtime.withFrameNanos

private const val STASH_KEY = "g:Stash"
private val LOADOUT_MIN = 219.dp
private val SLOTS_BESIDE = 292.dp
private const val EDGE_SCROLL_BAND = 56f
private const val EDGE_SCROLL_PX = 18f

private fun gridKeyName(key: String) = key.removePrefix("g:")

/** Stash and loadout, side by side: tap moves, hold opens the slip, drag places (docs/SCREENS.md 8). */
@Composable
fun StashScreen(game: GameState, onBack: () -> Unit, onGo: () -> Unit) {
    game.rev
    val p = game.profile
    val fb = LocalFeedback.current
    val notices = LocalNotices.current
    var filter by remember { mutableStateOf(StashOps.Filter.ALL) }
    var slip by remember { mutableStateOf<ItemStack?>(null) }

    val host = rememberTrayHost(acceptsSlot = { slot, st -> p.loadout.accepts(slot, st) }) { d, t ->
        val to = when (t) {
            is DropTarget.Cell -> Drop.Cell(gridKeyName(t.tray.key), t.x, t.y)
            is DropTarget.OnSlot -> Drop.OnSlot(t.info.slot)
            null -> null
        }
        if (to != null) {
            val err = StashOps.drop(p, d.stack, to, d.rotated)
            if (err != null) notices.say(err) else { fb.thunk(); game.changed() }
        }
    }
    val tap: (ItemStack) -> Unit = { s ->
        val err = StashOps.autoMove(p, s)
        if (err != null) notices.say(err) else { fb.rustle(); game.changed() }
    }
    val hold: (ItemStack) -> Unit = { slip = it }
    val stashScroll = rememberScrollState()
    var stashView by remember { mutableStateOf(Rect.Zero) }

    // Dragging near the top or bottom of the stash scrolls it, so a far cell can be reached.
    LaunchedEffect(host) {
        while (isActive) {
            withFrameNanos { }
            val d = host.drag ?: continue
            val y = host.centre(d).y
            val dy = when {
                y < stashView.top + EDGE_SCROLL_BAND -> -EDGE_SCROLL_PX
                y > stashView.bottom - EDGE_SCROLL_BAND -> EDGE_SCROLL_PX
                else -> 0f
            }
            if (dy != 0f && host.centre(d).x in stashView.left..stashView.right) stashScroll.scrollBy(dy)
        }
    }

    val room = rememberHideoutBake(Station.values().associateWith { p.hideout.level(it) }, game.windowMood())
    Box(Modifier.fillMaxSize()) {
        Backdrop(room?.scene)
        SafeFrame {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TopBar(game, onBack, if (host.drag == null) onGo else null)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val stashW = p.stash.w
                    val spare = maxWidth - LOADOUT_MIN - 12.dp
                    val cell = ((spare - 24.dp) / stashW).coerceIn(34.dp, 48.dp)
                    val loadCell = cell.coerceAtMost(42.dp)
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LoadoutColumn(game, host, loadCell, tap, hold, Modifier.weight(1f).fillMaxHeight().arrives(0), filter)
                        Plate(
                            Modifier.width(cell * stashW + 28.dp + 4.dp).fillMaxHeight().arrives(1).onGloballyPositioned {
                                stashView = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
                            },
                            texture = Tex.Timber, contentPadding = PaddingValues(12.dp),
                        ) {
                          Column(Modifier.fillMaxSize()) {
                            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                for (f in StashOps.Filter.values()) BrassTab(f.word, f == filter, { filter = f })
                            }
                            Column(Modifier.weight(1f).fillMaxWidth().edgeFade(stashScroll).verticalScroll(stashScroll)) {
                                if (p.stash.items.isEmpty()) Text("Nothing on the shelves yet.", style = Type.Body.copy(color = Ink.PewterLight), modifier = Modifier.padding(8.dp))
                                TrayView(
                                    host, STASH_KEY, TrayGrid("Stash", p.stash.w, p.stash.h, p.stash.items.map { GridItem(it.stack, it.x, it.y) }),
                                    cell, tap, hold, dim = { !filter.matches(it) },
                                )
                            }
                          }
                        }
                    }
                }
            }
            if (host.drag != null) Box(Modifier.align(Alignment.BottomCenter)) {
                Plate(Modifier.size(72.dp, 56.dp), texture = Tex.Steel, fixings = false, contentPadding = PaddingValues(0.dp)) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Glyph("turn", size = 22.dp)
                        Text("Turn", style = Type.Tag)
                    }
                }
            }
        }
        NoticeFoot()
        DragLayer(host)
        slip?.let { s -> ItemSlip(game, s, onClose = { slip = null }) }
    }
}

@Composable
private fun TopBar(game: GameState, onBack: () -> Unit, onGo: (() -> Unit)?) {
    val p = game.profile
    val kg = p.loadout.totalWeight()
    val load = StashOps.load(kg)
    val notices = LocalNotices.current
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        IconKey("back", "Back", onBack)
        Text("Stash", style = Type.Heading)
        MarksBadge(game)
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End)) {
            Glyph(if (load == StashOps.Load.FREE) "weight" else "warning", size = 18.dp)
            Text(
                if (load == StashOps.Load.FREE) DeployInfo.kgText(kg) else "${DeployInfo.kgText(kg)}, ${load.word}",
                style = Type.Label, maxLines = 1,
            )
        }
        // Only while something found is on you: bought and brought kit is not touched by it.
        if (StashOps.findsOnYou(p).isNotEmpty()) PlateKey("Put finds away", { notices.say(StashOps.putFindsAway(p)); game.changed() }, Modifier.width(176.dp), height = 48.dp, glyph = "shelves")
        PlateKey("Sort", {
            if (StashOps.sort(p)) game.changed() else notices.say(StashOps.NO_ROOM)
        }, Modifier.width(96.dp), height = 48.dp, glyph = "swap")
        // The way out lives up here: at the foot it lay over the lower right stash cells.
        if (onGo != null) EnamelButton("Go to Brackwater", onGo, Modifier.size(168.dp, 48.dp), primary = true)
    }
}

/** What you carry, on cloth: weapons, worn gear, then every pocket and pack as its own grid. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoadoutColumn(game: GameState, host: TrayHost, cell: Dp, tap: (ItemStack) -> Unit, hold: (ItemStack) -> Unit, modifier: Modifier, filter: StashOps.Filter) {
    val e = game.profile.loadout
    Plate(modifier, texture = Tex.Cloth, contentPadding = PaddingValues(12.dp)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        // The guns and the four small slots side by side need 292 dp; below that the small ones go in a row under the guns.
        val narrow = maxWidth < SLOTS_BESIDE
        val loadScroll = rememberScrollState()
        Column(Modifier.fillMaxSize().edgeFade(loadScroll).verticalScroll(loadScroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable fun slot(s: Slot, w: Dp, h: Dp) = SlotTarget(host, "slot:${s.name}", s, s.label(), e[s], w, h, tap, hold, dim = e[s]?.let { !filter.matches(it) } ?: false)
            if (narrow) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { for (s in listOf(Slot.PRIMARY, Slot.HOLSTER)) slot(s, 144.dp, 56.dp) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { for (s in listOf(Slot.ARMOR, Slot.HELMET, Slot.RIG, Slot.BACKPACK)) slot(s, 56.dp, 56.dp) }
            } else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { for (s in listOf(Slot.PRIMARY, Slot.HOLSTER)) slot(s, 144.dp, 56.dp) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (pair in listOf(listOf(Slot.ARMOR, Slot.HELMET), listOf(Slot.RIG, Slot.BACKPACK))) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (s in pair) slot(s, 68.dp, 68.dp) }
                }
            }
            // Grids lie side by side where they fit (the rig with the pockets, the pack with the lockbox), not one under another.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((name, g) in e.namedGrids()) Column {
                    Text(gridTitle(name), style = Type.Note.copy(color = Ink.PewterLight))
                    TrayView(host, "g:$name", TrayGrid(name, g.w, g.h, g.items.map { GridItem(it.stack, it.x, it.y) }), cell, tap, hold, dim = { !filter.matches(it) })
                }
            }
        }
        }
    }
}

/** The paper slip for an item: what it is, what it is worth, how it compares with what you wear, and what you can do. */
@Composable
private fun ItemSlip(game: GameState, s: ItemStack, onClose: () -> Unit) {
    val p = game.profile
    val notices = LocalNotices.current
    val fb = LocalFeedback.current
    var sure by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf(false) }
    val inStash = p.stash.contains(s)
    val worn = if (inStash) StashOps.wornFor(p, s) else null
    val lines = worn?.let { StashOps.compare(s, it) }.orEmpty()
    // Best price among the traders who would take it.
    val best = Traders.ALL.map { it to it.sellPrice(s) }.filter { it.second > 0 && inStash && s.grid?.isEmpty() != false }.maxByOrNull { it.second }
    PaperSheet(onClose) {
        SlipBody(facts = {
            Text(s.def.name, style = Paper.Title, maxLines = 2)
            Text(itemKind(s.def) + if (s.foundInRaid) ", found in raid" else "", style = Paper.Small)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column { Text("Worth", style = Paper.Small); Text(itemWorth(s), style = Paper.Label) }
                Column { Text("Weight", style = Paper.Small); Text(itemWeight(s), style = Paper.Label) }
                Column { Text("Size", style = Paper.Small); Text("${s.def.w} by ${s.def.h}", style = Paper.Label) }
            }
            for (line in itemEffects(s)) Text(line, style = Paper.Body)
            // Asked on the slip itself, where the eye already is, like the two-press Throw away below.
            if (asked) Text(SellPlan.ASK_FIRST, style = Paper.Label)
            if (lines.isNotEmpty()) {
                Text("Against ${worn?.def?.name}", style = Paper.Label, modifier = Modifier.padding(top = 4.dp))
                for (l in lines) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(l.label, style = Paper.Small, modifier = Modifier.weight(1f))
                    Text("${l.other} / ${l.worn}", style = Paper.Small)
                    Text(l.verdict.mark, style = Paper.Label, modifier = Modifier.width(44.dp))
                }
            }
        }, keys = buildList {
            add { m ->
                EnamelButton(if (inStash) "Move to you" else "Move to the stash", {
                    val err = StashOps.autoMove(p, s)
                    if (err != null) notices.say(err) else { fb.rustle(); game.changed() }
                    onClose()
                }, m, texture = Tex.Steel)
            }
            if (best != null) add { m ->
                // A non-breaking space keeps "13,200 mk" whole when the key wraps.
                EnamelButton("Sell ${if (s.count > 1) "${s.count} " else ""}for ${Words.marks(best.second).replace(' ', '\u00A0')}", {
                    if (!asked && SellPlan.neededByTask(p, s)) { asked = true; return@EnamelButton }
                    val err = Traders.sell(p, best.first, s)
                    if (err != null) notices.say(err) else { fb.sell(); game.changed() }
                    onClose()
                }, m, texture = Tex.Brass)
            }
            add { m ->
                EnamelButton(if (sure) "Sure? Throw it away" else "Throw away", {
                    if (!sure) sure = true else { StashOps.throwAway(p, s); game.changed(); onClose() }
                }, m, texture = Tex.Oxide, glyph = "close")
            }
            add { m -> EnamelButton("Close", onClose, m, texture = Tex.Steel) }
        })
    }
}
