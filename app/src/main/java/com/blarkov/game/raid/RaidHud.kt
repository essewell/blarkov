package com.blarkov.game.raid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.Part
import com.blarkov.game.ui.IconKey
import com.blarkov.game.ui.Settings
import com.blarkov.game.ui.theme.Glyph
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.LocalFeedback
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.TideGauge
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.rememberReduceMotion
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/** A stencil glyph as pixels, for drawing inside a Canvas. Null when the glyph does not exist. */
@Composable
fun rememberGlyphBitmap(name: String): ImageBitmap? {
    val ctx = LocalContext.current
    val id = remember(name) { ctx.resources.getIdentifier("glyph_$name", "drawable", ctx.packageName) }
    return if (id == 0) null else ImageBitmap.imageResource(id)
}

private val Edge = 12.dp
private const val PLATE_ALPHA = 0.85f
private const val FADED_ALPHA = 0.75f

/**
 * Everything drawn over the world in a raid (docs/SCREENS.md 11). Sizes follow [settings]; the layout mirrors for the
 * left hand. The lower corners belong to the sticks and hold nothing. The middle of the screen stays empty.
 * [faded] dims the keys after a few idle seconds; a touch brings them back in one frame.
 */
@Composable
fun RaidHud(hud: HudState, session: RaidSession, settings: Settings, faded: Boolean, lootOpen: Boolean, onPause: () -> Unit, onChart: () -> Unit) {
    val left = settings.leftHanded
    val sc = settings.hudScale
    fun k(base: Int): Dp = HudRules.keyDp(base, sc).dp
    val keyAlpha = if (faded && !lootOpen) FADED_ALPHA else 1f
    // A key or the strip fades while a man he can see stands under it: the raid is fought through the HUD, not behind it.
    val rects = remember { mutableStateMapOf<String, Rect>() }
    val window = LocalWindowInfo.current.containerSize
    val spots = HudRules.spotsOnScreen(hud.hostiles, window.width.toFloat(), window.height.toFloat())
    val under = Under(rects, spots, with(LocalDensity.current) { UNDER_PAD.toPx() })

    BoxWithConstraints(Modifier.fillMaxSize().padding(Edge)) {
        // ── Top left: the clock; the body below it only when something is wrong ──
        // The figure sits beside the clock, not under it: stacked, it ran down over the Fire key.
        Row(Modifier.align(Alignment.TopStart), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RaidClock(hud)
                // The loot panel says the weight itself, and the trays need the room.
                if (!lootOpen && hud.heavy) HeavyTag(hud.weightKg)
            }
            if (!lootOpen && (hud.bleeding || hud.hp.any { it < 0.999f })) BodyFigure(hud)
        }

        // ── Top right: pause, chart, ammunition ──
        // The ammo plate runs to about 140 dp with a mode word, and the keys never go under 48 dp.
        val rightW = 140.dp + k(54).coerceAtLeast(48.dp) * 2 + 8.dp * 2
        Column(Modifier.align(Alignment.TopEnd).dimsUnder("top_right", under), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                AmmoPlate(hud)
                IconKey("chart", "Chart", onChart, size = k(54).coerceAtLeast(48.dp))
                IconKey("pause", "Pause", onPause, size = k(54).coerceAtLeast(48.dp))
            }
            WeaponName(hud.weaponName)
        }

        // ── Top middle: exits, then the coach and the task ticks ──
        val stripW = (maxWidth - (rightW + 12.dp) * 2).coerceIn(120.dp, 300.dp)
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = stripW).dimsUnder("strip", under), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CompassStrip(hud, stripW)
            if (!lootOpen) Coach(hud.coach)
            if (!lootOpen) for (t in hud.taskTicks) TaskTickTag(t)
        }

        // Behind the open bags only the middle is free; in the open the middle is the player, so it all sits at the foot.
        if (lootOpen) Happening(hud, Modifier.align(Alignment.Center))

        if (!lootOpen) {
            // ── The side keys, mirrored for the left hand ──
            val fireSide = if (left) Alignment.CenterEnd else Alignment.CenterStart
            val weaponSide = if (left) Alignment.CenterStart else Alignment.CenterEnd
            Column(Modifier.align(fireSide).alpha(keyAlpha).dimsUnder("fire", under), horizontalAlignment = if (left) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HoldKey("Fire", "fire", k(72), dimmed = hud.magSize <= 0) { session.input.buttonFire = it }
                HudKey(if (hud.crouch) "Stand" else "Crouch", if (hud.crouch) "stand" else "crouch", k(56), deep = hud.crouch) { session.send(Cmd.Crouch) }
            }
            Column(Modifier.align(weaponSide).alpha(keyAlpha).dimsUnder("weapon", under), horizontalAlignment = if (left) Alignment.Start else Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hud.hasModes || hud.canSwap) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hud.hasModes) {
                        val single = hud.fireMode == "SEMI"
                        HudKey(if (single) "Single" else "Auto", if (single) "mode_single" else "mode_auto", k(56)) { session.send(Cmd.Mode) }
                    }
                    if (hud.canSwap) HudKey("Swap", "swap", k(56)) { session.send(Cmd.Swap) }
                }
                // The bag has its own place: at the foot it sat beside the interact key and slid sideways whenever that came and went.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HudKey("Bag", "bag", k(56)) { session.send(Cmd.OpenInventory) }
                    HudKey("Heal", "heal", k(56), dimmed = !hud.canHeal) { session.send(Cmd.Heal) }
                    HudKey("Reload", "reload", k(56), dimmed = !hud.canReload, pulse = HudRules.lowMagazine(hud)) { session.send(Cmd.Reload) }
                }
            }

            // ── Foot, middle: what is happening, the breath line, the bag and the one thing you can do here ──
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Happening(hud)
                BreathLine(hud)
                Row(Modifier.alpha(keyAlpha).dimsUnder("interact", under), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    val key = hud.interactKey
                    val label = hud.interactLabel
                    if (key != null && label != null) InteractKey(label, k(56)) { session.send(Cmd.Interact(key)) }
                }
            }
        }
    }
}

