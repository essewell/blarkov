package com.blarkov.game.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.Catalog
import com.blarkov.game.core.ExtractKind
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Objective
import com.blarkov.game.core.Slot
import com.blarkov.game.core.Station
import com.blarkov.game.core.Stove
import com.blarkov.game.core.Tasks
import com.blarkov.game.core.Words
import com.blarkov.game.ui.theme.EnamelButton
import com.blarkov.game.ui.theme.Glyph
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.ItemTile
import com.blarkov.game.ui.theme.LocalFeedback
import com.blarkov.game.ui.theme.LocalNotices
import com.blarkov.game.ui.theme.Paper
import com.blarkov.game.ui.theme.PaperPlate
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.arrives
import com.blarkov.game.ui.theme.rememberReduceMotion
import kotlinx.coroutines.delay

private val FOOT_H = 56.dp
private val NARROW_BELOW = 800.dp
private val CLOTH_W = 320.dp
private val PAPER_W = 340.dp
private const val LAMP_OUT_MS = 500
private const val BLACK_HOLD_MS = 700L

/** One line of the tide table. */
@Composable
fun TideRowView(r: TideRow, dark: Boolean = false) {
    val ink = if (dark) Ink.Chalk else Ink.Soot
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Glyph(r.glyph, size = 22.dp, tint = if (r.known) ink else Paper.Ink2)
        Text(r.text, style = Paper.Body.copy(color = if (r.known) ink else Paper.Ink2), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

/** What you bring, what is at risk, what the radio says. Nothing here blocks: warnings are one strip over the primary. */
@Composable
fun DeployScreen(game: GameState, backLabel: String, onBack: () -> Unit, onStash: () -> Unit, onTraders: () -> Unit, onGo: () -> Unit) {
    game.rev
    val p = game.profile
    val e = p.loadout
    val fb = LocalFeedback.current
    val notices = LocalNotices.current
    val reduce = rememberReduceMotion()
    val forecast = remember(game.rev) { p.nextForecast(game.map) }
    val warnings = DeployInfo.warnings(p)
    val kg = e.totalWeight()
    var going by remember { mutableStateOf(false) }
    // No gun anywhere and next to no money would leave nothing to go in with: Gravik lends a pistol once it is needed.
    LaunchedEffect(Unit) { if (p.giveCharity()) { game.changed(); notices.say(Words.CHARITY) } }
    val close = remember { Animatable(0f) }
    LaunchedEffect(going) {
        if (!going) return@LaunchedEffect
        if (!reduce) close.animateTo(1f, tween(LAMP_OUT_MS, easing = LinearEasing)) else close.snapTo(1f)
        if (!reduce) delay(BLACK_HOLD_MS)
        onGo()
    }

    Box(Modifier.fillMaxSize()) {
        // The table: timber to the edges, with the lamp's pool on it and the corners dark.
        Plate(Modifier.fillMaxSize(), texture = Tex.Timber, fixings = false, contentPadding = PaddingValues(0.dp)) {}
        Box(
            Modifier.fillMaxSize().drawBehind {
                val c = Offset(size.width * 0.42f, size.height * 0.42f)
                drawRect(Brush.radialGradient(0f to Color(0x40FFD58A), 1f to Color.Transparent, center = c, radius = size.maxDimension * 0.55f))
                drawRect(Brush.radialGradient(0.55f to Color.Transparent, 1f to Color(0x99000000), center = Offset(size.width / 2, size.height / 2), radius = size.maxDimension * 0.7f))
            },
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val narrow = maxWidth < NARROW_BELOW
        val tasks: @Composable () -> Unit = {
            val active = Tasks.active(p)
            Text("Open tasks", style = Paper.Title, modifier = Modifier.padding(top = if (narrow) 10.dp else 0.dp))
            if (active.isEmpty()) Text("None.", style = Paper.Small, modifier = Modifier.padding(top = 6.dp))
            for (t in active) TaskLine(game, t)
        }
        // Money from the balance has to be in the bag to pay with it out there. What is not spent goes back.
        val punt: @Composable () -> Unit = {
            game.map.extracts.firstOrNull { it.kind == ExtractKind.PAID && p.roubles >= it.cost && e.carryGrids(true).sumOf { g -> g.count(Catalog.MONEY) } < it.cost }?.let { x ->
                EnamelButton("Take ${Words.marks(x.cost)} for the Punt", { if (p.takeCash(x.cost)) game.changed() else notices.say(StashOps.NO_ROOM_ON_YOU) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), glyph = "marks")
            }
        }
        val meal: @Composable () -> Unit = {
            if (p.hideout.level(Station.STOVE) > 0 && p.meal == 0) {
                EnamelButton("Eat first, +${p.hideout.mealStamina} stamina", {
                    val err = Stove.eat(p)
                    if (err != null) notices.say(err) else game.changed()
                }, Modifier.fillMaxWidth().heightIn(min = 56.dp), glyph = "stove", texture = Tex.Steel)
            } else if (p.meal > 0) Text("You have eaten. +${p.meal} stamina.", style = Type.Body.copy(shadow = Shadow(Color.Black, Offset(0f, 2f), 6f)))
        }
        SafeFrame {
            Row(Modifier.fillMaxSize().padding(bottom = FOOT_H + 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // ── What you bring ────────────────────────────────────────
                Plate(Modifier.width(CLOTH_W).fillMaxHeight().arrives(0), texture = Tex.Cloth, contentPadding = PaddingValues(14.dp)) {
                    val clothScroll = rememberScrollState()
                    Column(Modifier.fillMaxSize().edgeFade(clothScroll).verticalScroll(clothScroll), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("What you bring", style = Type.Heading)
                        // The number that matters is said first and large, at the head of the cloth.
                        Text("${Words.marks(e.valueAtRisk())} at risk", style = Type.Number.copy(fontSize = Type.Number.fontSize * (if (narrow) 1.25f else 1.5f), lineHeight = Type.Number.lineHeight * (if (narrow) 1.25f else 1.5f)))
                        DeployInfo.findsLine(p)?.let { Text(it, style = Type.Note.copy(color = Ink.PewterLight)) }
                        // Up here with the other money, so a large text size pushes the weapon and the load down the scroll, not the lockbox's sentence off the end of it.
                        Text(DeployInfo.lockboxLine(p), style = Type.Note.copy(color = Ink.PewterLight))
                        val main = e[Slot.PRIMARY]
                        com.blarkov.game.ui.theme.SteelWell(Modifier.size(284.dp, 72.dp)) {
                            if (main != null) ItemTile(main, itemSubtitle(main), Modifier.fillMaxSize())
                            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No main weapon", style = Type.Note.copy(color = Ink.PewterLight)) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (s in listOf(Slot.HOLSTER, Slot.ARMOR, Slot.HELMET, Slot.RIG, Slot.BACKPACK)) {
                                val st = e[s]
                                com.blarkov.game.ui.theme.SteelWell(Modifier.size(52.dp)) {
                                    if (st != null) ItemTile(st, "", Modifier.fillMaxSize())
                                    else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(s.label(), style = Type.Tag.copy(color = Ink.PewterLight), maxLines = 1) }
                                }
                            }
                        }
                        Text(DeployInfo.loadText(kg), style = Type.Body)
                    }
                }
                // ── The tide table ────────────────────────────────────────
                // The paper is as wide as what is written on it; the rest of the table is timber.
                PaperPlate(Modifier.then(if (narrow) Modifier.weight(1f) else Modifier.width(PAPER_W)).fillMaxHeight().arrives(1), turn = 0.3f, contentPadding = PaddingValues(16.dp)) {
                    val paperScroll = rememberScrollState()
                    Column(Modifier.fillMaxSize().edgeFade(paperScroll).verticalScroll(paperScroll)) {
                        Text("Tide table", style = Paper.Title)
                        for (r in DeployInfo.tideRows(p, game.map, forecast)) TideRowView(r)
                        if (narrow) { punt(); tasks() }
                    }
                }
                if (!narrow) Column(Modifier.weight(1f).fillMaxHeight().arrives(2), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    meal()
                    // A second slip on the free timber, so neither has to scroll for the other.
                    PaperPlate(Modifier.fillMaxWidth().weight(1f, fill = false), turn = -0.4f, contentPadding = PaddingValues(14.dp)) { Column(Modifier.verticalScroll(rememberScrollState())) { tasks() } }
                    // Under the tasks, outside their scroll: a key that is only reached by scrolling is not found by the man who needs it at the pier.
                    punt()
                }
            }
            // The foot, one row: back, the meal, the warning, and the way in. The warning sits left of "Go in", where it cannot lie on the table.
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(FOOT_H), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                EnamelButton(backLabel, { if (!going) onBack() }, Modifier.size(160.dp, 56.dp), texture = Tex.Steel, glyph = "back")
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { if (narrow) meal() }
                val noGun = warnings.firstOrNull() == DeployInfo.NO_WEAPON
                // No weapon is the one warning that is a key: it is what to do next, so it takes the primary and "Go in" steps back.
                // The stash has one to take, or it does not and Gravik sells them: the key says which and goes there.
                val stashHasGun = p.stash.items.any { it.stack.def.weapon != null }
                if (noGun) EnamelButton(if (stashHasGun) "No weapon. Open the stash" else "No weapon. See Gravik", { if (!going) (if (stashHasGun) onStash() else onTraders()) }, Modifier.heightIn(min = 56.dp).widthIn(min = 208.dp), glyph = "warning", primary = true)
                else warnings.firstOrNull()?.let { w ->
                    Plate(Modifier.widthIn(max = 230.dp).arrives(), texture = Tex.Oxide, fixings = false, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Glyph("warning", size = 20.dp)
                            Text(w, style = Type.Label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                EnamelButton("Go in", { if (!going) going = true }, Modifier.size(208.dp, 56.dp), primary = !noGun, texture = if (noGun) Tex.Steel else Tex.Enamel)
            }
        }
        }
        NoticeFoot()

        // The lamp goes out from the edges; then black, with the mood's name and what it means.
        if (going) Box(
            Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .drawBehind {
                    val k = close.value
                    val r = size.maxDimension * (1.1f - 1.1f * k)
                    drawRect(Brush.radialGradient(0f to Color.Transparent, 0.82f to Color.Transparent, 1f to Color.Black, center = Offset(size.width / 2, size.height / 2), radius = r.coerceAtLeast(1f)))
                    if (k >= 1f) drawRect(Color.Black)
                },
        ) {
            if (close.value >= 1f) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(forecast.mood.title, style = Type.Heading)
                Text(DeployInfo.moodLine(forecast.mood), style = Type.Body.copy(color = Ink.PewterLight))
            }
        }
    }
}

/** An open task and how far it is: "Clean linen, 2 of 4". */
@Composable
private fun TaskLine(game: GameState, t: com.blarkov.game.core.TaskDef) {
    val p = game.profile
    val done = t.objectives.indices.sumOf { Tasks.progress(p, t, it) }
    val total = t.objectives.sumOf { it.target }
    val met = Tasks.isMet(p, t)
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Glyph(if (met) "done" else "task", size = 22.dp, tint = Ink.Soot)
        Text(t.title, style = Paper.Body, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(if (met) "Hand in" else "$done of $total", style = Paper.Small)
    }
}
