package com.blarkov.game.audio

import android.content.res.AssetManager
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** An OGG Vorbis file decoded through MediaCodec, in pieces. Used for cues (read whole) and music (read as it plays). */
class OggStream(bytes: ByteArray) : AutoCloseable {
    private val extractor = MediaExtractor()
    private val codec: MediaCodec
    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var outputDone = false
    var channels = 2
        private set
    var sampleRate = 44100
        private set
    /** Decoded shorts that did not fit the caller's buffer last time. */
    private var carry = ShortArray(0)
    private var carryAt = 0

    init {
        extractor.setDataSource(object : MediaDataSource() {
            override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                if (position >= bytes.size) return -1
                val n = minOf(size.toLong(), bytes.size - position).toInt()
                System.arraycopy(bytes, position.toInt(), buffer, offset, n)
                return n
            }
            override fun getSize(): Long = bytes.size.toLong()
            override fun close() {}
        })
        val fmt = (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }.indexOfFirst { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        require(fmt >= 0) { "no audio track" }
        extractor.selectTrack(fmt)
        val format = extractor.getTrackFormat(fmt)
        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME) ?: error("no mime"))
        codec.configure(format, null, null, 0)
        codec.start()
    }

    val finished get() = outputDone && carryAt >= carry.size

    /** Fills [dst] with up to [max] interleaved shorts and returns how many; 0 at the end of the file. */
    fun read(dst: ShortArray, max: Int): Int {
        var n = 0
        while (n < max) {
            if (carryAt < carry.size) {
                val c = minOf(max - n, carry.size - carryAt)
                System.arraycopy(carry, carryAt, dst, n, c); n += c; carryAt += c
                continue
            }
            if (outputDone) break
            pump()
        }
        return n
    }

    private fun pump() {
        if (!inputDone) {
            val i = codec.dequeueInputBuffer(0)
            if (i >= 0) {
                val buf = codec.getInputBuffer(i) ?: error("no input buffer")
                val size = extractor.readSampleData(buf, 0)
                if (size < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                else { codec.queueInputBuffer(i, 0, size, extractor.sampleTime, 0); extractor.advance() }
            }
        }
        val o = codec.dequeueOutputBuffer(info, if (inputDone) 10_000L else 2_000L)
        when {
            o >= 0 -> {
                val out = codec.getOutputBuffer(o)
                if (out != null && info.size > 0) {
                    out.position(info.offset); out.limit(info.offset + info.size)
                    val sb = out.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val arr = ShortArray(sb.remaining()); sb.get(arr)
                    carry = arr; carryAt = 0
                }
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                codec.releaseOutputBuffer(o, false)
            }
            o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                val f = codec.outputFormat
                channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT); sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            }
        }
    }

    /** Back to the start, for looping music. */
    fun rewind() {
        extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        codec.flush()
        inputDone = false; outputDone = false; carry = ShortArray(0); carryAt = 0
    }

    override fun close() {
        try { codec.stop() } catch (_: Exception) {}
        codec.release(); extractor.release()
    }
}

/** Reads a cue's file from the app assets and decodes it whole, cut or padded to the length cues.json gives. */
class MediaCodecDecoder(private val assets: AssetManager) : PcmDecoder {
    override fun decode(path: String, frames: Int, channels: Int): ShortArray? {
        val bytes = try { assets.open(path).use { it.readBytes() } } catch (_: java.io.IOException) { return null }
        OggStream(bytes).use { s ->
            require(s.channels == channels) { "$path has ${s.channels} channels, cues.json says $channels" }
            val want = frames * channels
            val out = ShortArray(want)
            var n = 0
            while (n < want) {
                val tmp = ShortArray(minOf(8192, want - n))
                val got = s.read(tmp, tmp.size)
                if (got <= 0) break
                System.arraycopy(tmp, 0, out, n, got); n += got
            }
            return out   // anything short is left as silence; Vorbis can drop up to 128 samples at the end
        }
    }
}
