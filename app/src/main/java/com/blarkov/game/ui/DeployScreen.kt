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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
fun DeployScreen(game: GameState, backLabel: String, onBack: () -> Unit, onGo: () -> Unit) {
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
    val close = remember { Animatable(0f) }
    LaunchedEffect(going) {
        if (!going) return@LaunchedEffect
        if (!reduce) close.animateTo(1f, tween(LAMP_OUT_MS, easing = LinearEasing)) else close.snapTo(1f)
        if (!reduce) delay(BLACK_HOLD_MS)
        onGo()
    }

    val room = rememberHideoutBake(Station.values().associateWith { p.hideout.level(it) }, game.windowMood())
    Box(Modifier.fillMaxSize()) {
        Backdrop(room?.scene)
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val narrow = maxWidth < NARROW_BELOW
        SafeFrame {
            Row(Modifier.fillMaxSize().padding(bottom = FOOT_H + 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // ── What you bring ────────────────────────────────────────
                Plate(Modifier.width(340.dp).fillMaxHeight().arrives(0), texture = Tex.Cloth, contentPadding = PaddingValues(14.dp)) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("What you bring", style = Type.Heading)
                        val main = e[Slot.PRIMARY]
                        com.blarkov.game.ui.theme.SteelWell(Modifier.size(240.dp, 72.dp)) {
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
                        Text("${Words.marks(e.valueAtRisk())} at risk", style = Type.Number)
                        Text(DeployInfo.loadText(kg), style = Type.Body)
                        Text(DeployInfo.lockboxLine(p), style = Type.Note.copy(color = Ink.PewterLight))
                    }
                }
                // ── The tide table ────────────────────────────────────────
                PaperPlate(Modifier.weight(1f).fillMaxHeight().arrives(1), turn = 0.3f, contentPadding = PaddingValues(16.dp)) {
                    val tide: @Composable () -> Unit = {
                        Text("Tide table", style = Paper.Title)
                        for (r in DeployInfo.tideRows(p, game.map, forecast)) TideRowView(r)
                    }
                    val tasks: @Composable () -> Unit = {
                        val active = Tasks.active(p)
                        Text("Open tasks", style = Paper.Title, modifier = Modifier.padding(top = if (narrow) 10.dp else 0.dp))
                        if (active.isEmpty()) Text("None.", style = Paper.Small, modifier = Modifier.padding(top = 6.dp))
                        for (t in active) TaskLine(game, t)
                    }
                    // Side by side the task names were cut to "Clean li..."; on a narrow screen they go under the table.
                    if (narrow) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { tide(); tasks() }
                    else Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Column(Modifier.weight(1.3f).fillMaxHeight().verticalScroll(rememberScrollState())) { tide() }
                        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { tasks() }
                    }
                }
            }
            // The foot, one row: back, the meal, the warning, and the way in. The warning sits left of "Go in", where it cannot lie on the table.
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(FOOT_H), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                EnamelButton(backLabel, { if (!going) onBack() }, Modifier.size(160.dp, 56.dp), texture = Tex.Steel, glyph = "back")
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (p.hideout.level(Station.STOVE) > 0 && p.meal == 0) {
                        EnamelButton("Eat first, +${p.hideout.mealStamina} stamina", {
                            val err = Stove.eat(p)
                            if (err != null) notices.say(err) else game.changed()
                        }, Modifier.size(if (narrow) 200.dp else 288.dp, 56.dp), glyph = "stove", texture = Tex.Steel)
                    } else if (p.meal > 0) Text("You have eaten. +${p.meal} stamina.", style = Type.Body)
                }
                warnings.firstOrNull()?.let { w ->
                    Plate(Modifier.widthIn(max = 150.dp).arrives(), texture = Tex.Oxide, fixings = false, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Glyph("warning", size = 20.dp)
                            Text(w, style = Type.Label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                EnamelButton("Go in", { if (!going) going = true }, Modifier.size(208.dp, 56.dp), primary = true)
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
    Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Glyph(if (met) "done" else "task", size = 22.dp, tint = Ink.Soot)
        Text(t.title, style = Paper.Body, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (met) "Hand in" else "$done of $total", style = Paper.Small)
    }
}
