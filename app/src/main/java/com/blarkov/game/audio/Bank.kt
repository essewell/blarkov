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
 * Every one-shot is preloaded and stays (a gun nobody has fired yet must not be silent the first time, and decoding takes longer than
 * the moment it is wanted for). Beds are the only thing given back: when they hold more than [budgetBytes] the ones unused the longest
 * go first, and all of them go when a raid ends ([releaseBeds]). They load again on demand.
 */
class SampleBank(
    private val manifest: Manifest,
    private val decoder: PcmDecoder,
    private val budgetBytes: Long = budgetFor(Runtime.getRuntime().maxMemory()),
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
    private val loaded = AtomicLong()
    /** What the beds alone hold; only this is held to the budget. */
    private val bedBytes = AtomicLong()
    val loadedBytes get() = loaded.get()
    /** Counted for the whole life of the bank: variations decoded, variations given back, and times a sound was wanted and not there. */
    @Volatile var decoded = 0; private set
    @Volatile var evicted = 0; private set
    @Volatile var missed = 0; private set
    @Volatile private var stop = false
    @Volatile private var loading = false
    private var thread: Thread? = null

    /** Nothing is waiting to be decoded and nothing is being decoded. */
    fun idle() = requests.isEmpty() && !loading

    companion object {
        private const val BUDGET_CEILING = 48L shl 20
        private const val BUDGET_SHARE = 8
        /** A bed idle for this many ticks (frames, so ten seconds at 60 Hz) may be given back. */
        private const val BED_IDLE_TICKS = 600

        /** What the beds may hold (the one-shots stay whatever it is): an eighth of the Java heap the phone allows, at most 48 MB. */
        fun budgetFor(maxHeapBytes: Long) = minOf(BUDGET_CEILING, maxHeapBytes / BUDGET_SHARE)
    }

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
            loaded.addAndGet(pcm.size * 2L)
            if (c.isBed) bedBytes.addAndGet(pcm.size * 2L)
            decoded++
        }
        trim(c)
    }

    private fun trim(keep: CueDef) {
        if (bedBytes.get() <= budgetBytes) return
        val now = clock
        // Only beds are given back. Everything else is preloaded once and kept: a one-shot dropped here (the bell, a gun nobody has fired yet)
        // would be silent the first time it is wanted, because decoding it takes longer than the moment it is wanted for.
        val order = manifest.byIndex.filter { it !== keep && it.isBed && lastUse[it.index] < now - BED_IDLE_TICKS && anyLoaded(it) }.sortedBy { lastUse[it.index] }
        for (c in order) {
            if (bedBytes.get() <= budgetBytes) break
            drop(c)
        }
    }

    private fun drop(c: CueDef) {
        for (v in 0 until c.variations) { val s = slots.getAndSet(base[c.index] + v, null); if (s != null) { loaded.addAndGet(-s.bytes); bedBytes.addAndGet(-s.bytes); evicted++ } }
    }

    /** A raid is over: nothing needs the beds until the next one, and they are most of what the bank holds (79 MB of 145). */
    fun releaseBeds() { for (c in manifest.byIndex) if (c.isBed && anyLoaded(c)) drop(c) }

    private val CueDef.isBed get() = group.name.startsWith("bed")

    /** Decodes [c] soon, behind what is already waiting, without anyone needing it yet. */
    fun prepare(c: CueDef) { if (!anyLoaded(c)) requestOnce(c) }

    private fun anyLoaded(c: CueDef): Boolean { for (v in 0 until c.variations) if (slots.get(base[c.index] + v) != null) return true; return false }

    /** Ticks up once per frame (any steady clock will do); it orders cues for eviction. */
    fun tick() { clock++ }

    fun stats() = "bank=${loadedBytes shr 20}MB beds=${bedBytes.get() shr 20}MB budget=${budgetBytes shr 20}MB decoded=$decoded evicted=$evicted missed=$missed"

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
        if (chosen < 0) { missed++; requestNow(c); return null }
        lastPick[c.index] = chosen
        return slots.get(base[c.index] + chosen)
    }
}
