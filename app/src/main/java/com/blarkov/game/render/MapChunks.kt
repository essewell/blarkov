package com.blarkov.game.render

import android.graphics.Bitmap
import android.opengl.GLUtils
import android.opengl.GLES30.*
import android.util.Log
import com.blarkov.game.core.GameMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Baked map pictures, 8 x 8 tiles each, streamed round the camera. A loader thread reads and decodes; the game thread
 * uploads one picture per frame (half a chunk), so nothing waits. Also loads the atlas pages, since that is the same work.
 *
 * Memory: at most [BUDGET_MB] of chunk textures are kept (and 64 pairs is more than the widest view needs), the least
 * recently seen go first, and a texture taken off a chunk is reused for the next one instead of freed and made again.
 * Pictures in view are never taken away, so a view wider than the budget overshoots rather than flickers.
 */
class MapChunks(private val map: GameMap, private val source: AssetSource, private val atlas: Atlas) {
    enum class State { ABSENT, LOADING, READY, MISSING }

    class Chunk(val dir: String, val cx: Int, val cy: Int) {
        var state = State.ABSENT
        var albedo = 0
        var surface = 0
        /** Fades in after loading. */
        var age = 0f
        /** The last frame it was near the view; the loader thread reads it too. */
        @Volatile var lastUsed = 0
        /** The last frame it was in the view itself, not only in the margin. The loader serves these first. */
        @Volatile var inView = 0
    }

    /** Decoded pictures on their way to the GPU: a chunk, or an atlas page when [chunk] is null. */
    private class Loaded(val chunk: Chunk?, val page: Int, val a: Bitmap?, val s: Bitmap?, val dropped: Boolean = false)

