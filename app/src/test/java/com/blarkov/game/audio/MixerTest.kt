package com.blarkov.game.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

private const val SR = 44100

internal fun group(index: Int, bus: Bus = Bus.SFX, priority: Int = 50, max: Int = 8) = GroupDef("g$index", index, bus, priority, max, false, false)

internal fun sine(freq: Float, seconds: Float, amp: Float = 0.5f, channels: Int = 1): Sample {
    val n = (SR * seconds).toInt()
    val d = ShortArray(n * channels)
    for (i in 0 until n) { val v = (sin(2.0 * PI * freq * i / SR) * amp * 32767).toInt().toShort(); for (c in 0 until channels) d[i * channels + c] = v }
    return Sample("sine", d, channels)
}

internal fun render(m: Mixer, seconds: Float): ShortArray {
    val frames = (seconds * SR).toInt() / Mixer.BLOCK * Mixer.BLOCK
    val out = ShortArray(frames * 2)
    m.render(out, 0, frames)
    return out
}

private fun rms(s: ShortArray, ch: Int, from: Int = 0, to: Int = s.size / 2): Float {
    var a = 0.0
    for (i in from until to) { val v = s[i * 2 + ch] / 32768.0; a += v * v }
    return sqrt(a / max(1, to - from)).toFloat()
}

private fun peak(s: ShortArray): Float { var p = 0; for (v in s) p = max(p, abs(v.toInt())); return p / 32768f }

private fun mixer(groups: List<GroupDef> = listOf(group(0), group(1, priority = 90, max = 2)), maxVoices: Int = 40) =
    Mixer(SR, IntArray(groups.size) { groups[it].priority }, IntArray(groups.size) { groups[it].maxVoices }, maxVoices)

class MixerTest {
    private val g0 = group(0)

    @Test fun silenceWhenIdle() {
        val m = mixer()
        val out = render(m, 1f)
        assertEquals(0, out.count { it.toInt() != 0 })
        assertEquals(0, m.activeVoices)
    }

    @Test fun centreSourceHasEqualLevelsAndEqualPowerLoss() {
        val m = mixer(); m.play(sine(1000f, 1f), g0, 1f)
        val out = render(m, 0.5f)
        val l = rms(out, 0, 4000, 18000); val r = rms(out, 1, 4000, 18000)
        assertEquals(l, r, 0.01f)
        // 0.5 amplitude sine = 0.354 rms, minus 3 dB for the equal-power centre
        assertEquals(0.354f * 0.7071f, l, 0.02f)
    }

    @Test fun hardPanSilencesTheFarEar() {
        val m = mixer(); m.play(sine(500f, 1f), g0, 1f, pan = 1f)
        val out = render(m, 0.4f)
        assertTrue(rms(out, 1, 3000, 15000) > 0.2f)
        assertTrue(rms(out, 0, 3000, 15000) < 0.02f)
    }

    @Test fun nearEarHearsItFirst() {
        val m = mixer()
        val click = Sample("click", ShortArray(2000).also { it[100] = 20000 }, 1)
        m.play(click, g0, 1f, pan = -0.9f)
        val out = render(m, 0.1f)
        var firstL = -1; var firstR = -1
        for (i in 0 until out.size / 2) { if (firstL < 0 && abs(out[i * 2].toInt()) > 200) firstL = i; if (firstR < 0 && abs(out[i * 2 + 1].toInt()) > 200) firstR = i }
        assertTrue("left $firstL right $firstR", firstL in 0..firstR)
    }

    @Test fun lowpassCutsHighFrequencies() {
        val open = mixer().also { it.play(sine(8000f, 1f), g0, 1f) }
        val shut = mixer().also { it.play(sine(8000f, 1f), g0, 1f, lowpassHz = 500f) }
        val a = rms(render(open, 0.4f), 0, 4000, 15000); val b = rms(render(shut, 0.4f), 0, 4000, 15000)
        assertTrue("open $a closed $b", b < a * 0.1f)
    }

