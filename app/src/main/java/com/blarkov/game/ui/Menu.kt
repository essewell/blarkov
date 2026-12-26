package com.blarkov.game.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.Leveling
import com.blarkov.game.core.Profile
import com.blarkov.game.core.Words
import com.blarkov.game.ui.theme.Glyph
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.LocalFeedback
import com.blarkov.game.ui.theme.LocalNotices
import com.blarkov.game.ui.theme.NoticeStrip
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.PressGate
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.TideGauge
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.countedMarks
import com.blarkov.game.ui.theme.rememberReduceMotion

/** Pictures go edge to edge; controls stay inside the safe area plus 16 dp (docs/SCREENS.md 3). */
@Composable
fun SafeFrame(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp), content = content)
}

/** A 48 dp key with a stencil glyph: back, settings, chart, turn. [badge] is a brass count at its corner. */
@Composable
fun IconKey(
    glyph: String, description: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    texture: Int = Tex.Steel, size: Dp = 48.dp, enabled: Boolean = true, turn: Float = 0f,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val fb = LocalFeedback.current
    val gate = remember { PressGate() }
    Plate(
        modifier.size(size).offset(y = if (pressed) 2.dp else 0.dp)
            .semantics { contentDescription = description; role = Role.Button }
            .clickable(interactionSource = src, indication = null, enabled = enabled) { if (gate.pass()) { fb.tick(); onClick() } },
        texture = texture, fixings = false, pressed = pressed, contentPadding = PaddingValues(0.dp),
    ) { Glyph(glyph, Modifier.align(Alignment.Center).rotate(turn), size = 26.dp, tint = if (enabled) Ink.Chalk else Ink.Pewter) }
}

/** A wide key: glyph and words on a plate, 56 high where it matters. */
@Composable
fun PlateKey(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier, glyph: String? = null, texture: Int = Tex.Steel,
    height: Dp = 56.dp, badge: String? = null, enabled: Boolean = true,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val fb = LocalFeedback.current
    val gate = remember { PressGate() }
    Plate(
        modifier.height(height).offset(y = if (pressed) 2.dp else 0.dp)
            .semantics { role = Role.Button }
            .clickable(interactionSource = src, indication = null, enabled = enabled) { if (gate.pass()) { fb.thunk(); onClick() } },
        texture = texture, fixings = false, pressed = pressed, contentPadding = PaddingValues(horizontal = 14.dp),
    ) {
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (glyph != null) Glyph(glyph, size = 24.dp, tint = if (enabled) Ink.Chalk else Ink.Pewter)
            // The label gives way first and the tag never shrinks: squeezed, the count became a yellow sliver.
            Text(label, Modifier.weight(1f, fill = false), style = Type.Label.copy(color = if (enabled) Ink.Chalk else Ink.PewterLight), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (badge != null) Plate(Modifier.requiredSize(24.dp), texture = Tex.Brass, fixings = false, contentPadding = PaddingValues(0.dp)) {
                Text(badge, Modifier.align(Alignment.Center), style = Type.Tag.copy(color = Ink.Soot), maxLines = 1)
            }
        }
    }
}

/** Marks and level, upper left of the cottage: an enamel plate 48 high, with the way to the next level as a tide line. */
@Composable
fun MarksBadge(game: GameState, modifier: Modifier = Modifier) {
    val p = game.profile
    val shown = countedMarks(p.roubles.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    val level = p.level
    val next = Leveling.xpForNext(level)
    val start = Leveling.xpForNext(level - 1) ?: 0
    val frac = if (next == null) 1f else ((p.xp - start).toFloat() / (next - start).coerceAtLeast(1)).coerceIn(0f, 1f)
    Plate(modifier.height(48.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), fixings = false) {
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Glyph("marks", size = 20.dp)
            Column(horizontalAlignment = Alignment.Start) {
                Text(Words.marks(shown), style = Type.Title, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Level $level", style = Type.Tag)
                    TideGauge(frac, Modifier.width(56.dp).height(6.dp), still = true)
                }
            }
        }
    }
}

/**
 * A picture behind the plates: dimmed to 35% and softened, so a plate always reads on it.
 * [image] is cropped to fill, centred.
 */
@Composable
fun Backdrop(image: ImageBitmap?, modifier: Modifier = Modifier, dim: Float = 0.65f, soften: Dp = 8.dp) {
    Box(modifier.fillMaxSize().background(Color.Black)) {
        if (image != null) Image(image, null, Modifier.fillMaxSize().blur(soften), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
    }
}

/** Everything a menu screen shares: the refusal strip, lifted 72 dp so it never lands on the keys at the foot, above the picture and the plates. */
@Composable
fun BoxScope.NoticeFoot() {
    NoticeStrip(LocalNotices.current, Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp))
}

/** Fades the whole screen in from black over [ms]: the picture arrives, then the controls (see [arrivesAfter]). */
@Composable
fun FadeIn(ms: Int = 320, content: @Composable () -> Unit) {
    val reduce = rememberReduceMotion()
    val a = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) a.animateTo(1f, tween(ms, easing = FastOutSlowInEasing)) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = a.value }) { content() }
}

/** A paper slip that slides in from the right in 240 ms. Tapping the dimmed room dismisses it. */
@Composable
fun PaperSheet(onDismiss: () -> Unit, width: Dp = 280.dp, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val fb = LocalFeedback.current
    val leave = { fb.leave(); onDismiss() }
    androidx.activity.compose.BackHandler(onBack = leave)
    val reduce = rememberReduceMotion()
    val a = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { fb.rustle(); if (!reduce) a.animateTo(1f, tween(240, easing = FastOutSlowInEasing)) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f * a.value))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = leave),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(
            modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp).fillMaxHeight()
                .graphicsLayer { translationX = (1f - a.value) * 60.dp.toPx(); alpha = a.value }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            contentAlignment = Alignment.Center,
        ) {
            Plate(Modifier.width(width), texture = Tex.Paper, fixings = false, contentPadding = PaddingValues(14.dp), content = content)
        }
    }
}

/** The body of a slip: only the facts scroll; the keys stay in a foot, two to a row, so no action ever slides out of reach. */
@Composable
fun SlipBody(facts: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit, keys: List<@Composable (Modifier) -> Unit>) {
    val scroll = androidx.compose.foundation.rememberScrollState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f, fill = false).edgeFade(scroll).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(6.dp), content = facts)
        for (row in keys.chunked(2)) Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (k in row) k(if (row.size == 1) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** Dim line of a blurb or a hint: [color] defaults to Pewter on dark plates. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier, color: Color = Ink.PewterLight) {
    Text(text, modifier, style = Type.Note.copy(color = color), maxLines = 3, overflow = TextOverflow.Ellipsis)
}

/** The width of the column a plate would take at most, so nothing covers more than 45% of the screen. */
fun Modifier.dim(on: Boolean) = if (on) this.alpha(0.45f) else this

/** Marks as the player reads them. The balance is a Long; the text helper takes an Int, and nobody holds two billion marks. */
fun marksText(n: Long): String = Words.marks(n.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())

/** The one 16 dp fade at the top and foot of anything that scrolls, shown only on the edge that has more beyond it. */
fun Modifier.edgeFade(state: androidx.compose.foundation.ScrollState, edge: Dp = 16.dp): Modifier =
    graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val e = edge.toPx()
        if (state.canScrollForward) drawRect(
            androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - e, endY = size.height),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
        if (state.canScrollBackward) drawRect(
            androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = e),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
    }
