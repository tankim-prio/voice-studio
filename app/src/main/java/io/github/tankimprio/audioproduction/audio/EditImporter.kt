package io.github.tankimprio.audioproduction.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import io.github.tankimprio.audioproduction.domain.audio.Resampler
import io.github.tankimprio.audioproduction.domain.audio.SampleFormat
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.domain.audio.WavFileWriter
import io.github.tankimprio.audioproduction.domain.edit.PlanarWavReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

/**
 * Brings audio into the Edit Studio as a 48 kHz 32-bit float WAV, keeping stereo (more channels are folded
 * to stereo). Works for any audio file the phone can decode and for the sound track of a video. The picked
 * file is never changed. The sample rate is converted only when it is not already 48 kHz.
 */
class EditImporter(private val context: Context) {
    sealed interface Result {
        data class Imported(val channels: Int, val frames: Long) : Result
        data class Failed(val reason: Reason) : Result
    }

    enum class Reason { UNSUPPORTED, NO_AUDIO, TOO_LONG, EMPTY, NO_SPACE }

    suspend fun import(uri: Uri, output: File, progress: (Float) -> Unit): Result = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return@withContext Result.Failed(Reason.NO_AUDIO)
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            if (durationUs > MAX_DURATION_US) return@withContext Result.Failed(Reason.TOO_LONG)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext Result.Failed(Reason.UNSUPPORTED)
            val codec = try {
                MediaCodec.createDecoderByType(mime)
            } catch (e: Exception) {
                return@withContext Result.Failed(Reason.UNSUPPORTED)
            }
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                decode(extractor, codec, output, durationUs, progress)
            } finally {
                runCatching { codec.stop() }
                codec.release()
            }
        } catch (e: java.io.IOException) {
            output.delete()
            Result.Failed(Reason.UNSUPPORTED)
        } catch (e: IllegalArgumentException) {
            output.delete()
            Result.Failed(Reason.UNSUPPORTED)
        } catch (e: IllegalStateException) {
            output.delete()
            Result.Failed(Reason.UNSUPPORTED)
        } finally {
            extractor.release()
        }
    }

    /** Copies one of the app's own WAV files (a take or a confirmed scene) into an edit. */
    suspend fun importWav(input: File, output: File, progress: (Float) -> Unit): Result = withContext(Dispatchers.IO) {
        val reader = PlanarWavReader.open(input) ?: return@withContext Result.Failed(Reason.UNSUPPORTED)
        reader.use { r ->
            val channels = minOf(2, r.channels)
            val writer = StereoWriter(output, channels, r.info.sampleRate)
            try {
                val buf = Array(r.channels) { FloatArray(BLOCK) }
                var pos = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val n = r.read(pos, buf, BLOCK)
                    if (n <= 0) break
                    writer.add(buf, n)
                    pos += n
                    progress((pos.toDouble() / r.length).toFloat())
                }
                val frames = writer.finish()
                if (frames == 0L) { output.delete(); Result.Failed(Reason.EMPTY) } else Result.Imported(channels, frames)
            } catch (e: Exception) {
                writer.abort(); output.delete()
                throw e
            }
        }
    }

    private suspend fun decode(
        extractor: MediaExtractor,
        codec: MediaCodec,
        output: File,
        durationUs: Long,
        progress: (Float) -> Unit,
    ): Result {
        val info = MediaCodec.BufferInfo()
        var writer: StereoWriter? = null
        var channels = 1
        var pcmFloat = false
        var inputDone = false
        var planar = Array(2) { FloatArray(0) }
        try {
            while (true) {
                coroutineContext.ensureActive()
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inBuf = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(inBuf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                            if (durationUs > 0) progress((extractor.sampleTime.toFloat() / durationUs).coerceIn(0f, 1f))
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || (outIndex >= 0 && writer == null)) {
                    val outFormat = codec.outputFormat
                    channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                    val rate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    pcmFloat = outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    if (writer == null) writer = StereoWriter(output, minOf(2, channels), rate)
                }
                if (outIndex >= 0) {
                    val outBuf = codec.getOutputBuffer(outIndex)!!.order(ByteOrder.nativeOrder())
                    outBuf.position(info.offset)
                    outBuf.limit(info.offset + info.size)
                    val frames = info.size / (channels * if (pcmFloat) 4 else 2)
                    val outCh = minOf(2, channels)
                    if (planar[0].size < frames) planar = Array(2) { FloatArray(frames) }
                    for (f in 0 until frames) {
                        var l = 0f
                        var r = 0f
                        for (c in 0 until channels) {
                            val v = if (pcmFloat) outBuf.float else outBuf.short / 32768f
                            // More than two channels: even ones to the left, odd ones to the right.
                            if (c % 2 == 0) l += v else r += v
                        }
                        if (channels > 2) {
                            l /= (channels + 1) / 2
                            r /= channels / 2
                        }
                        planar[0][f] = l
                        if (outCh == 2) planar[1][f] = r
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (frames > 0) writer?.add(planar, frames)
                    if ((writer?.written ?: 0) > MAX_FRAMES) {
                        writer?.abort()
                        output.delete()
                        return Result.Failed(Reason.TOO_LONG)
                    }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            val w = writer ?: return Result.Failed(Reason.EMPTY).also { output.delete() }
            val frames = w.finish()
            writer = null
            if (frames == 0L) {
                output.delete()
                return Result.Failed(Reason.EMPTY)
            }
            progress(1f)
            return Result.Imported(w.channels, frames)
        } finally {
            writer?.abort()
        }
    }

    /** Resamples each channel to 48 kHz and writes interleaved float WAV. */
    private class StereoWriter(file: File, val channels: Int, rate: Int) {
        private val writer = WavFileWriter(file, StudioAudio.SAMPLE_RATE, channels, SampleFormat.FLOAT_32)
        private val resamplers = if (rate != StudioAudio.SAMPLE_RATE) List(channels) { Resampler(rate, StudioAudio.SAMPLE_RATE) } else null
        private val pending = List(channels) { GrowBuffer() }
        private var inter = FloatArray(0)
        var written = 0L
            private set

        fun add(planar: Array<FloatArray>, frames: Int) {
            if (resamplers == null) {
                emit(Array(channels) { planar[it] }, frames)
                return
            }
            for (c in 0 until channels) resamplers[c].process(planar[c].copyOf(frames), frames) { b, n -> pending[c].add(b, n) }
            drainPending()
        }

        private fun drainPending() {
            val n = pending.minOf { it.size }
            if (n == 0) return
            emit(Array(channels) { pending[it].data }, n)
            pending.forEach { it.drop(n) }
        }

        private fun emit(planar: Array<FloatArray>, frames: Int) {
            if (channels == 1) {
                writer.write(planar[0], frames)
            } else {
                if (inter.size < frames * 2) inter = FloatArray(frames * 2)
                for (i in 0 until frames) { inter[2 * i] = planar[0][i]; inter[2 * i + 1] = planar[1][i] }
                writer.write(inter, frames * 2)
            }
            written += frames
        }

        fun finish(): Long {
            resamplers?.forEachIndexed { c, r -> r.flush { b, n -> pending[c].add(b, n) } }
            drainPending()
            writer.close()
            return written
        }

        fun abort() = runCatching { writer.close() }
    }

    private class GrowBuffer {
        var data = FloatArray(8192)
        var size = 0
        fun add(b: FloatArray, n: Int) {
            if (size + n > data.size) data = data.copyOf(maxOf(data.size * 2, size + n))
            System.arraycopy(b, 0, data, size, n)
            size += n
        }
        fun drop(n: Int) {
            System.arraycopy(data, n, data, 0, size - n)
            size -= n
        }
    }

    companion object {
        /** One hour per file: about 1.4 GB as stereo float, so phones do not run out of space. */
        const val MAX_DURATION_US = 60L * 60 * 1_000_000
        const val MAX_FRAMES = 60L * 60 * StudioAudio.SAMPLE_RATE
        private const val BLOCK = 8192
    }
}
