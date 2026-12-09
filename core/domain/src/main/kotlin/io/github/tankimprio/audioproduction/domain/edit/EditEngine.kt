package io.github.tankimprio.audioproduction.domain.edit

import io.github.tankimprio.audioproduction.domain.dsp.ChannelPull
import io.github.tankimprio.audioproduction.domain.dsp.Db
import io.github.tankimprio.audioproduction.domain.dsp.Ducker
import io.github.tankimprio.audioproduction.domain.dsp.EffectCategory
import io.github.tankimprio.audioproduction.domain.dsp.EffectFactory
import io.github.tankimprio.audioproduction.domain.dsp.EffectSpec
import io.github.tankimprio.audioproduction.domain.dsp.EffectType
import io.github.tankimprio.audioproduction.domain.dsp.Gain
import io.github.tankimprio.audioproduction.domain.dsp.Limiter
import io.github.tankimprio.audioproduction.domain.dsp.PaulStretchPull
import io.github.tankimprio.audioproduction.domain.dsp.PitchShifter
import io.github.tankimprio.audioproduction.domain.dsp.Processor
import io.github.tankimprio.audioproduction.domain.dsp.ProcessorChain
import io.github.tankimprio.audioproduction.domain.dsp.ProcessedPull
import io.github.tankimprio.audioproduction.domain.dsp.PullSource
import io.github.tankimprio.audioproduction.domain.dsp.SpeedPull
import io.github.tankimprio.audioproduction.domain.dsp.StretchPull
import java.io.Closeable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Audio that can be read from any position, planar (a source file or a rendered clip). */
interface RandomAudio : Closeable {
    val channels: Int
    val length: Long

    /** Reads up to [frames] frames from [position] into [dest] (planar); returns the count read. */
    fun read(position: Long, dest: Array<FloatArray>, frames: Int): Int

    override fun close() {}
}

/** In-memory [RandomAudio] (tests, generated audio). */
class ArrayAudio(private val data: Array<FloatArray>) : RandomAudio {
    override val channels: Int get() = data.size
    override val length: Long get() = data[0].size.toLong()

    override fun read(position: Long, dest: Array<FloatArray>, frames: Int): Int {
        if (position < 0 || position >= length) return 0
        val n = min(frames.toLong(), length - position).toInt()
        for (c in data.indices) System.arraycopy(data[c], position.toInt(), dest[c], 0, n)
        return n
    }
}

/** Reads a range of a [RandomAudio] forwards or backwards as a pull stream. */
class SegmentPull(private val audio: RandomAudio, private val start: Long, private val length: Long, private val reverse: Boolean) : PullSource {
    override val channels: Int get() = audio.channels
    private var done = 0L
    private var temp = Array(audio.channels) { FloatArray(0) }

    override fun read(dest: Array<FloatArray>, frames: Int): Int {
        val n = min(frames.toLong(), length - done).toInt()
        if (n <= 0) return 0
        if (!reverse) {
            val got = audio.read(start + done, dest, n)
            if (got < n) for (c in 0 until channels) java.util.Arrays.fill(dest[c], max(0, got), n, 0f)
        } else {
            if (temp[0].size < n) temp = Array(channels) { FloatArray(n) }
            val from = start + length - done - n
            val got = audio.read(from, temp, n)
            if (got < n) for (c in 0 until channels) java.util.Arrays.fill(temp[c], max(0, got), n, 0f)
            for (c in 0 until channels) for (i in 0 until n) dest[c][i] = temp[c][n - 1 - i]
        }
        done += n
        return n
    }
}

/** Cuts or pads a stream to exactly [length] frames (so a rendered clip matches its timeline length). */
class ExactLengthPull(private val input: PullSource, private val length: Long) : PullSource {
    override val channels: Int get() = input.channels
    private var done = 0L
    private var ended = false

