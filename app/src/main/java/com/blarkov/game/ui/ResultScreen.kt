package com.blarkov.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.Catalog
import com.blarkov.game.core.Mood
import com.blarkov.game.core.RaidStatus
import com.blarkov.game.core.Words
import com.blarkov.game.raid.drawBody
import com.blarkov.game.ui.theme.EnamelButton
import com.blarkov.game.ui.theme.Glyph
import com.blarkov.game.ui.theme.GridTray
import com.blarkov.game.ui.theme.StampedTag
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.LocalFeedback
import com.blarkov.game.ui.theme.Paper
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Stamp
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.TideGauge
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.WaxSeal
import com.blarkov.game.ui.theme.rememberItemIcon
import com.blarkov.game.ui.theme.rememberReduceMotion
import com.blarkov.game.ui.theme.rememberUiBitmap
import kotlinx.coroutines.delay

private const val BEAT_MS = 80L
private const val MAX_ITEM_BEATS = 40
private const val PAPER_BEATS = 8

/** The beat on which thing number [n] is laid out, and the last beat: every thing must have its turn before the counting stops. */
internal fun thingBeat(n: Int) = PAPER_BEATS / 2 + minOf(n, MAX_ITEM_BEATS)
internal fun lastBeat(d: ResultData, tasks: Int): Int {
    val things = if (ResultText.lost(d.result)) d.home.count { it.lockbox } + (if (d.result.gearReturned) minOf(d.rescued.size, MAX_LOST_ROWS) + minOf(d.stayed.size, MAX_LOST_ROWS) else minOf(d.lost.size, MAX_LOST_ROWS)) else d.home.size
    return PAPER_BEATS + tasks + minOf(things, MAX_ITEM_BEATS) + 2
}
private val FOOT_KEY_H = 64.dp

/**
 * What the raid came to (docs/SCREENS.md 15). Paper on the left says it; steel on the right shows the things. Everything is counted
 * in 80 ms apart and the stamp comes last. A tap anywhere finishes the counting at once.
 */
@Composable
fun ResultScreen(data: ResultData, mood: Mood, firstLoss: Boolean, onDone: () -> Unit) {
    val r = data.result
    val lost = ResultText.lost(r)
    val reduce = rememberReduceMotion()
    val fb = LocalFeedback.current
    val taskLines = r.taskChanges.filter { it.after > it.before }
    val total = lastBeat(data, taskLines.size)
    var beat by remember { mutableIntStateOf(if (reduce) total else 0) }
    LaunchedEffect(Unit) { while (beat < total) { delay(BEAT_MS); beat++; if (beat % 2 == 0) fb.tick() } }
    val finished = beat >= total
    // Back finishes the paper first, then leaves it: it never drops out of the game from here.
    androidx.activity.compose.BackHandler { if (finished) onDone() else beat = total }
    val far = rememberUiBitmap("ui/title_far.webp")
    val mist = rememberUiBitmap("ui/mist.webp")

    Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { beat = total }) {
        TitleScene(far, null, null, mist, null)
        // The mood's light, and a darker room when it went badly.
        Box(Modifier.fillMaxSize().background(Color(0xFF000000L or mood.skyColor.toLong()).copy(alpha = 0.18f)))
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (lost) 0.62f else 0.42f)))

        SafeFrame {
            // The key is at the lower right: the steel ends above it, the paper on the left has the whole height.
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PaperSide(data, taskLines.size, beat, firstLoss, Modifier.width(380.dp).fillMaxHeight())
                SteelSide(data, beat, Modifier.weight(1f).fillMaxHeight().padding(bottom = FOOT_KEY_H))
            }
            if (finished) Box(Modifier.align(Alignment.BottomEnd)) {
                EnamelButton("Back to the cottage", onDone, Modifier.size(208.dp, 56.dp), primary = true)
            }
        }
    }
}

