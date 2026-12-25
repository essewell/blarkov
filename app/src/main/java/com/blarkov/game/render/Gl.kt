package com.blarkov.game.render

import android.opengl.GLES30.*
import android.os.Debug
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.roundToInt

const val GL_TAG = "BlarkovGl"

/** What the GPU was asked for, counted on the game thread and logged with the pass times (see [PassTimer]). Reset at every report. */
object GlStats {
    var draws = 0
    var instances = 0L
    var programs = 0
    var binds = 0
    var uploads = 0
    var uploadBytes = 0L
    var bufferBytes = 0L
    /** Pixels asked for, in screen areas: ground and roof pictures, sprites, and lamp quads. A lamp counts its whole square, not only the circle. */
    var fillChunks = 0f
    var fillSprites = 0f
    var fillLights = 0f
    /** Area of the view in tiles, so fill can be told in screen areas. Set by the renderer every frame. */
    var viewArea = 1f
    /** Bytes the renderer's own frame allocated, when timing is on. */
    var drawAlloc = 0L

    /** Bytes the runtime has handed out so far, all threads. Reading it makes a small string, which is part of what is counted. */
    fun allocated(): Long = Debug.getRuntimeStat("art.gc.bytes-allocated")?.toLongOrNull() ?: 0L

    /** Bytes this thread has allocated since [startCounting], 0 where the runtime does not count per thread. */
    @Suppress("DEPRECATION")
    fun allocatedHere(): Long = Debug.getThreadAllocSize().toLong()

    @Suppress("DEPRECATION")
    fun startCounting() { Debug.startAllocCounting() }

    fun reset() {
        draws = 0; instances = 0; programs = 0; binds = 0; uploads = 0; uploadBytes = 0; bufferBytes = 0
        fillChunks = 0f; fillSprites = 0f; fillLights = 0f; drawAlloc = 0L
    }
}

fun directFloats(n: Int): FloatBuffer = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

fun checkGl(where: String) {
    val e = glGetError()
    if (e != GL_NO_ERROR) Log.e(GL_TAG, "GL error 0x${e.toString(16)} at $where")
}

/**
 * A linked shader program. Uniform locations are found once; a name the shader does not use is -1, which GL ignores.
 * With [half] the fragment shader computes in half precision unless it says `highp`: only for shaders that mark every
 * coordinate, time and map-sized value `highp` themselves.
 */
class Program(private val label: String, vertex: String, fragment: String, half: Boolean = false) {
    private val id = glCreateProgram()
    private val locations = HashMap<String, Int>()

    init {
        val shaders = intArrayOf(compile(GL_VERTEX_SHADER, vertex, false), compile(GL_FRAGMENT_SHADER, fragment, half))
        for (s in shaders) glAttachShader(id, s)
        glLinkProgram(id)
        val ok = IntArray(1)
        glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
        check(ok[0] == GL_TRUE) { "$label does not link: ${glGetProgramInfoLog(id)}" }
        for (s in shaders) glDeleteShader(s)
    }

    private fun compile(type: Int, body: String, half: Boolean): Int {
        val s = glCreateShader(type)
        val p = if (half) "mediump" else "highp"
        glShaderSource(s, "#version 300 es\nprecision $p float;\nprecision highp int;\nprecision $p sampler2D;\n$body")
        glCompileShader(s)
        val ok = IntArray(1)
        glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
        check(ok[0] == GL_TRUE) { "$label does not compile: ${glGetShaderInfoLog(s)}" }
        return s
    }

    fun use() { GlStats.programs++; glUseProgram(id) }
    fun at(name: String): Int = locations[name] ?: glGetUniformLocation(id, name).also { locations[name] = it }
    fun set(name: String, x: Float) = glUniform1f(at(name), x)
    fun set(name: String, x: Float, y: Float) = glUniform2f(at(name), x, y)
    fun set(name: String, x: Float, y: Float, z: Float) = glUniform3f(at(name), x, y, z)
    fun set(name: String, x: Float, y: Float, z: Float, w: Float) = glUniform4f(at(name), x, y, z, w)
    fun texture(name: String, unit: Int, texture: Int) {
        GlStats.binds++
        glUniform1i(at(name), unit)
        glActiveTexture(GL_TEXTURE0 + unit)
        glBindTexture(GL_TEXTURE_2D, texture)
    }
}

fun newTexture(filter: Int = GL_LINEAR, wrapS: Int = GL_CLAMP_TO_EDGE, wrapT: Int = GL_CLAMP_TO_EDGE): Int {
    val t = IntArray(1)
    glGenTextures(1, t, 0)
    glBindTexture(GL_TEXTURE_2D, t[0])
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrapS)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrapT)
    return t[0]
}

/**
 * An off-screen framebuffer with one texture per entry of [formats]. Only the lower left [scale] of it is drawn to and read
 * (dynamic resolution), so a change of scale costs nothing: no new memory, no new framebuffer.
 */
