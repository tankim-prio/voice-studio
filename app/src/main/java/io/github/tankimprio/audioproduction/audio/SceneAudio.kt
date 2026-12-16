package io.github.tankimprio.audioproduction.audio

import io.github.tankimprio.audioproduction.data.ProjectRepositoryLengths
import io.github.tankimprio.audioproduction.data.SceneTimeline
import io.github.tankimprio.audioproduction.data.Take
import io.github.tankimprio.audioproduction.domain.audio.Decibels
import io.github.tankimprio.audioproduction.domain.audio.MixClip
import io.github.tankimprio.audioproduction.domain.audio.Resampler
import io.github.tankimprio.audioproduction.domain.audio.SafetyGain
import io.github.tankimprio.audioproduction.domain.audio.SampleFormat
import io.github.tankimprio.audioproduction.domain.audio.SceneMixer
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.domain.audio.VoiceProfile
import io.github.tankimprio.audioproduction.domain.audio.WavFileReader
import io.github.tankimprio.audioproduction.domain.audio.WavFileWriter
import io.github.tankimprio.audioproduction.domain.audio.WavStreamWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import kotlin.coroutines.coroutineContext

/** A [SceneMixer] together with the take files it reads; closing it closes the files. */
class MixSource(val mixer: SceneMixer, private val readers: List<WavFileReader>) : PlaybackSource {
    override val channels: Int get() = mixer.channels
    override val totalSamples: Long get() = mixer.totalSamples
    override fun seek(samples: Long) = mixer.seek(samples)
    override fun read(dest: FloatArray, frames: Int): Int = mixer.read(dest, frames)
    override fun close() = readers.forEach { runCatching { it.close() } }
}

/** Several sources one after another with silence between them (a whole project, blueprint Part 31). */
class SequenceSource(private val parts: List<PlaybackSource>, private val gapSamples: Long, override val channels: Int) : PlaybackSource {
    private val starts: LongArray
    override val totalSamples: Long
    private var position = 0L

    init {
        val s = LongArray(parts.size)
        var cursor = 0L
        parts.forEachIndexed { i, part ->
            if (i > 0) cursor += gapSamples
            s[i] = cursor
            cursor += part.totalSamples
        }
        starts = s
        totalSamples = cursor
    }

    override fun seek(samples: Long) {
        position = samples.coerceIn(0, totalSamples)
    }

    override fun read(dest: FloatArray, frames: Int): Int {
        val n = minOf(frames.toLong(), totalSamples - position).toInt()
        if (n <= 0) return 0
        java.util.Arrays.fill(dest, 0, n * channels, 0f)
        var done = 0
        while (done < n) {
            val pos = position + done
            val index = starts.indices.lastOrNull { starts[it] <= pos }
            val part = index?.let { parts[it] }
            val partEnd = index?.let { starts[it] + parts[it].totalSamples } ?: 0L
            if (part == null || pos >= partEnd) {
                // In a gap: silence until the next part starts.
                val next = starts.firstOrNull { it > pos } ?: totalSamples
                done += minOf((next - pos), (n - done).toLong()).toInt()
                continue
            }
            part.seek(pos - starts[index])
            val want = minOf(partEnd - pos, (n - done).toLong()).toInt()
            val temp = FloatArray(want * channels)
            val got = part.read(temp, want)
            System.arraycopy(temp, 0, dest, done * channels, got * channels)
            done += maxOf(got, want)
        }
        position += n
        return n
    }

    override fun close() = parts.forEach { runCatching { it.close() } }
}

/** Builds mixes from the scene data, and renders or exports them. Preview and export share this code. */
object SceneAudio {
    /** A scene mix of the chosen takes; [onlyCharacterId] keeps one character's clips (individual track export). */
    fun openScene(timeline: SceneTimeline, channels: Int, onlyCharacterId: String? = null): MixSource {
        val readers = mutableListOf<WavFileReader>()
        val clips = mutableListOf<MixClip>()
        timeline.dialogues.forEach { dialogue ->
            dialogue.speakers.forEach { slot ->
                if (onlyCharacterId != null && slot.character.id != onlyCharacterId) return@forEach
                val take = slot.selected ?: return@forEach
                val placed = timeline.arrangement.clip(slot.clipId) ?: return@forEach
                val reader = WavFileReader.open(take.file) ?: return@forEach
                readers += reader
                clips += MixClip(
                    source = reader,
                    timelineStart = placed.start,
                    sourceStart = ProjectRepositoryLengths.firstSample(take, timeline.scene.trimSilence),
                    length = placed.length,
                    // The speaker's own volume on top of the take's automatic volume.
                    volumeDb = slot.volumeDb + TakeLevels.gainDb(take.file),
                    pan = slot.pan,
                    voice = timeline.voiceOf(slot.character.id),
                )
            }
        }
        return MixSource(SceneMixer(clips, channels, timeline.arrangement.totalSamples), readers)
    }

