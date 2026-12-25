package com.blarkov.game.audio

import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.random.Random

/** Turns one cue file into 16-bit interleaved PCM. Android uses MediaCodec; tests use a generator. */
fun interface PcmDecoder {
    /** [frames] is the true length from cues.json; the result must be cut or padded to exactly `frames * channels` shorts. */
    fun decode(path: String, frames: Int, channels: Int): ShortArray?
}

/**
 * Decoded cues, kept in memory up to [budgetBytes]. Decoding happens on a loader thread, once; the game thread only
 * looks up what is ready and never waits. Loops and long beds are decoded like everything else and looped in PCM.
 * When over budget the cues unused the longest are dropped and decoded again if they are needed.
 */
class SampleBank(
    private val manifest: Manifest,
    private val decoder: PcmDecoder,
    private val budgetBytes: Long = 96L shl 20,
    private val log: (String) -> Unit = {},
    seed: Int = 1,
) {
    private val base = IntArray(manifest.byIndex.size)
    private val slots: AtomicReferenceArray<Sample?>
    init {
        var n = 0
        for (c in manifest.byIndex) { base[c.index] = n; n += c.variations }
        slots = AtomicReferenceArray(n)
    }
    private val rng = Random(seed)
    private val lastPick = IntArray(manifest.byIndex.size) { -1 }
    private val lastUse = LongArray(manifest.byIndex.size)
    private val queued = BooleanArray(manifest.byIndex.size)
    private val failed = BooleanArray(manifest.byIndex.size)
    /** A cue the game asked for and found missing goes before everything still waiting in the preload, which has hundreds of files. */
    private class Request(val cue: CueDef, val urgent: Boolean, val seq: Long)
    private val seq = AtomicLong()
    private val requests = PriorityBlockingQueue<Request>(64, compareBy<Request>({ !it.urgent }, { it.seq }))
    private val urgentQueued = BooleanArray(manifest.byIndex.size)
    private var startedAt = 0L
    private var preloadReported = false
    @Volatile private var clock = 0L
    @Volatile var loadedBytes = 0L
        private set
    @Volatile private var stop = false
    @Volatile private var loading = false
    private var thread: Thread? = null

    /** Nothing is waiting to be decoded and nothing is being decoded. */
    fun idle() = requests.isEmpty() && !loading

    /** Starts the loader thread. [preload] is decoded first, in order; after that it serves [get] requests. */
    fun start(preload: List<CueDef>) {
        if (thread != null) return
        startedAt = System.nanoTime()
        for (c in preload) requestOnce(c)
        thread = Thread({ loop() }, "blarkov-audio-load").also { it.priority = Thread.NORM_PRIORITY - 1; it.isDaemon = true; it.start() }
    }

    fun close() { stop = true; thread?.interrupt() }

    private fun loop() {
        while (!stop) {
            val r = try { requests.take() } catch (_: InterruptedException) { return }
            val c = r.cue
            loading = true
            try { load(c) } catch (e: Throwable) { log("sound cue ${c.name} would not decode: ${e.message}"); failed[c.index] = true }
            queued[c.index] = false; urgentQueued[c.index] = false; loading = false
            if (!preloadReported && requests.isEmpty()) {
                preloadReported = true
                log("sound bank: everything asked for is decoded after ${(System.nanoTime() - startedAt) / 1_000_000} ms, ${loadedBytes shr 20} MB")
            }
        }
    }

    private fun requestOnce(c: CueDef) {
        synchronized(queued) { if (queued[c.index] || failed[c.index]) return; queued[c.index] = true }
        requests.add(Request(c, false, seq.incrementAndGet()))
    }

    private fun requestNow(c: CueDef) {
        synchronized(queued) { if (urgentQueued[c.index] || failed[c.index]) return; urgentQueued[c.index] = true; queued[c.index] = true }
        requests.add(Request(c, true, seq.incrementAndGet()))
    }

    /** Decodes every variation of [c] now, on the calling thread. */
    fun load(c: CueDef) {
        for (v in 0 until c.variations) {
            if (slots.get(base[c.index] + v) != null) continue
            val frames = c.samples[v]
            val pcm = decoder.decode(c.files[v], frames, c.channels)
            if (pcm == null) { log("sound file missing or unreadable: ${c.files[v]}"); failed[c.index] = true; continue }
            slots.set(base[c.index] + v, Sample(c.name, pcm, c.channels))
            loadedBytes += pcm.size * 2L
        }
        trim(c)
    }

    private fun trim(keep: CueDef) {
        if (loadedBytes <= budgetBytes) return
        val now = clock
        // Only beds are given back. Everything else is preloaded once and kept: a one-shot dropped here (the bell, a gun nobody has fired yet)
        // would be silent the first time it is wanted, because decoding it takes longer than the moment it is wanted for.
        val order = manifest.byIndex.filter { it !== keep && it.group.name.startsWith("bed") && lastUse[it.index] < now - 600 && anyLoaded(it) }.sortedBy { lastUse[it.index] }
        for (c in order) {
            if (loadedBytes <= budgetBytes) break
            for (v in 0 until c.variations) { val s = slots.getAndSet(base[c.index] + v, null); if (s != null) loadedBytes -= s.bytes }
        }
    }

    private fun anyLoaded(c: CueDef): Boolean { for (v in 0 until c.variations) if (slots.get(base[c.index] + v) != null) return true; return false }

    /** Ticks up once per frame (any steady clock will do); it orders cues for eviction. */
    fun tick() { clock++ }

    fun isLoaded(c: CueDef) = anyLoaded(c)

    /**
     * A variation that is ready, never the one played last when there is another. [side] 0 or 1 prefers even or odd
     * variations (left and right foot). Returns null, and asks for the cue to be loaded, when none is ready.
     */
    fun pick(c: CueDef, side: Int = -1): Sample? {
        lastUse[c.index] = clock
        val n = c.variations
        var count = 0
        var chosen = -1
        // reservoir-pick among ready variations that are not the last one, preferring the foot's parity
        for (pass in 0..1) {
            for (v in 0 until n) {
                if (slots.get(base[c.index] + v) == null) continue
                if (pass == 0 && (v == lastPick[c.index] || (side >= 0 && n > 1 && (v and 1) != side))) continue
                count++
                if (rng.nextInt(count) == 0) chosen = v
            }
            if (chosen >= 0) break
        }
        if (chosen < 0) { requestNow(c); return null }
        lastPick[c.index] = chosen
        return slots.get(base[c.index] + chosen)
    }
}