    override fun read(dest: Array<FloatArray>, frames: Int): Int {
        val want = min(frames.toLong(), length - done).toInt()
        if (want <= 0) return 0
        var n = if (ended) 0 else input.read(dest, want)
        if (n <= 0) {
            ended = true
            n = want
            for (c in 0 until channels) java.util.Arrays.fill(dest[c], 0, n, 0f)
        }
        done += n
        return n
    }
}

/** Plays a stream several times (Repeat); [make] builds a fresh copy each time. */
class RepeatPull(override val channels: Int, private val times: Int, private val make: () -> PullSource) : PullSource {
    private var current = make()
    private var played = 0

    override fun read(dest: Array<FloatArray>, frames: Int): Int {
        while (true) {
            val n = current.read(dest, frames)
            if (n > 0) return n
            if (++played >= times) return 0
            current = make()
        }
    }
}

/**
 * How one clip is rendered: source range → (reverse) → channel change → spectral edits → speed / speed
 * curve → tempo → pitch & formant → Paulstretch → effects → repeat. Exactly [EditClip.length] frames come out.
 */
object ClipRenderer {
    fun pipeline(clip: EditClip, source: RandomAudio, sampleRate: Int, outChannels: Int): PullSource {
        val p = clip.process
        val single = {
            var s: PullSource = SegmentPull(source, clip.sourceStart, clip.sourceLength, p.reverse)
            s = ChannelPull(s, p.channelOp, outChannels)
            val (spectral, others) = p.effects.partition { it.type == EffectType.SPECTRAL }
            if (spectral.isNotEmpty()) s = ProcessedPull(s, EffectFactory.chain(spectral, sampleRate, outChannels, clip.sourceStart))
            if (p.speed != 1.0 || p.speedEnd != 1.0) s = SpeedPull(s, sampleRate, p.speed, p.speedEnd, clip.sourceLength)
            if (p.tempo != 1.0) s = StretchPull(s, sampleRate, p.tempo)
            if (p.pitchSemis != 0.0 || p.formantSemis != 0.0) s = ProcessedPull(s, PitchShifter(outChannels, p.pitchSemis, p.keepFormant, p.formantSemis))
            if (p.stretch > 1.0) s = PaulStretchPull(s, sampleRate, p.stretch)
            val chain = EffectFactory.chain(others, sampleRate, outChannels)
            if (!chain.isEmpty) s = ProcessedPull(s, chain)
            ExactLengthPull(s, clip.process.copy(repeat = 0).outputLength(clip.sourceLength))
        }
        return if (p.repeat > 0) RepeatPull(outChannels, p.repeat + 1, single) else single()
    }

    /** Channels a clip renders to: stereo when its source is stereo and it is not made mono. */
    fun channelsFor(clip: EditClip, sourceChannels: Int): Int = when (clip.process.channelOp) {
        io.github.tankimprio.audioproduction.domain.dsp.ChannelOp.NONE, io.github.tankimprio.audioproduction.domain.dsp.ChannelOp.SWAP -> sourceChannels.coerceIn(1, 2)
        else -> 1
    }
}

/**
 * Mixes the whole edit to stereo, live: clip gain, fades, volume points, track volume / pan / mute / solo,
 * track effects, auto-duck, master effects, loudness gain and the safety limiter. Playback and export use
 * this same mixer, so the export sounds exactly like the preview. [open] gives each clip's audio — the
 * source itself, or the rendered file for clips with processing.
 */
