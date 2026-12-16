package io.github.tankimprio.audioproduction.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import io.github.tankimprio.audioproduction.domain.audio.FlacEncoder
import io.github.tankimprio.audioproduction.domain.audio.Resampler
import io.github.tankimprio.audioproduction.domain.audio.SampleFormat
import io.github.tankimprio.audioproduction.domain.audio.WavStreamWriter
import java.io.File
import java.io.OutputStream
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Export file types (blueprint Part 15). Opus needs Android 10+; MP3 uses the LAME encoder. */
enum class ExportFormat(val extension: String, val mime: String, val lossy: Boolean) {
    WAV("wav", "audio/wav", false),
    FLAC("flac", "audio/flac", false),
    M4A("m4a", "audio/mp4", true),
    MP3("mp3", "audio/mpeg", true),
    OPUS("ogg", "audio/ogg", true);

    val available: Boolean
        get() = when (this) {
            OPUS -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasEncoder(MediaFormat.MIMETYPE_AUDIO_OPUS)
            M4A -> hasEncoder(MediaFormat.MIMETYPE_AUDIO_AAC)
            MP3 -> Mp3Encoder.available
            else -> true
        }

    companion object {
        private fun hasEncoder(mime: String): Boolean = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, true) } }
        }.getOrDefault(false)
    }
}

/** Receives planar float audio at the export rate and writes one file. */
interface AudioSink {
    fun write(planar: Array<FloatArray>, frames: Int)
    fun finish()
    fun abort() {}
}

class WavSink(out: OutputStream, sampleRate: Int, private val channels: Int, format: SampleFormat, private val totalFrames: Long) : AudioSink {
    private val stream = out.buffered(1 shl 16)
    private val writer = WavStreamWriter(stream, sampleRate, channels, format, totalFrames)
    private var inter = FloatArray(0)
    private var written = 0L

    override fun write(planar: Array<FloatArray>, frames: Int) {
        val n = minOf(frames.toLong(), totalFrames - written).toInt()
        if (n <= 0) return
        if (inter.size < n * channels) inter = FloatArray(n * channels)
        for (i in 0 until n) for (c in 0 until channels) inter[i * channels + c] = planar[c][i]
        writer.write(inter, n * channels)
        written += n
    }

    override fun finish() {
        val pad = Array(channels) { FloatArray(1024) }
        while (written < totalFrames) write(pad, minOf(1024L, totalFrames - written).toInt())
        stream.flush()
    }
}

class FlacSink(out: OutputStream, sampleRate: Int, channels: Int, bits: Int, private val totalFrames: Long, tags: Map<String, String>) : AudioSink {
    private val stream = out.buffered(1 shl 16)
    private val encoder = FlacEncoder(stream, sampleRate, channels, bits, totalFrames, tags)
    private val ch = channels
    private var written = 0L

    override fun write(planar: Array<FloatArray>, frames: Int) {
        val n = minOf(frames.toLong(), totalFrames - written).toInt()
        if (n <= 0) return
        encoder.write(planar, n)
        written += n
    }

    override fun finish() {
        val pad = Array(ch) { FloatArray(1024) }
        while (written < totalFrames) write(pad, minOf(1024L, totalFrames - written).toInt())
        encoder.finish()
        stream.flush()
    }
}

/**
 * AAC (in .m4a) and Opus (in .ogg) through the phone's own encoders. The file is written to [temp] first
 * (the muxer needs a real file) and the caller copies it to the user's location.
 */
