package com.blarkov.game.raid

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.blarkov.game.core.Part
import kotlin.math.hypot

private val Panel = Color(0xAA101010)
private val Amber = Color(0xFFE0B050)
private val Tan = Color(0xFFD8CCA8)
private val Danger = Color(0xFFD04040)
private val Good = Color(0xFF60C070)

/** The in-raid screen: game view plus touch controls and HUD. */
@Composable
fun RaidScreen(session: RaidSession) {
    val hud by session.hud.collectAsState()
    val loot by session.loot.collectAsState()
    var showExtracts by remember { mutableStateOf(true) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { ctx -> RaidView(ctx, session) }, modifier = Modifier.fillMaxSize())

        // ── Sticks (drawn first so buttons sit on top and get their own touches) ──
        Joystick(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(0.45f), fire = false) { x, y, _ ->
            session.input.moveX = x; session.input.moveY = y
        }
        Joystick(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.45f), fire = true) { x, y, firing ->
            session.input.aimX = x; session.input.aimY = y; session.input.stickFire = firing
        }

        // ── Top bar ──
        HealthPanel(hud, Modifier.align(Alignment.TopStart).padding(8.dp))
        Column(Modifier.align(Alignment.TopCenter).padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val m = hud.timeLeft / 60; val s = hud.timeLeft % 60
            Text("%02d:%02d".format(m, s), color = if (hud.timeLeft < 180) Danger else Amber, fontSize = 22.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            Text(hud.area.uppercase(), color = Tan, fontSize = 10.sp, letterSpacing = 2.sp)
            for (msg in hud.messages) Text(msg, color = Color.White, fontSize = 12.sp, modifier = Modifier.background(Panel).padding(horizontal = 6.dp, vertical = 1.dp))
        }
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalAlignment = Alignment.End) {
            SmallButton(if (showExtracts) "Hide exits" else "Exits") { showExtracts = !showExtracts }
            if (showExtracts) Column(Modifier.background(Panel).padding(6.dp)) {
                for (e in hud.extracts) Text(e, color = if (e.endsWith("open")) Good else if (e.endsWith("closed")) Danger.copy(alpha = 0.8f) else Amber, fontSize = 11.sp)
            }
        }

        // ── Extract / reload / heal progress ──
        Column(Modifier.align(Alignment.Center).padding(top = 120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            hud.extractName?.let { ProgressLabel("Extracting at $it", hud.extractFrac, Good) }
            if (hud.reloadFrac > 0f) ProgressLabel("Reloading", hud.reloadFrac, Amber)
            if (hud.healFrac > 0f) ProgressLabel("Healing", hud.healFrac, Good)
        }

        // ── Left-side buttons: fire (for move-and-shoot), crouch ──
        Column(Modifier.align(Alignment.CenterStart).padding(start = 14.dp, top = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HoldButton("FIRE", Danger, 64) { session.input.buttonFire = it }
            TapButton(if (hud.crouch) "STAND" else "CROUCH", if (hud.crouch) Amber else Tan, 52) { session.send(Cmd.Crouch) }
        }

        // ── Right-side buttons ──
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TapButton("HEAL", Good, 48) { session.send(Cmd.Heal) }
                TapButton("MODE", Tan, 48) { session.send(Cmd.Mode) }
                TapButton("SWAP", Tan, 48) { session.send(Cmd.Swap) }
                TapButton("RELOAD", Amber, 56) { session.send(Cmd.Reload) }
            }
            AmmoPanel(hud)
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TapButton("BAG", Tan, 52) { session.send(Cmd.OpenInventory) }
            val key = hud.interactKey
            if (key != null) hud.interactLabel?.let { label ->
                Box(
                    Modifier.height(52.dp).background(Color(0xCC2A3A2A), RoundedCornerShape(8.dp)).border(1.dp, Good, RoundedCornerShape(8.dp))
                        .pointerInput(key) { awaitEachGesture { awaitFirstDown(); session.send(Cmd.Interact(key)) } }.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            }
        }

        loot?.let { LootPanel(it, session) }
    }
}

@Composable
private fun ProgressLabel(label: String, frac: Float, color: Color) {
    Column(Modifier.background(Panel).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = color, fontSize = 12.sp)
        Box(Modifier.width(160.dp).height(5.dp).background(Color.DarkGray)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0f, 1f)).background(color))
        }
    }
}

@Composable
private fun HealthPanel(hud: HudState, modifier: Modifier) {
    Column(modifier.background(Panel).padding(6.dp)) {
        for (part in Part.values()) {
            val f = hud.hp[part.ordinal]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(part.label, color = Tan, fontSize = 9.sp, modifier = Modifier.width(46.dp))
                Box(Modifier.width(54.dp).height(5.dp).background(Color(0xFF3A1010))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(f.coerceIn(0f, 1f)).background(if (f <= 0f) Color.Black else if (f < 0.4f) Danger else if (f < 0.75f) Amber else Good))
                }
            }
        }
        if (hud.bleeding) Text("BLEEDING", color = Danger, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun AmmoPanel(hud: HudState) {
    Column(Modifier.background(Panel).padding(horizontal = 8.dp, vertical = 4.dp), horizontalAlignment = Alignment.End) {
        Text(hud.weaponName, color = Tan, fontSize = 11.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${hud.mag}", color = if (hud.mag == 0) Danger else Color.White, fontSize = 24.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            Text("/${hud.magSize}  +${hud.reserve}", color = Tan, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        Text("${hud.ammoName}  ${hud.fireMode}", color = Amber, fontSize = 10.sp)
    }
}

@Composable
private fun SmallButton(label: String, onTap: () -> Unit) {
    val cb by rememberUpdatedState(onTap)
    Box(Modifier.background(Panel, RoundedCornerShape(6.dp)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); cb() } }.padding(horizontal = 8.dp, vertical = 4.dp)) {
        Text(label, color = Tan, fontSize = 11.sp)
    }
}

@Composable
private fun TapButton(label: String, color: Color, sizeDp: Int, onTap: () -> Unit) {
    val cb by rememberUpdatedState(onTap)
    Box(
        Modifier.size(sizeDp.dp).background(Color(0x99151515), CircleShape).border(2.dp, color.copy(alpha = 0.8f), CircleShape)
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); cb() } },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = color, fontSize = if (label.length > 5) 9.sp else 11.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun HoldButton(label: String, color: Color, sizeDp: Int, onChange: (Boolean) -> Unit) {
    var down by remember { mutableStateOf(false) }
    Box(
        Modifier.size(sizeDp.dp).background(if (down) color.copy(alpha = 0.6f) else Color(0x99151515), CircleShape).border(2.dp, color, CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(); down = true; onChange(true)
                    waitForUpOrCancellation(); down = false; onChange(false)
                }
            },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
}

/**
 * Floating joystick: the base appears where the finger lands. Reports x,y in
 * -1..1. With [fire], pushing past 75% of the radius also reports firing.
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
            drawCircle(Color(0x33FFFFFF), r, b)
            if (fire) drawCircle(Color(0x55D04040), r * 0.75f, b, style = Stroke(width = 2f * density))
            drawCircle(Color(0x88FFFFFF), r * 0.4f, knob)
        }
    }
}
