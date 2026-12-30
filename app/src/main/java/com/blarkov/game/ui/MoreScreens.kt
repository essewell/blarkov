package com.blarkov.game.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.ExtractKind
import com.blarkov.game.core.Mood
import com.blarkov.game.core.Tasks
import com.blarkov.game.ui.theme.Glyph
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.Paper
import com.blarkov.game.ui.theme.PaperPlate
import com.blarkov.game.ui.theme.TideGauge
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.UiArt
import com.blarkov.game.ui.theme.rememberReduceMotion
import com.blarkov.game.ui.theme.rememberUiBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val INTRO_MS = 3200L

/**
 * The picture of the title under the mood's light and a half-black veil, with a paper slip at the lower left: the one card the
 * intro and the loading of a raid share. [gauge] is how far the loading has got (null for none).
 */
@Composable
fun ScenicCard(mood: Mood, title: String, line: String, hint: String, modifier: Modifier = Modifier, gauge: Float? = null, from: String? = null) {
    val far = rememberUiBitmap("ui/title_far.webp")
    val mist = rememberUiBitmap("ui/mist.webp")
    Box(modifier.fillMaxSize().background(Color.Black)) {
        TitleScene(far, null, null, mist, null)
        Box(Modifier.fillMaxSize().background(Color(0xFF000000L or mood.skyColor.toLong()).copy(alpha = 0.18f)))
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
        SafeFrame {
            Column(Modifier.align(Alignment.BottomStart).width(360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperPlate(Modifier.fillMaxWidth(), turn = -0.4f, contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title, style = Type.Heading.copy(color = Ink.Soot))
                        Text(line, style = Paper.Body)
                        if (from != null) Text(from, style = Paper.Label, modifier = Modifier.align(Alignment.End))
                        if (gauge != null) TideGauge(gauge, Modifier.fillMaxWidth().height(8.dp), still = true)
                    }
                }
                Text(hint, style = Type.Note.copy(color = Ink.PewterLight))
            }
        }
    }
}

/** The first start: the marsh in its light, one line on a slip, then the first raid. A tap skips the wait. */
@Composable
fun IntroScreen(onGo: () -> Unit) {
    val reduce = rememberReduceMotion()
    val a = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduce) a.animateTo(1f, tween(900))
        delay(INTRO_MS)
        onGo()
    }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onGo() }) {
        ScenicCard(Mood.LOW_TIDE, "Go in, come out.", "That is all I want to see.", "Tap to go on.", Modifier.graphicsLayer { alpha = a.value }, from = "Gravik")
    }
}

/** What the chart says of one exit, from the radio and the map. Pure so it can be tested. */
data class ExitMark(val id: String, val name: String, val state: State, val note: String?) {
    /** [CONDITION] is open only at a price or after a task (marks, the wheel): it must not wear the free exits' ring. */
    enum class State { OPEN, UNKNOWN, CLOSED, CONDITION }
}

fun exitMarks(game: GameState): List<ExitMark> {
    val p = game.profile
    // In a raid the radio's word is about that raid; asking for a new forecast there would roll one nobody will use.
    val radio = p.hideout.radio(game.raidForecast ?: p.nextForecast(game.map))
    return game.map.extracts.map { e ->
        when (e.kind) {
            ExtractKind.ALWAYS -> ExitMark(e.id, e.name, ExitMark.State.OPEN, null)
            ExtractKind.CHANCE -> when {
                radio.openChanceExits == null -> ExitMark(e.id, e.name, ExitMark.State.UNKNOWN, null)
                e.id in radio.openChanceExits -> ExitMark(e.id, e.name, ExitMark.State.OPEN, null)
                else -> ExitMark(e.id, e.name, ExitMark.State.CLOSED, "Closed")
            }
            ExtractKind.PAID -> ExitMark(e.id, e.name, ExitMark.State.CONDITION, marksText(e.cost.toLong()))
            ExtractKind.POWER -> ExitMark(e.id, e.name, ExitMark.State.CONDITION, "Wheel in the Pump House")
        }
    }
}