/** Where the HUD's parts lie on the screen and where the men are, for [dimsUnder]. */
private class Under(val rects: SnapshotStateMap<String, Rect>, val spots: List<Pair<Float, Float>>, val padPx: Float)

private val UNDER_PAD = 10.dp

/** Lets the part named [key] fade to [HudRules.UNDER_ALPHA] while one of the men stands under it (or within a hand's breadth of it). */
@Composable
private fun Modifier.dimsUnder(key: String, under: Under): Modifier {
    val r = under.rects[key]
    val covered = r != null && HudRules.under(r.left, r.top, r.right, r.bottom, under.padPx, under.spots)
    val a by animateFloatAsState(if (covered) HudRules.UNDER_ALPHA else 1f, tween(UNDER_FADE_MS), label = "under")
    return onGloballyPositioned { under.rects[key] = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat())) }.alpha(a)
}

private const val UNDER_FADE_MS = 150

/** What is happening, and what just happened. One message only beside a progress plate: more would reach up to the player. */
@Composable
private fun Happening(hud: HudState, modifier: Modifier = Modifier) {
    val progress = HudRules.progress(hud).firstOrNull()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        ThreeMinutes(hud)
        for (msg in hud.messages.takeLast(if (progress == null) 2 else 1)) Plate(Modifier.alpha(PLATE_ALPHA), fixings = false, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 3.dp)) { Text(msg, style = Type.Body, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        progress?.let { (words, frac) -> ProgressPlate(words, frac) }
    }
}

// ── Plates ─────────────────────────────────────────────────────────────────

