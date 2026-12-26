package com.blarkov.game.ui.theme

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Soot on paper, and the second ink for what is less important (docs/SCREENS.md 2). */
object Paper {
    val Ink1 = Ink.Soot
    val Ink2 = Color(0xFF4E4636)
    val Body = Type.Body.copy(color = Ink1)
    val Small = Type.Note.copy(color = Ink2)
    val Title = Type.Title.copy(color = Ink1)
    val Label = Type.Label.copy(color = Ink1)
}

// ── Pictures ───────────────────────────────────────────────────────────────

/** Scenes, portraits and the chart from `assets/ui`. Decoding is off the main thread; small ones are kept. */
object UiArt {
    private val cache = object : LruCache<String, ImageBitmap>(40 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun load(ctx: Context, path: String, sample: Int = 1): ImageBitmap? {
        val key = "$path@$sample"
        cache.get(key)?.let { return it }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = runCatching { ctx.assets.open(path).use { BitmapFactory.decodeStream(it, null, opts) } }.getOrNull()?.asImageBitmap() ?: return null
        cache.put(key, bmp)
        return bmp
    }

    fun json(ctx: Context, path: String): org.json.JSONObject? =
        runCatching { ctx.assets.open(path).use { org.json.JSONObject(it.readBytes().decodeToString()) } }.getOrNull()
}

/** A picture from `assets/ui` (e.g. "ui/title_far.webp"), null until it has been read. */
@Composable
fun rememberUiBitmap(path: String, sample: Int = 1): ImageBitmap? {
    val ctx = LocalContext.current
    val s by produceState<ImageBitmap?>(null, path, sample) { value = withContext(Dispatchers.IO) { UiArt.load(ctx, path, sample) } }
    return s
}

/** A stencil glyph (`drawable-nodpi/glyph_<name>`), white, tinted by [tint]. [description] is for screen readers; leave it off when a word sits beside it. */
@Composable
fun Glyph(name: String, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = Ink.Chalk, description: String? = null) {
    val ctx = LocalContext.current
    val id = remember(name) { ctx.resources.getIdentifier("glyph_$name", "drawable", ctx.packageName) }
    if (id == 0) { Box(modifier.size(size)); return }
    Image(
        painterResource(id), description, modifier.size(size).let { if (description == null) it else it.semantics { contentDescription = description } },
        contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(tint),
    )
}

// ── Refusals and notices ───────────────────────────────────────────────────

/** All refusals in all menus use one enamel strip at the foot for 2.5 s. */
@Stable
class Notices {
    var text by mutableStateOf<String?>(null)
    var serial by mutableIntStateOf(0)
    /** Whether the last line was a refusal (it gets the refusal sound) or only information. */
    var refusal = true
        private set
    fun say(t: String, refusal: Boolean = true) { text = t; this.refusal = refusal; serial++ }
}

val LocalNotices = staticCompositionLocalOf { Notices() }

private const val NOTICE_MS = 2500L

@Composable
fun NoticeStrip(notices: Notices, modifier: Modifier = Modifier) {
    val t = notices.text
    val serial = notices.serial
    val fb = LocalFeedback.current
    LaunchedEffect(serial) { if (serial > 0 && notices.refusal) fb.deny() }
    LaunchedEffect(serial) { delay(NOTICE_MS); if (notices.serial == serial) notices.text = null }
    if (t != null) Plate(modifier.defaultMinSize(minHeight = 40.dp), deep = true, fixings = false, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        Text(t, style = Type.Label, modifier = Modifier.semantics { contentDescription = t })
    }
}

// ── Motion ─────────────────────────────────────────────────────────────────

/** Plates arrive with weight: drop 14 dp in 220 ms, ease out, 40 ms apart. Nothing moves when Remove animations is on. */
@Composable
fun Modifier.arrives(index: Int = 0): Modifier {
    val reduce = rememberReduceMotion()
    val a = remember { Animatable(if (reduce) 1f else 0f) }
    val fb = LocalFeedback.current
    LaunchedEffect(Unit) {
        if (reduce) return@LaunchedEffect
        delay(index * 40L)
        a.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        if (index == 0) fb.thunk()
    }
    return graphicsLayer { translationY = -(1f - a.value) * 14.dp.toPx(); alpha = a.value }
}

/** A number that counts to its new value in 400 ms. */
@Composable
fun countedMarks(target: Int): Int {
    val reduce = rememberReduceMotion()
    return animateIntAsState(target, if (reduce) tween(0) else tween(400, easing = LinearEasing), label = "marks").value
}

/** The thing the Authority stamped: it comes down from 1.25 to 1.0 and the paper shakes once. */
@Composable
fun Stamp(text: String, color: Color, modifier: Modifier = Modifier, angle: Float = -4f, scale: Float = 1f, sound: String = "deploy") {
    val reduce = rememberReduceMotion()
    val a = remember { Animatable(if (reduce) 1f else 0f) }
    val fb = LocalFeedback.current
    LaunchedEffect(Unit) { if (!reduce) { a.animateTo(1f, tween(160, easing = FastOutSlowInEasing)); fb.stamp(sound) } }
    Box(
        modifier.graphicsLayer { val k = 1.25f - 0.25f * a.value; scaleX = k; scaleY = k; alpha = a.value }.rotate(angle)
            .drawBehind { drawRoundRect(color, cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(3.dp.toPx())) }
            .padding(horizontal = 12.dp * scale, vertical = 4.dp * scale),
    ) { Text(text, style = Type.Heading.copy(color = color, fontSize = Type.Heading.fontSize * scale, lineHeight = Type.Heading.lineHeight * scale)) }
}

// ── Plates ─────────────────────────────────────────────────────────────────

/** A sheet of paper lying on timber, turned a little (0.6 degrees at most). Text on it is Soot. */
@Composable
fun PaperPlate(modifier: Modifier = Modifier, turn: Float = 0f, contentPadding: PaddingValues = PaddingValues(12.dp), content: @Composable BoxScope.() -> Unit) {
    Plate(modifier.rotate(turn.coerceIn(-0.6f, 0.6f)), texture = Tex.Paper, fixings = false, contentPadding = contentPadding, content = content)
}

/** A small brass label you can press: tabs, counts, level tags. 48 dp high. */
@Composable
fun BrassTab(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, count: Int = 0) {
    val fb = LocalFeedback.current
    val brass = tile(Tex.Brass)
    Box(
        modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).clickable(role = Role.Tab, interactionSource = remember { MutableInteractionSource() }, indication = null) { fb.tick(); onClick() }
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.matchParentSize().padding(top = if (selected) 0.dp else 4.dp).drawBehind {
                val r = CornerRadius(3.dp.toPx())
                if (selected) castShadow(4.dp)
                drawRoundRect(brass, cornerRadius = r)
                if (selected) drawRoundRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.24f), 0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.16f)), cornerRadius = r)
                else drawRoundRect(Color.Black.copy(alpha = 0.42f), cornerRadius = r)
                drawRoundRect(Ink.Soot, cornerRadius = r, style = Stroke(1.dp.toPx()))
                bevel(if (selected) 1.6f else 0.5f)
            },
        )
        Row(Modifier.padding(horizontal = 14.dp).padding(top = if (selected) 0.dp else 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Soot on the shaded brass of a tab that is not selected was 2.5:1; chalk on it is well over 4.5:1.
            Text(label, style = Type.Label.copy(color = if (selected) Ink.Soot else Ink.Chalk))
            if (count > 0) Box(Modifier.size(22.dp).background(Ink.Soot, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) { Text("$count", style = Type.Tag.copy(color = Ink.Chalk)) }
        }
    }
}

/** What a [Notices] strip, the haptics and the sound hooks add to the kit: see [Feedback]. */
fun TextStyle.on(c: Color) = copy(color = c)