@Composable
private fun PaperSide(d: ResultData, tasks: Int, beat: Int, firstLoss: Boolean, modifier: Modifier) {
    val r = d.result
    val lost = ResultText.lost(r)
    val rows = ResultText.rows(d)
    val xp = ResultText.xp(d.xpBefore, d.xpAfter)
    val (stampColor, stampAngle) = when (r.status) {
        RaidStatus.SURVIVED -> Ink.Bottle to -4f
        // Pewter is 1.7 to 1 on paper; the stamp is lettered in steel so it can be read.
        RaidStatus.RUN_THROUGH -> Ink.Steel to 3f
        else -> Ink.Oxide to -3f
    }
    Plate(modifier.semantics { contentDescription = "${r.status.label}. ${ResultText.how(r)}" }, texture = Tex.Paper, fixings = false, contentPadding = PaddingValues(16.dp)) {
      Column(Modifier.fillMaxSize()) {
        // The stamp has its own strip, so a large font pushes the rows into a scroll instead of under the ink.
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f).fillMaxWidth().edgeFade(scroll).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (lost && firstLoss) Line(beat >= PAPER_BEATS + tasks) {
                Plate(Modifier.padding(3.dp).rotate(0.5f), texture = Tex.Paper, fixings = false, contentPadding = PaddingValues(10.dp)) { Text(ResultText.FIRST_LOSS, style = Paper.Body) }
            }
            Line(beat >= 1) { Text(ResultText.how(r), style = Paper.Body) }
            rows.forEachIndexed { i, (label, value) ->
                Line(beat >= 2 + i) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(label, Modifier.weight(1f), style = Paper.Label)
                        Text(value, style = Paper.Title.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
            Line(beat >= 4) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Experience", style = Paper.Label)
                        Text("+${xp.gain}", style = Paper.Label.copy(fontFeatureSettings = "tnum"))
                    }
                    Box(Modifier.fillMaxWidth().height(10.dp)) {
                        TideGauge(xp.fracAfter, Modifier.fillMaxSize(), still = true)
                        // where it stood before, so the gain can be seen
                        Canvas(Modifier.fillMaxSize()) { val x = size.width * xp.fracBefore; drawLine(Ink.Soot, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx()) }
                    }
                    Text(if (xp.levelAfter > xp.levelBefore) "Level ${xp.levelBefore} to ${xp.levelAfter}" else "Level ${xp.levelAfter}", style = Paper.Small)
                }
            }
            if (r.status == RaidStatus.RUN_THROUGH) Line(beat >= 5) { Text(ResultText.EARLY_NOTE, style = Paper.Small) }
            r.taskChanges.filter { it.after > it.before }.forEachIndexed { i, t ->
                Line(beat >= PAPER_BEATS + i) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(if (t.readyToHandIn) "done" else "task", size = 18.dp, tint = Ink.Soot)
                        Text(
                            (if (t.readyToHandIn) "${t.title}, ready to hand in" else "${t.title}, ${t.after} of ${t.target}"),
                            style = Paper.Body, modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(STAMP_STRIP), contentAlignment = Alignment.BottomEnd) {
            if (beat >= PAPER_BEATS + tasks) Stamp(r.status.label, stampColor, Modifier.padding(bottom = 12.dp), stampAngle, scale = STAMP_SCALE, sound = if (r.status == RaidStatus.SURVIVED || r.status == RaidStatus.RUN_THROUGH) "extract" else "dead")
        }
      }
    }
}

/** One line of the paper that is not there until its beat. */
@Composable
private fun Line(show: Boolean, content: @Composable () -> Unit) {
    val a = if (show) 1f else 0f
    Box(Modifier.alpha(a)) { content() }
}

/** Below this width (1920x1080 is 731 dp) the body figure goes: the things need the room. */
private val FIGURE_FROM = 800.dp
private val CELL_MIN = 56.dp
/** What came home lies in a tray with room to spare. */
private const val HOME_ROWS = 3
private const val STAMP_SCALE = 1.8f
private val STAMP_STRIP = 80.dp

