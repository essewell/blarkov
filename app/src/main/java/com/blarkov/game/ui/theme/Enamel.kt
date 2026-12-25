package com.blarkov.game.ui.theme

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.blarkov.game.R
import com.blarkov.game.core.ItemStack
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Corner = 3.dp

/** A repeating rendered texture, as a brush. */
@Composable
internal fun tile(res: Int): ShaderBrush {
    val bmp = ImageBitmap.imageResource(res)
    return remember(bmp) { ShaderBrush(ImageShader(bmp, TileMode.Repeated, TileMode.Repeated)) }
}

object Tex {
    val Enamel get() = R.drawable.ui_enamel
    val Steel get() = R.drawable.ui_steel
    val Brass get() = R.drawable.ui_brass
    val Oxide get() = R.drawable.ui_oxide
    /** What plates are screwed to: menu backgrounds, shelves, table tops. */
    val Timber get() = R.drawable.ui_timber
    /** Tide tables, ledgers, dockets. Text on it is [Ink.Soot]. */
    val Paper get() = R.drawable.ui_paper
    /** Oilcloth: the inside of a bag, the lining of a drawer. */
    val Cloth get() = R.drawable.ui_cloth
}

/** Enamel flakes off where a plate is bolted. Which corners, and how badly, follows from the plate's size, so it never flickers.
 * Keys and strips stay clean: the same flake on every small plate reads as an ornament. */
private fun DrawScope.chips(sheet: ImageBitmap) {
    val cell = sheet.height
    val side = 24.dp.toPx()
    if (size.minDimension < 96.dp.toPx()) return
    val hash = size.width.toInt() * 31 + size.height.toInt() * 17
    for (corner in 0..3) {
        if ((hash shr corner) % 5 == 0) continue
        val right = corner % 2 == 1
        val low = corner / 2 == 1
        withTransform({ scale(if (right) -1f else 1f, if (low) -1f else 1f, center) }) {
            drawImage(sheet, IntOffset((hash / 7 + corner * 3) % 4 * cell, 0), IntSize(cell, cell), dstSize = IntSize(side.toInt(), side.toInt()))
        }
    }
}

/** What stands proud throws a soft shadow down and to the right, away from the one light. Rings, not a blur: the same picture on every phone. */
internal fun DrawScope.castShadow(lift: Dp) {
    val l = lift.toPx().coerceAtMost(size.minDimension * 0.1f)
    for (i in 1..4) {
        val s = l * (i / 4f - 0.25f)
        drawRoundRect(Color.Black.copy(alpha = 0.15f), Offset(l * 0.35f - s, l * 0.75f - s), Size(size.width + 2 * s, size.height + 2 * s), CornerRadius(Corner.toPx() + s))
    }
}

/** The cut edge of a plate: light along the top, dark along the foot. [sunk] turns it over for something pressed in. */
internal fun DrawScope.bevel(strength: Float = 1f, sunk: Boolean = false) {
    val w = 1.25.dp.toPx()
    val hi = Color.White.copy(alpha = 0.34f * strength); val lo = Color.Black.copy(alpha = 0.42f * strength)
    drawRoundRect(
        Brush.verticalGradient(0f to (if (sunk) lo else hi), 0.5f to Color.White.copy(alpha = 0.05f), 1f to (if (sunk) hi else lo)),
        Offset(1.dp.toPx(), 1.dp.toPx()), Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), CornerRadius(Corner.toPx()), style = Stroke(w),
    )
}

/** A hollow in steel: dark, shaded under its upper and left edges, with the light caught on its lower lip. */
private fun DrawScope.well(steel: ShaderBrush) {
    val r = CornerRadius(Corner.toPx())
    val d = 12.dp.toPx()
    drawRoundRect(steel, cornerRadius = r)
    drawRoundRect(Color.Black.copy(alpha = 0.34f), cornerRadius = r)
    drawRoundRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent, endY = d), cornerRadius = r)
    drawRoundRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.4f), 1f to Color.Transparent, endX = d * 0.6f), cornerRadius = r)
    drawLine(Color.White.copy(alpha = 0.16f), Offset(r.x, size.height + 0.5.dp.toPx()), Offset(size.width - r.x, size.height + 0.5.dp.toPx()), 1.dp.toPx())
}