/** The clock: the tide rises in the plate as the raid runs out. The last three minutes show the clock glyph. */
@Composable
fun RaidClock(hud: HudState) {
    val gone = (1f - hud.timeLeft / hud.timeTotal.toFloat()).coerceIn(0f, 1f)
    val last = HudRules.lastMinutes(hud)
    val words = HudRules.clock(hud.timeLeft)
    Plate(Modifier.size(96.dp, 40.dp).alpha(PLATE_ALPHA), fixings = false, contentPadding = PaddingValues(0.dp)) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                val h = size.height * gone
                clipPathRounded {
                    drawRect(Ink.Tide.copy(alpha = 0.5f), Offset(0f, size.height - h), Size(size.width, h))
                    if (gone > 0f && gone < 1f) drawLine(Ink.Chalk, Offset(0f, size.height - h), Offset(size.width, size.height - h), 2.dp.toPx())
                }
            }.semantics { contentDescription = "${hud.timeLeft / 60} minutes ${hud.timeLeft % 60} seconds of the tide left" },
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (last) Glyph("clock", size = 18.dp)
                Text(words, style = Type.Title.copy(fontFeatureSettings = "tnum"), maxLines = 1)
            }
        }
    }
}

private inline fun DrawScope.clipPathRounded(block: DrawScope.() -> Unit) {
    val p = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(3.dp.toPx()))) }
    drawContext.canvas.save(); drawContext.canvas.clipPath(p)
    block()
    drawContext.canvas.restore()
}

/** "3 min", said once when the last three minutes begin. */
@Composable
private fun ThreeMinutes(hud: HudState) {
    var said by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    val last = HudRules.lastMinutes(hud)
    LaunchedEffect(last) { if (last && !said) { said = true; shown = true; delay(3000); shown = false } }
    if (shown) Plate(Modifier.alpha(PLATE_ALPHA), fixings = false, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Glyph("clock", size = 18.dp); Text("3 min", style = Type.Title) }
    }
}

@Composable
private fun HeavyTag(kg: Float) {
    Plate(Modifier.alpha(PLATE_ALPHA).semantics { contentDescription = "Heavy, ${kg.roundToInt()} kilograms: slower" }, fixings = false, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Glyph("weight", size = 16.dp)
            Text("Heavy, ${kg.roundToInt()} kg", style = Type.Small, maxLines = 1)
        }
    }
}

/** A thin tide line, only while stamina is in use or filling again. When it is gone, the word says so: colour is never the only sign. */
@Composable
private fun BreathLine(hud: HudState) {
    val shown = HudRules.staminaShown(hud)
    val reduce = rememberReduceMotion()
    val a = remember { Animatable(0f) }
    LaunchedEffect(shown) { a.animateTo(if (shown) 1f else 0f, tween(if (reduce) 0 else if (shown) 120 else 700)) }
    if (a.value <= 0.01f) return
    Column(Modifier.alpha(a.value), horizontalAlignment = Alignment.CenterHorizontally) {
        if (hud.breathless) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Glyph("warning", size = 14.dp)
            Text("Out of breath", style = Type.Small)
        }
        Canvas(Modifier.size(160.dp, 6.dp).semantics { contentDescription = "Stamina ${(hud.stamina * 100).roundToInt()} percent" }) {
            val r = CornerRadius(1.5.dp.toPx())
            drawRoundRect(Ink.Soot.copy(alpha = 0.8f), cornerRadius = r)
            val w = size.width * hud.stamina.coerceIn(0f, 1f)
            if (w > 0f) {
                drawRoundRect(Ink.Tide, size = Size(w, size.height), cornerRadius = r)
                drawLine(Ink.Chalk, Offset(w, 0f), Offset(w, size.height), 2.dp.toPx())
            }
            drawRoundRect(Ink.Pewter.copy(alpha = 0.7f), cornerRadius = r, style = Stroke(1.dp.toPx()))
        }
    }
}

@Composable
private fun ProgressPlate(label: String, frac: Float) {
    Plate(Modifier.width(220.dp).alpha(PLATE_ALPHA), fixings = false, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TideGauge(frac, Modifier.fillMaxWidth().height(10.dp), still = true)
        }
    }
}

