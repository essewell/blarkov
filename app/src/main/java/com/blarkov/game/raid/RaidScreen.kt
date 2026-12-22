package com.blarkov.game.raid

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.blarkov.game.core.Part
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.LocalFeedback
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.ProvideFeedback
import com.blarkov.game.ui.theme.TideGauge
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.rememberReduceMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

private val HudPad = PaddingValues(horizontal = 8.dp, vertical = 5.dp)

/**
 * The in-raid screen: game view plus touch controls and HUD. Every target is at least 48 dp; the bottom corners, where
 * the thumbs rest on the floating sticks, hold nothing at all.
 */
@Composable
fun RaidScreen(session: RaidSession) {
    val hud by session.hud.collectAsState()
    val loot by session.loot.collectAsState()
    val reduce = rememberReduceMotion()

    ProvideFeedback {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(factory = { ctx -> RaidView(ctx, session) }, modifier = Modifier.fillMaxSize())

            // Sticks first, so buttons sit on top and take their own touches.
            Joystick(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(0.45f), fire = false) { x, y, _ ->
                session.input.moveX = x; session.input.moveY = y
            }
            Joystick(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.45f), fire = true) { x, y, firing ->
                session.input.aimX = x; session.input.aimY = y; session.input.stickFire = firing
            }

            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp)) {
                // ── Top left: the body, only when something is wrong ──
                val hurt = hud.bleeding || hud.hp.any { it < 0.999f }
                AnimatedVisibility(
                    hurt, Modifier.align(Alignment.TopStart),
                    enter = if (reduce) fadeIn(tween(0)) else fadeIn(tween(200, easing = FastOutSlowInEasing)),
                    exit = if (reduce) fadeOut(tween(0)) else fadeOut(tween(200)),
                ) { BodyFigure(hud) }

                // ── Top centre: clock with the tide, exits as a compass ──
                Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TimePlate(hud)
                    CompassStrip(hud)
                    for (msg in hud.messages) Plate(fixings = false, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp)) { Text(msg, style = Type.Body) }
                }

                // ── Top right: the weapon as a plate ──
                AmmoPlate(hud, Modifier.align(Alignment.TopEnd))

                // ── Extract, reload and heal share the tide line ──
                Column(Modifier.align(Alignment.Center).padding(top = 96.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    hud.extractName?.let { ProgressPlate("Extracting at $it", hud.extractFrac, Ink.Signal) }
                    if (hud.reloadFrac > 0f) ProgressPlate("Reloading", hud.reloadFrac, Ink.Chalk)
                    if (hud.healFrac > 0f) ProgressPlate("Healing", hud.healFrac, Ink.Chalk)
                }

                // ── Left of centre: fire and crouch ──
                Column(Modifier.align(Alignment.CenterStart).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HoldKey("Fire", 72) { session.input.buttonFire = it }
                    Key(if (hud.crouch) "Stand" else "Crouch", 56, active = hud.crouch) { session.send(Cmd.Crouch) }
                }

                // ── Right of centre: the weapon keys, above the aiming thumb ──
                Column(Modifier.align(Alignment.CenterEnd).padding(top = 8.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Key("Mode", 56) { session.send(Cmd.Mode) }
                        Key("Swap", 56) { session.send(Cmd.Swap) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Key("Heal", 56) { session.send(Cmd.Heal) }
                        Key("Reload", 56) { session.send(Cmd.Reload) }
                    }
                }

                // ── Bottom centre: bag and the one thing you can do here ──
                Row(Modifier.align(Alignment.BottomCenter), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    Key("Bag", 56) { session.send(Cmd.OpenInventory) }
                    val key = hud.interactKey
                    if (key != null) hud.interactLabel?.let { label -> Key(label, 56, wide = true) { session.send(Cmd.Interact(key)) } }
                }
            }

            loot?.let { LootPanel(it, session) }
        }
    }
}