/**
 * Vitreous enamel plate bolted over whatever is behind it. Real texture, chips at the corners, a fixing in each corner.
 * Never rounded cards: 3 dp corners.
 */
@Composable
fun Plate(
    modifier: Modifier = Modifier,
    texture: Int = Tex.Enamel,
    deep: Boolean = false,
    fixings: Boolean = true,
    pressed: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val enamel = tile(texture)
    val steel = tile(Tex.Steel)
    val fix = ImageBitmap.imageResource(R.drawable.ui_fixing)
    val flakes = ImageBitmap.imageResource(R.drawable.ui_chips)
    Box(
        modifier.drawBehind {
            val r = CornerRadius(Corner.toPx())
            castShadow(if (pressed) 1.dp else if (texture == Tex.Paper) 3.dp else 5.dp)
            drawRoundRect(enamel, cornerRadius = r)
            // A small slip of paper (a label, a trader's chit) stays paper: the dark falloff made it read as dirty steel.
            val slip = texture == Tex.Paper && minOf(size.width, size.height) < 96.dp.toPx()
            if (deep && !slip) drawRoundRect(Color.Black.copy(alpha = 0.28f), cornerRadius = r)
            // One light, upper left, falling off across the whole plate: this is what keeps a large plate from being wallpaper.
            if (!slip) drawRoundRect(Brush.linearGradient(0f to Color.White.copy(alpha = 0.07f), 0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.26f)), cornerRadius = r)
            if (texture == Tex.Enamel || texture == Tex.Oxide) clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, r)) }) { chips(flakes) }
            drawRoundRect(steel, cornerRadius = r, style = Stroke(1.dp.toPx()), alpha = 0.55f, blendMode = BlendMode.Multiply)
            drawRoundRect(Ink.Soot.copy(alpha = 0.9f), cornerRadius = r, style = Stroke(1.dp.toPx()))
            bevel(sunk = pressed)
            if (fixings && size.width > 160.dp.toPx() && size.height > 60.dp.toPx()) {
                val f = 9.dp.toPx(); val m = 5.dp.toPx()
                for (p in listOf(Offset(m, m), Offset(size.width - m - f, m), Offset(m, size.height - m - f), Offset(size.width - m - f, size.height - m - f))) {
                    drawImage(fix, dstOffset = IntOffset(p.x.toInt(), p.y.toInt()), dstSize = IntSize(f.toInt(), f.toInt()))
                }
            }
        }.padding(contentPadding),
        content = content,
    )
}

/** Count or state, stamped into a small brass tag. Bottom right of an item. */
@Composable
fun StampedTag(text: String, modifier: Modifier = Modifier) {
    val brass = tile(Tex.Brass)
    Box(
        modifier.defaultMinSize(minWidth = 14.dp).drawBehind {
            val r = CornerRadius(2.dp.toPx())
            drawRoundRect(brass, cornerRadius = r)
            drawRoundRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.25f), 0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.22f)), cornerRadius = r)
            drawRoundRect(Ink.Soot.copy(alpha = 0.8f), cornerRadius = r, style = Stroke(1.dp.toPx()))
        }.padding(horizontal = 3.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.Tag.copy(color = Ink.Soot), textAlign = TextAlign.Center, maxLines = 1) }
}

/** Lets a press through unless another got through less than [gapMs] ago, so a double tap on Buy, Sell, Build, Go in or Back acts once. */
class PressGate(private val gapMs: Long = GAP_MS, private val now: () -> Long = android.os.SystemClock::uptimeMillis) {
    private var last: Long? = null

    fun pass(): Boolean {
        val t = now()
        val before = last
        if (before != null && t - before < gapMs) return false
        last = t
        return true
    }

    companion object { const val GAP_MS = 450L }
}

/**
 * Primary buttons are Signal and there is one per screen; everything else is secondary. At least 48 dp in both directions.
 * [texture] says what the key is made of: steel when it cannot be pressed and says why, oxide when it cannot be undone.
 * Words on a key that cannot be pressed stay legible: they are the reason.
 */
