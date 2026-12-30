package com.blarkov.game.ui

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
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.Bench
import com.blarkov.game.core.Hideout
import com.blarkov.game.core.Profile
import com.blarkov.game.core.Station
import com.blarkov.game.core.Stove
import com.blarkov.game.core.Words
import com.blarkov.game.ui.theme.EnamelButton
import com.blarkov.game.ui.theme.Glyph
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.LocalFeedback
import com.blarkov.game.ui.theme.LocalNotices
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.TideGauge
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.arrives
import com.blarkov.game.ui.theme.rememberReduceMotion
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween

private const val BUILD_MS = 700L

/** The station plate: 380 wide, on the side away from the station (docs/SCREENS.md 7). */
@Composable
fun StationSheet(game: GameState, s: Station, plateOnRight: Boolean, onClose: () -> Unit) {
    game.rev
    val p = game.profile
    val level = p.hideout.level(s)
    val fb = LocalFeedback.current
    val notices = LocalNotices.current
    val reduce = rememberReduceMotion()
    var building by remember { mutableStateOf(false) }
    val buildGauge = remember { Animatable(0f) }
    // The tide line fills for 700 ms, the hammer falls, then the new picture is baked and fades in.
    LaunchedEffect(building) {
        if (!building) { buildGauge.snapTo(0f); return@LaunchedEffect }
        fb.progress(true)
        if (!reduce) buildGauge.animateTo(1f, tween(BUILD_MS.toInt(), easing = LinearEasing)) else buildGauge.snapTo(1f)
        fb.progress(false)
        fb.hammer()
        val err = p.hideout.upgrade(p, s)
        if (err != null) notices.say(err) else game.changed()
        building = false
    }

    Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)) {
        SafeFrame {
            Box(
                Modifier.align(if (plateOnRight) Alignment.CenterEnd else Alignment.CenterStart).fillMaxHeight().arrives()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            ) {
                Plate(Modifier.width(380.dp).fillMaxHeight(), contentPadding = PaddingValues(16.dp)) {
                    Column(Modifier.fillMaxSize()) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(s.title, style = Type.Heading, modifier = Modifier.weight(1f))
                                com.blarkov.game.ui.theme.StampedTag(if (level == 0) "Not built" else "Level $level of ${Hideout.MAX_LEVEL}")
                            }
                            Text(s.blurb, style = Type.Body.copy(color = Ink.PewterLight))
                            LineRow("Now", Stations.now(s, level))
                            Stations.next(s, level)?.let { LineRow("Next", it) }
                            // What the station does for you now comes before what the next level costs.
                            when (s) {
                                Station.BENCH -> if (level > 0) BenchRows(game)
                                Station.STOVE -> if (level > 0) StoveRow(game)
                                Station.RADIO -> if (level > 0) RadioSlip(game)
                                else -> {}
                            }
                            if (level < Hideout.MAX_LEVEL) CostTray(game, s)
                        }
                        Column(Modifier.padding(top = 8.dp)) {
                            if (building) TideGauge(buildGauge.value, Modifier.fillMaxWidth().height(14.dp).padding(bottom = 2.dp), still = reduce)
                            when {
                                level >= Hideout.MAX_LEVEL -> Text("As good as it gets.", style = Type.Label.copy(color = Ink.PewterLight), modifier = Modifier.padding(vertical = 14.dp))
                                Stations.canBuild(p, s) -> EnamelButton(Stations.buildLabel(p, s), { if (!building) building = true }, Modifier.fillMaxWidth().height(56.dp), primary = true, enabled = !building)
                                else -> EnamelButton(Stations.missing(p, s) ?: "Not yet", {}, Modifier.fillMaxWidth().height(56.dp), texture = Tex.Steel, enabled = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LineRow(label: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, style = Type.Label.copy(color = Ink.PewterLight), modifier = Modifier.width(40.dp))
        Text(text, style = Type.Body, modifier = Modifier.weight(1f))
    }
}

/** What the next level takes, with what you hold: "2 of 4". The ones you are short of say so in Oxide, with a glyph. */
@Composable
private fun CostTray(game: GameState, s: Station) {
    val p = game.profile
    Plate(Modifier.fillMaxWidth(), texture = Tex.Steel, fixings = false, contentPadding = PaddingValues(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("It takes", style = Type.Note.copy(color = Ink.PewterLight))
            for (r in Stations.costRows(p, s)) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (r.short) Glyph("warning", size = 18.dp, tint = Ink.Chalk, description = "Short") else Glyph("done", size = 18.dp, tint = Ink.Pewter)
                Column(Modifier.weight(1f)) {
                    Text(r.label, style = Type.Body)
                    if (r.short && r.foundIn.isNotEmpty()) Text("Found in ${r.foundIn}", style = Type.Note.copy(color = Ink.PewterLight))
                }
                Text(
                    if (r.marks) "${marksText(r.need)}, you have ${marksText(r.have).removeSuffix(" mk")}" else r.text,
                    style = Type.Label.copy(color = if (r.short) Ink.Chalk else Ink.PewterLight),
                    modifier = if (r.short) Modifier.padding(horizontal = 6.dp) else Modifier,
                )
            }
        }
    }
}

/** Mending armor, and from level 2 packing loose rounds. */
@Composable
private fun BenchRows(game: GameState) {
    val p = game.profile
    val notices = LocalNotices.current
    val fb = LocalFeedback.current
    val mendable = (p.loadout.allStacks() + p.stash.items.map { it.stack }).filter { it.def.armor != null && (Bench.repairCost(p, it) ?: 0) > 0 }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Mending", style = Type.Label.copy(color = Ink.PewterLight))
        if (mendable.isEmpty()) Text("Nothing here needs mending.", style = Type.Body)
        for (s in mendable) {
            val cost = Bench.repairCost(p, s) ?: continue
            val max = s.def.armor?.maxDurability ?: 1f
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(s.def.name, style = Type.Body, maxLines = 1)
                    Text("${(s.durability / max * 100).toInt()}% left", style = Type.Note.copy(color = Ink.PewterLight))
                }
                EnamelButton("Mend, ${Words.marks(cost)}", {
                    val err = Bench.repair(p, s)
                    if (err != null) notices.say(err) else { game.changed(); fb.buy() }
                }, Modifier.height(48.dp), enabled = p.roubles >= cost)
            }
        }
        if (p.hideout.canPackRounds) {
            Text("Packing", style = Type.Label.copy(color = Ink.PewterLight), modifier = Modifier.padding(top = 6.dp))
            for (o in Bench.packOptions()) {
                val can = p.stash.count(o.from) >= Bench.PACK_FROM && p.roubles >= o.marks
                EnamelButton("Pack ${Bench.PACK_FROM} ${o.from.short} into ${Bench.PACK_TO} ${o.to.short}, ${Words.marks(o.marks)}", {
                    val err = Bench.pack(p, o)
                    if (err != null) notices.say(err) else game.changed()
                }, Modifier.fillMaxWidth().height(48.dp), enabled = can, texture = Tex.Steel)
            }
        }
    }
}


/** One meal before a raid. */
@Composable
private fun StoveRow(game: GameState) {
    val p = game.profile
    val notices = LocalNotices.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Cooking", style = Type.Label.copy(color = Ink.PewterLight))
        if (p.meal > 0) Text("You have eaten. +${p.meal} stamina next raid.", style = Type.Body)
        else EnamelButton("Cook a meal", {
            val err = Stove.eat(p)
            if (err != null) notices.say(err) else game.changed()
        }, Modifier.fillMaxWidth().height(48.dp), glyph = "stove", texture = Tex.Steel)
    }
}

/** The forecast slip: what the radio can tell about the next raid. */
@Composable
private fun RadioSlip(game: GameState) {
    val p = game.profile
    val f = p.nextForecast(game.map)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("The next raid", style = Type.Label.copy(color = Ink.PewterLight))
        com.blarkov.game.ui.theme.PaperPlate(Modifier.fillMaxWidth(), turn = 0.4f) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (r in DeployInfo.tideRows(p, game.map, f)) TideRowView(r, dark = false)
            }
        }
    }
}
