package com.blarkov.game.render

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.util.Log
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One picture in the atlas. The rectangle [x0]..[y1] is in tiles from the pivot; u, v are page coordinates. */
class Sprite(
    val name: String, val page: Int, val x0: Float, val y0: Float, val x1: Float, val y1: Float,
    val u0: Float, val v0: Float, val u1: Float, val v1: Float, val height: Float, private val anchors: Map<String, FloatArray>,
) {
    val missing get() = page < 0
    /** x and y in tiles from the pivot; a third number, where there is one, is a turn in degrees, clockwise. */
    fun anchor(name: String): FloatArray? = anchors[name]
}

class Anim(val frames: Array<Sprite>, val fps: Float, val loop: Boolean) {
    /** Frame for a position 0..1 in the animation. */
    fun at(phase: Float): Sprite = frames[frameIndex(phase, frames.size, loop)]
    fun atTime(seconds: Float): Sprite = at(seconds * fps / frames.size)
}

fun frameIndex(phase: Float, count: Int, loop: Boolean): Int =
    if (loop) Math.floorMod((phase * count).toInt() - (if (phase < 0f) 1 else 0), count) else (phase * count).toInt().coerceIn(0, count - 1)

/**
 * The names in atlas.json. Asking for something that is not there logs it once and gives a marker sprite, which draws as a
 * magenta checkerboard: a hole in the art must be seen, not skipped. Use [find] where absence is allowed.
 */
class Atlas(json: String, private val report: (String) -> Unit) {
    class Page(val albedo: String, val surface: String, val w: Int, val h: Int)

    val pages: List<Page>
    private val sprites = HashMap<String, Sprite>()
    private val anims = HashMap<String, Anim>()

    init {
        val root = Json.parseToJsonElement(json).jsonObject
        fun JsonObject.f(k: String) = getValue(k).jsonPrimitive.float
        fun JsonObject.s(k: String) = getValue(k).jsonPrimitive.content
        pages = root.getValue("pages").jsonArray.map { it.jsonObject }.map { Page(it.s("albedo"), it.s("surface"), it.f("w").toInt(), it.f("h").toInt()) }
        for ((name, e) in root.getValue("sprites").jsonObject) {
            val o = e.jsonObject
            val n = o.getValue("page").jsonPrimitive.int
            val p = pages[n]
            val ppt = o.f("ppt"); val x = o.f("x"); val y = o.f("y"); val w = o.f("w"); val h = o.f("h"); val px = o.f("px"); val py = o.f("py")
            val anchors = o["anchors"]?.jsonObject?.mapValues { (_, v) -> FloatArray(v.jsonArray.size) { v.jsonArray[it].jsonPrimitive.float } }.orEmpty()
            sprites[name] = Sprite(name, n, -px / ppt, -py / ppt, (w - px) / ppt, (h - py) / ppt, x / p.w, y / p.h, (x + w) / p.w, (y + h) / p.h, o.f("height"), anchors)
        }
        for ((name, e) in root["anims"]?.jsonObject.orEmpty()) {
            val o = e.jsonObject
            anims[name] = Anim(Array(o.getValue("frames").jsonArray.size) { sprite(o.getValue("frames").jsonArray[it].jsonPrimitive.content) }, o.f("fps"), o.getValue("loop").jsonPrimitive.boolean)
        }
    }

    fun find(name: String): Sprite? = sprites[name]
    fun findAnim(name: String): Anim? = anims[name]
    fun sprite(name: String): Sprite = sprites.getOrPut(name) { missing(name) }
    /** An animation, or a single picture of that name as a one-frame animation. */
    fun anim(name: String): Anim = anims.getOrPut(name) { Anim(arrayOf(sprite(name)), 1f, true) }

    private fun missing(name: String): Sprite {
        report("no sprite \"$name\" in the atlas; drawing a marker")
        return Sprite(name, -1, -MARKER, -MARKER, MARKER, MARKER, 0f, 0f, 1f, 1f, 1f, emptyMap())
    }

    private companion object { const val MARKER = 0.3f }
}

/** Reads assets. Debug builds look first in the app's `files/dev-assets` folder on the phone, so art can be tried without a build. */
class AssetSource(context: Context) {
    private val assets = context.assets
    private val dev: File? =
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) context.getExternalFilesDir("dev-assets")?.takeIf { it.isDirectory && !it.list().isNullOrEmpty() } else null

    init { if (dev != null) Log.w(GL_TAG, "using dev assets from $dev") }

    fun open(path: String): InputStream {
        val f = dev?.let { File(it, path) }
        return if (f != null && f.isFile) f.inputStream() else assets.open(path)
    }

    /** Pixels exactly as stored: alpha is not multiplied in, because in surface images it is data. Null if there is no such file. */
    fun image(path: String): Bitmap? {
        val stream = try { open(path) } catch (_: FileNotFoundException) { return null }
        val o = BitmapFactory.Options().apply {
            inPremultiplied = false; inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }
        return stream.use { BitmapFactory.decodeStream(it, null, o) } ?: run { Log.e(GL_TAG, "cannot decode $path"); null }
    }
}

/** Uploads and frees the bitmap. [levels] above 1 builds mipmaps. */
fun uploadTexture(b: Bitmap, srgb: Boolean, levels: Int): Int {
    val t = newTexture(if (levels > 1) GL_LINEAR_MIPMAP_LINEAR else GL_LINEAR)
    glTexStorage2D(GL_TEXTURE_2D, levels, if (srgb) GL_SRGB8_ALPHA8 else GL_RGBA8, b.width, b.height)
    GLUtils.texSubImage2D(GL_TEXTURE_2D, 0, 0, 0, b, GL_RGBA, GL_UNSIGNED_BYTE)
    if (levels > 1) glGenerateMipmap(GL_TEXTURE_2D)
    GlStats.uploads++; GlStats.uploadBytes += b.byteCount.toLong() * (if (levels > 1) 4 else 3) / 3
    b.recycle()
    return t
}

/** Draws atlas sprites in the order they are given, switching page only when it has to. */
class SpriteBatch(private val program: Program) {
    private val quads = QuadBatch(512, "sprite batch")
    private var albedo = IntArray(0)
    private var surface = IntArray(0)
    private var page = -1
    var opacity = 1f
    /** Extra brightness for hostile people in view. */
    var lift = 0f

    fun setPages(albedo: IntArray, surface: IntArray) { this.albedo = albedo; this.surface = surface }

    fun draw(s: Sprite, x: Float, y: Float, cos: Float, sin: Float, scale: Float = 1f, height: Float = s.height, emissive: Float = 1f, tint: Float = 1f) {
        if (opacity <= 0.004f) return
        GlStats.fillSprites += (s.x1 - s.x0) * (s.y1 - s.y0) * scale * scale
        if (!s.missing && s.page != page) { flush(); page = s.page }
        quads.add(
            x, y, cos, sin, s.x0 * scale, s.y0 * scale, s.x1 * scale, s.y1 * scale, s.u0, s.v0, s.u1, s.v1,
            tint, tint, tint, opacity, height, emissive, lift, if (s.missing) 1f else 0f,
        )
    }

    fun flush() {
        if (quads.count == 0) return
        program.use()
        program.texture("uAlbedo", 0, if (page >= 0) albedo[page] else 0)
        program.texture("uSurface", 1, if (page >= 0) surface[page] else 0)
        quads.draw()
    }
}