    /**
     * One dialogue as it sounds in the scene (its chosen takes, together when simultaneous), starting at 0;
     * null when none of its speakers has a take yet.
     */
    fun openDialogue(timeline: SceneTimeline, dialogueId: String): MixSource? {
        val dialogue = timeline.dialogues.firstOrNull { it.id == dialogueId } ?: return null
        val parts = dialogue.speakers.mapNotNull { slot ->
            val take = slot.selected ?: return@mapNotNull null
            val placed = timeline.arrangement.clip(slot.clipId) ?: return@mapNotNull null
            Triple(slot, take, placed)
        }
        if (parts.isEmpty()) return null
        val start = parts.minOf { it.third.start }
        val end = parts.maxOf { it.third.start + it.third.length }
        val readers = mutableListOf<WavFileReader>()
        val clips = parts.mapNotNull { (slot, take, placed) ->
            val reader = WavFileReader.open(take.file) ?: return@mapNotNull null
            readers += reader
            MixClip(
                source = reader,
                timelineStart = placed.start - start,
                sourceStart = ProjectRepositoryLengths.firstSample(take, timeline.scene.trimSilence),
                length = placed.length,
                volumeDb = slot.volumeDb + TakeLevels.gainDb(take.file),
                pan = slot.pan,
                voice = timeline.voiceOf(slot.character.id),
            )
        }
        if (clips.isEmpty()) return null
        val channels = if (parts.any { it.first.pan != 0.0 }) 2 else 1
        return MixSource(SceneMixer(clips, channels, end - start), readers)
    }

    /**
     * One take, with or without a character's voice settings (for review and voice preview), at its
     * automatic volume like in the scene.
     */
    fun openTake(take: Take, voice: VoiceProfile = VoiceProfile()): MixSource? =
        openFile(take.file, voice, TakeLevels.gainDb(take.file))

    /** A file as it is ([volumeDb] 0): the microphone test plays the real recording level. */
    fun openFile(file: File, voice: VoiceProfile = VoiceProfile(), volumeDb: Double = 0.0): MixSource? {
        val reader = WavFileReader.open(file) ?: return null
        val clip = MixClip(reader, 0, 0, reader.length, volumeDb = volumeDb, voice = voice)
        return MixSource(SceneMixer(listOf(clip), 1, reader.length), listOf(reader))
    }

    /** True when a stereo file would differ from mono (some clip is panned). */
    fun needsStereo(timeline: SceneTimeline): Boolean = timeline.slots.any { it.pan != 0.0 }

    /** Measures the highest peak of a source (first pass of every render). */
    suspend fun measurePeakDb(source: PlaybackSource, progress: (Float) -> Unit = {}): Double = withContext(Dispatchers.Default) {
        source.seek(0)
        val frames = 8192
        val buf = FloatArray(frames * source.channels)
        var peak = 0f
        var done = 0L
        while (true) {
            coroutineContext.ensureActive()
            val n = source.read(buf, frames)
            if (n <= 0) break
            for (i in 0 until n * source.channels) {
                val a = if (buf[i] < 0) -buf[i] else buf[i]
                if (a > peak) peak = a
            }
            done += n
            progress(done.toFloat() / source.totalSamples.coerceAtLeast(1))
        }
        source.seek(0)
        Decibels.fromAmplitude(peak.toDouble())
    }

    data class RenderResult(val samples: Long, val peakDb: Double, val safetyGainDb: Double)

    /**
     * Renders [source] to an internal 48 kHz 32-bit float WAV (the confirmed scene). Each take already has
     * its automatic volume; the whole mix is lowered only if it would peak above −1 dBFS.
     */
    suspend fun renderToFile(source: PlaybackSource, file: File, progress: (Float) -> Unit): RenderResult = withContext(Dispatchers.IO) {
        val peak = measurePeakDb(source) { progress(it * 0.3f) }
        val gain = SafetyGain.forPeak(peak)
        file.parentFile?.mkdirs()
        WavFileWriter(file, StudioAudio.SAMPLE_RATE, source.channels, SampleFormat.FLOAT_32).use { writer ->
            pump(source, gain, null) { buf, count, fraction ->
                writer.write(buf, count)
                progress(0.3f + 0.7f * fraction)
            }
        }
        RenderResult(source.totalSamples, peak, Decibels.fromAmplitude(gain.toDouble()))
    }

    data class ExportSettings(val sampleRate: Int, val format: SampleFormat, val channels: Int)

