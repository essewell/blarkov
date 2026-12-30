package com.blarkov.game.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow

/** What a place sounds like to the reverb. rt60 is the mid-band decay in seconds, [damp] the loop low-pass in Hz, [size] scales the delay lines. */
class ReverbPreset(val name: String, val rt60: Float, val damp: Float, val size: Float, val wet: Float, val preDelaySec: Float) {
    companion object {
        val ESTUARY = ReverbPreset("estuary", 0.8f, 3200f, 2.1f, 0.22f, 0.032f)
        val STREET = ReverbPreset("street", 1.1f, 4200f, 1.45f, 0.26f, 0.016f)
        val BRICK = ReverbPreset("brick", 0.95f, 5200f, 0.95f, 0.30f, 0.008f)
        val TIN = ReverbPreset("tin", 2.0f, 8500f, 0.75f, 0.28f, 0.005f)
        val TIMBER = ReverbPreset("timber", 0.4f, 2800f, 0.7f, 0.22f, 0.004f)
        val STAIRWELL = ReverbPreset("stairwell", 1.7f, 6200f, 1.2f, 0.32f, 0.010f)
        val ALL = listOf(ESTUARY, STREET, BRICK, TIN, TIMBER, STAIRWELL)
        fun named(n: String) = ALL.firstOrNull { it.name == n }
    }
}

/**
 * Eight-line feedback delay network with a Householder matrix, a damping filter in every loop, two input allpasses and a
 * pre-delay. Delay lines are fractional so a new place can change size smoothly (a short, soft pitch drift in the tail,
 * which is what swapping rooms should sound like). Everything is allocated up front.
 */
class Reverb(private val sr: Int) {
    private val n = 8
    private val baseMs = floatArrayOf(23.1f, 29.3f, 34.9f, 41.3f, 47.9f, 53.1f, 61.7f, 71.3f)
    private val maxLen = (sr * 0.2f).toInt() + 8
    private val lines = Array(n) { FloatArray(maxLen) }
    private val pos = IntArray(n)
    private val lp = FloatArray(n)
    private val len = FloatArray(n) { baseMs[it] * 0.001f * sr }
    private val gains = FloatArray(n)
    private val tap = FloatArray(n)

    private val pre = FloatArray((sr * 0.1f).toInt() + 4)
    private var prePos = 0
    private var preLen = 0f
    private val ap1 = FloatArray(149); private val ap2 = FloatArray(113); private var ap1Pos = 0; private var ap2Pos = 0

    private var rt60 = 0.9f; private var damp = 3200f; private var size = 1f; private var wet = 0.2f
    private var tRt60 = rt60; private var tDamp = damp; private var tSize = size; private var tWet = wet; private var tPre = 0.02f
    private var fadeBlocks = 1f

    var currentName = "estuary"
        private set

    /** Runs for a few seconds after the last send; lets the mixer skip silence. */
    private var energy = 0f
    val active get() = energy > 1e-9f

    fun setPreset(p: ReverbPreset, fadeSec: Float) {
        tRt60 = p.rt60; tDamp = p.damp; tSize = p.size; tWet = p.wet; tPre = p.preDelaySec
        fadeBlocks = (fadeSec * sr).coerceAtLeast(1f)
        currentName = p.name
    }

    fun reset() {
        for (l in lines) l.fill(0f); lp.fill(0f); pre.fill(0f); ap1.fill(0f); ap2.fill(0f); energy = 0f
    }

    /** Takes [input] (mono) and writes the return into [outL] and [outR] (overwriting). */
    fun process(input: FloatArray, count: Int, outL: FloatArray, outR: FloatArray) {
        val k = min(1f, count / fadeBlocks)
        rt60 += (tRt60 - rt60) * k; damp += (tDamp - damp) * k; size += (tSize - size) * k; wet += (tWet - wet) * k
        val d = exp(-2.0 * PI * damp / sr).toFloat()
        val lenStepK = k
        for (i in 0 until n) {
            val target = (baseMs[i] * 0.001f * sr * size).coerceIn(32f, (maxLen - 4).toFloat())
            len[i] += (target - len[i]) * lenStepK
            gains[i] = 10.0.pow((-3.0 * len[i] / (rt60.coerceAtLeast(0.05f) * sr))).toFloat()
        }
        preLen += (tPre * sr - preLen) * k
        val dry = 1f - d
        val norm = 2f / n
        var e = 0f
        for (s in 0 until count) {
            // pre-delay
            pre[prePos] = input[s]
            var rp = prePos - preLen; if (rp < 0) rp += pre.size
            if (rp >= pre.size) rp -= pre.size   // a tiny negative offset rounds up to exactly the size in float
            val ri = rp.toInt(); val rf = rp - ri
            val x0 = pre[ri]; val x1 = pre[if (ri + 1 >= pre.size) 0 else ri + 1]
            var x = x0 + (x1 - x0) * rf
            prePos = if (prePos + 1 >= pre.size) 0 else prePos + 1
            // two allpasses to thicken the onset
            val a1 = ap1[ap1Pos]; val y1 = a1 - 0.6f * x; ap1[ap1Pos] = x + 0.6f * y1; ap1Pos = if (ap1Pos + 1 >= ap1.size) 0 else ap1Pos + 1; x = y1
            val a2 = ap2[ap2Pos]; val y2 = a2 - 0.6f * x; ap2[ap2Pos] = x + 0.6f * y2; ap2Pos = if (ap2Pos + 1 >= ap2.size) 0 else ap2Pos + 1; x = y2

            var sum = 0f
            for (i in 0 until n) {
                val line = lines[i]
                var r = pos[i] - len[i]; if (r < 0) r += maxLen
                if (r >= maxLen) r -= maxLen   // same rounding: pos - len just below zero plus maxLen is maxLen in float
                val ii = r.toInt(); val f = r - ii
                val a = line[ii]; val b = line[if (ii + 1 >= maxLen) 0 else ii + 1]
                val o = a + (b - a) * f
                var l = dry * o + d * lp[i]
                if (l > -1e-20f && l < 1e-20f) l = 0f
                lp[i] = l
                val v = l * gains[i]
                tap[i] = o
                lines[i][pos[i]] = v   // temporarily holds v; the matrix step below subtracts the common term
                sum += v
            }
            val mix = sum * norm
            var l = 0f; var r = 0f
            val inj = x * 0.35f
            for (i in 0 until n) {
                val line = lines[i]
                val v = line[pos[i]]
                line[pos[i]] = v - mix + (if (i and 1 == 0) inj else -inj)
                pos[i] = if (pos[i] + 1 >= maxLen) 0 else pos[i] + 1
                if (i and 1 == 0) l += if (i and 2 == 0) tap[i] else -tap[i] else r += if (i and 2 == 0) tap[i] else -tap[i]
            }
            outL[s] = l * wet; outR[s] = r * wet
            e += l * l + r * r
        }
        energy = e / count
    }
}
