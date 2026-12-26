package com.blarkov.game.audio

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * The software mixer. Plain Kotlin, no Android, so the tests run it on the JVM.
 *
 * Producers (game thread, UI thread) call [play], [set], [stop], [duck] and friends from any thread: each writes one
 * preallocated slot of a lock-free ring and returns. The audio thread alone calls [render]; it drains the ring, mixes
 * up to [maxVoices] voices into six buses, runs the reverb, the global muffle, the ring and the limiter, and writes
 * 16-bit stereo. Nothing in [render] allocates.
 */
class Mixer(
    val sampleRate: Int,
    private val groupPriority: IntArray,
    private val groupMax: IntArray,
    val maxVoices: Int = 40,
) {
    // ───────────────────────────── commands ─────────────────────────────
    private class Cmd {
        @Volatile var seq = 0L
        var slot = 0L
        var op = 0; var id = 0; var i0 = 0; var i1 = 0
        var sample: Sample? = null; var stream: StreamBuffer? = null
        var a = 0f; var b = 0f; var c = 0f; var d = 0f; var e = 0f; var f = 0f; var g = 0f; var h = 0f
    }

    private val ring = Array(RING) { Cmd() }
    private val head = AtomicLong(0)
    @Volatile private var tail = 0L
    private val ids = AtomicInteger(1)
    /** Commands lost because the ring was full. Should stay zero. */
    @Volatile var dropped = 0
        private set

    private fun claim(op: Int): Cmd? {
        while (true) {
            val h = head.get()
            if (h - tail >= RING - 8) { dropped++; return null }
            if (head.compareAndSet(h, h + 1)) { val c = ring[(h % RING).toInt()]; c.slot = h; c.op = op; c.sample = null; c.stream = null; return c }
        }
    }

    private fun publish(c: Cmd) { c.seq = c.slot + 1 }

    fun newId(): Int = ids.getAndIncrement()

    /**
     * Starts a sound. [gain] is linear, [pan] -1 (left) to 1 (right), [lowpassHz] at or above 18000 means unfiltered, [send] the
     * share sent to the reverb, [delaySec] how long to wait before it begins (the speed of sound), [startSec] how far into the
     * file to begin, [fadeInSec] a ramp from silence. Returns the handle for [set] and [stop], or 0 when the ring was full.
     */
    fun play(
        sample: Sample, group: GroupDef, gain: Float, pan: Float = 0f, lowpassHz: Float = 20000f, send: Float = 0f,
        pitch: Float = 1f, delaySec: Float = 0f, startSec: Float = 0f, fadeInSec: Float = 0f, loop: Boolean = false,
        bus: Bus = group.bus,
    ): Int {
        val c = claim(OP_PLAY) ?: return 0
        val id = newId()
        c.id = id; c.sample = sample; c.i0 = group.index; c.i1 = bus.ordinal + (if (loop) 16 else 0)
        c.a = gain; c.b = pan; c.c = lowpassHz; c.d = send; c.e = pitch; c.f = delaySec; c.g = startSec; c.h = fadeInSec
        publish(c)
        return id
    }

    /** Changes a running voice. NaN leaves a value as it is. The new gain, pan, filter and send are reached over [rampSec]. */
    fun set(id: Int, gain: Float = Float.NaN, pan: Float = Float.NaN, lowpassHz: Float = Float.NaN, send: Float = Float.NaN, pitch: Float = Float.NaN, rampSec: Float = 0.05f) {
        if (id == 0) return
        val c = claim(OP_SET) ?: return
        c.id = id; c.a = gain; c.b = pan; c.c = lowpassHz; c.d = send; c.e = pitch; c.f = rampSec
        publish(c)
    }

    /** Fades a voice out over [fadeSec] and frees it. */
    fun stop(id: Int, fadeSec: Float = 0.05f) {
        if (id == 0) return
        val c = claim(OP_STOP) ?: return
        c.id = id; c.a = fadeSec; publish(c)
    }

    fun stopAll(fadeSec: Float = 0.1f) { val c = claim(OP_STOP_ALL) ?: return; c.a = fadeSec; publish(c) }

    /** Lowers the buses in [busMask] (bit per [Bus] ordinal) to [gain] (linear) for [holdSec], then lets them back up over [releaseSec]. */
    fun duck(busMask: Int, gain: Float, attackSec: Float, holdSec: Float, releaseSec: Float) {
        val c = claim(OP_DUCK) ?: return
        c.i0 = busMask; c.a = gain; c.b = attackSec; c.c = holdSec; c.d = releaseSec; publish(c)
    }

    fun busGain(bus: Bus, gain: Float) { val c = claim(OP_BUS) ?: return; c.i0 = bus.ordinal; c.a = gain; publish(c) }
    fun masterGain(gain: Float) { val c = claim(OP_MASTER) ?: return; c.a = gain; publish(c) }
    fun reverb(preset: ReverbPreset, fadeSec: Float = 1.2f) { val c = claim(OP_REVERB) ?: return; c.i0 = ReverbPreset.ALL.indexOf(preset).coerceAtLeast(0); c.a = fadeSec; publish(c) }

    /** Rolls off the highs of everything but the interface and music at [cutoffHz] for [holdSec], then recovers over [releaseSec]. */
    fun muffle(cutoffHz: Float, holdSec: Float, releaseSec: Float) { val c = claim(OP_MUFFLE) ?: return; c.a = cutoffHz; c.b = holdSec; c.c = releaseSec; publish(c) }

    /** A short high ringing in the ears: [level] is linear amplitude, [decaySec] the time to fall 60 dB. */
    fun ring(level: Float, decaySec: Float) { val c = claim(OP_RING) ?: return; c.a = level; c.b = decaySec; publish(c) }

    /** Sets what deck [deck] (0 or 1) plays, at [gain], fading there over [rampSec]. A null stream fades the deck out. */
    fun music(deck: Int, stream: StreamBuffer?, gain: Float, rampSec: Float) {
        val c = claim(OP_MUSIC) ?: return
        c.i0 = deck; c.stream = stream; c.a = gain; c.b = rampSec; publish(c)
    }

    // ───────────────────────────── state (audio thread only) ─────────────────────────────
    private class Voice {
        var active = false
        var id = 0; var sample: Sample? = null; var bus = 0; var group = 0; var priority = 0
        var loop = false; var pos = 0.0; var pitch = 1f; var delay = 0
        var age = 0L
        var level = 0f; var levelT = 0f; var levelRate = Float.MAX_VALUE
        var panL = 0.7071f; var panR = 0.7071f; var panLT = 0.7071f; var panRT = 0.7071f
        var itd = 0f; var itdT = 0f
        var a = 1f; var aT = 1f
        var send = 0f; var sendT = 0f
        var l1 = 0f; var l2 = 0f; var r1 = 0f; var r2 = 0f
        var stopping = false
    }

    private val voices = Array(maxVoices) { Voice() }
    private val busL = Array(Bus.COUNT) { FloatArray(BLOCK) }
    private val busR = Array(Bus.COUNT) { FloatArray(BLOCK) }
    private val sendBuf = FloatArray(BLOCK)
    private val retL = FloatArray(BLOCK)
    private val retR = FloatArray(BLOCK)
    private val worldL = FloatArray(BLOCK); private val worldR = FloatArray(BLOCK)
    private val sideL = FloatArray(BLOCK); private val sideR = FloatArray(BLOCK)
    private val tmpL = FloatArray(BLOCK); private val tmpR = FloatArray(BLOCK)
    private var reverbHold = 0
    private val reverb = Reverb(sampleRate).also { it.setPreset(ReverbPreset.ESTUARY, 0f) }

    private val busGainT = FloatArray(Bus.COUNT) { 1f }
    private val busGainC = FloatArray(Bus.COUNT) { 1f }
    private val duckC = FloatArray(Bus.COUNT) { 1f }
    private val duckT = FloatArray(Bus.COUNT) { 1f }
    private val duckHold = IntArray(Bus.COUNT)
    private val duckAtkRate = FloatArray(Bus.COUNT)
    private val duckRelRate = FloatArray(Bus.COUNT)
    private var masterT = 1f; private var masterC = 1f

    private var muffleHz = MUFFLE_OFF; private var muffleTarget = MUFFLE_OFF; private var muffleHold = 0; private var muffleGrow = 1f
    private var mfL1 = 0f; private var mfL2 = 0f; private var mfR1 = 0f; private var mfR2 = 0f

    private var ringAmp = 0f; private var ringDecay = 1f; private var ringPhase1 = 0.0; private var ringPhase2 = 0.0

    private var limGain = 1f
    private val limRelease = exp(-1.0 / (0.12 * sampleRate)).toFloat()

    private class Deck { var stream: StreamBuffer? = null; var level = 0f; var levelT = 0f; var rate = 1f }
    private val decks = arrayOf(Deck(), Deck())

    // stats, read by tests and the debug overlay
    @Volatile var activeVoices = 0
        private set
    @Volatile var peak = 0f
        private set
    @Volatile var stolen = 0
        private set
    @Volatile var lastBlockNanos = 0L
        private set

    val itdMaxFrames = 0.00066f * sampleRate

    fun voiceCount() = activeVoices
    /** Debug only: what is sounding now, read from another thread, so it can be a frame out of date. */
    fun voiceNames() = voices.filter { it.active }.joinToString(",") { it.sample?.name ?: "?" }
    fun hasVoice(id: Int) = voices.any { it.active && it.id == id }
    /** The newest start command the audio thread has dealt with, whether or not it found a voice. */
    @Volatile private var playedUpTo = 0
    /** Sounding, or asked for and not yet picked up by the audio thread: a caller that polls faster than that must not start it twice (a looped bed would then never stop). */
    fun isAlive(id: Int) = id > playedUpTo || hasVoice(id)
    fun reverbName() = reverb.currentName

    // ───────────────────────────── rendering ─────────────────────────────
    /** Fills [out] with [frames] stereo frames starting at [offset] (in shorts). Audio thread only. */
    fun render(out: ShortArray, offset: Int, frames: Int) {
        var done = 0
        while (done < frames) {
            val n = min(BLOCK, frames - done)
            val t0 = System.nanoTime()
            drain()
            mixBlock(n)
            var o = offset + done * 2
            for (i in 0 until n) {
                out[o++] = toShort(tmpL[i]); out[o++] = toShort(tmpR[i])
            }
            lastBlockNanos = System.nanoTime() - t0
            done += n
        }
    }

    private fun toShort(x: Float): Short = (x * 32767f).toInt().coerceIn(-32767, 32767).toShort()

    private fun drain() {
        var t = tail
        while (true) {
            val c = ring[(t % RING).toInt()]
            if (c.seq != t + 1) break
            when (c.op) {
                OP_PLAY -> { startVoice(c); playedUpTo = c.id }
                OP_SET -> findVoice(c.id)?.let { applySet(it, c) }
                OP_STOP -> findVoice(c.id)?.let { fadeOut(it, c.a) }
                OP_STOP_ALL -> for (v in voices) if (v.active) fadeOut(v, c.a)
                OP_DUCK -> for (b in 0 until Bus.COUNT) if (c.i0 and (1 shl b) != 0) startDuck(b, c)
                OP_BUS -> busGainT[c.i0] = c.a
                OP_MASTER -> masterT = c.a
                OP_REVERB -> reverb.setPreset(ReverbPreset.ALL[c.i0], c.a)
                OP_MUFFLE -> { if (c.a < muffleTarget || muffleHold == 0) muffleTarget = c.a; muffleHold = (c.b * sampleRate).toInt(); muffleGrow = (MUFFLE_OFF / c.a.coerceAtLeast(100f)).toDouble().pow(1.0 / (c.c.coerceAtLeast(0.05f) * sampleRate)).toFloat() }
                OP_RING -> { ringAmp = max(ringAmp, c.a); ringDecay = 10.0.pow(-3.0 / (c.b.coerceAtLeast(0.05f) * sampleRate)).toFloat() }
                OP_MUSIC -> { val d = decks[c.i0]; if (c.stream != null && c.stream !== d.stream) { d.stream = c.stream; d.level = 0f }; d.levelT = if (c.stream == null) 0f else c.a; d.rate = max(max(c.a, d.level), 0.01f) / (c.b.coerceAtLeast(0.01f) * sampleRate) }
            }
            c.seq = 0
            t++
        }
        tail = t
    }

    private fun findVoice(id: Int): Voice? { for (v in voices) if (v.active && v.id == id) return v; return null }

    private fun fadeOut(v: Voice, sec: Float) {
        v.stopping = true; v.levelT = 0f
        v.levelRate = if (sec <= 0f) Float.MAX_VALUE else max(v.level, 0.001f) / (sec * sampleRate)
    }

    private fun lpCoef(hz: Float): Float = if (hz >= 18000f) 1f else (1.0 - exp(-2.0 * PI * hz.coerceAtLeast(20f) / sampleRate)).toFloat()

    private fun panGains(pan: Float, stereo: Boolean, out: FloatArray) {
        val p = pan.coerceIn(-1f, 1f)
        if (stereo) { out[0] = min(1f, 1f - p); out[1] = min(1f, 1f + p) }
        else { val a = (p + 1f) * (PI.toFloat() / 4f); out[0] = cos(a); out[1] = sin(a) }
    }
    private val pg = FloatArray(2)

    private fun startVoice(c: Cmd) {
        val s = c.sample ?: return
        // The ring is 2048 commands long and would keep the last 2048 samples alive, evicted beds included.
        c.sample = null
        val group = c.i0; val bus = c.i1 and 15; val loop = c.i1 and 16 != 0
        val prio = groupPriority[group]
        val v = pick(group, prio, c.a) ?: return
        v.active = true; v.id = c.id; v.sample = s; v.bus = bus; v.group = group; v.priority = prio; v.loop = loop
        v.pitch = c.e; v.delay = (c.f * sampleRate).toInt(); v.age = 0; v.stopping = false
        v.pos = (c.g * sampleRate).toDouble().let { if (loop && s.frames > 0) it % s.frames else it }
        v.levelT = c.a; v.levelRate = if (c.h > 0f) c.a / (c.h * sampleRate) else Float.MAX_VALUE; v.level = if (c.h > 0f) 0f else c.a
        panGains(c.b, s.channels == 2, pg); v.panL = pg[0]; v.panR = pg[1]; v.panLT = pg[0]; v.panRT = pg[1]
        v.itd = if (s.channels == 1) c.b.coerceIn(-1f, 1f) * itdMaxFrames else 0f; v.itdT = v.itd
        v.a = lpCoef(c.c); v.aT = v.a
        v.send = c.d; v.sendT = c.d
        v.l1 = 0f; v.l2 = 0f; v.r1 = 0f; v.r2 = 0f
    }

    /** A free voice, else one worth stealing, else null (the new sound is the least important and is dropped). */
    private fun pick(group: Int, prio: Int, gain: Float): Voice? {
        // a group has a voice limit of its own
        var inGroup = 0; var victim: Voice? = null
        var free: Voice? = null
        for (v in voices) {
            if (!v.active) { if (free == null) free = v; continue }
            // a voice already fading out has given up its place
            if (v.group == group && !v.stopping) {
                inGroup++
                if (victim == null || worse(v, victim)) victim = v
            }
        }
        if (inGroup >= groupMax[group] && victim != null) {
            if (gain < victim.level * 0.25f) return null
            stolen++
            // fade the victim over 5 ms on a free voice rather than cut it
            if (free != null) { fadeOut(victim, 0.005f); return free }
            return victim
        }
        if (free != null) return free
        var low: Voice? = null
        for (v in voices) if (v.priority <= prio && (low == null || worse(v, low))) low = v
        if (low != null) stolen++
        return low
    }

    /** True when [a] is a better one to steal than [b]: fading out first, then lower priority, then quieter, then older. */
    private fun worse(a: Voice, b: Voice): Boolean {
        if (a.stopping != b.stopping) return a.stopping
        if (a.priority != b.priority) return a.priority < b.priority
        if (a.level != b.level) return a.level < b.level
        return a.age > b.age
    }

    private fun applySet(v: Voice, c: Cmd) {
        val s = v.sample ?: return
        val ramp = max(c.f, 0f)
        if (!c.a.isNaN()) { v.levelT = c.a; v.levelRate = if (ramp <= 0f) Float.MAX_VALUE else abs(c.a - v.level).coerceAtLeast(1e-4f) / (ramp * sampleRate); v.stopping = false }
        if (!c.b.isNaN()) { panGains(c.b, s.channels == 2, pg); v.panLT = pg[0]; v.panRT = pg[1]; if (s.channels == 1) v.itdT = c.b.coerceIn(-1f, 1f) * itdMaxFrames }
        if (!c.c.isNaN()) v.aT = lpCoef(c.c)
        if (!c.d.isNaN()) v.sendT = c.d
        if (!c.e.isNaN()) v.pitch = c.e
    }

    private fun startDuck(b: Int, c: Cmd) {
        val depth = c.a.coerceIn(0f, 1f)
        // a shallower duck must not overwrite the release rate of a deeper one that is still held
        if (duckHold[b] > 0 && depth > duckT[b]) return
        duckT[b] = depth
        duckHold[b] = max(duckHold[b], (c.c * sampleRate).toInt())
        duckAtkRate[b] = (1f - depth) / (c.b.coerceAtLeast(0.002f) * sampleRate)
        duckRelRate[b] = (1f - depth) / (c.d.coerceAtLeast(0.02f) * sampleRate)
    }

    private fun mixBlock(n: Int) {
        for (b in 0 until Bus.COUNT) { busL[b].fill(0f, 0, n); busR[b].fill(0f, 0, n) }
        sendBuf.fill(0f, 0, n)
        var count = 0
        for (v in voices) if (v.active) { mixVoice(v, n); if (v.active) count++ }
        activeVoices = count

        // music decks write straight to the music bus
        for (d in decks) mixDeck(d, n)

        // reverb
        // the tail takes a moment to come out of the delay lines, so keep running for a while after the last send
        if (sendBuf.anyNonZero(n)) reverbHold = REVERB_HOLD_SEC * sampleRate
        if (reverbHold > 0) { reverbHold -= n; reverb.process(sendBuf, n, retL, retR) } else { retL.fill(0f, 0, n); retR.fill(0f, 0, n) }

        // bus gains with ducking, per-sample ramps
        worldL.fill(0f, 0, n); worldR.fill(0f, 0, n); sideL.fill(0f, 0, n); sideR.fill(0f, 0, n)
        for (b in 0 until Bus.COUNT) {
            val g0 = busGainC[b] * duckC[b]
            busGainC[b] += (busGainT[b] - busGainC[b]) * min(1f, n * 0.002f)
            // duck
            if (duckHold[b] > 0) {
                duckC[b] = max(duckT[b], duckC[b] - duckAtkRate[b] * n)
                duckHold[b] = max(0, duckHold[b] - n)
            } else duckC[b] = min(1f, duckC[b] + duckRelRate[b] * n)
            val g1 = busGainC[b] * duckC[b]
            val dg = (g1 - g0) / n
            val l = busL[b]; val r = busR[b]
            val toWorld = b <= Bus.WORLD.ordinal
            val dl = if (toWorld) worldL else sideL; val dr = if (toWorld) worldR else sideR
            var g = g0
            for (i in 0 until n) { dl[i] += l[i] * g; dr[i] += r[i] * g; g += dg }
            if (b == Bus.WORLD.ordinal) {
                // the reverb belongs with the world and is ducked and scaled with it
                g = g0
                for (i in 0 until n) { worldL[i] += retL[i] * g; worldR[i] += retR[i] * g; g += dg }
            }
        }

        // muffle
        if (muffleHold > 0) { muffleHold = max(0, muffleHold - n); if (muffleTarget < muffleHz) muffleHz = muffleTarget }
        else { muffleTarget = MUFFLE_OFF; muffleHz = min(MUFFLE_OFF, muffleHz * muffleGrow.pow(n)) }
        val ma = lpCoef(muffleHz)

        val mg0 = masterC
        masterC += (masterT - masterC) * min(1f, n * 0.002f)
        val dm = (masterC - mg0) / n
        var mg = mg0
        val ra = ringAmp
        for (i in 0 until n) {
            var l = worldL[i]; var r = worldR[i]
            if (ma < 1f) {
                mfL1 += ma * (l - mfL1); mfL2 += ma * (mfL1 - mfL2); l = mfL2
                mfR1 += ma * (r - mfR1); mfR2 += ma * (mfR1 - mfR2); r = mfR2
            }
            l += sideL[i]; r += sideR[i]
            if (ra > 1e-6f) {
                ringPhase1 += 2.0 * PI * 3170.0 / sampleRate; ringPhase2 += 2.0 * PI * 5230.0 / sampleRate
                val s1 = sin(ringPhase1).toFloat(); val s2 = sin(ringPhase2).toFloat()
                val a = ringAmp
                l += a * (s1 * 0.7f + s2 * 0.3f); r += a * (s1 * 0.5f + s2 * 0.5f)
                ringAmp = a * ringDecay
                if (ringPhase1 > 1e6) { ringPhase1 %= 2 * PI; ringPhase2 %= 2 * PI }
            }
            l *= mg; r *= mg; mg += dm
            // limiter: instant attack, slow release, then a rational soft knee that never reaches 1
            val pk = max(abs(l), abs(r))
            if (pk * limGain > LIM_THRESH) limGain = LIM_THRESH / pk else limGain = min(1f, 1f - (1f - limGain) * limRelease)
            l *= limGain; r *= limGain
            tmpL[i] = soft(l); tmpR[i] = soft(r)
        }
        var p = 0f
        for (i in 0 until n) p = max(p, max(abs(tmpL[i]), abs(tmpR[i])))
        peak = p
    }

    private fun soft(x: Float): Float {
        val a = abs(x)
        if (a <= KNEE) return x
        val t = (a - KNEE) / (1f - KNEE)
        val y = KNEE + (1f - KNEE) * t / (1f + t)
        return if (x < 0) -y else y
    }

    private fun FloatArray.anyNonZero(n: Int): Boolean { for (i in 0 until n) if (this[i] != 0f) return true; return false }

    private fun mixDeck(d: Deck, n: Int) {
        val st = d.stream ?: return
        val l = tmpL; val r = tmpR
        val got = st.read(l, r, n)
        var lv = d.level
        val busl = busL[Bus.MUSIC.ordinal]; val busr = busR[Bus.MUSIC.ordinal]
        for (i in 0 until n) {
            if (lv < d.levelT) lv = min(d.levelT, lv + d.rate) else if (lv > d.levelT) lv = max(d.levelT, lv - d.rate)
            if (i < got) { busl[i] += l[i] * lv; busr[i] += r[i] * lv }
        }
        d.level = lv
        if (d.levelT == 0f && lv <= 0f) d.stream = null
    }

    private fun mixVoice(v: Voice, n: Int) {
        val s = v.sample ?: run { v.active = false; return }
        var i0 = 0
        if (v.delay > 0) { val skip = min(v.delay, n); v.delay -= skip; i0 = skip; if (i0 >= n) { v.age += n; return } }
        val m = n - i0
        // block-end values for everything that is smoothed
        val levelEnd = if (v.level < v.levelT) min(v.levelT, v.level + v.levelRate * m) else max(v.levelT, v.level - v.levelRate * m)
        val lvStep = (levelEnd - v.level) / m
        val plStep = (v.panLT - v.panL) / m; val prStep = (v.panRT - v.panR) / m
        val aStep = (v.aT - v.a) / m
        val sdStep = (v.sendT - v.send) / m
        val itdEnd = v.itdT
        val data = s.data; val frames = s.frames; val loop = v.loop
        val stereo = s.channels == 2
        val bl = busL[v.bus]; val br = busR[v.bus]
        var pos = v.pos
        var lv = v.level; var pl = v.panL; var pr = v.panR; var a = v.a; var sd = v.send
        var l1 = v.l1; var l2 = v.l2; var r1 = v.r1; var r2 = v.r2
        val itd = itdEnd
        val dl = if (itd > 0f) itd.toDouble() else 0.0
        val dr = if (itd < 0f) -itd.toDouble() else 0.0
        val pitch = v.pitch.toDouble()
        var i = i0
        var ended = false
        while (i < n) {
            val sl: Float; val sr: Float
            if (stereo) {
                sl = read(data, frames, pos, loop, 2, 0); sr = read(data, frames, pos, loop, 2, 1)
            } else {
                sl = read(data, frames, pos - dl, loop, 1, 0); sr = if (dl == 0.0 && dr == 0.0) sl else read(data, frames, pos - dr, loop, 1, 0)
            }
            l1 += a * (sl - l1); l2 += a * (l1 - l2)
            r1 += a * (sr - r1); r2 += a * (r1 - r2)
            val ol = l2 * lv * pl; val or = r2 * lv * pr
            bl[i] += ol; br[i] += or
            sendBuf[i] += (l2 + r2) * 0.5f * lv * sd
            lv += lvStep; pl += plStep; pr += prStep; a += aStep; sd += sdStep
            pos += pitch
            if (pos >= frames) { if (loop) pos -= frames else { ended = true; i++; break } }
            i++
        }
        v.pos = pos; v.level = levelEnd; v.panL = v.panLT; v.panR = v.panRT; v.a = v.aT; v.send = v.sendT; v.itd = itdEnd
        v.l1 = l1; v.l2 = l2; v.r1 = r1; v.r2 = r2
        v.age += n
        // A finished voice must not keep its sample either: a bed given back by the bank would stay in memory until the voice is reused.
        if (ended || (v.stopping && v.level <= 1e-4f && v.levelT == 0f)) { v.active = false; v.sample = null }
    }

    private fun read(d: ShortArray, frames: Int, p0: Double, loop: Boolean, ch: Int, c: Int): Float {
        var p = p0
        if (p < 0) { if (!loop) return 0f; p += frames }
        val i = p.toInt(); val f = (p - i).toFloat()
        val i1 = if (i + 1 >= frames) (if (loop) 0 else return d[i * ch + c] * K) else i + 1
        val a = d[i * ch + c]; val b = d[i1 * ch + c]
        return (a + (b - a) * f) * K
    }

    companion object {
        const val BLOCK = 256
        private const val RING = 2048
        private const val K = 1f / 32768f
        private const val OP_PLAY = 1; private const val OP_SET = 2; private const val OP_STOP = 3; private const val OP_STOP_ALL = 4
        private const val OP_DUCK = 5; private const val OP_BUS = 6; private const val OP_MASTER = 7; private const val OP_REVERB = 8
        private const val OP_MUFFLE = 9; private const val OP_RING = 10; private const val OP_MUSIC = 11
        private const val MUFFLE_OFF = 20000f
        private const val LIM_THRESH = 0.9f
        private const val KNEE = 0.9f
        fun busMask(vararg b: Bus): Int { var m = 0; for (x in b) m = m or (1 shl x.ordinal); return m }
        private const val REVERB_HOLD_SEC = 6
        val EVERYTHING = (1 shl Bus.COUNT) - 1
    }
}