@Composable
private fun TimePlate(hud: HudState) {
    val m = hud.timeLeft / 60; val s = hud.timeLeft % 60
    val gone = 1f - hud.timeLeft / hud.timeTotal.toFloat()
    Plate(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), fixings = false) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TideGauge(gone, Modifier.size(14.dp, 40.dp), vertical = true, still = true)
            Column {
                Text("%02d:%02d".format(m, s), style = Type.Number, modifier = Modifier.semantics { contentDescription = "$m minutes $s seconds of the tide left" })
                Text(hud.area, style = Type.Small, maxLines = 1)
            }
        }
    }
}

/** Exits as marks on a bearing strip centred on where you face. Open: solid diamond. Closed: hollow diamond with a bar. */
@Composable
private fun CompassStrip(hud: HudState) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val small = Type.Small
    Plate(Modifier.width(300.dp).height(40.dp), fixings = false, deep = true, contentPadding = PaddingValues(0.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val half = (PI / 2.4).toFloat() // visible half-width in radians, about 75 degrees
            val cx = size.width / 2f
            fun xOf(bearing: Float): Float {
                var d = bearing - hud.aim
                while (d > PI) d -= 2 * PI.toFloat(); while (d < -PI) d += 2 * PI.toFloat()
                return cx + (d / half) * (size.width / 2f - 14.dp.toPx())
            }
            // ticks every 15 degrees, longer every 45
            for (deg in 0 until 360 step 15) {
                val b = Math.toRadians(deg.toDouble()).toFloat()
                var d = b - hud.aim
                while (d > PI) d -= 2 * PI.toFloat(); while (d < -PI) d += 2 * PI.toFloat()
                if (abs(d) > half) continue
                val x = xOf(b)
                val len = if (deg % 90 == 0) 9.dp.toPx() else if (deg % 45 == 0) 6.dp.toPx() else 3.dp.toPx()
                drawLine(Ink.Pewter, Offset(x, size.height - 3.dp.toPx()), Offset(x, size.height - 3.dp.toPx() - len), 1.dp.toPx())
            }
            for ((deg, name) in listOf(0 to "E", 90 to "S", 180 to "W", 270 to "N")) {
                val b = Math.toRadians(deg.toDouble()).toFloat()
                var d = b - hud.aim
                while (d > PI) d -= 2 * PI.toFloat(); while (d < -PI) d += 2 * PI.toFloat()
                if (abs(d) > half) continue
                val t = measurer.measure(name, small)
                drawText(t, topLeft = Offset(xOf(b) - t.size.width / 2f, size.height - 3.dp.toPx() - 11.dp.toPx() - t.size.height))
            }
            // your own heading
            drawLine(Ink.Chalk, Offset(cx, size.height), Offset(cx, size.height - 7.dp.toPx()), 2.dp.toPx())
            for (e in hud.exits) {
                var d = e.bearing - hud.aim
                while (d > PI) d -= 2 * PI.toFloat(); while (d < -PI) d += 2 * PI.toFloat()
                val off = abs(d) > half
                val x = if (off) (if (d > 0) size.width - 8.dp.toPx() else 8.dp.toPx()) else xOf(e.bearing)
                val y = 11.dp.toPx(); val r = 6.dp.toPx()
                val p = Path().apply { moveTo(x, y - r); lineTo(x + r, y); lineTo(x, y + r); lineTo(x - r, y); close() }
                if (!off) {
                    val t = measurer.measure("${e.tiles.roundToInt()}", small)
                    drawText(t, topLeft = Offset(x + r + 2.dp.toPx(), y - t.size.height / 2f))
                }
                if (e.open) drawPath(p, if (off) Ink.Pewter else Ink.Signal) else {
                    drawPath(p, Ink.Pewter, style = Stroke(1.5.dp.toPx()))
                    drawLine(Ink.Pewter, Offset(x - r, y), Offset(x + r, y), 1.5.dp.toPx())
                }
            }
        }
    }
}