class MediaCodecSink(
    private val temp: File,
    private val format: ExportFormat,
    private val sampleRate: Int,
    private val channels: Int,
    bitrateKbps: Int,
) : AudioSink {
    private val mime = if (format == ExportFormat.OPUS) MediaFormat.MIMETYPE_AUDIO_OPUS else MediaFormat.MIMETYPE_AUDIO_AAC
    private val codec: MediaCodec = MediaCodec.createEncoderByType(mime)
    private val muxer: MediaMuxer
    private var trackIndex = -1
    private var muxerStarted = false
    private var presentationFrames = 0L
    private val info = MediaCodec.BufferInfo()
    private val pending = ShortQueue()
    private var ditherState = 0x1234567

    init {
        val mf = MediaFormat.createAudioFormat(mime, sampleRate, channels)
        mf.setInteger(MediaFormat.KEY_BIT_RATE, bitrateKbps * 1000)
        if (format == ExportFormat.M4A) mf.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        mf.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        codec.configure(mf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val outType = if (format == ExportFormat.OPUS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
        } else {
            MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
        }
        muxer = MediaMuxer(temp.path, outType)
    }

    private fun dither(): Float {
        ditherState = ditherState * 1103515245 + 12345
        val a = (ditherState ushr 8 and 0xFFFF) / 65536f
        ditherState = ditherState * 1103515245 + 12345
        val b = (ditherState ushr 8 and 0xFFFF) / 65536f
        return a - b
    }

    override fun write(planar: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) for (c in 0 until channels) {
            val v = (planar[c][i] * 32767f + dither()).roundToInt().coerceIn(-32768, 32767)
            pending.add(v.toShort())
        }
        feed(false)
    }

    private fun feed(end: Boolean) {
        while (pending.size > 0 || end) {
            val index = codec.dequeueInputBuffer(10_000)
            if (index < 0) { drain(false); continue }
            val buf = codec.getInputBuffer(index)!!.order(ByteOrder.nativeOrder())
            buf.clear()
            val shorts = minOf(pending.size, buf.remaining() / 2 / channels * channels)
            for (k in 0 until shorts) buf.putShort(pending.take())
            val timeUs = presentationFrames * 1_000_000L / sampleRate
            presentationFrames += shorts / channels
            val last = end && pending.size == 0
            codec.queueInputBuffer(index, 0, shorts * 2, timeUs, if (last) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
            drain(false)
            if (last) break
        }
    }

    private fun drain(untilEnd: Boolean) {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (untilEnd) 10_000 else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!untilEnd) return
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
                index >= 0 -> {
                    val buf = codec.getOutputBuffer(index)!!
                    val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!isConfig && info.size > 0 && muxerStarted) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(trackIndex, buf, info)
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    override fun finish() {
        feed(true)
        drain(true)
        release()
    }

    private fun release() {
        runCatching { codec.stop() }
        codec.release()
        if (muxerStarted) runCatching { muxer.stop() }
        runCatching { muxer.release() }
    }

    override fun abort() {
        runCatching { release() }
        temp.delete()
    }

    private class ShortQueue {
        private var data = ShortArray(65_536)
        private var head = 0
        private var tail = 0
        val size: Int get() = tail - head

        fun add(v: Short) {
            if (tail == data.size) {
                val live = size
                if (live * 2 > data.size) data = data.copyOf(data.size * 2)
                System.arraycopy(data, head, data, 0, live)
                head = 0; tail = live
            }
            data[tail++] = v
        }

        fun take(): Short = data[head++]
    }
}

/** MP3 through LAME (LGPL, bundled as a native library). Constant bitrate, best quality setting. */
class Mp3Sink(private val out: OutputStream, sampleRate: Int, private val channels: Int, bitrateKbps: Int, tags: Map<String, String>) : AudioSink {
    private val encoder = Mp3Encoder(sampleRate, channels, bitrateKbps, tags)
    private val stream = out.buffered(1 shl 16)

    override fun write(planar: Array<FloatArray>, frames: Int) {
        val bytes = encoder.encode(planar[0], if (channels > 1) planar[1] else planar[0], frames)
        stream.write(bytes)
    }

    override fun finish() {
        stream.write(encoder.flush())
        stream.flush()
        encoder.close()
    }

    override fun abort() = encoder.close()
}

/** Converts 48 kHz planar audio to another rate (one resampler per channel), giving exactly [totalOut] frames. */
class ResamplingSink(private val target: AudioSink, inRate: Int, outRate: Int, private val channels: Int, private val totalOut: Long) : AudioSink {
    private val resamplers = List(channels) { Resampler(inRate, outRate) }
    private val outputs = List(channels) { FloatQueue() }
    private var emitted = 0L

    override fun write(planar: Array<FloatArray>, frames: Int) {
        for (c in 0 until channels) resamplers[c].process(planar[c].copyOf(frames), frames) { b, n -> outputs[c].add(b, n) }
        drain()
    }

    private fun drain() {
        val ready = outputs.minOf { it.size }
        if (ready == 0) return
        val n = minOf(ready.toLong(), totalOut - emitted).toInt()
        val block = Array(channels) { outputs[it].take(ready) }
        if (n > 0) target.write(block, n)
        emitted += maxOf(0, n)
    }

    override fun finish() {
        for (c in 0 until channels) resamplers[c].flush { b, n -> outputs[c].add(b, n) }
        drain()
        target.finish()
    }

    override fun abort() = target.abort()

    private class FloatQueue {
        private var data = FloatArray(16_384)
        var size = 0
            private set

        fun add(b: FloatArray, n: Int) {
            if (size + n > data.size) data = data.copyOf(maxOf(data.size * 2, size + n))
            System.arraycopy(b, 0, data, size, n)
            size += n
        }

        fun take(n: Int): FloatArray {
            val out = data.copyOf(n)
            System.arraycopy(data, n, data, 0, size - n)
            size -= n
            return out
        }
    }
}