class EditMixer(
    private val project: EditProject,
    private val open: (EditClip) -> RandomAudio?,
    /** False for exports that measure the mix before the loudness gain is known. */
    private val applyMaster: Boolean = true,
    /** Extra effects to audition on the master (the open sheet's draft). */
    masterOverride: List<EffectSpec>? = null,
) : Closeable {
    val sampleRate = project.sampleRate
    val totalFrames: Long = project.duration

    private inner class ClipVoice(val clip: EditClip, val audio: RandomAudio?)

    private inner class TrackState(val track: EditTrack) {
        val voices = track.clips.map { ClipVoice(it, open(it)) }
        val chain: ProcessorChain = EffectFactory.chain(track.effects, sampleRate, 2)
        val latency = chain.latency
        val ducker = if (track.duck) Ducker(sampleRate, -40.0, track.duckAmountDb) else null
        var dry = Array(2) { FloatArray(0) }
        val gainL: Float
        val gainR: Float

        init {
            val g = Db.toGain(track.volumeDb)
            val theta = (track.pan.coerceIn(-1.0, 1.0) + 1) * PI / 4
            gainL = (g * sqrt(2.0) * cos(theta)).toFloat()
            gainR = (g * sqrt(2.0) * sin(theta)).toFloat()
        }
    }

    private val anySolo = project.tracks.any { it.solo }
    private val tracks = project.tracks.filter { !it.muted && (!anySolo || it.solo) }.map { TrackState(it) }
    private val masterChain: Processor = if (!applyMaster) ProcessorChain(emptyList()) else ProcessorChain(buildList {
        addAll(EffectFactory.chain(masterOverride ?: project.master.effects, sampleRate, 2).let { listOf(it) })
        if (project.master.loudnessTarget != null && project.master.appliedGainDb != 0.0) add(Gain(project.master.appliedGainDb))
        if (project.master.limiter) add(Limiter(2, sampleRate, project.master.ceilingDb, 50.0))
    })
    private val masterLatency = masterChain.latency
    private var position = 0L
    private var temp = Array(2) { FloatArray(0) }
    private var mixBuf = Array(2) { FloatArray(0) }
    private var interleaved = FloatArray(0)

    /** Peak of the last block per side (for the level meter). */
    var lastPeak = floatArrayOf(0f, 0f)
        private set

    val currentPosition: Long get() = position

    init { seek(0) }

    fun seek(frame: Long) {
        position = frame.coerceIn(0, totalFrames)
        masterChain.reset()
        tracks.forEach { it.chain.reset(); it.ducker?.reset() }
        // Prime the look-ahead effects so the output lines up with the timeline.
        val pre = Array(2) { FloatArray(PRIME_BLOCK) }
        for (t in tracks) primeTrack(t, position + masterLatency)
        var left = masterLatency
        var at = position
        while (left > 0) {
            val n = min(left, PRIME_BLOCK)
            mixDry(at, n, pre)
            masterChain.process(pre, n)
            at += n; left -= n
        }
        trackCursor = position + masterLatency
    }

    private var trackCursor = 0L

    private fun primeTrack(t: TrackState, start: Long) {
        // The track's chain must already hold the [latency] samples before [start].
        var left = t.latency
        var at = start - t.latency - masterLatency
        val buf = Array(2) { FloatArray(PRIME_BLOCK) }
        while (left > 0) {
            val n = min(left, PRIME_BLOCK)
            renderTrackDry(t, at + t.latency, n, buf) // dry input from 'at'
            t.chain.process(buf, n)
            at += n; left -= n
        }
    }

    /**
     * Fills [dest] (interleaved stereo) with up to [frames] frames. Returns 0 at the end.
     */
    fun read(dest: FloatArray, frames: Int): Int {
        val n = min(frames.toLong(), totalFrames - position).toInt()
        if (n <= 0) return 0
        if (mixBuf[0].size < n) mixBuf = Array(2) { FloatArray(n) }
        mixDry(trackCursor, n, mixBuf)
        trackCursor += n
        masterChain.process(mixBuf, n)
        var pl = 0f; var pr = 0f
        for (i in 0 until n) {
            val l = mixBuf[0][i]; val r = mixBuf[1][i]
            dest[i * 2] = l; dest[i * 2 + 1] = r
            pl = max(pl, abs(l)); pr = max(pr, abs(r))
        }
        lastPeak = floatArrayOf(pl, pr)
        position += n
        return n
    }

    /** Planar version of [read] (export). */
    fun readPlanar(dest: Array<FloatArray>, frames: Int): Int {
        if (interleaved.size < frames * 2) interleaved = FloatArray(frames * 2)
        val n = read(interleaved, frames)
        for (i in 0 until n) { dest[0][i] = interleaved[i * 2]; if (dest.size > 1) dest[1][i] = interleaved[i * 2 + 1] }
        return n
    }

    /** Sums every track for timeline [at, at+n) before the master chain. */
    private fun mixDry(at: Long, n: Int, out: Array<FloatArray>) {
        for (c in 0..1) java.util.Arrays.fill(out[c], 0, n, 0f)
        // Tracks that are not ducked are the "voice" key for the ducked ones.
        val keyPeak = FloatArray(n)
        val ducked = ArrayList<TrackState>()
        for (t in tracks) {
            if (t.dry[0].size < n) t.dry = Array(2) { FloatArray(n) }
            renderTrackDry(t, at + t.latency, n, t.dry)
            t.chain.process(t.dry, n)
            if (t.ducker != null) { ducked.add(t); continue }
            for (i in 0 until n) {
                val l = t.dry[0][i] * t.gainL; val r = t.dry[1][i] * t.gainR
                out[0][i] += l; out[1][i] += r
                keyPeak[i] = max(keyPeak[i], max(abs(l), abs(r)))
            }
        }
        for (t in ducked) {
            val d = t.ducker!!
            for (i in 0 until n) {
                val g = d.gainFor(keyPeak[i])
                out[0][i] += t.dry[0][i] * t.gainL * g
                out[1][i] += t.dry[1][i] * t.gainR * g
            }
        }
    }

    /** One track's clips (gain, fades, volume points) for timeline [at, at+n), planar stereo. */
    private fun renderTrackDry(t: TrackState, at: Long, n: Int, out: Array<FloatArray>) {
        for (c in 0..1) java.util.Arrays.fill(out[c], 0, n, 0f)
        val end = at + n
        for (v in t.voices) {
            val clip = v.clip
            val audio = v.audio ?: continue
            if (clip.end <= at || clip.position >= end) continue
            val from = max(at, clip.position)
            val to = min(end, clip.end)
            val count = (to - from).toInt()
            val offset = from - clip.position
            if (temp.size < 2 || temp[0].size < count) temp = Array(2) { FloatArray(max(count, 4096)) }
            val readPos = if (clip.process.needsRender) offset else clip.sourceStart + offset
            val buf = if (audio.channels == 1) arrayOf(temp[0]) else temp
            java.util.Arrays.fill(temp[0], 0, count, 0f)
            if (audio.channels > 1) java.util.Arrays.fill(temp[1], 0, count, 0f)
            audio.read(readPos, buf, count)
            val base = Db.toGain(clip.gainDb)
            val destStart = (from - at).toInt()
            val hasEnvelope = clip.envelope.isNotEmpty()
            for (i in 0 until count) {
                val p = offset + i
                var g = base
                if (clip.fadeIn > 0 && p < clip.fadeIn) g *= fadeShape(clip.fadeCurve, p.toDouble() / clip.fadeIn)
                val fromEnd = clip.length - p
                if (clip.fadeOut > 0 && fromEnd < clip.fadeOut) g *= fadeShape(clip.fadeCurve, fromEnd.toDouble() / clip.fadeOut)
                // 2 ms edge fades so cuts never click.
                val edge = EDGE
                if (p < edge) g *= p.toDouble() / edge
                if (fromEnd < edge) g *= fromEnd.toDouble() / edge
                if (hasEnvelope) g *= Db.toGain(envelopeDb(clip.envelope, p))
                val gf = g.toFloat()
                val l = temp[0][i]
                val r = if (audio.channels > 1) temp[1][i] else l
                out[0][destStart + i] += l * gf
                out[1][destStart + i] += r * gf
            }
        }
    }

    override fun close() {
        tracks.forEach { t -> t.voices.forEach { runCatching { it.audio?.close() } } }
    }

    companion object {
        private const val PRIME_BLOCK = 4096
        private const val EDGE = 96L
    }
}

