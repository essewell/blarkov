package com.blarkov.game.audio

/** Decoded 16-bit PCM, interleaved. Cut to the length cues.json gives, so loops are seamless. */
class Sample(val name: String, val data: ShortArray, val channels: Int) {
    val frames = data.size / channels
    val bytes get() = data.size * 2L
}

/** A stereo stream that a decoder thread fills and the audio thread drains (music). Single producer, single consumer. */
class StreamBuffer(private val capacityFrames: Int = 1 shl 16) {
    private val data = ShortArray(capacityFrames * 2)
    @Volatile private var writePos = 0L
    @Volatile private var readPos = 0L
    @Volatile var finished = false

    fun space(): Int = capacityFrames - (writePos - readPos).toInt()
    fun available(): Int = (writePos - readPos).toInt()

    /** Interleaved stereo frames in, as many as fit. */
    fun write(src: ShortArray, frames: Int): Int {
        val n = minOf(frames, space())
        var w = writePos
        for (i in 0 until n) {
            val at = ((w % capacityFrames).toInt()) * 2
            data[at] = src[i * 2]; data[at + 1] = src[i * 2 + 1]; w++
        }
        writePos = w
        return n
    }

    /** Fills [l] and [r] with up to [n] frames and returns how many it had; the rest is the caller's to silence. */
    fun read(l: FloatArray, r: FloatArray, n: Int): Int {
        val got = minOf(n, available())
        var p = readPos
        for (i in 0 until got) {
            val at = ((p % capacityFrames).toInt()) * 2
            l[i] = data[at] * K; r[i] = data[at + 1] * K; p++
        }
        readPos = p
        return got
    }

    private companion object { const val K = 1f / 32768f }
}