    val cols = (map.w + TILES - 1) / TILES
    val rows = (map.h + TILES - 1) / TILES
    private val ground = Array(cols * rows) { Chunk("ground", it % cols, it / cols) }
    /** Null where there is no roof. */
    private val roof = Array(cols * rows) { i -> Chunk("roof", i % cols, i / cols).takeIf { c -> map.roofs.any { touches(c, it.x, it.y, it.w, it.h) } } }
    /** What the loader thread has to do, in order. Atlas pages (no chunk) and pictures in view are taken before the rest, so a slow phone loads what is on the screen first. */
    private class Task(val chunk: Chunk?, val run: Runnable)
    private val requests = ArrayList<Task>()
    private val requestLock = ReentrantLock()
    private val requestAdded = requestLock.newCondition()
    private val done = ConcurrentLinkedQueue<Loaded>()
    private val reported = HashSet<String>()
    private val viewBox = IntArray(4)
    private val nearBox = IntArray(4)
    private val spareAlbedo = ArrayDeque<Int>()
    private val spareSurface = ArrayDeque<Int>()
    private var madeAlbedo = 0
    private var madeSurface = 0
    /** The chunk whose albedo is up and whose surface picture is next. */
    private var staged: Loaded? = null
    private val pageAlbedo = IntArray(atlas.pages.size)
    private val pageSurface = IntArray(atlas.pages.size)
    private var pagesLeft = atlas.pages.size
    @Volatile private var frame = 0
    private var resident = 0
    private var pending = 0
    /** The most chunks that were waiting at once: the other half of how far loading has got. */
    @Volatile private var peakPending = 0
    private val pagesTotal = atlas.pages.size
    @Volatile private var closed = false
    /** How many pictures one frame may upload when something in view is still missing (otherwise one). The tour build raises it. */
    @JvmField var burst = BURST_PICTURES
    private val worker = Thread({ work() }, "blarkov-loader").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true; start() }

    init {
        for ((i, p) in atlas.pages.withIndex()) enqueue(Task(null, Runnable { done += Loaded(null, i, source.image("sprites/${p.albedo}"), source.image("sprites/${p.surface}")) }))
    }

    /** True once the sprites and everything asked for so far is on the GPU. */
    val settled get() = pagesLeft == 0 && pending == 0 && staged == null
    /** 0..1: sprite pages up, then the chunks asked for. Read from the screen while the GL thread loads. */
    val loadFrac: Float get() = if (settled) 1f else {
        val pages = (pagesTotal - pagesLeft) / pagesTotal.coerceAtLeast(1).toFloat()
        val peak = peakPending
        val chunksDone = if (peak == 0) 0f else (peak - pending).coerceAtLeast(0) / peak.toFloat()
        (pages * 0.5f + chunksDone * 0.5f).coerceIn(0f, 0.99f)
    }
    val status get() = "pages left $pagesLeft, chunks pending $pending, resident $resident, queued ${requests.size}, loader ${if (worker.isAlive) "alive" else "DEAD"}"
    /** Chunk textures on the GPU, in use or kept for reuse, in megabytes. */
    val textureMB get() = (madeAlbedo + madeSurface) * PICTURE_BYTES / (1024 * 1024)

    private fun touches(c: Chunk, x: Int, y: Int, w: Int, h: Int) =
        x < (c.cx + 1) * TILES && x + w > c.cx * TILES && y < (c.cy + 1) * TILES && y + h > c.cy * TILES

    private fun work() {
        while (!closed) try { nextTask().run() } catch (_: InterruptedException) { return } catch (e: Exception) { Log.e(GL_TAG, "loader", e) }
    }

    private fun nextTask(): Runnable = requestLock.withLock {
        while (requests.isEmpty()) requestAdded.await()
        val seen = frame - 1
        val first = requests.indexOfFirst { it.chunk == null || it.chunk.inView >= seen }
        requests.removeAt(if (first >= 0) first else 0).run
    }

    private fun enqueue(t: Task) = requestLock.withLock { requests += t; requestAdded.signal() }

    /**
     * Asks for what the view needs plus a margin that reaches further the way the camera is moving ([vx], [vy] tiles per second),
     * uploads one finished picture, drops what has not been used longest. What is in view is asked for first.
     */
    fun update(left: Float, top: Float, w: Float, h: Float, sprites: SpriteBatch, dt: Float, vx: Float = 0f, vy: Float = 0f) {
        frame++
        val view = reach(left, top, w, h, 0f, 0f, 0f, viewBox)
        val near = reach(left, top, w, h, MARGIN, vx, vy, nearBox)
        for (y in max(0, near[1])..min(rows - 1, near[3])) for (x in max(0, near[0])..min(cols - 1, near[2])) {
            touch(x, y, dt, x in view[0]..view[2] && y in view[1]..view[3])
        }
        mirrored(left, top, w, h, dt)
        val hurry = missingInView() > 0
        repeat(if (hurry) burst else 1) { if (!step(sprites)) return }
    }

    /** The ground beyond the map edge is the ground just inside it, folded back: those chunks are asked for as well, and drawn as in view. */
    private fun mirrored(left: Float, top: Float, w: Float, h: Float, dt: Float) {
        val mw = map.w.toFloat(); val mh = map.h.toFloat()
        val x0 = left - MARGIN; val x1 = left + w + MARGIN; val y0 = top - MARGIN; val y1 = top + h + MARGIN
        if (x0 >= 0f && x1 <= mw && y0 >= 0f && y1 <= mh) return
        val xs = folded(x0, x1, mw, foldedX); val ys = folded(y0, y1, mh, foldedY)
        for (y in floor(ys[0] / TILES).toInt()..floor((ys[1] - 1e-3f) / TILES).toInt()) for (x in floor(xs[0] / TILES).toInt()..floor((xs[1] - 1e-3f) / TILES).toInt()) {
            if (x in 0 until cols && y in 0 until rows) need(ground[y * cols + x], dt, true)
        }
    }

    /** The part of [0, size] that [lo, hi] shows, once the map is folded back at both ends: the way in, and the way across a border. */
    private fun folded(lo: Float, hi: Float, size: Float, out: FloatArray): FloatArray {
        val a = if (hi > size) min(max(lo, 0f), 2f * size - hi) else max(lo, 0f)
        val b = if (lo < 0f) max(min(hi, size), -lo) else min(hi, size)
        return out.also { it[0] = max(a, 0f); it[1] = min(b, size) }
    }
    private val foldedX = FloatArray(2)
    private val foldedY = FloatArray(2)

    /** Ground chunks (not roofs) of the view that are not up yet: what a player would see as a hole. */
    fun missingInView(): Int {
        var n = 0
        for (y in max(0, viewBox[1])..min(rows - 1, viewBox[3])) for (x in max(0, viewBox[0])..min(cols - 1, viewBox[2])) {
            if (ground[y * cols + x].state != State.READY) n++
        }
        return n
    }

    /** Uploads one picture. False when there was nothing to do. */
    private fun step(sprites: SpriteBatch): Boolean {
        staged?.let { finish(it); staged = null; return true }
        var l = done.poll() ?: return false
        // The camera has moved on: asked for again when it is needed. Otherwise a slow phone holds a megabyte for every picture it is behind.
        while (l.dropped || l.chunk?.let(::passed) == true) {
            l.chunk?.state = State.ABSENT; pending--
            l.a?.recycle(); l.s?.recycle()
            l = done.poll() ?: return false
        }
        val c = l.chunk
        if (c == null) {
            if (l.a == null || l.s == null) Log.e(GL_TAG, "atlas page ${l.page} is missing or broken")
            pageAlbedo[l.page] = l.a?.let { uploadTexture(it, true, 2) } ?: 0
            pageSurface[l.page] = l.s?.let { uploadTexture(it, false, 2) } ?: 0
            if (--pagesLeft == 0) sprites.setPages(pageAlbedo, pageSurface)
            return true
        }
        pending--
        if (l.a == null || l.s == null) {
            c.state = State.MISSING
            if (reported.add(c.dir)) Log.e(GL_TAG, "no map picture map/${c.dir}_a/${c.cx}_${c.cy}.webp (or its _s); drawing a checkerboard. Others are not reported")
            l.a?.recycle(); l.s?.recycle()
            return true
        }
        c.albedo = put(l.a, true)
        staged = l
        return true
    }

    /** The second half of a chunk, a frame after the first. */
    private fun finish(l: Loaded) {
        val c = l.chunk ?: return
        val s = l.s ?: return
        c.surface = put(s, false)
        c.state = State.READY; c.age = 0f; resident++
    }

    private fun touch(x: Int, y: Int, dt: Float, visible: Boolean) { need(ground[y * cols + x], dt, visible); roof[y * cols + x]?.let { need(it, dt, visible) } }

    /** The texture for a picture, reused if one is spare; the least recently seen chunk gives up its pair when the budget is spent. */
    private fun put(b: Bitmap, srgb: Boolean): Int {
        val spare = if (srgb) spareAlbedo else spareSurface
        if (spare.isEmpty() && (if (srgb) madeAlbedo else madeSurface) >= MAX_PAIRS) evict()
        val t = spare.removeLastOrNull() ?: newPicture(srgb)
        glBindTexture(GL_TEXTURE_2D, t)
        GLUtils.texSubImage2D(GL_TEXTURE_2D, 0, 0, 0, b, GL_RGBA, GL_UNSIGNED_BYTE)
        GlStats.uploads++; GlStats.uploadBytes += b.byteCount
        b.recycle()
        return t
    }

    private fun newPicture(srgb: Boolean): Int {
        val t = newTexture(GL_LINEAR)
        glTexStorage2D(GL_TEXTURE_2D, 1, if (srgb) GL_SRGB8_ALPHA8 else GL_RGBA8, CHUNK_PX, CHUNK_PX)
        if (srgb) madeAlbedo++ else madeSurface++
        return t
    }

    /** Gives a texture back: kept for the next chunk, or freed if the budget was overshot. */
    private fun give(t: Int, srgb: Boolean) {
        if (t == 0) return
        val over = (if (srgb) madeAlbedo else madeSurface) > MAX_PAIRS
        if (!over) { (if (srgb) spareAlbedo else spareSurface).addLast(t); return }
        glDeleteTextures(1, intArrayOf(t), 0)
        if (srgb) madeAlbedo-- else madeSurface--
    }

    /** Every chunk picture goes, in view or not. For when the system wants memory back; what is in view loads again. */
    fun dropAll() {
        for (i in ground.indices) { if (ground[i].state == State.READY) release(ground[i]); roof[i]?.let { if (it.state == State.READY) release(it) } }
        val left = ArrayList<Int>(); left += spareAlbedo; left += spareSurface
        if (left.isNotEmpty()) glDeleteTextures(left.size, left.toIntArray(), 0)
        spareAlbedo.clear(); spareSurface.clear(); madeAlbedo = 0; madeSurface = 0
        staged?.let { st -> st.chunk?.let { c -> if (c.albedo != 0) glDeleteTextures(1, intArrayOf(c.albedo), 0); c.albedo = 0; c.state = State.ABSENT }; st.s?.recycle() }
        staged = null
    }

    private fun release(c: Chunk) {
        give(c.albedo, true); give(c.surface, false)
        c.state = State.ABSENT; c.albedo = 0; c.surface = 0; resident--
    }

    private fun need(c: Chunk, dt: Float, visible: Boolean) {
        c.lastUsed = frame; c.age += dt
        if (visible) c.inView = frame
        if (c.state != State.ABSENT) return
        c.state = State.LOADING; pending++; if (pending > peakPending) peakPending = pending
        enqueue(Task(c, Runnable {
            done += if (passed(c)) Loaded(c, -1, null, null, dropped = true)
            else Loaded(c, -1, source.image("map/${c.dir}_a/${c.cx}_${c.cy}.webp"), source.image("map/${c.dir}_s/${c.cx}_${c.cy}.webp"))
        }))
    }

    /** No longer near the view: not asked for in this frame or the one before. */
    private fun passed(c: Chunk) = c.lastUsed < frame - 1

    private fun evict() {
        var old: Chunk? = null
        for (i in ground.indices) {
            val g = ground[i]; val r = roof[i]
            if (g.state == State.READY && g.lastUsed < frame && (old == null || g.lastUsed < old.lastUsed)) old = g
            if (r != null && r.state == State.READY && r.lastUsed < frame && (old == null || r.lastUsed < old.lastUsed)) old = r
        }
        old?.let { release(it) }
    }

    fun ground(cx: Int, cy: Int): Chunk? = if (cx in 0 until cols && cy in 0 until rows) ground[cy * cols + cx] else null
    fun roof(cx: Int, cy: Int): Chunk? = if (cx in 0 until cols && cy in 0 until rows) roof[cy * cols + cx] else null

    fun close() { closed = true; worker.interrupt() }

    companion object {
        const val TILES = 8
        /** Pictures uploaded in one frame while something in view is missing: two chunks. */
        const val BURST_PICTURES = 4
        /** Tiles asked for beyond the edge of the view, on every side. */
        const val MARGIN = 5f
        /** Seconds of travel the margin is stretched by in the direction the camera moves. */
        const val LOOK_SEC = 1.2f
        /** The baked pictures are 64 pixels to the tile. Never smaller than the screen asks for, so they have no mipmaps. */
        const val CHUNK_PX = TILES * 64
        const val PICTURE_BYTES = CHUNK_PX * CHUNK_PX * 4
        /** What the map may hold on the GPU. The whole map would be 560 pictures, over 500 MB. */
        const val BUDGET_MB = 128
        /** Chunks (a picture of albedo and one of surface) that fit the budget. The widest view, 21:9 sprinting, touches about 50. */
        const val MAX_PAIRS = BUDGET_MB * 1024 * 1024 / (2 * PICTURE_BYTES)

        /** Chunk columns and rows x0, y0, x1, y1 that a view touches, [margin] tiles round it and further the way it moves, written to [out]. Not clamped to the map. */
        fun reach(left: Float, top: Float, w: Float, h: Float, margin: Float, vx: Float, vy: Float, out: IntArray = IntArray(4)): IntArray {
            val ax = if (margin == 0f) 0f else (vx * LOOK_SEC).coerceIn(-LOOK_MAX, LOOK_MAX)
            val ay = if (margin == 0f) 0f else (vy * LOOK_SEC).coerceIn(-LOOK_MAX, LOOK_MAX)
            out[0] = floor((left - margin + min(0f, ax)) / TILES).toInt(); out[1] = floor((top - margin + min(0f, ay)) / TILES).toInt()
            out[2] = floor((left + w + margin + max(0f, ax)) / TILES).toInt(); out[3] = floor((top + h + margin + max(0f, ay)) / TILES).toInt()
            return out
        }
        private const val LOOK_MAX = 12f
        /** Pieces one axis of the folded border can break into: three chunks across the edge twice over, and the map between. */
        const val FOLD_SEGS = 24

        /**
         * Cuts the world interval [lo, hi] (tiles along one axis, [size] long inside the map) at the map edges and at every chunk
         * border of the picture it is taken from, with the map folded back across each edge. Writes world start, world end, folded start,
         * folded end for each piece and returns how many. A folded end may be below its start: the picture is then drawn the other way round.
         */
        fun foldSegments(lo: Float, hi: Float, size: Float, out: FloatArray): Int {
            val t = TILES.toFloat()
            fun fold(x: Float) = if (x < 0f) -x else if (x > size) 2f * size - x else x
            var n = 0; var at = lo
            while (at < hi - 1e-4f && n < FOLD_SEGS) {
                val to = when {
                    at < 0f -> -(ceil(-at / t) - 1f) * t
                    at < size -> min(size, (floor(at / t) + 1f) * t)
                    else -> 2f * size - (ceil((2f * size - at) / t) - 1f) * t
                }
                val end = min(hi, to)
                out[n * 4] = at; out[n * 4 + 1] = end; out[n * 4 + 2] = fold(at); out[n * 4 + 3] = fold(end); n++
                at = end
            }
            return n
        }
    }
}