    /**
     * Exports [source] as WAV to [out] at the chosen settings (blueprint Part 15). Resampling happens only
     * for 44.1 kHz; 16-bit gets TPDF dither; the final peak is kept at or below −1 dBFS.
     * [gain] lets several track exports share one level so they still add up to the mix.
     */
    suspend fun exportWav(
        source: PlaybackSource,
        out: OutputStream,
        settings: ExportSettings,
        gain: Float,
        progress: (Float) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val channels = settings.channels
        val totalFrames = if (settings.sampleRate == StudioAudio.SAMPLE_RATE) {
            source.totalSamples
        } else {
            (source.totalSamples * settings.sampleRate + StudioAudio.SAMPLE_RATE - 1) / StudioAudio.SAMPLE_RATE
        }
        val stream = out.buffered(1 shl 16)
        val writer = WavStreamWriter(stream, settings.sampleRate, channels, settings.format, totalFrames)
        val resamplers = if (settings.sampleRate == StudioAudio.SAMPLE_RATE) null else List(channels) { Resampler(StudioAudio.SAMPLE_RATE, settings.sampleRate) }
        var framesOut = 0L
        fun emit(interleaved: FloatArray, frames: Int) {
            val allowed = minOf(frames.toLong(), totalFrames - framesOut).toInt()
            if (allowed <= 0) return
            writer.write(interleaved, allowed * channels)
            framesOut += allowed
        }
        if (resamplers == null) {
            pump(source, gain, channels) { buf, count, fraction ->
                emit(buf, count / channels)
                progress(fraction)
            }
        } else {
            // Resample each channel separately, then interleave again.
            val outputs = List(channels) { FloatList() }
            fun drain() {
                val ready = outputs.minOf { it.size }
                if (ready == 0) return
                val inter = FloatArray(ready * channels)
                for (c in 0 until channels) {
                    val data = outputs[c].take(ready)
                    for (i in 0 until ready) inter[i * channels + c] = data[i]
                }
                emit(inter, ready)
            }
            pump(source, gain, channels) { buf, count, fraction ->
                val frames = count / channels
                for (c in 0 until channels) {
                    val mono = FloatArray(frames) { buf[it * channels + c] }
                    resamplers[c].process(mono, frames) { o, n -> outputs[c].add(o, n) }
                }
                drain()
                progress(fraction)
            }
            for (c in 0 until channels) resamplers[c].flush { o, n -> outputs[c].add(o, n) }
            drain()
        }
        // Pad with silence if rounding left the file a few samples short of its header length.
        while (framesOut < totalFrames) emit(FloatArray(channels * 256), minOf(256L, totalFrames - framesOut).toInt())
        stream.flush()
    }

    /** Writes the whole [source] with [gain] into an encoder [sink] (FLAC, MP3, AAC, Opus or WAV). */
    suspend fun encode(source: PlaybackSource, gain: Float, sink: AudioSink, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val channels = source.channels
        val planar = Array(channels) { FloatArray(PUMP_FRAMES) }
        pump(source, gain, null) { buf, count, fraction ->
            val frames = count / channels
            for (f in 0 until frames) for (c in 0 until channels) planar[c][f] = buf[f * channels + c]
            sink.write(planar, frames)
            progress(fraction)
        }
    }

    private const val PUMP_FRAMES = 8192

    /**
     * Reads the whole source with [gain] applied. When [channels] differs from the source (mono ↔ stereo),
     * the audio is converted: stereo to mono averages, mono to stereo copies.
     */
    private suspend fun pump(source: PlaybackSource, gain: Float, channels: Int?, sink: (FloatArray, Int, Float) -> Unit) {
        source.seek(0)
        val frames = PUMP_FRAMES
        val inCh = source.channels
        val outCh = channels ?: inCh
        val buf = FloatArray(frames * inCh)
        val out = FloatArray(frames * outCh)
        var done = 0L
        while (true) {
            coroutineContext.ensureActive()
            val n = source.read(buf, frames)
            if (n <= 0) break
            for (f in 0 until n) {
                if (inCh == outCh) {
                    for (c in 0 until inCh) out[f * outCh + c] = buf[f * inCh + c] * gain
                } else if (outCh == 1) {
                    out[f] = (buf[f * 2] + buf[f * 2 + 1]) * 0.5f * gain
                } else {
                    val v = buf[f] * gain
                    out[f * 2] = v
                    out[f * 2 + 1] = v
                }
            }
            done += n
            sink(out, n * outCh, done.toFloat() / source.totalSamples.coerceAtLeast(1))
        }
    }

    private class FloatList {
        private var data = FloatArray(16_384)
        var size = 0
            private set

        fun add(src: FloatArray, n: Int) {
            if (size + n > data.size) data = data.copyOf(maxOf(data.size * 2, size + n))
            System.arraycopy(src, 0, data, size, n)
            size += n
        }

        /** Removes and returns the first [n] values. */
        fun take(n: Int): FloatArray {
            val result = data.copyOf(n)
            System.arraycopy(data, n, data, 0, size - n)
            size -= n
            return result
        }
    }
}