@Composable
fun EnamelButton(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true,
    texture: Int = Tex.Enamel, glyph: String? = null,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val fb = LocalFeedback.current
    val gate = remember { PressGate() }
    LaunchedEffect(pressed) { if (pressed) fb.tick() }
    val face = tile(texture)
    val enamelFace = tile(Tex.Enamel)
    val flakes = ImageBitmap.imageResource(R.drawable.ui_chips)
    val grain = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }
    // Chalk on brass is 2.3 to 1; Soot is 6 to 1. Brass and paper keys, like the primary one, are lettered dark.
    val ink = if (primary || texture == Tex.Brass || texture == Tex.Paper) Ink.Soot else Ink.Chalk
    val dy = if (pressed) 2.dp else 0.dp
    Box(
        modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(interactionSource = src, indication = null, enabled = enabled, role = Role.Button) { if (gate.pass()) { fb.thunk(); onClick() } }
            .alpha(if (enabled) 1f else 0.7f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.offset(y = dy).matchParentSize()
                .drawBehind {
                    val r = CornerRadius(Corner.toPx())
                    castShadow(if (pressed) 1.dp else 5.dp)
                    // The side of the key, seen until it is pushed in.
                    if (!pressed && enabled) {
                        val side = if (primary) Color(0xFF6B6718) else if (texture == Tex.Brass) Color(0xFF55431F) else Ink.Soot
                        drawRoundRect(side, Offset(0f, 2.5.dp.toPx()), size, r)
                    }
                    if (primary) {
                        // The tile's own grain, taken as light and dark only, laid over Signal: yellow enamel, not green enamel dyed yellow.
                        drawRoundRect(Ink.Signal, cornerRadius = r)
                        drawRoundRect(enamelFace, cornerRadius = r, alpha = 0.9f, colorFilter = grain, blendMode = BlendMode.Overlay)
                        // Lettered like the Authority's signs: a painted line inside the edge, and the glass gone from two corners.
                        val i = 4.5.dp.toPx()
                        drawRoundRect(Ink.Soot.copy(alpha = 0.7f), Offset(i, i), Size(size.width - 2 * i, size.height - 2 * i), CornerRadius(1.5.dp.toPx()), style = Stroke(1.25.dp.toPx()))
                        val c = IntSize(flakes.height, flakes.height); val f = 15.dp.roundToPx()
                        clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, r)) }) {
                            drawImage(flakes, IntOffset(c.width * 2, 0), c, dstSize = IntSize(f, f))
                            withTransform({ scale(-1f, -1f, center) }) { drawImage(flakes, IntOffset(c.width, 0), c, dstSize = IntSize(f, f)) }
                        }
                    } else drawRoundRect(face, cornerRadius = r)
                    val gleam = if (primary || texture == Tex.Brass) 0.16f else 0.08f
                    drawRoundRect(Brush.verticalGradient(0f to Color.White.copy(alpha = gleam), 0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.18f)), cornerRadius = r)
                    if (!primary && !enabled) drawRoundRect(Color.Black.copy(alpha = 0.25f), cornerRadius = r)
                    drawRoundRect(Ink.Soot, cornerRadius = r, style = Stroke(1.dp.toPx()))
                    bevel(if (primary || texture == Tex.Brass) 1.6f else 1f, sunk = pressed)
                },
        )
        Row(Modifier.offset(y = dy).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            if (glyph != null) Glyph(glyph, size = 22.dp, tint = ink)
            Text(label, style = (if (primary) Type.Title else Type.Label).copy(color = ink), textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
        }
    }
}

/**
 * The tide line. Water rises left to right (or bottom to top) and the waterline is a gentle wave.
 * Carries raid time (full = out of time) and every progress action: searching, extracting, healing.
 */