/** Paper only. Scrolls, pinches to 2.5x, opens on the west road, and does not show where you are. */
@Composable
fun ChartScreen(game: GameState, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val chart = rememberUiBitmap("ui/chart.webp")
    val meta by produceState<org.json.JSONObject?>(null) { value = withContext(Dispatchers.IO) { UiArt.json(ctx, "ui/chart.json") } }
    val marks = remember(game.rev) { exitMarks(game) }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var started by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color(0xFF1A1D1E)).clipToBounds()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wPx = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx() }
            val hPx = with(androidx.compose.ui.platform.LocalDensity.current) { maxHeight.toPx() }
            val density = androidx.compose.ui.platform.LocalDensity.current.density
            val cw = meta?.getJSONArray("size")?.getDouble(0)?.toFloat() ?: 2200f
            val ch = meta?.getJSONArray("size")?.getDouble(1)?.toFloat() ?: 1600f
            val fit = minOf(wPx / cw, hPx / ch)      // opens whole: the chart's full height is on the screen
            fun clamp(o: Offset, s: Float): Offset {
                val w = cw * fit * s; val h = ch * fit * s
                val x = if (w <= wPx) (wPx - w) / 2 else o.x.coerceIn(wPx - w, 0f)
                val y = if (h <= hPx) (hPx - h) / 2 else o.y.coerceIn(hPx - h, 0f)
                return Offset(x, y)
            }
            // It opens on the west road: the checkpoint's height, never the player's.
            if (!started && meta != null) {
                val cy = meta?.getJSONObject("exits")?.getJSONArray("checkpoint")?.getDouble(1)?.toFloat() ?: (ch * 0.75f)
                pan = clamp(Offset(0f, hPx / 2 - cy * fit), 1f)
                started = true
            }
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTransformGestures { centroid, drag, zoom, _ ->
                        val ns = (scale * zoom).coerceIn(1f, 2.5f * maxOf(1f, wPx / (cw * fit)))
                        val k = ns / scale
                        pan = clamp(Offset(centroid.x - (centroid.x - pan.x) * k, centroid.y - (centroid.y - pan.y) * k) + drag, ns)
                        scale = ns
                    }
                },
            ) {
                // Drawn by hand: a sized Image would be squeezed to the screen's height by its parent's constraints.
                if (chart != null) androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    drawImage(
                        chart, dstOffset = IntOffset(pan.x.roundToInt(), pan.y.roundToInt()),
                        dstSize = androidx.compose.ui.unit.IntSize((cw * fit * scale).roundToInt(), (ch * fit * scale).roundToInt()),
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
                    )
                }
                // Exits keep their size while the chart zooms.
                for (m in marks) {
                    val at = meta?.getJSONObject("exits")?.optJSONArray(m.id) ?: continue
                    val sx = pan.x + at.getDouble(0).toFloat() * fit * scale
                    val sy = pan.y + at.getDouble(1).toFloat() * fit * scale
                    // Near the right edge the label hangs to the left of the ring so it is never cut off.
                    val flip = sx > wPx - 220 * density
                    // Near the foot the label stands above the ring instead, so it is never cut off.
                    val above = sy > hPx - 80 * density
                    ExitStamp(m, flip, above, Modifier.layout { measurable, c ->
                        val pl = measurable.measure(c.copy(minWidth = 0, minHeight = 0))
                        val x = if (flip) sx + 14 * density - pl.width else sx - 14 * density
                        val y = if (above) sy + 14 * density - pl.height else sy - 14 * density
                        layout(pl.width, pl.height) { pl.place(x.roundToInt(), y.roundToInt()) }
                    })
                }
            }
        }
        SafeFrame {
            IconKey("back", "Close the chart", onClose, Modifier.align(Alignment.TopStart))
            // Its own corner, off the chart's own title block.
            Plate(Modifier.align(Alignment.BottomStart).widthIn(max = 176.dp), texture = Tex.Paper, fixings = false, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                Text("You are not on it. Look for the river.", style = Paper.Small)
            }
        }
    }
}

@Composable
private fun ExitStamp(m: ExitMark, flip: Boolean, above: Boolean, modifier: Modifier) {
    Column(modifier, horizontalAlignment = if (flip) Alignment.End else Alignment.Start) {
        if (above) ExitLabel(m)
        Box(
            Modifier.size(28.dp).drawBehind {
                val ring = if (m.state == ExitMark.State.OPEN) Ink.Signal else Ink.Soot
                val dash = if (m.state == ExitMark.State.UNKNOWN) PathEffect.dashPathEffect(floatArrayOf(6f * density, 4f * density)) else null
                drawCircle(Color(0xCCE9E1C8), size.minDimension / 2)
                drawCircle(ring, size.minDimension / 2, style = Stroke(2.5.dp.toPx(), pathEffect = dash))
            },
            contentAlignment = Alignment.Center,
        ) {
            when (m.state) {
                ExitMark.State.OPEN -> Glyph("exit", size = 18.dp, tint = Ink.Soot, description = "${m.name}, open")
                ExitMark.State.CLOSED -> Glyph("shut", size = 18.dp, tint = Ink.Soot, description = "${m.name}, closed")
                ExitMark.State.CONDITION -> Glyph(if (m.note?.contains("Wheel") == true) "wheel" else "marks", size = 18.dp, tint = Ink.Soot, description = "${m.name}, ${m.note}")
                ExitMark.State.UNKNOWN -> Text("?", style = Type.Label.copy(color = Ink.Soot))
            }
        }
        if (!above) ExitLabel(m)
    }
}

@Composable
private fun ExitLabel(m: ExitMark) {
    Plate(Modifier.padding(vertical = 2.dp), texture = Tex.Paper, fixings = false, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
        Column {
            Text(m.name, style = Paper.Label)
            m.note?.let { Text(it, style = Paper.Small) }
        }
    }
}
