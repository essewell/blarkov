package com.blarkov.game.render

import android.graphics.Bitmap
import android.opengl.GLES30.*
import android.util.Log
import com.blarkov.game.core.GameMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.LinkedBlockingQueue
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Baked map pictures, 8 x 8 tiles each, streamed round the camera. A loader thread reads and decodes; the game thread
 * uploads at most one chunk per frame, so nothing waits. Also loads the atlas pages, since that is the same work.
 */
class MapChunks(private val map: GameMap, private val source: AssetSource, private val atlas: Atlas) {
    enum class State { ABSENT, LOADING, READY, MISSING }

    class Chunk(val dir: String, val cx: Int, val cy: Int) {
        var state = State.ABSENT
        var albedo = 0
        var surface = 0
        /** Fades in after loading. */
        var age = 0f
        var lastUsed = 0
    }

    /** Decoded pictures on their way to the GPU: a chunk, or an atlas page when [chunk] is null. */
    private class Loaded(val chunk: Chunk?, val page: Int, val a: Bitmap?, val s: Bitmap?)

    val cols = (map.w + TILES - 1) / TILES
    val rows = (map.h + TILES - 1) / TILES
    private val ground = Array(cols * rows) { Chunk("ground", it % cols, it / cols) }
    /** Null where there is no roof. */
    private val roof = Array(cols * rows) { i -> Chunk("roof", i % cols, i / cols).takeIf { c -> map.roofs.any { touches(c, it.x, it.y, it.w, it.h) } } }
    private val requests = LinkedBlockingQueue<Runnable>()
    private val done = ConcurrentLinkedQueue<Loaded>()
    private val reported = HashSet<String>()
    private val pageAlbedo = IntArray(atlas.pages.size)
    private val pageSurface = IntArray(atlas.pages.size)
    private var pagesLeft = atlas.pages.size
    private var frame = 0
    private var resident = 0
    private var pending = 0
    @Volatile private var closed = false
    private val worker = Thread({ work() }, "blarkov-loader").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true; start() }

    init {
        for ((i, p) in atlas.pages.withIndex()) requests += Runnable { done += Loaded(null, i, source.image("sprites/${p.albedo}"), source.image("sprites/${p.surface}")) }
    }

    /** True once the sprites and everything asked for so far is on the GPU. */
    val settled get() = pagesLeft == 0 && pending == 0
    val status get() = "pages left $pagesLeft, chunks pending $pending, resident $resident, queued ${requests.size}, loader ${if (worker.isAlive) "alive" else "DEAD"}"

    private fun touches(c: Chunk, x: Int, y: Int, w: Int, h: Int) =
        x < (c.cx + 1) * TILES && x + w > c.cx * TILES && y < (c.cy + 1) * TILES && y + h > c.cy * TILES

    private fun work() {
        while (!closed) try { requests.take().run() } catch (_: InterruptedException) { return } catch (e: Exception) { Log.e(GL_TAG, "loader", e) }
    }

    /** Asks for what the view needs plus a margin, uploads one finished picture, drops what has not been used longest. */
    fun update(left: Float, top: Float, w: Float, h: Float, sprites: SpriteBatch, dt: Float) {
        frame++
        val x0 = max(0, floor((left - MARGIN) / TILES).toInt()); val x1 = min(cols - 1, floor((left + w + MARGIN) / TILES).toInt())
        val y0 = max(0, floor((top - MARGIN) / TILES).toInt()); val y1 = min(rows - 1, floor((top + h + MARGIN) / TILES).toInt())
        for (y in y0..y1) for (x in x0..x1) { need(ground[y * cols + x], dt); roof[y * cols + x]?.let { need(it, dt) } }
        val l = done.poll() ?: return
        val c = l.chunk
        if (c == null) {
            if (l.a == null || l.s == null) Log.e(GL_TAG, "atlas page ${l.page} is missing or broken")
            pageAlbedo[l.page] = l.a?.let { uploadTexture(it, true, 2) } ?: 0
            pageSurface[l.page] = l.s?.let { uploadTexture(it, false, 2) } ?: 0
            if (--pagesLeft == 0) sprites.setPages(pageAlbedo, pageSurface)
            return
        }
        pending--
        if (l.a == null || l.s == null) {
            c.state = State.MISSING
            if (reported.add(c.dir)) Log.e(GL_TAG, "no map picture map/${c.dir}_a/${c.cx}_${c.cy}.webp (or its _s); drawing a checkerboard. Others are not reported")
            l.a?.recycle(); l.s?.recycle()
            return
        }
        c.albedo = uploadTexture(l.a, true, MIPS); c.surface = uploadTexture(l.s, false, MIPS)
        c.state = State.READY; c.age = 0f
        if (++resident > MAX_RESIDENT) evict()
    }

    private fun need(c: Chunk, dt: Float) {
        c.lastUsed = frame; c.age += dt
        if (c.state != State.ABSENT) return
        c.state = State.LOADING; pending++
        requests += Runnable { done += Loaded(c, -1, source.image("map/${c.dir}_a/${c.cx}_${c.cy}.webp"), source.image("map/${c.dir}_s/${c.cx}_${c.cy}.webp")) }
    }

    private fun evict() {
        var old: Chunk? = null
        for (i in ground.indices) for (c in arrayOf(ground[i], roof[i])) if (c != null && c.state == State.READY && c.lastUsed < frame && (old == null || c.lastUsed < old.lastUsed)) old = c
        val c = old ?: return
        glDeleteTextures(2, intArrayOf(c.albedo, c.surface), 0)
        c.state = State.ABSENT; c.albedo = 0; c.surface = 0; resident--
    }

    fun ground(cx: Int, cy: Int): Chunk? = if (cx in 0 until cols && cy in 0 until rows) ground[cy * cols + cx] else null
    fun roof(cx: Int, cy: Int): Chunk? = if (cx in 0 until cols && cy in 0 until rows) roof[cy * cols + cx] else null

    fun close() { closed = true; worker.interrupt() }

    companion object {
        const val TILES = 8
        private const val MARGIN = 5f
        private const val MIPS = 3
        /** About 2.7 MB each. The widest view plus margin touches 32 ground chunks. */
        private const val MAX_RESIDENT = 56
    }
}