@Composable
internal fun coachLine(line: String?): String? {
    var gone by remember(line) { mutableStateOf(false) }
    LaunchedEffect(line) { if (line != null) { delay(HudRules.COACH_MS); gone = true } }
    return line.takeIf { !gone }
}

@Composable
private fun Coach(line: String?) {
    val line = coachLine(line)
    if (line != null) Plate(Modifier.alpha(PLATE_ALPHA), fixings = false, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
        Text(line, style = Type.Body, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A task line that moved: paper, so it reads as something written down. */
@Composable
private fun TaskTickTag(t: TaskTick) {
    Plate(Modifier.alpha(PLATE_ALPHA).semantics { contentDescription = (if (t.done) "Done: " else "Task: ") + t.text() }, texture = Tex.Paper, fixings = false, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Glyph(if (t.done) "done" else "task", size = 16.dp, tint = Ink.Soot)
            Text(t.text(), style = Type.Label.copy(color = Ink.Soot), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The weapon: rounds in the magazine you can count, the numbers, the mode. Its name shows for three seconds after a swap. */
@Composable
private fun AmmoPlate(hud: HudState) {
    val (pips, filled) = HudRules.pips(hud.mag, hud.magSize)
    val mode = when (hud.fireMode) { "AUTO" -> "Auto"; "SEMI" -> "Single"; else -> "" }
    Plate(
        Modifier.defaultMinSize(minWidth = 112.dp, minHeight = 48.dp).alpha(PLATE_ALPHA)
            .semantics { contentDescription = "${hud.weaponName}: ${hud.mag} in the magazine, ${hud.reserve} spare" },
        fixings = false, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Column(horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hud.magSize == 0) Text("—", style = Type.Title) else {
                    Text("${hud.mag}", style = Type.Title.copy(color = if (hud.mag == 0) Ink.OxideLight else Ink.Chalk, fontFeatureSettings = "tnum"))
                    Text("/ ${hud.reserve}", style = Type.Body.copy(color = Ink.PewterLight))
                }
                if (mode.isNotEmpty()) Text(mode, style = Type.Tag.copy(color = Ink.PewterLight), modifier = Modifier.padding(start = 6.dp, bottom = 2.dp))
            }
            if (pips > 0) Canvas(Modifier.height(8.dp).width((pips * 4).dp)) {
                val step = size.width / pips
                for (i in 0 until pips) {
                    val on = i < filled
                    val x = i * step + step / 2f
                    drawLine(if (on) Ink.Chalk else Ink.Pewter.copy(alpha = 0.5f), Offset(x, if (on) 0f else size.height * 0.4f), Offset(x, size.height), 2.dp.toPx())
                }
            }
        }
    }
}

@Composable
private fun WeaponName(name: String) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(name) { shown = true; delay(HudRules.WEAPON_NAME_MS); shown = false }
    if (shown && name.isNotEmpty()) Plate(Modifier.alpha(PLATE_ALPHA), fixings = false, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) { Text(name, style = Type.Small, maxLines = 1) }
}

// ── The exit strip ─────────────────────────────────────────────────────────

/**
 * Exits as marks on a bearing strip centred on where you face. Open: the exit glyph in Signal. Closed: the shut glyph in
 * Pewter. Name and distance for the nearest one only, under the strip.
 */
@Composable
private fun CompassStrip(hud: HudState, width: Dp) {
    val measurer = rememberTextMeasurer()
    val small = Type.Small
    val exit = rememberGlyphBitmap("exit")
    val shut = rememberGlyphBitmap("shut")
    val nearest = HudRules.nearestExit(hud.exits)
    // The same marks the strip draws: the name stands under its own mark, with an arrow when that mark is at the edge, behind you.
    val px = with(LocalDensity.current) { width.toPx() }
    val labelMark = nearest?.let { n ->
        val half = px / 2f
        HudRules.stripMarks(hud.exits, hud.aim, HALF_VIEW, half, half - with(LocalDensity.current) { 16.dp.toPx() }, px, with(LocalDensity.current) { 22.dp.toPx() }, with(LocalDensity.current) { 1.dp.toPx() })
            .firstOrNull { it.exit === n }
    }
    Box(Modifier.width(width)) {
        Plate(Modifier.size(width, 40.dp).alpha(PLATE_ALPHA).semantics { contentDescription = nearest?.let { "Nearest exit: " + HudRules.exitLine(it) } ?: "No exits" }, fixings = false, deep = true, contentPadding = PaddingValues(0.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val half = HALF_VIEW
                val cx = size.width / 2f
                val span = size.width / 2f - 16.dp.toPx()
                fun xOf(d: Float) = cx + (d / half) * span
                for (deg in 0 until 360 step 15) {
                    val d = HudRules.delta(Math.toRadians(deg.toDouble()).toFloat(), hud.aim)
                    if (abs(d) > half) continue
                    val len = if (deg % 90 == 0) 8.dp.toPx() else if (deg % 45 == 0) 5.dp.toPx() else 3.dp.toPx()
                    drawLine(Ink.Pewter, Offset(xOf(d), size.height - 2.dp.toPx()), Offset(xOf(d), size.height - 2.dp.toPx() - len), 1.dp.toPx())
                }
                val g = 22.dp.toPx()
                val marks = HudRules.stripMarks(hud.exits, hud.aim, half, cx, span, size.width, g, 1.dp.toPx())
                // east is 0 on the map, south 90 (y runs down)
                for ((deg, name) in listOf(0 to "E", 90 to "S", 180 to "W", 270 to "N")) {
                    val d = HudRules.delta(Math.toRadians(deg.toDouble()).toFloat(), hud.aim)
                    if (abs(d) > half || marks.any { abs(it.x - xOf(d)) < g }) continue
                    val t = measurer.measure(name, small)
                    drawText(t, topLeft = Offset(xOf(d) - t.size.width / 2f, size.height - 12.dp.toPx() - t.size.height))
                }
                drawLine(Ink.Chalk, Offset(cx, size.height), Offset(cx, size.height - 6.dp.toPx()), 2.dp.toPx())
                for (m in marks) {
                    val e = m.exit
                    val x = m.x
                    val bmp = if (e.open) exit else shut
                    val tint = if (e.open) Ink.Signal else Ink.Pewter
                    if (bmp != null) drawImage(bmp, dstOffset = IntOffset((x - g / 2).roundToInt(), (4.dp.toPx()).roundToInt()), dstSize = IntSize(g.roundToInt(), g.roundToInt()), alpha = if (m.atEdge) 0.6f else 1f, colorFilter = ColorFilter.tint(tint))
                    if (e === nearest && !m.atEdge) drawLine(tint, Offset(x - g / 2, 4.dp.toPx() + g + 1.dp.toPx()), Offset(x + g / 2, 4.dp.toPx() + g + 1.dp.toPx()), 1.5.dp.toPx())
                }
            }
        }
        if (nearest != null) {
            val x = labelMark?.x ?: (px / 2f)
            val arrow = when { labelMark?.atEdge != true -> ""; x < px / 2f -> "\u2190 "; else -> " \u2192" }
            Box(
                Modifier.padding(top = 43.dp).layout { m, c ->
                    val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
                    val left = (x - p.width / 2f).coerceIn(0f, (c.maxWidth - p.width).coerceAtLeast(0).toFloat())
                    layout(c.maxWidth, p.height) { p.placeRelative(left.roundToInt(), 0) }
                },
            ) {
                Plate(Modifier.alpha(PLATE_ALPHA), fixings = false, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                    val line = HudRules.exitLine(nearest)
                    Text(if (arrow.endsWith(" ")) arrow + line else line + arrow, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private const val HALF_VIEW = 1.3f // about 75 degrees either side of where you face

// ── The body ───────────────────────────────────────────────────────────────

/** One body figure, 44 by 88. A hurt part fills from the foot and is hatched when badly hurt, crossed when gone: not colour alone. */
@Composable
private fun BodyFigure(hud: HudState) {
    Plate(Modifier.alpha(PLATE_ALPHA), fixings = false, contentPadding = PaddingValues(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(
                Modifier.size(44.dp, 88.dp).semantics {
                    contentDescription = "Body: " + Part.values().filter { hud.hp[it.ordinal] < 0.999f }.joinToString { it.label + " " + (hud.hp[it.ordinal] * 100).roundToInt() + "%" }
                },
            ) { drawBody(hud.hp, null) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hud.bleeding) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Glyph("bleed", size = 16.dp, tint = Ink.Arterial); Text("Bleeding", style = Type.Small)
                }
                hud.brokenLimb?.let { limb ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Glyph("fracture", size = 16.dp); Text("$limb broken", style = Type.Small)
                    }
                }
            }
        }
    }
}

/**
 * Draws the body figure into a 44 by 88 box: one standing silhouette cut into the seven parts, so it reads as a person and not
 * as blocks. [marked] is filled and ringed with a bullet mark (the result screen uses it for the hit).
 */
fun DrawScope.drawBody(hp: List<Float>, marked: Part?) {
    val u = size.width / 44f
    fun part(p: Part, path: Path) {
        val f = hp[p.ordinal].coerceIn(0f, 1f)
        val tl = path.getBounds().topLeft; val sz = path.getBounds().size
        drawPath(path, Ink.Soot)
        // The hit part is filled, not only ringed: it must read at a glance and without the colour.
        if (p == marked) drawPath(path, Ink.Arterial)
        if (f < 0.999f) {
            val dmg = 1f - f
            drawContext.canvas.save()
            drawContext.canvas.clipPath(path)
            drawRect(Ink.Arterial, Offset(tl.x, tl.y + sz.height * (1f - dmg)), Size(sz.width, sz.height * dmg))
            if (f < 0.4f) {
                var hx = -sz.height
                while (hx < sz.width) { drawLine(Color.Black.copy(alpha = 0.6f), Offset(tl.x + hx, tl.y + sz.height), Offset(tl.x + hx + sz.height, tl.y), 1f * u); hx += 4f * u }
            }
            drawContext.canvas.restore()
        }
        drawPath(path, if (f <= 0f) Ink.Pewter else Ink.Chalk, style = Stroke(if (f < 0.999f) 1.5f * u else 1f * u))
        if (f <= 0f) {
            drawLine(Ink.Pewter, tl, tl + Offset(sz.width, sz.height), 1.5f * u)
            drawLine(Ink.Pewter, Offset(tl.x + sz.width, tl.y), Offset(tl.x, tl.y + sz.height), 1.5f * u)
        }
        if (p == marked) {
            val c = Offset(tl.x + sz.width / 2f, tl.y + sz.height / 2f)
            drawCircle(Ink.Chalk, 6f * u, c, style = Stroke(1.5f * u))
            drawLine(Ink.Chalk, c - Offset(9f * u, 0f), c + Offset(9f * u, 0f), 1.5f * u)
            drawLine(Ink.Chalk, c - Offset(0f, 9f * u), c + Offset(0f, 9f * u), 1.5f * u)
        }
    }
    // Drawn in 44 by 88 units, the left side of the person; the right side is the same mirrored about x = 22.
    fun shape(mirror: Boolean, build: Path.(Float) -> Unit): Path {
        val m = if (mirror) -1f else 1f
        val path = Path().apply { build(m) }
        val matrix = androidx.compose.ui.graphics.Matrix().apply { scale(u, u) }
        path.transform(matrix)
        return path
    }
    fun Path.pt(m: Float, x: Float, y: Float, first: Boolean = false) {
        val px = if (m < 0f) 44f - x else x
        if (first) moveTo(px, y) else lineTo(px, y)
    }
    fun Path.curve(m: Float, cx: Float, cy: Float, x: Float, y: Float) {
        quadraticBezierTo(if (m < 0f) 44f - cx else cx, cy, if (m < 0f) 44f - x else x, y)
    }
    part(Part.HEAD, Path().apply { addOval(Rect(Offset(15.5f * u, 0.5f * u), Size(13f * u, 14f * u))) })
    part(Part.THORAX, shape(false) { m ->
        pt(m, 14f, 16.5f, true); pt(m, 30f, 16.5f); curve(m, 33.5f, 16.5f, 33.5f, 20f); pt(m, 32f, 40f); pt(m, 12f, 40f); pt(m, 10.5f, 20f); curve(m, 10.5f, 16.5f, 14f, 16.5f); close()
    })
    part(Part.STOMACH, shape(false) { m ->
        pt(m, 12.5f, 41.5f, true); pt(m, 31.5f, 41.5f); pt(m, 31f, 53f); curve(m, 22f, 58f, 13f, 53f); close()
    })
    for (arm in listOf(Part.LARM to false, Part.RARM to true)) part(arm.first, shape(arm.second) { m ->
        pt(m, 9.5f, 17.5f, true); curve(m, 5.5f, 17.5f, 4.5f, 22f); pt(m, 2.5f, 46f); curve(m, 2.2f, 50f, 5.5f, 50f); curve(m, 8.8f, 50f, 8.8f, 46.5f); pt(m, 10.2f, 25f); close()
    })
    for (leg in listOf(Part.LLEG to false, Part.RLEG to true)) part(leg.first, shape(leg.second) { m ->
        pt(m, 13f, 55f, true); pt(m, 21.3f, 55f); pt(m, 20.8f, 81f); curve(m, 21.3f, 87.5f, 17f, 87.5f); pt(m, 14.5f, 87.5f); curve(m, 11.5f, 87.5f, 12.2f, 81f); close()
    })
}

// ── Keys ───────────────────────────────────────────────────────────────────

/**
 * An enamel key with a stencil glyph over its word. Answers on touch-down: 2 dp press, a tick on the hand, no waiting for
 * the finger to lift. [dimmed] keys still work and still say why in a note: they are dim, never moved.
 */
@Composable
private fun HudKey(label: String, glyph: String, size: Dp, deep: Boolean = false, dimmed: Boolean = false, pulse: Boolean = false, onTap: () -> Unit) {
    val cb by rememberUpdatedState(onTap)
    val fb = LocalFeedback.current
    var down by remember { mutableStateOf(false) }
    val reduce = rememberReduceMotion()
    val beat = remember { Animatable(1f) }
    LaunchedEffect(pulse) { if (pulse && !reduce) { beat.animateTo(1.14f, tween(160)); beat.animateTo(1f, tween(260)) } }
    Plate(
        Modifier.defaultMinSize(minWidth = size, minHeight = size).graphicsLayer { scaleX = beat.value; scaleY = beat.value }
            .offset(y = if (down) 2.dp else 0.dp).alpha(PLATE_ALPHA)
            .semantics { role = Role.Button; contentDescription = label; onClick { cb(); true } }
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); down = true; fb.tick(); cb(); waitForUpOrCancellation(); down = false } },
        deep = deep, fixings = false, pressed = down, contentPadding = PaddingValues(2.dp),
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            // A key that cannot be used now keeps its strength: the glyph and the word go Pewter instead.
            Glyph(glyph, size = 24.dp, tint = if (dimmed) Ink.Pewter else Ink.Chalk)
            Text(label, style = if (dimmed) Type.Tag.copy(color = Ink.PewterLight) else Type.Tag, maxLines = 1, softWrap = false)
        }
    }
}

/** Fire: held, Oxide, because it is the one key that hurts. */
@Composable
private fun HoldKey(label: String, glyph: String, size: Dp, dimmed: Boolean = false, onChange: (Boolean) -> Unit) {
    val fb = LocalFeedback.current
    val change by rememberUpdatedState(onChange)
    var down by remember { mutableStateOf(false) }
    Plate(
        Modifier.defaultMinSize(minWidth = size, minHeight = size).offset(y = if (down) 2.dp else 0.dp).alpha(if (dimmed) PLATE_ALPHA * 0.5f else PLATE_ALPHA)
            .semantics { role = Role.Button; contentDescription = "$label, hold" }
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); down = true; fb.tick(); change(true); waitForUpOrCancellation(); down = false; change(false) } },
        texture = Tex.Oxide, fixings = false, pressed = down, contentPadding = PaddingValues(2.dp),
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Glyph(glyph, size = 28.dp)
            Text(label, style = Type.Title, maxLines = 1)
        }
    }
}