/** Voice changer presets (no AI): pitch, formant and classic effects. */
enum class VoiceChanger(val id: String) {
    NATURAL("natural"), DEEP("deep"), CHILD("child"), ELDER("elder"), ROBOT("robot"), GIANT("giant"),
    CHIPMUNK("chipmunk"), TELEPHONE("telephone"), RADIO("radio"), CAVE("cave"), ALIEN("alien"), WHISPER("whisper");

    /** Applies the preset to [process], replacing any earlier voice preset but keeping other effects. */
    fun applyTo(process: ClipProcess): ClipProcess {
        val kept = process.effects.filterNot { it.id.startsWith(TAG) }
        fun fx(type: EffectType, vararg values: Pair<String, Double>) =
            EffectSpec(TAG + type.id, type, type.defaults() + values.toMap())
        val (pitch, formant, keep, effects) = when (this) {
            NATURAL -> Quad(0.0, 0.0, true, emptyList())
            DEEP -> Quad(-4.0, -1.0, true, listOf(fx(EffectType.BASS_TREBLE, "bass" to 4.0)))
            CHILD -> Quad(5.0, 4.0, false, listOf(fx(EffectType.BASS_TREBLE, "bass" to -4.0, "treble" to 2.0)))
            ELDER -> Quad(-1.5, 0.0, true, listOf(fx(EffectType.TREMOLO, "rate" to 6.0, "depth" to 18.0), fx(EffectType.HIGH_PASS, "frequency" to 180.0)))
            ROBOT -> Quad(0.0, 0.0, true, listOf(fx(EffectType.VOCODER, "carrier" to 100.0, "mix" to 85.0), fx(EffectType.RING_MOD, "frequency" to 50.0, "mix" to 30.0)))
            GIANT -> Quad(-8.0, -4.0, false, listOf(fx(EffectType.REVERB, "room" to 70.0, "wet" to 20.0)))
            CHIPMUNK -> Quad(9.0, 0.0, false, emptyList())
            TELEPHONE -> Quad(0.0, 0.0, true, listOf(fx(EffectType.HIGH_PASS, "frequency" to 400.0, "slope" to 2.0), fx(EffectType.LOW_PASS, "frequency" to 3400.0, "slope" to 2.0), fx(EffectType.DISTORTION, "drive" to 6.0, "mix" to 40.0)))
            RADIO -> Quad(0.0, 0.0, true, listOf(fx(EffectType.HIGH_PASS, "frequency" to 250.0), fx(EffectType.LOW_PASS, "frequency" to 5000.0), fx(EffectType.COMPRESSOR, "threshold" to -24.0, "ratio" to 4.0, "makeup" to 6.0)))
            CAVE -> Quad(0.0, 0.0, true, listOf(fx(EffectType.REVERB, "room" to 95.0, "damping" to 20.0, "wet" to 45.0, "pre_delay" to 40.0), fx(EffectType.ECHO, "delay" to 420.0, "decay" to 30.0)))
            ALIEN -> Quad(3.0, -3.0, false, listOf(fx(EffectType.FLANGER, "rate" to 0.8, "mix" to 45.0), fx(EffectType.RING_MOD, "frequency" to 30.0, "mix" to 25.0)))
            WHISPER -> Quad(0.0, 0.0, true, listOf(fx(EffectType.HIGH_PASS, "frequency" to 900.0, "slope" to 1.0), fx(EffectType.DISTORTION, "drive" to 20.0, "mix" to 25.0), fx(EffectType.AMPLIFY, "gain" to -3.0)))
        }
        return process.copy(pitchSemis = pitch, formantSemis = formant, keepFormant = keep, effects = kept + effects)
    }

    private data class Quad(val pitch: Double, val formant: Double, val keep: Boolean, val effects: List<EffectSpec>)

    companion object {
        /** Effect IDs of a voice preset start with this, so a new preset replaces the old one. */
        const val TAG = "voice:"
    }
}

/** Effect categories shown as tools on the clip toolbar, in order. */
val CLIP_EFFECT_CATEGORIES = listOf(EffectCategory.CLEAN, EffectCategory.EQ, EffectCategory.DYNAMICS, EffectCategory.CREATIVE, EffectCategory.VOICE, EffectCategory.STEREO)
