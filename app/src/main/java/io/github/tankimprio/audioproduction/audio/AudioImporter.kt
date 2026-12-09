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
import io.github.tankimprio.audioproduction.domain.audio.TakeAnalyzer
import io.github.tankimprio.audioproduction.domain.audio.TakeReport
import io.github.tankimprio.audioproduction.domain.audio.WavFileWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

/**
 * Imports an audio file the user picked (blueprint Part 09 "Import Take") as a 48 kHz mono float take.
 * Any format the phone can decode works (WAV, MP3, AAC/M4A, FLAC, OGG…). Channels are averaged to mono;
 * the sample rate is converted only if it is not already 48 kHz. The picked file itself is never changed.
 */
class AudioImporter(private val context: Context) {
    sealed interface Result {
        data class Imported(val report: TakeReport) : Result
        data class Failed(val reason: Reason) : Result
    }

    enum class Reason { UNSUPPORTED, TOO_LONG, EMPTY }

    suspend fun import(uri: Uri, output: File, progress: (Float) -> Unit): Result = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return@withContext Result.Failed(Reason.UNSUPPORTED)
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

    private suspend fun decode(
        extractor: MediaExtractor,
        codec: MediaCodec,
        output: File,
        durationUs: Long,
        progress: (Float) -> Unit,
    ): Result {
        val info = MediaCodec.BufferInfo()
        val analyzer = TakeAnalyzer()
        var writer: WavFileWriter? = null
        var resampler: Resampler? = null
        var channels = 1
        var pcmFloat = false
        var inputDone = false
        var written = 0L
        val sink: (FloatArray, Int) -> Unit = { buf, n ->
            writer?.write(buf, n)
            analyzer.add(buf, 0, n)
            written += n
        }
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
                    channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    val rate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    pcmFloat = outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    if (writer == null) {
                        writer = WavFileWriter(output, StudioAudio.SAMPLE_RATE, 1, SampleFormat.FLOAT_32)
                        resampler = if (rate != StudioAudio.SAMPLE_RATE) Resampler(rate, StudioAudio.SAMPLE_RATE) else null
                    }
                }
                if (outIndex >= 0) {
                    val outBuf = codec.getOutputBuffer(outIndex)!!.order(ByteOrder.nativeOrder())
                    outBuf.position(info.offset)
                    outBuf.limit(info.offset + info.size)
                    val frames = info.size / (channels * if (pcmFloat) 4 else 2)
                    val mono = FloatArray(frames)
                    for (f in 0 until frames) {
                        var sum = 0f
                        for (c in 0 until channels) sum += if (pcmFloat) outBuf.float else outBuf.short / 32768f
                        mono[f] = sum / channels
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (frames > 0) {
                        val r = resampler
                        if (r == null) sink(mono, frames) else r.process(mono, frames, sink)
                    }
                    if (written > MAX_SAMPLES) {
                        writer?.close()
                        output.delete()
                        return Result.Failed(Reason.TOO_LONG)
                    }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            resampler?.flush(sink)
            writer?.close()
            writer = null
            if (written == 0L) {
                output.delete()
                return Result.Failed(Reason.EMPTY)
            }
            progress(1f)
            return Result.Imported(analyzer.result())
        } finally {
            runCatching { writer?.close() }
        }
    }

    companion object {
        /** Ten minutes is far more than one dialogue line; longer files belong in the Edit Studio. */
        const val MAX_DURATION_US = 10L * 60 * 1_000_000
        val MAX_SAMPLES = 10L * 60 * StudioAudio.SAMPLE_RATE
    }
}
