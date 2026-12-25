package com.blarkov.game.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LightingColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.blarkov.game.core.Mood
import com.blarkov.game.core.Station
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * The cottage, put together the way art/ui/compose.py puts it together (docs/SCREENS.md 7): the window's weather, the room,
 * the stations that are built, and the light the window adds to them, tinted by the mood. Baked once per level or mood change.
 */
object HideoutArt {
    const val W = 2560
    const val H = 1440

    /** Drawn first to last. */
    val ORDER = listOf(Station.BENCH, Station.STOVE, Station.RADIO, Station.STRONGBOX, Station.SHELVES)

    /** The window's light: colour and strength per mood. */
    fun tint(m: Mood): Pair<Int, Float> = when (m) {
        Mood.LOW_TIDE -> 0xC9C4AC to 0.75f
        Mood.EBB_RAIN -> 0x9FB0B8 to 0.55f
        Mood.FRET -> 0xB9C6C6 to 0.80f
        Mood.LAST_LIGHT -> 0xFF9E5E to 0.80f
        Mood.DEAD_WATER -> 0x7F9BC8 to 0.40f
    }

    class Meta(val window: FloatArray, val lamp: Offset, val anchor: Map<Station, Offset>, val at: Map<String, FloatArray>)

    private var meta: Meta? = null

    fun meta(ctx: Context): Meta = meta ?: run {
        val j = JSONObject(ctx.assets.open("ui/hideout/hideout.json").use { it.readBytes().decodeToString() })
        fun arr(a: org.json.JSONArray) = FloatArray(a.length()) { a.getDouble(it).toFloat() }
        val an = j.getJSONObject("anchor"); val at = j.getJSONObject("at")
        val lamp = arr(j.getJSONArray("lamp"))
        Meta(
            arr(j.getJSONArray("window")), Offset(lamp[0], lamp[1]),
            Station.values().associateWith { s -> arr(an.getJSONArray(s.key)).let { Offset(it[0], it[1]) } },
            at.keys().asSequence().associateWith { arr(at.getJSONArray(it)) },
        ).also { meta = it }
    }

    /** [scene] is the finished picture; [fire] is added on top and flickers (null until the stove is built). */
    class Baked(val scene: ImageBitmap, val fire: ImageBitmap?, val fireAt: FloatArray?, val meta: Meta)

    private fun load(ctx: Context, path: String): Bitmap? =
        runCatching { ctx.assets.open(path).use { BitmapFactory.decodeStream(it) } }.getOrNull()

    /** The last picture made, so the stash, the traders and the deploy screen do not bake the same room again behind their plates. */
    @Volatile private var last: Pair<String, Baked>? = null

    fun cached(key: String): Baked? = last?.takeIf { it.first == key }?.second

    fun key(levels: Map<Station, Int>, mood: Mood) = levels.entries.sortedBy { it.key.ordinal }.joinToString { "${it.key.key}${it.value}" } + mood.id

    fun bake(ctx: Context, levels: Map<Station, Int>, mood: Mood): Baked {
        cached(key(levels, mood))?.let { return it }
        val m = meta(ctx)
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(0xFF000000.toInt())
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        // The window: its weather, cropped to fill the box.
        load(ctx, "ui/window_${mood.id}.webp")?.let { v ->
            val ww = (m.window[2] * W).roundToInt(); val hh = (m.window[3] * H).roundToInt()
            val k = maxOf(ww / v.width.toFloat(), hh / v.height.toFloat())
            val sw = (ww / k).roundToInt().coerceAtMost(v.width); val sh = (hh / k).roundToInt().coerceAtMost(v.height)
            val sx = (v.width - sw) / 2; val sy = (v.height - sh) / 2
            val x = (m.window[0] * W).roundToInt(); val y = (m.window[1] * H).roundToInt()
            c.drawBitmap(v, Rect(sx, sy, sx + sw, sy + sh), Rect(x, y, x + ww, y + hh), paint)
            v.recycle()
        }
        // Glow is drawn on its own black sheet, then added to the picture through the mood's tint.
        val glow = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val g = Canvas(glow)
        g.drawColor(0xFF000000.toInt())

        fun layer(name: String, at: FloatArray?, to: Canvas) {
            val b = load(ctx, "ui/hideout/$name.webp") ?: return
            val x = ((at?.get(0) ?: 0f) * W).roundToInt(); val y = ((at?.get(1) ?: 0f) * H).roundToInt()
            to.drawBitmap(b, x.toFloat(), y.toFloat(), paint)
            b.recycle()
        }
        layer("room", null, c); layer("room_w", null, g)
        for (s in ORDER) {
            val lv = levels[s] ?: 0
            if (lv <= 0) continue
            layer("${s.key}$lv", m.at["${s.key}$lv"], c)
            layer("${s.key}${lv}_w", m.at["${s.key}$lv"], g)
        }
        val (rgb, strength) = tint(mood)
        fun ch(shift: Int) = (((rgb shr shift) and 0xFF) * strength).roundToInt().coerceIn(0, 255)
        val add = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
            colorFilter = LightingColorFilter((0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0), 0)
        }
        c.drawBitmap(glow, 0f, 0f, add)
        glow.recycle()

        val stove = levels[Station.STOVE] ?: 0
        val fire = if (stove > 0) load(ctx, "ui/hideout/fire$stove.webp") else null
        return Baked(out.asImageBitmap(), fire?.asImageBitmap(), if (stove > 0) m.at["fire$stove"] else null, m)
            .also { last = key(levels, mood) to it }
    }
}

/** The cottage for these levels and this mood, null while it is being put together. */
@Composable
fun rememberHideoutBake(levels: Map<Station, Int>, mood: Mood): HideoutArt.Baked? {
    val ctx = LocalContext.current.applicationContext
    val key = HideoutArt.key(levels, mood)
    val baked by produceState(HideoutArt.cached(key), key) {
        value = withContext(Dispatchers.Default) { HideoutArt.bake(ctx, levels, mood) }
    }
    return baked
}