    @Test fun delayHoldsTheSoundBack() {
        val m = mixer(); m.play(sine(1000f, 1f), g0, 1f, delaySec = 0.1f)
        val out = render(m, 0.3f)
        assertEquals(0f, rms(out, 0, 0, 4000), 1e-4f)
        assertTrue(rms(out, 0, 5500, 9000) > 0.1f)
    }

    @Test fun startOffsetSkipsTheBeginning() {
        val m = mixer()
        val s = Sample("two", ShortArray(SR) { if (it < SR / 2) 0 else 16000 }, 1)
        m.play(s, g0, 1f, startSec = 0.5f)
        assertTrue(rms(render(m, 0.1f), 0, 500, 3000) > 0.1f)
    }

    @Test fun loopsRunPastTheirLengthWithoutAGap() {
        val m = mixer(); val s = sine(490f, 0.1f, 0.5f)
        m.play(s, g0, 1f, loop = true)
        val out = render(m, 1f)
        assertTrue(m.hasVoice(1))
        var quiet = 0
        for (i in 4000 until out.size / 2 - 4000 step 100) if (abs(out[i * 2].toInt()) < 1 && abs(out[i * 2 + 2].toInt()) < 1 && abs(out[i * 2 + 4].toInt()) < 1) quiet++
        assertTrue("silent stretches $quiet", quiet < 5)
        // the seam is a whole number of periods: no click bigger than the signal's own steepest step
        var maxStep = 0; for (i in 1 until out.size / 2) maxStep = max(maxStep, abs(out[i * 2] - out[(i - 1) * 2]))
        assertTrue("step $maxStep", maxStep < 3000)
    }

    @Test fun oneShotsEndAndFreeTheirVoice() {
        val m = mixer(); m.play(sine(1000f, 0.1f), g0, 1f)
        render(m, 0.5f)
        assertEquals(0, m.activeVoices)
    }

    @Test fun groupLimitStealsTheQuietestOldest() {
        val gs = listOf(group(0, max = 2))
        val m = mixer(gs)
        val a = m.play(sine(300f, 2f), gs[0], 1f); val b = m.play(sine(400f, 2f), gs[0], 0.1f); m.play(sine(500f, 2f), gs[0], 0.8f)
        render(m, 0.05f)
        assertEquals(2, m.activeVoices)
        assertTrue(m.hasVoice(a)); assertTrue("quiet voice should go", !m.hasVoice(b))
        assertTrue(m.stolen >= 1)
    }

    @Test fun higherPriorityWinsWhenAllVoicesAreTaken() {
        val gs = listOf(group(0, priority = 10, max = 8), group(1, priority = 100, max = 8))
        val m = mixer(gs, maxVoices = 4)
        val low = (0 until 4).map { m.play(sine(200f + it * 50, 2f), gs[0], 1f) }
        val hi = m.play(sine(900f, 2f), gs[1], 1f)
        render(m, 0.05f)
        assertEquals(4, m.activeVoices)
        assertTrue(m.hasVoice(hi))
        assertEquals(3, low.count { m.hasVoice(it) })
        // and a low priority sound cannot take a high one's place
        m.play(sine(250f, 2f), gs[0], 1f)
        render(m, 0.05f)
        assertTrue(m.hasVoice(hi))
    }

    @Test fun neverMoreThanFortyVoices() {
        val gs = listOf(group(0, max = 100))
        val m = mixer(gs)
        repeat(90) { m.play(sine(100f + it * 7, 3f), gs[0], 0.2f) }
        render(m, 0.1f)
        assertEquals(40, m.activeVoices)
    }

    @Test fun fortyLoudVoicesDoNotClip() {
        val gs = listOf(group(0, max = 100))
        val m = mixer(gs)
        repeat(40) { m.play(sine(150f + it * 31, 1f, 1f), gs[0], 1f) }
        val out = render(m, 0.6f)
        assertTrue("peak ${peak(out)}", peak(out) < 1f)
        assertTrue(out.none { abs(it.toInt()) >= 32767 })
        assertTrue(peak(out) > 0.5f)
    }