class Target(val w: Int, val h: Int, vararg formats: Int) {
    /** 1 to use all of it. Set before [begin]. */
    var scale = 1f
    val usedW get() = max(1, (w * scale).roundToInt())
    val usedH get() = max(1, (h * scale).roundToInt())
    val textures = IntArray(formats.size)
    private val fbo = IntArray(1)
    private val attachments = IntArray(formats.size) { GL_COLOR_ATTACHMENT0 + it }

    init {
        glGenFramebuffers(1, fbo, 0)
        glBindFramebuffer(GL_FRAMEBUFFER, fbo[0])
        for ((i, f) in formats.withIndex()) {
            textures[i] = newTexture()
            glTexStorage2D(GL_TEXTURE_2D, 1, f, w, h)
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + i, GL_TEXTURE_2D, textures[i], 0)
        }
        glDrawBuffers(formats.size, attachments, 0)
        val s = glCheckFramebufferStatus(GL_FRAMEBUFFER)
        check(s == GL_FRAMEBUFFER_COMPLETE) { "framebuffer ${w}x$h incomplete: 0x${s.toString(16)}" }
    }

    /** Binds and clears, which also tells a tiled GPU not to load the old contents. */
    fun begin(r: Float = 0f, g: Float = 0f, b: Float = 0f, a: Float = 0f) {
        bind()
        glClearColor(r, g, b, a)
        glClear(GL_COLOR_BUFFER_BIT)
    }

    /** Draws to the used part from now on, keeping what is there. */
    fun bind() { glBindFramebuffer(GL_FRAMEBUFFER, fbo[0]); glViewport(0, 0, usedW, usedH) }

    /** Copies the used part to the window, stretched to [toW] x [toH] with smoothing. */
    fun blitToWindow(toW: Int, toH: Int) {
        glBindFramebuffer(GL_READ_FRAMEBUFFER, fbo[0]); glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0)
        glBlitFramebuffer(0, 0, usedW, usedH, 0, 0, toW, toH, GL_COLOR_BUFFER_BIT, GL_LINEAR)
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
    }

    fun delete() { glDeleteFramebuffers(1, fbo, 0); glDeleteTextures(textures.size, textures, 0) }
}

/**
 * Instanced quads. Every instance is five vec4 (a0..a4); what they mean is up to the shader. Fill with [add], then [draw].
 * Fixed capacity and no allocation; instances past the capacity are dropped and reported once.
 */
class QuadBatch(private val capacity: Int, private val label: String) {
    private val data = FloatArray(capacity * FLOATS)
    private val buffer = directFloats(capacity * FLOATS)
    private val vao = IntArray(2)
    private val vbo = IntArray(2)
    private var warned = false
    var count = 0
        private set

    init {
        glGenVertexArrays(2, vao, 0)
        glGenBuffers(2, vbo, 0)
        glBindVertexArray(vao[0])
        glBindBuffer(GL_ARRAY_BUFFER, vbo[0])
        val corners = directFloats(8).put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)).also { it.position(0) }
        glBufferData(GL_ARRAY_BUFFER, 32, corners, GL_STATIC_DRAW)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, 0)
        glBindBuffer(GL_ARRAY_BUFFER, vbo[1])
        glBufferData(GL_ARRAY_BUFFER, capacity * STRIDE, null, GL_DYNAMIC_DRAW)
        for (i in 0 until 5) {
            glEnableVertexAttribArray(1 + i)
            glVertexAttribPointer(1 + i, 4, GL_FLOAT, false, STRIDE, i * 16)
            glVertexAttribDivisor(1 + i, 1)
        }
        glBindVertexArray(vao[1])
        glBindBuffer(GL_ARRAY_BUFFER, vbo[0])
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, 0)
        glBindVertexArray(0)
    }

    fun add(
        a0: Float, a1: Float, a2: Float, a3: Float, b0: Float, b1: Float, b2: Float, b3: Float,
        c0: Float, c1: Float, c2: Float, c3: Float, d0: Float, d1: Float, d2: Float, d3: Float,
        e0: Float, e1: Float, e2: Float, e3: Float,
    ) {
        if (count == capacity) {
            if (!warned) { warned = true; Log.w(GL_TAG, "$label is full at $capacity quads; the rest are not drawn") }
            return
        }
        val d = data
        var i = count++ * FLOATS
        d[i++] = a0; d[i++] = a1; d[i++] = a2; d[i++] = a3
        d[i++] = b0; d[i++] = b1; d[i++] = b2; d[i++] = b3
        d[i++] = c0; d[i++] = c1; d[i++] = c2; d[i++] = c3
        d[i++] = d0; d[i++] = d1; d[i++] = d2; d[i++] = d3
        d[i++] = e0; d[i++] = e1; d[i++] = e2; d[i] = e3
    }

    fun draw() {
        if (count == 0) return
        buffer.position(0); buffer.put(data, 0, count * FLOATS).position(0)
        glBindBuffer(GL_ARRAY_BUFFER, vbo[1])
        glBufferData(GL_ARRAY_BUFFER, capacity * STRIDE, null, GL_DYNAMIC_DRAW)
        glBufferSubData(GL_ARRAY_BUFFER, 0, count * STRIDE, buffer)
        glBindVertexArray(vao[0])
        glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, count)
        GlStats.draws++; GlStats.instances += count; GlStats.bufferBytes += count * STRIDE
        count = 0
    }

    /** [n] instances for a shader that works everything out from the instance number. */
    fun drawCorners(n: Int) { glBindVertexArray(vao[1]); glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, n); GlStats.draws++; GlStats.instances += n }

    private companion object { const val FLOATS = 20; const val STRIDE = FLOATS * 4 }
}