@Composable
private fun ProgressPlate(label: String, frac: Float, ink: Color) {
    Plate(Modifier.width(220.dp), fixings = false, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = Type.Label.copy(color = ink))
            TideGauge(frac, Modifier.fillMaxWidth().height(12.dp), still = true)
        }
    }
}

/** One body figure. Each part shows how hurt it is by fill level and by pattern: hatched when badly hurt, crossed when gone. */
@Composable
private fun BodyFigure(hud: HudState) {
    Plate(fixings = false, contentPadding = PaddingValues(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(44.dp, 88.dp).semantics { contentDescription = "Body: " + Part.values().filter { hud.hp[it.ordinal] < 0.999f }.joinToString { it.label + " " + (hud.hp[it.ordinal] * 100).roundToInt() + "%" } }) {
                val u = size.width / 44f
                fun part(p: Part, x: Float, y: Float, w: Float, h: Float, round: Boolean = false) {
                    val f = hud.hp[p.ordinal].coerceIn(0f, 1f)
                    val tl = Offset(x * u, y * u); val sz = Size(w * u, h * u)
                    val path = Path().apply {
                        if (round) addOval(androidx.compose.ui.geometry.Rect(tl, sz)) else addRoundRect(androidx.compose.ui.geometry.RoundRect(androidx.compose.ui.geometry.Rect(tl, sz), androidx.compose.ui.geometry.CornerRadius(2f * u)))
                    }
                    drawPath(path, Ink.Soot)
                    // damage fills from the bottom: more red, more of the part
                    if (f < 0.999f) {
                        val dmg = 1f - f
                        drawContext.canvas.save()
                        drawContext.canvas.clipPath(path)
                        drawRect(Ink.Arterial, Offset(tl.x, tl.y + sz.height * (1f - dmg)), Size(sz.width, sz.height * dmg))
                        if (f < 0.4f) hatch(tl, sz, u)
                        drawContext.canvas.restore()
                    }
                    drawPath(path, if (f <= 0f) Ink.Pewter else Ink.Chalk, style = Stroke(if (f < 0.999f) 1.5f * u else 1f * u))
                    if (f <= 0f) {
                        drawLine(Ink.Pewter, tl, tl + Offset(sz.width, sz.height), 1.5f * u)
                        drawLine(Ink.Pewter, Offset(tl.x + sz.width, tl.y), Offset(tl.x, tl.y + sz.height), 1.5f * u)
                    }
                }
                part(Part.HEAD, 15f, 0f, 14f, 14f, round = true)
                part(Part.THORAX, 12f, 16f, 20f, 24f)
                part(Part.STOMACH, 13f, 41f, 18f, 14f)
                part(Part.LARM, 2f, 16f, 8f, 34f)
                part(Part.RARM, 34f, 16f, 8f, 34f)
                part(Part.LLEG, 12f, 57f, 9f, 30f)
                part(Part.RLEG, 23f, 57f, 9f, 30f)
            }
            if (hud.bleeding) Column {
                Canvas(Modifier.size(14.dp, 18.dp)) {
                    val p = Path().apply {
                        moveTo(size.width / 2, 0f)
                        cubicTo(size.width, size.height * 0.55f, size.width * 0.9f, size.height, size.width / 2, size.height)
                        cubicTo(size.width * 0.1f, size.height, 0f, size.height * 0.55f, size.width / 2, 0f)
                    }
                    drawPath(p, Ink.Arterial)
                    drawPath(p, Ink.Chalk, style = Stroke(1.dp.toPx()))
                }
                Text("Bleeding", style = Type.Small.copy(color = Ink.Chalk))
            }
        }
    }
}

private fun DrawScope.hatch(tl: Offset, sz: Size, u: Float) {
    var x = -sz.height
    while (x < sz.width) { drawLine(Color.Black.copy(alpha = 0.6f), Offset(tl.x + x, tl.y + sz.height), Offset(tl.x + x + sz.height, tl.y), 1f * u); x += 4f * u }
}