    @Test fun stoppedVoicesFadeToSilence() {
        val m = mixer(); val id = m.play(sine(300f, 5f), g0, 1f)
        render(m, 0.2f); m.stop(id, 0.05f)
        val out = render(m, 0.3f)
        assertEquals(0, m.activeVoices)
        assertEquals(0f, rms(out, 0, 6000, 12000), 1e-4f)
    }

    @Test fun duckingLowersTheBusAndLetsItBackUp() {
        val gs = listOf(group(0, Bus.WORLD))
        val m = mixer(gs); m.play(sine(300f, 5f), gs[0], 1f, loop = true)
        val a = rms(render(m, 0.3f), 0, 3000, 12000)
        m.duck(Mixer.busMask(Bus.WORLD), 0.25f, 0.01f, 0.3f, 0.3f)
        val d = render(m, 0.3f); val ducked = rms(d, 0, 5000, 12000)
        val later = render(m, 1.5f); val back = rms(later, 0, later.size / 2 - 8000, later.size / 2 - 1000)
        assertTrue("normal $a ducked $ducked", ducked < a * 0.4f)
        assertTrue("back $back", back > a * 0.9f)
    }

    @Test fun reverbSendAddsATail() {
        val gs = listOf(group(0, Bus.WORLD))
        val burst = Sample("b", ShortArray(2000) { if (it < 400) 16000 else 0 }, 1)
        val dry = mixer(gs).also { it.play(burst, gs[0], 1f) }
        val wet = mixer(gs).also { it.play(burst, gs[0], 1f, send = 0.8f) }
        val a = render(dry, 0.5f); val b = render(wet, 0.5f)
        assertEquals(0f, rms(a, 0, 14000, 20000), 1e-4f)
        assertTrue("tail ${rms(b, 0, 14000, 20000)}", rms(b, 0, 14000, 20000) > 0.0005f)
    }

    @Test fun perVoiceChangesRampWithoutAClick() {
        val m = mixer(); val id = m.play(sine(200f, 5f, 0.5f), g0, 1f, loop = true)
        render(m, 0.2f); m.set(id, gain = 0f, rampSec = 0.1f)
        val out = render(m, 0.3f)
        var maxStep = 0; for (i in 1 until out.size / 2) maxStep = max(maxStep, abs(out[i * 2] - out[(i - 1) * 2]))
        assertTrue("step $maxStep", maxStep < 1500)
        assertEquals(0f, rms(out, 0, 9000, 12000), 0.002f)
    }

    @Test fun musicDecksPlayAStreamOnTheMusicBus() {
        val m = mixer(); val buf = StreamBuffer()
        val tone = ShortArray(8192 * 2) { (sin(2 * PI * 330 * (it / 2) / SR) * 8000).toInt().toShort() }
        buf.write(tone, 8192)
        m.music(0, buf, 1f, 0.05f)
        val out = render(m, 0.15f)
        assertTrue(rms(out, 0, 3000, 6000) > 0.05f)
    }

    @Test fun commandRingHoldsUpWithManyProducers() {
        val gs = listOf(group(0, max = 1000))
        val m = mixer(gs)
        val s = sine(440f, 0.05f, 0.01f)
        val threads = (0 until 4).map { Thread { repeat(300) { m.play(s, gs[0], 0.01f); Thread.sleep(0, 20000) } } }
        val rendering = Thread { repeat(120) { render(m, 0.01f); Thread.sleep(1) } }
        threads.forEach { it.start() }; rendering.start()
        threads.forEach { it.join() }; rendering.join()
        render(m, 0.2f)
        assertEquals("dropped commands", 0, m.dropped)
    }

