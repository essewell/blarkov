package com.blarkov.game.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.Station
import com.blarkov.game.core.Tasks
import com.blarkov.game.ui.theme.Glyph
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.EnamelButton
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.arrives
import com.blarkov.game.ui.theme.rememberReduceMotion

/** How many tasks could be handed in right now: the brass number on the Traders key. */
fun tasksReady(p: com.blarkov.game.core.Profile): Int = Tasks.active(p).count { Tasks.isMet(p, it) }

/** The cottage. The room is the menu: stations are touch boxes over the stations themselves (docs/SCREENS.md 7). */
@Composable
fun HideoutScreen(game: GameState, sheet: Station?, go: (Dest) -> Unit, onDeploy: () -> Unit, closeSheet: () -> Unit) {
    game.rev
    val p = game.profile
    val levels = Station.values().associateWith { p.hideout.level(it) }
    val baked = rememberHideoutBake(levels, game.windowMood())
    val reduce = rememberReduceMotion()
    val zoom = animateFloatAsState(if (sheet != null) 1.06f else 1f, if (reduce) tween(0) else tween(300, easing = FastOutSlowInEasing), label = "zoom").value
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val meta = remember { HideoutArt.meta(ctx) }
    val pivot = sheet?.let { meta.anchor.getValue(it) } ?: Offset(0.5f, 0.5f)

    Box(Modifier.fillMaxSize()) {
        HideoutScene(baked, zoom, pivot)
        // Station boxes sit over the stations; they are in picture coordinates, so the picture and the boxes agree.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val fit = SceneFit(maxWidth.value, maxHeight.value)
            for (s in Station.values()) {
                val a = meta.anchor.getValue(s)
                val cx = fit.x(a.x); val cy = fit.y(a.y)
                // The zoom is about the open station, so boxes follow it.
                val zx = if (zoom == 1f) cx else fit.x(pivot.x) + (cx - fit.x(pivot.x)) * zoom
                val zy = if (zoom == 1f) cy else fit.y(pivot.y) + (cy - fit.y(pivot.y)) * zoom
                StationBox(game, s, Modifier.offset(zx.dp - 48.dp, zy.dp - 48.dp), enabled = sheet == null) { go(Dest.StationSheet(s)) }
            }
        }
        if (sheet == null) SafeFrame {
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Box(Modifier.arrives(0)) { MarksBadge(game) }
                // What to do next: between the marks and the settings key, so it covers neither the stations nor the keys.
                Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.TopCenter) {
                    NextStep.line(p)?.let { line ->
                        Plate(Modifier.arrives(1).heightIn(min = 48.dp), fixings = false, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                            Text(line, style = Type.Label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.Center))
                        }
                    }
                }
                Box(Modifier.arrives(1)) { IconKey("settings", "Settings", { go(Dest.Settings) }) }
            }
            Row(Modifier.align(Alignment.BottomStart).arrives(2), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlateKey("Stash", { go(Dest.Stash) }, Modifier.widthIn(min = 120.dp), glyph = "bag")
                val ready = tasksReady(p)
                // The key opens whoever has a task ready, on the Tasks tab, so the count and the place agree.
                val waiting = Tasks.active(p).firstOrNull { Tasks.isMet(p, it) }?.traderId
                PlateKey("Traders", { go(if (waiting != null) Dest.Trader(waiting, TraderTab.TASKS) else Dest.Trader("gravik")) }, Modifier.widthIn(min = 120.dp), glyph = "task", badge = ready.takeIf { it > 0 }?.toString())
                PlateKey("Chart", { go(Dest.Chart) }, Modifier.widthIn(min = 96.dp), glyph = "chart")
            }
            Box(Modifier.align(Alignment.BottomEnd).arrives(3)) {
                EnamelButton("Go to Brackwater", onDeploy, Modifier.size(208.dp, 56.dp), primary = true)
            }
        }
        if (sheet != null) StationSheet(game, sheet, meta.anchor.getValue(sheet).x < 0.5f, closeSheet)
    }
}

/** The touch box over a station, 96 x 96, with its brass tag at the foot. Brass says it is built or can be; steel says out of reach. */
@Composable
private fun StationBox(game: GameState, s: Station, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val p = game.profile
    val level = p.hideout.level(s)
    val tag = Stations.tag(p, s)
    val canBuild = Stations.canBuild(p, s)
    val brass = level > 0 || canBuild
    val fb = com.blarkov.game.ui.theme.LocalFeedback.current
    Box(
        modifier.size(96.dp, 128.dp)
            .semantics { contentDescription = "$tag. ${if (level == 0) "Not built." else "Level $level of 3."}"; role = Role.Button }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = enabled) { fb.thunk(); onClick() },
    ) {
        Plate(
            Modifier.align(Alignment.BottomCenter).wrapContentWidth(unbounded = true).height(28.dp),
            texture = if (brass) Tex.Brass else Tex.Steel, fixings = false,
            contentPadding = PaddingValues(horizontal = 10.dp),
        ) {
            Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (level == 0 && canBuild) Glyph("take", size = 16.dp, tint = Ink.Soot)
                Text(tag, style = Type.Label.copy(color = if (brass) Ink.Soot else Ink.Chalk), maxLines = 1)
            }
        }
    }
}