/** "Search crate", "Leave by the Toll Arch": 128 wide, names the thing, glyph picked from the first word. */
@Composable
private fun InteractKey(label: String, height: Dp, onTap: () -> Unit) {
    val cb by rememberUpdatedState(onTap)
    val fb = LocalFeedback.current
    var down by remember { mutableStateOf(false) }
    val glyph = interactGlyph(label)
    Plate(
        Modifier.widthIn(min = 128.dp, max = 190.dp).defaultMinSize(minHeight = height).offset(y = if (down) 2.dp else 0.dp).alpha(PLATE_ALPHA)
            .semantics { role = Role.Button; contentDescription = label; onClick { cb(); true } }
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); down = true; fb.tick(); cb(); waitForUpOrCancellation(); down = false } },
        fixings = false, pressed = down, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Glyph(glyph, size = 24.dp)
            Text(label, style = Type.Label, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal fun interactGlyph(label: String): String {
    val w = label.substringBefore(' ').lowercase()
    return when {
        // A door is a door whether it is being opened or closed; the crate lid is for the things that open to be searched.
        label.contains("door", ignoreCase = true) -> "door"
        w.startsWith("search") || w.startsWith("open") || w.startsWith("loot") -> "open"
        w.startsWith("leave") || w.startsWith("extract") -> "exit"
        w.startsWith("pay") -> "marks"
        w.startsWith("turn") -> "wheel"
        w.startsWith("take") || w.startsWith("pick") -> "take"
        w.startsWith("close") -> "door"
        else -> "use"
    }
}

// ── Sticks ─────────────────────────────────────────────────────────────────

/**
 * Floating stick: the base appears where the finger lands. Reports x,y in -1..1. With [fire], pushing past 75% of the
 * radius also reports firing. Drawn as rings so the scene shows through, and only while touched.
 */
@Composable
fun Stick(modifier: Modifier, fire: Boolean, onMove: (Float, Float, Boolean) -> Unit) {
    var base by remember { mutableStateOf<Offset?>(null) }
    var knob by remember { mutableStateOf(Offset.Zero) }
    val radiusDp = 60f
    Box(
        modifier.pointerInput(Unit) {
            val radius = radiusDp * density
            awaitEachGesture {
                val down = awaitFirstDown()
                base = down.position; knob = down.position
                onMove(0f, 0f, false)
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    val b = base ?: break
                    var d = ch.position - b
                    val len = kotlin.math.hypot(d.x, d.y)
                    if (len > radius) d = d * (radius / len)
                    knob = b + d
                    val nx = d.x / radius; val ny = d.y / radius
                    val mag = kotlin.math.hypot(nx, ny)
                    onMove(if (mag < 0.12f) 0f else nx, if (mag < 0.12f) 0f else ny, fire && mag > 0.75f)
                    ch.consume()
                }
                base = null
                onMove(0f, 0f, false)
            }
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val b = base ?: return@Canvas
            val r = radiusDp * density
            drawCircle(Ink.Soot.copy(alpha = 0.35f), r, b)
            drawCircle(Ink.Chalk.copy(alpha = 0.55f), r, b, style = Stroke(2f * density))
            if (fire) drawCircle(Ink.Chalk.copy(alpha = 0.35f), r * 0.75f, b, style = Stroke(1f * density, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f * density, 5f * density))))
            drawCircle(Ink.Soot.copy(alpha = 0.7f), r * 0.4f, knob)
            drawCircle(Ink.Chalk.copy(alpha = 0.85f), r * 0.4f, knob, style = Stroke(2f * density))
        }
    }
}