    @Test fun fortyVoicesTakeUnderFifteenPercentOfRealTime() {
        val gs = listOf(group(0, Bus.WORLD, max = 100))
        val m = mixer(gs)
        val mono = sine(440f, 4f, 0.2f); val st = sine(220f, 4f, 0.2f, channels = 2)
        fun fill() { for (i in 0 until 40) m.play(if (i % 4 == 0) st else mono, gs[0], 0.1f, pan = (i % 9 - 4) / 4f, lowpassHz = if (i % 3 == 0) 3000f else 20000f, send = 0.2f, pitch = 1f + i * 0.003f, loop = true) }
        fill()
        val warm = ShortArray(Mixer.BLOCK * 2)
        repeat(1500) { m.render(warm, 0, Mixer.BLOCK) }          // let the JIT settle
        assertEquals(40, m.activeVoices)
        val blocks = 2500
        val t0 = System.nanoTime()
        repeat(blocks) { m.render(warm, 0, Mixer.BLOCK) }
        val spent = (System.nanoTime() - t0) / 1e9
        val real = blocks * Mixer.BLOCK.toDouble() / SR
        assertTrue("used ${"%.1f".format(spent / real * 100)}% of real time", spent < real * 0.15)
    }
}

class ReverbTest {
    private fun burst(r: Reverb, blocks: Int): FloatArray {
        val inp = FloatArray(Mixer.BLOCK); inp[0] = 1f
        val l = FloatArray(Mixer.BLOCK); val rr = FloatArray(Mixer.BLOCK)
        val env = FloatArray(blocks)
        for (b in 0 until blocks) {
            r.process(if (b == 0) inp else FloatArray(Mixer.BLOCK), Mixer.BLOCK, l, rr)
            var e = 0f; for (i in 0 until Mixer.BLOCK) e += l[i] * l[i] + rr[i] * rr[i]
            env[b] = sqrt(e / Mixer.BLOCK)
        }
        return env
    }

    @Test fun decaysAndStaysStable() {
        for (p in ReverbPreset.ALL) {
            val r = Reverb(SR); r.setPreset(p, 0f)
            val env = burst(r, 700)
            assertTrue("${p.name} has a tail", env.drop(2).take(60).max() > 1e-4f)
            assertTrue("${p.name} dies out ${env.last()}", env.last() < 1e-3f)
            assertTrue("${p.name} finite", env.all { it.isFinite() })
        }
    }

    @Test fun changingPlacesAllTheTimeNeverReadsOutsideTheDelayLines() {
        // a device crash: pos - len a hair under zero plus the line length rounded up to the length itself
        val r = Reverb(SR); val rnd = java.util.Random(7)
        val inp = FloatArray(Mixer.BLOCK) { rnd.nextFloat() - 0.5f }; val l = FloatArray(Mixer.BLOCK); val rr = FloatArray(Mixer.BLOCK)
        for (b in 0 until 6000) {
            if (b % 3 == 0) r.setPreset(ReverbPreset.ALL[rnd.nextInt(ReverbPreset.ALL.size)], rnd.nextFloat() * 0.05f)
            r.process(inp, Mixer.BLOCK, l, rr)
        }
        assertTrue(l.all { it.isFinite() })
    }

    @Test fun longerPresetsRingLonger() {
        fun tail(p: ReverbPreset): Int { val r = Reverb(SR); r.setPreset(p, 0f); val e = burst(r, 700); val peak = e.max(); return e.indexOfLast { it > peak * 0.001f } }
        assertTrue(tail(ReverbPreset.TIN) > tail(ReverbPreset.TIMBER))
        assertTrue(tail(ReverbPreset.STAIRWELL) > tail(ReverbPreset.BRICK))
    }

    @Test fun aSoundAskedForCountsAsAliveBeforeTheAudioThreadPicksItUp() {
        val m = mixer()
        val id = m.play(sine(440f, 1f), group(0), 0.5f, loop = true)
        assertTrue("asked for, not started yet", m.isAlive(id) && !m.hasVoice(id))
        render(m, 0.05f)
        assertTrue(m.hasVoice(id) && m.isAlive(id))
        m.stop(id, 0.01f); render(m, 0.1f)
        assertTrue("stopped for good", !m.isAlive(id))
    }
}