/** Weapon, magazine and reserve, as a plate. Numbers in Extra Condensed with tabular figures. */
@Composable
private fun AmmoPlate(hud: HudState, modifier: Modifier) {
    Plate(modifier, fixings = false, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)) {
        Column(horizontalAlignment = Alignment.End) {
            Text(hud.weaponName, style = Type.Small.copy(color = Ink.Chalk))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${hud.mag}", style = Type.Number.copy(color = if (hud.mag == 0 && hud.magSize > 0) Ink.Oxide else Ink.Chalk), modifier = Modifier.semantics { contentDescription = "${hud.mag} in the magazine" })
                Text(" / ${hud.reserve}", style = Type.Title.copy(color = Ink.Pewter), modifier = Modifier.padding(bottom = 2.dp))
            }
            val mode = when (hud.fireMode) { "AUTO" -> "Auto"; "SEMI" -> "Single"; else -> hud.fireMode }
            if (hud.ammoName.isNotEmpty() || mode.isNotEmpty()) Text(listOf(hud.ammoName, mode).filter { it.isNotEmpty() }.joinToString("  "), style = Type.Small)
        }
    }
}

/** An enamel key. Answers on touch-down: 2 dp press, a tick on the hand, no waiting for the finger to lift. */
@Composable
private fun Key(label: String, sizeDp: Int, wide: Boolean = false, active: Boolean = false, onTap: () -> Unit) {
    val cb by rememberUpdatedState(onTap)
    val fb = LocalFeedback.current
    var down by remember { mutableStateOf(false) }
    Plate(
        Modifier.defaultMinSize(minWidth = sizeDp.dp, minHeight = sizeDp.dp)
            .padding(top = if (down) 2.dp else 0.dp)
            .semantics { role = Role.Button; contentDescription = label; onClick { cb(); true } }
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); down = true; fb.tick(); cb(); waitForUpOrCancellation(); down = false } },
        deep = active, fixings = false, pressed = down, contentPadding = PaddingValues(horizontal = if (wide) 14.dp else 6.dp, vertical = 4.dp),
    ) {
        Text(label, style = Type.Label.copy(color = if (active) Ink.Signal else Ink.Chalk), textAlign = TextAlign.Center, softWrap = false, modifier = Modifier.align(Alignment.Center))
    }
}

@Composable
private fun HoldKey(label: String, sizeDp: Int, onChange: (Boolean) -> Unit) {
    val fb = LocalFeedback.current
    var down by remember { mutableStateOf(false) }
    Plate(
        Modifier.defaultMinSize(minWidth = sizeDp.dp, minHeight = sizeDp.dp).padding(top = if (down) 2.dp else 0.dp)
            .semantics { role = Role.Button; contentDescription = "$label, hold" }
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); down = true; fb.tick(); onChange(true); waitForUpOrCancellation(); down = false; onChange(false) } },
        texture = com.blarkov.game.ui.theme.Tex.Oxide, fixings = false, pressed = down, contentPadding = PaddingValues(2.dp),
    ) { Text(label, style = Type.Title, modifier = Modifier.align(Alignment.Center)) }
}

/**
 * Floating joystick: the base appears where the finger lands. Reports x,y in -1..1. With [fire], pushing past 75% of
 * the radius also reports firing. Drawn as rings so the scene shows through.
 */
@Composable
private fun Joystick(modifier: Modifier, fire: Boolean, onMove: (Float, Float, Boolean) -> Unit) {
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
                    val len = hypot(d.x, d.y)
                    if (len > radius) d = d * (radius / len)
                    knob = b + d
                    val nx = d.x / radius; val ny = d.y / radius
                    val mag = hypot(nx, ny)
                    onMove(if (mag < 0.12f) 0f else nx, if (mag < 0.12f) 0f else ny, fire && mag > 0.75f)
                    ch.consume()
                }
                base = null
                onMove(0f, 0f, false)
            }
        }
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