/**
 * Times passes on the CPU (recording) and, where the driver has timer queries, on the GPU. Logs averages every [PERIOD]
 * frames, with what [GlStats] counted and how much the process allocated per frame. GPU results are read three frames late, so nothing waits. On tile-based GPUs a pass's time is approximate.
 */
class PassTimer(private val names: Array<String>, extensions: String) {
    private val gpu = extensions.contains("GL_EXT_disjoint_timer_query")
    private val queries = IntArray(names.size * LATE)
    private val issued = BooleanArray(names.size * LATE)
    private val cpuNs = LongArray(names.size)
    private val gpuNs = LongArray(names.size)
    private val gpuSamples = IntArray(names.size)
    private val intervals = LongArray(PERIOD)
    private val result = IntArray(1)
    private var frame = 0
    private var slot = 0
    private var started = 0L
    private var lastFrame = 0L
    private var open = -1
    private var allocAtStart = GlStats.allocated()
    private var hereAtStart = GlStats.allocatedHere()

    init { if (gpu) glGenQueries(queries.size, queries, 0); GlStats.startCounting() }

    fun begin(pass: Int) {
        end()
        open = pass
        started = System.nanoTime()
        if (!gpu) return
        val q = pass * LATE + slot
        if (issued[q]) {
            glGetQueryObjectuiv(queries[q], GL_QUERY_RESULT_AVAILABLE, result, 0)
            if (result[0] != 0) { glGetQueryObjectuiv(queries[q], GL_QUERY_RESULT, result, 0); gpuNs[pass] += result[0].toLong() and 0xffffffffL; gpuSamples[pass]++ }
        }
        glBeginQuery(TIME_ELAPSED, queries[q]); issued[q] = true
    }

    fun end() {
        if (open < 0) return
        if (gpu) glEndQuery(TIME_ELAPSED)
        cpuNs[open] += System.nanoTime() - started
        open = -1
    }

    fun frameDone() {
        end()
        val now = System.nanoTime()
        if (lastFrame != 0L) intervals[frame] = now - lastFrame
        lastFrame = now
        slot = (slot + 1) % LATE
        if (++frame < PERIOD) return
        report()
        frame = 0
        cpuNs.fill(0); gpuNs.fill(0); gpuSamples.fill(0)
        GlStats.reset(); allocAtStart = GlStats.allocated(); hereAtStart = GlStats.allocatedHere()
    }

    private fun report() {
        val sorted = intervals.sortedArray()
        fun ms(ns: Long) = "%.2f".format(java.util.Locale.ROOT, ns / 1e6)
        val s = StringBuilder("frame p50 ${ms(sorted[PERIOD / 2])} p90 ${ms(sorted[PERIOD * 9 / 10])} max ${ms(sorted.last())} ms |")
        for (i in names.indices) {
            s.append(' ').append(names[i]).append(' ').append(ms(cpuNs[i] / PERIOD))
            if (gpu) s.append('/').append(if (gpuSamples[i] > 0) ms(gpuNs[i] / gpuSamples[i]) else "-")
        }
        s.append(if (gpu) " (cpu/gpu ms)" else " (cpu ms, driver has no GPU timer)")
        val g = GlStats; val n = PERIOD.toFloat(); val area = g.viewArea
        s.append(" | per frame: draws ${g.draws / PERIOD} programs ${g.programs / PERIOD} texture binds ${g.binds / PERIOD}")
        s.append(" instances ${g.instances / PERIOD} instance KB ${g.bufferBytes / PERIOD / 1024} uploads ${"%.2f".format(java.util.Locale.ROOT, g.uploads / n)}")
        s.append(" upload KB ${"%.1f".format(java.util.Locale.ROOT, g.uploadBytes / n / 1024f)}")
        s.append(" | fill (screens) ground+roof ${"%.2f".format(java.util.Locale.ROOT, g.fillChunks / n / area)} sprites ${"%.2f".format(java.util.Locale.ROOT, g.fillSprites / n / area)} lamps ${"%.2f".format(java.util.Locale.ROOT, g.fillLights / n / area)}")
        // The first is the whole process (interface and all); then the game thread (simulation and drawing); then the renderer's draw alone.
        s.append(" | allocated KB/frame: process ${(GlStats.allocated() - allocAtStart) / PERIOD / 1024}, game thread ${(GlStats.allocatedHere() - hereAtStart) / PERIOD / 1024}, render ${"%.2f".format(java.util.Locale.ROOT, g.drawAlloc / n / 1024f)}")
        Log.i("BlarkovPerf", s.toString())
    }

    private companion object { const val LATE = 4; const val PERIOD = 30; const val TIME_ELAPSED = 0x88BF }
}