@Composable
fun TideGauge(frac: Float, modifier: Modifier = Modifier, vertical: Boolean = false, still: Boolean = false) {
    val reduce = rememberReduceMotion()
    val phase = remember { Animatable(0f) }
    LaunchedEffect(reduce, still) {
        if (reduce || still) return@LaunchedEffect
        phase.animateTo(1f, androidx.compose.animation.core.infiniteRepeatable(tween(3200, easing = androidx.compose.animation.core.LinearEasing)))
    }
    val ph = phase.value
    Canvas(modifier) {
        val f = frac.coerceIn(0f, 1f)
        val r = CornerRadius(2.dp.toPx())
        drawRoundRect(Ink.Soot, cornerRadius = r)
        val len = if (vertical) size.height else size.width
        val cross = if (vertical) size.width else size.height
        val level = len * f
        if (f > 0f) {
            val p = Path()
            val amp = (cross * 0.07f).coerceAtMost(2.5.dp.toPx())
            val steps = 24
            if (vertical) {
                val top = size.height - level
                p.moveTo(0f, size.height); p.lineTo(0f, top)
                for (i in 0..steps) { val x = size.width * i / steps; p.lineTo(x, top + sin((i / steps.toFloat() * 2f + ph * 2f) * PI.toFloat()) * amp) }
                p.lineTo(size.width, size.height)
            } else {
                p.moveTo(0f, 0f); p.lineTo(level, 0f)
                for (i in 0..steps) { val y = size.height * i / steps; p.lineTo(level + sin((i / steps.toFloat() * 2f + ph * 2f) * PI.toFloat()) * amp, y) }
                p.lineTo(0f, size.height)
            }
            p.close()
            drawPath(p, Ink.Tide)
            drawPath(p, Color.White.copy(alpha = 0.12f), style = Stroke(1.dp.toPx()))
        }
        // gauge ticks, always visible so the level reads without colour
        val ticks = 4
        for (i in 1..ticks) {
            val t = len * i / (ticks + 1)
            val tl = cross * if (i == (ticks + 1) / 2 + 1 || ticks % 2 == 0 && i == ticks / 2 + 1) 0.55f else 0.35f
            if (vertical) drawLine(Ink.Pewter, Offset(size.width - tl, size.height - t), Offset(size.width, size.height - t), 1.dp.toPx())
            else drawLine(Ink.Pewter, Offset(t, size.height - tl), Offset(t, size.height), 1.dp.toPx())
        }
        drawRoundRect(Ink.Pewter.copy(alpha = 0.8f), cornerRadius = r, style = Stroke(1.dp.toPx()))
    }
}

/** Sheet-steel tray with pressed cell lines. Children are placed in cell units by the caller. */
@Composable
fun GridTray(w: Int, h: Int, cell: Dp, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    val steel = tile(Tex.Steel)
    Box(
        modifier.size(cell * w + 4.dp, cell * h + 4.dp).drawBehind {
            val r = CornerRadius(Corner.toPx())
            well(steel)
            val c = cell.toPx(); val o = 2.dp.toPx()
            for (i in 0..w) { val x = o + i * c; drawLine(Color.Black.copy(alpha = 0.85f), Offset(x, o), Offset(x, o + h * c), 1.dp.toPx()); drawLine(Ink.Pewter.copy(alpha = 0.22f), Offset(x + 1.dp.toPx(), o), Offset(x + 1.dp.toPx(), o + h * c), 1.dp.toPx()) }
            for (j in 0..h) { val y = o + j * c; drawLine(Color.Black.copy(alpha = 0.85f), Offset(o, y), Offset(o + w * c, y), 1.dp.toPx()); drawLine(Ink.Pewter.copy(alpha = 0.22f), Offset(o, y + 1.dp.toPx()), Offset(o + w * c, y + 1.dp.toPx()), 1.dp.toPx()) }
            drawRoundRect(Ink.Soot, cornerRadius = r, style = Stroke(2.dp.toPx()))
        }.padding(2.dp),
        content = content,
    )
}

object IconCache {
    private val cache = LruCache<String, ImageBitmap>(80)
    fun get(ctx: android.content.Context, id: String): ImageBitmap? {
        cache.get(id)?.let { return it }
        val bmp = runCatching { ctx.assets.open("icons/$id.webp").use { BitmapFactory.decodeStream(it) } }.getOrNull()?.asImageBitmap() ?: return null
        cache.put(id, bmp)
        return bmp
    }
}