@Composable
private fun SteelSide(d: ResultData, beat: Int, modifier: Modifier) {
    val r = d.result
    val lost = ResultText.lost(r)
    val lockbox = if (lost) d.home.filter { it.lockbox } else d.home
    val killer = d.result.killer
    val hit = (killer?.part?.let { ResultText.part(it) } ?: d.result.killedPart?.let { ResultText.part(it) })
    val wide = LocalConfiguration.current.screenWidthDp.dp >= FIGURE_FROM
    var slip by remember { mutableStateOf<HomeItem?>(null) }
    val scroll = rememberScrollState()
    Plate(modifier, texture = Tex.Steel, contentPadding = PaddingValues(12.dp)) {
      Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight().edgeFade(scroll).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (lost) {
                Tray("The lockbox", "lockbox", lockbox, beat, 0, 1f, emptyWords = if (beat >= 2) ResultText.EMPTY_LOCKBOX else null) { slip = it }
                if (beat >= 2) {
                    // Gravik's kit is in your hands again: said at full strength, and only what he really brought. What the marsh kept is shown dimmed and named as such.
                    val kept = if (r.gearReturned) d.stayed else d.lost
                    if (r.gearReturned && d.rescued.isNotEmpty()) Tray("Gravik brought back", "take", d.rescued.take(MAX_LOST_ROWS), beat, lockbox.size, 1f, more = d.rescued.size - MAX_LOST_ROWS) { slip = it }
                    if (kept.isNotEmpty()) Tray("Stayed in Brackwater", null, kept.take(MAX_LOST_ROWS), beat, lockbox.size + (if (r.gearReturned) minOf(d.rescued.size, MAX_LOST_ROWS) else 0), 0.5f, more = kept.size - MAX_LOST_ROWS) { slip = it }
                }
            } else Tray("Came home", null, lockbox, beat, 0, 1f, minRows = HOME_ROWS, emptyWords = if (beat >= 2) "You came out with nothing." else null) { slip = it }
        }
        // Who did it was said once, on the paper; here only where it hit.
        if (wide && lost && killer != null && hit != null) Canvas(Modifier.size(88.dp, 176.dp).semantics { contentDescription = "Where it hit: ${hit.label}" }) { drawBody(List(7) { 1f }, hit) }
      }
    }
    slip?.let { i ->
        PaperSheet({ slip = null }, width = 280.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(i.name, style = Paper.Title)
                Text(if (i.count > 1 && i.id != Catalog.MONEY.id) "${i.count} of them" else "One", style = Paper.Small)
                Text("Worth ${Words.marks(i.value)}", style = Paper.Label)
                Text("%.1f kg".format(java.util.Locale.ROOT, i.kg), style = Paper.Label)
                if (i.found) Text("Found in the raid", style = Paper.Small)
                EnamelButton("Close", { slip = null }, Modifier.fillMaxWidth(), texture = Tex.Steel)
            }
        }
    }
}

private const val MAX_LOST_ROWS = 24

/** A heading, the count and weight, then the things as icons in a steel tray, each with its brass count; the total under it. */
@Composable
private fun Tray(
    title: String, glyph: String?, items: List<HomeItem>, beat: Int, from: Int, strength: Float,
    emptyWords: String? = null, more: Int = 0, minRows: Int = 1, onTap: (HomeItem) -> Unit,
) {
    Column(Modifier.alpha(strength), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (glyph != null) Glyph(glyph, size = 22.dp)
            Text(title, style = Type.Title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        if (items.isEmpty()) emptyWords?.let { Text(it, style = Type.Body) }
        else {
            Text(
                "${items.size} ${if (items.size == 1) "thing" else "things"}, ${"%.1f".format(java.util.Locale.ROOT, items.sumOf { it.kg.toDouble() })} kg",
                style = Type.Note,
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cols = ((maxWidth - 4.dp) / CELL_MIN).toInt().coerceAtLeast(1)
                val cell = (maxWidth - 4.dp) / cols
                GridTray(cols, ((items.size + cols - 1) / cols).coerceAtLeast(minRows), cell) {
                    items.forEachIndexed { i, it -> if (beat >= thingBeat(from + i)) ResultTile(it, cell, Modifier.offset(cell * (i % cols), cell * (i / cols)), onTap) }
                }
            }
            if (more > 0) Text("and $more more", style = Type.Note.copy(color = Ink.PewterLight))
            Text("Worth " + Words.marks(items.sumOf { it.value }), style = Type.Label.copy(fontFeatureSettings = "tnum"))
        }
    }
}

/** One thing in its cell of the tray: its icon, a wax seal if found, a brass tag for the count. Tap for the slip. */
@Composable
private fun ResultTile(i: HomeItem, cell: Dp, modifier: Modifier, onTap: (HomeItem) -> Unit) {
    val icon = rememberItemIcon(i.id)
    Box(
        modifier.size(cell).padding(2.dp).clickable(onClickLabel = i.name) { onTap(i) }
            .semantics { contentDescription = i.name + if (i.count > 1) ", ${i.count}" else "" },
    ) {
        if (icon != null) Image(icon, null, Modifier.fillMaxSize().padding(2.dp), contentScale = ContentScale.Fit)
        else Text(i.name.take(4), style = Type.Small, modifier = Modifier.align(Alignment.Center))
        if (i.found) WaxSeal(Modifier.align(Alignment.TopStart).padding(1.dp), 9.dp)
        if (i.count > 1) StampedTag(if (i.id == Catalog.MONEY.id) Words.marks(i.count).removeSuffix(" mk") else "${i.count}", Modifier.align(Alignment.BottomEnd))
    }
}
