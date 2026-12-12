package io.github.tankimprio.audioproduction.domain.edit

import io.github.tankimprio.audioproduction.domain.audio.SampleConverter
import io.github.tankimprio.audioproduction.domain.audio.WavCodec
import io.github.tankimprio.audioproduction.domain.audio.WavInfo
import io.github.tankimprio.audioproduction.domain.dsp.BeatFinder
import io.github.tankimprio.audioproduction.domain.dsp.ClippingFinder
import io.github.tankimprio.audioproduction.domain.dsp.Db
import io.github.tankimprio.audioproduction.domain.dsp.EffectSpec
import io.github.tankimprio.audioproduction.domain.dsp.EffectType
import io.github.tankimprio.audioproduction.domain.dsp.LoudnessMeter
import io.github.tankimprio.audioproduction.domain.dsp.Measure
import io.github.tankimprio.audioproduction.domain.dsp.PullSource
import io.github.tankimprio.audioproduction.domain.dsp.Region
import io.github.tankimprio.audioproduction.domain.dsp.SilenceFinder
import io.github.tankimprio.audioproduction.domain.dsp.Spectrum
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Reads a WAV file as separate channels from any position (the edit mixer's source reader). */
class PlanarWavReader private constructor(private val raf: RandomAccessFile, val info: WavInfo) : RandomAudio {
    private var bytes = ByteBuffer.allocate(0).order(ByteOrder.LITTLE_ENDIAN)
    private var temp = FloatArray(0)

    override val channels: Int get() = info.channels
    override val length: Long get() = info.frames

    override fun read(position: Long, dest: Array<FloatArray>, frames: Int): Int {
        if (position < 0 || position >= info.frames || frames <= 0) return 0
        val n = min(frames.toLong(), info.frames - position).toInt()
        val byteCount = n * info.frameBytes
        if (bytes.capacity() < byteCount) bytes = ByteBuffer.allocate(byteCount).order(ByteOrder.LITTLE_ENDIAN)
        bytes.clear()
        synchronized(raf) {
            raf.seek(info.dataOffset + position * info.frameBytes)
            raf.readFully(bytes.array(), 0, byteCount)
        }
        bytes.limit(byteCount)
        val samples = n * info.channels
        if (temp.size < samples) temp = FloatArray(samples)
        SampleConverter.decode(bytes, info.format, temp, samples)
        val ch = info.channels
        for (c in 0 until min(ch, dest.size)) {
            val d = dest[c]
            var k = c
            for (i in 0 until n) { d[i] = temp[k]; k += ch }
        }
        return n
    }

    override fun close() = raf.close()

    companion object {
        fun open(file: File): PlanarWavReader? {
            if (!file.isFile) return null
            val raf = RandomAccessFile(file, "r")
            return try {
                val head = ByteArray(min(raf.length(), 65_536L).toInt())
                raf.readFully(head)
                val info = WavCodec.parse(head, raf.length())
                if (info == null) { raf.close(); null } else PlanarWavReader(raf, info)
            } catch (e: java.io.IOException) {
                raf.close()
                null
            }
        }
    }
}

/** Long-running edit work as plain functions: rendering clips and measuring the mix. */
object EditJobs {
    /** A file name that changes whenever anything that affects the clip's rendered sound changes. */
    fun renderKey(clip: EditClip): String {
        val text = MiniJson.write(listOf(clip.sourceId, clip.sourceStart, clip.sourceLength)) +
            EditCodec.encode(EditProject("k", "", 0, 0, tracks = listOf(EditTrack("k", "", 0, listOf(clip.copy(id = "k", name = "", position = 0,
                gainDb = 0.0, fadeIn = 0, fadeOut = 0, envelope = emptyList()))))))
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    /**
     * Pulls everything from [source] in blocks, calling [sink] for each; [progress] gets 0…1 when [total]
     * is known. [cancelled] stops early (returns false).
     */
    fun drain(
        source: PullSource,
        total: Long,
        sink: (Array<FloatArray>, Int) -> Unit,
        progress: (Float) -> Unit = {},
        cancelled: () -> Boolean = { false },
    ): Boolean {
        val buf = Array(source.channels) { FloatArray(BLOCK) }
        var done = 0L
        while (true) {
            if (cancelled()) return false
            val n = source.read(buf, BLOCK)
            if (n <= 0) break
            sink(buf, n)
            done += n
            if (total > 0) progress((done.toDouble() / total).toFloat().coerceIn(0f, 1f))
        }
        return true
    }

    /** The mixer as a [PullSource] (stereo). */
    fun pull(mixer: EditMixer): PullSource = object : PullSource {
        override val channels = 2
        override fun read(dest: Array<FloatArray>, frames: Int) = mixer.readPlanar(dest, frames)
    }

    /** A part of any [RandomAudio] as a [PullSource]. */
    fun pull(audio: RandomAudio, start: Long, length: Long): PullSource = SegmentPull(audio, start, length, false)

    /** Everything the Analyze sheet shows about some audio. */
    data class Report(
        val frames: Long,
        val loudness: LoudnessMeter.Result,
        val peakDb: Double,
        val rmsDb: Double,
        val noiseFloorDb: Double,
        val clipping: List<Region>,
        val spectrumDb: DoubleArray,
    )

    fun analyze(
        source: PullSource,
        sampleRate: Int,
        total: Long,
        progress: (Float) -> Unit = {},
        cancelled: () -> Boolean = { false },
    ): Report? {
        val meter = LoudnessMeter(sampleRate, source.channels)
        val clip = ClippingFinder()
        val spectrum = Spectrum(4096)
        var mono = FloatArray(BLOCK)
        var sumSq = 0.0
        var count = 0L
        var peak = 0f
        val windowRms = ArrayList<Double>()
        var wAcc = 0.0
        var wN = 0
        val window = sampleRate / 20
        val ok = drain(source, total, { buf, n ->
            meter.add(buf, n)
            if (mono.size < n) mono = FloatArray(n)
            for (i in 0 until n) {
                var s = 0f
                for (c in buf.indices) { s += buf[c][i]; peak = max(peak, abs(buf[c][i])) }
                val m = s / buf.size
                mono[i] = m
                sumSq += m.toDouble() * m
                wAcc += m.toDouble() * m
                if (++wN == window) { windowRms.add(wAcc / window); wAcc = 0.0; wN = 0 }
            }
            count += n
            clip.add(mono, n)
            spectrum.add(mono, n)
        }, progress, cancelled)
        if (!ok) return null
        val sorted = windowRms.filter { it > 1e-12 }.sorted()
        val noise = if (sorted.isEmpty()) -120.0 else Db.fromPower(sorted[(sorted.size * 0.1).toInt()])
        return Report(
            frames = count,
            loudness = meter.result(),
            peakDb = Db.fromGain(peak.toDouble()),
            rmsDb = if (count == 0L) -120.0 else Db.fromPower(sumSq / count),
            noiseFloorDb = noise,
            clipping = clip.regions.toList(),
            spectrumDb = spectrum.bandsDb(sampleRate, 64),
        )
    }

    /** Silences (or the sounds between them) of mono-mixed audio. */
    fun findSilences(
        source: PullSource,
        sampleRate: Int,
        thresholdDb: Double,
        minSilence: Long,
        minSound: Long,
        total: Long,
        progress: (Float) -> Unit = {},
        cancelled: () -> Boolean = { false },
    ): SilenceFinder? {
        val finder = SilenceFinder(sampleRate, thresholdDb, minSilence, minSound)
        var mono = FloatArray(BLOCK)
        val ok = drain(source, total, { buf, n ->
            if (mono.size < n) mono = FloatArray(n)
            for (i in 0 until n) { var s = 0f; for (c in buf.indices) s += buf[c][i]; mono[i] = s / buf.size }
            finder.add(mono, n)
        }, progress, cancelled)
        return if (ok) finder else null
    }

    fun findBeats(source: PullSource, sampleRate: Int, thresholdPercent: Double, total: Long, progress: (Float) -> Unit = {}): List<Long> {
        val finder = BeatFinder(sampleRate, thresholdPercent)
        var mono = FloatArray(BLOCK)
        drain(source, total, { buf, n ->
            if (mono.size < n) mono = FloatArray(n)
            for (i in 0 until n) { var s = 0f; for (c in buf.indices) s += buf[c][i]; mono[i] = s / buf.size }
            finder.add(mono, n)
        }, progress)
        return finder.beats()
    }

    /** Reads up to [maxFrames] frames of [audio] as mono (for noise profiles and room tone). */
    fun readMono(audio: RandomAudio, start: Long, frames: Long, maxFrames: Int = 48_000 * 30): FloatArray {
        val n = min(frames, maxFrames.toLong()).toInt().coerceAtLeast(0)
        val buf = Array(audio.channels) { FloatArray(n) }
        val got = audio.read(start, buf, n)
        return FloatArray(got) { i -> var s = 0f; for (c in buf.indices) s += buf[c][i]; s / buf.size }
    }

    /**
     * Sets the hidden "applied" gain of Normalize / Loudness effects in [effects] from a measurement of the
     * audio they process ([peakDb] sample peak, [loudnessLufs] integrated loudness).
     */
    fun applyMeasuredGain(effects: List<EffectSpec>, peakDb: Double, loudnessLufs: Double): List<EffectSpec> = effects.map { e ->
        when (e.type) {
            EffectType.NORMALIZE -> e.with("applied", (e.value("peak") - peakDb).coerceIn(-60.0, 60.0))
            EffectType.LOUDNESS -> e.with("applied", if (loudnessLufs <= -69.0) 0.0 else (e.value("target") - loudnessLufs).coerceIn(-60.0, 60.0))
            else -> e
        }
    }

    /** Master loudness gain that brings an integrated loudness to [target]. */
    fun masterGainFor(target: Double, measuredLufs: Double): Double =
        if (measuredLufs <= -69.0) 0.0 else (target - measuredLufs).coerceIn(-40.0, 40.0)

    /** Peak in dB of a region of [audio], all channels. */
    fun peakDb(audio: RandomAudio, start: Long, length: Long): Double {
        val buf = Array(audio.channels) { FloatArray(BLOCK) }
        var pos = start
        val end = start + length
        var peak = -120.0
        while (pos < end) {
            val n = audio.read(pos, buf, min(BLOCK.toLong(), end - pos).toInt())
            if (n <= 0) break
            peak = max(peak, Measure.peakDb(Array(buf.size) { buf[it].copyOf(n) }))
            pos += n
        }
        return peak
    }

    const val BLOCK = 4096
}