@Composable
fun rememberItemIcon(id: String): ImageBitmap? {
    val ctx = LocalContext.current
    return remember(id) { IconCache.get(ctx, id) }
}

/** The item as it sits in a tray: icon with a small shadow, a wax seal if found this raid, a stamped tag for counts. */
@Composable
fun ItemTile(stack: ItemStack, tag: String, modifier: Modifier = Modifier, selected: Boolean = false, lifted: Boolean = false, rotated: Boolean = stack.rotated) {
    val icon = rememberItemIcon(stack.def.id)
    Box(modifier.drawBehind {
        if (selected) drawRoundRect(Ink.Chalk, cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(2.dp.toPx()))
    }.padding(2.dp)) {
        if (icon != null) IconImage(icon, stack, if (rotated) 90f else 0f, lifted = lifted)
        else Text(stack.def.short, style = Type.Small, modifier = Modifier.align(Alignment.Center))
        if (stack.foundInRaid) WaxSeal(Modifier.align(Alignment.TopStart).padding(1.dp))
        if (tag.isNotEmpty()) StampedTag(tag, Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun IconImage(icon: ImageBitmap, stack: ItemStack, rot: Float, lifted: Boolean) {
    // Fit the icon inside the (possibly swapped) footprint; for a turned item, draw it in the unturned frame, then rotate.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val bw = maxWidth; val bh = maxHeight
        val iw = if (rot == 0f) bw else bh
        val ih = if (rot == 0f) bh else bw
        val d = if (lifted) 3.dp else 1.5.dp
        Box(Modifier.align(Alignment.Center).size(iw, ih).rotate(rot)) {
            Image(icon, null, Modifier.fillMaxSize().offset(d, d).alpha(0.4f), contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(Color.Black, BlendMode.SrcIn))
            Image(icon, stack.def.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}

/** Found in raid: a small scalloped wax seal. Shape (scallops) and the dot carry the meaning as well as the colour. */
@Composable
fun WaxSeal(modifier: Modifier = Modifier, size: Dp = 9.dp) {
    Canvas(modifier.size(size)) {
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val r = this.size.width / 2
        val p = Path()
        val lobes = 8
        for (i in 0..lobes * 6) {
            val a = i.toFloat() / (lobes * 6) * 2f * PI.toFloat()
            val rr = r * (0.82f + 0.18f * cos(a * lobes))
            val x = c.x + rr * cos(a); val y = c.y + rr * sin(a)
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        drawPath(p, Ink.Oxide)
        drawPath(p, Ink.Soot, style = Stroke(0.8.dp.toPx()))
        drawCircle(Ink.Soot.copy(alpha = 0.55f), r * 0.28f, c)
    }
}

/**
 * A modal sheet: a plate that arrives from below in 220 ms, ease-out, no bounce (instant with Remove animations).
 * Tapping the dim scene behind dismisses it.
 */
@Composable
fun Sheet(onDismiss: () -> Unit, width: Dp = 380.dp, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val reduce = rememberReduceMotion()
    val a = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) a.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
    Box(
        Modifier.fillMaxSize().background0(Color.Black.copy(alpha = 0.55f * a.value))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier.graphicsLayer { translationY = (1f - a.value) * 28.dp.toPx(); alpha = a.value }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) { Plate(Modifier.width(width), deep = true, content = content) }
    }
}

private fun Modifier.background0(c: Color) = this.drawBehind { drawRect(c) }


/** A steel well with no cell lines: where a single thing sits (an equipment slot, a held item). Lower than what is around it. */
@Composable
fun SteelWell(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    val steel = tile(Tex.Steel)
    Box(
        modifier.drawBehind {
            val r = CornerRadius(Corner.toPx())
            well(steel)
            drawRoundRect(Ink.Soot, cornerRadius = r, style = Stroke(2.dp.toPx()))
        }.padding(2.dp),
        content = content,
    )
}
