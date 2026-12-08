package io.github.tankimprio.audioproduction.domain.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A mono 48 kHz sample stream that can be read from any position (a take file, or test data). */
interface SampleSource {
    val length: Long

    /** Reads up to [count] samples starting at [position] into [dest]; returns how many were read. */
    fun read(position: Long, dest: FloatArray, count: Int): Int
}

/** One clip on the scene timeline: which part of a take plays where, how loud and where in the stereo field. */
data class MixClip(
    val source: SampleSource,
    /** Where the clip starts on the timeline. */
    val timelineStart: Long,
    /** First sample of the take that is used (after silence trimming). */
    val sourceStart: Long,
    val length: Long,
    val volumeDb: Double = 0.0,
    /** −1 = left, 0 = centre, +1 = right. Ignored for mono output. */
    val pan: Double = 0.0,
    val voice: VoiceProfile = VoiceProfile(),
)

/**
 * Mixes the clips of a scene into mono or interleaved stereo. Playback and export use this same code,
 * so what you hear is what you export (CLAUDE.md §4). Simultaneous clips simply add up.
 */
class SceneMixer(clips: List<MixClip>, val channels: Int, val totalSamples: Long) {
    init { require(channels == 1 || channels == 2) }

    private class Lane(val clip: MixClip, channels: Int) {
        val processor = VoiceProcessor(clip.voice)
        val left: Float
        val right: Float
        var nextPosition = -1L

        init {
            val gain = Decibels.toGain(clip.volumeDb).toFloat()
            if (channels == 1) {
                left = gain
                right = gain
            } else {
                // Constant-power pan, normalised so the centre keeps the clip's own level.
                val theta = (clip.pan.coerceIn(-1.0, 1.0) + 1) * PI / 4
                left = (gain * sqrt(2.0) * cos(theta)).toFloat()
                right = (gain * sqrt(2.0) * sin(theta)).toFloat()
            }
        }
    }

    private val lanes = clips.filter { it.length > 0 }.map { Lane(it, channels) }
    private var position = 0L
    private var temp = FloatArray(4096)

    /** Extra gain on everything (used by export to keep the final peak below 0 dBFS). */
    var masterGain: Float = 1f

    val currentPosition: Long get() = position

    fun seek(samples: Long) {
        position = samples.coerceIn(0L, totalSamples)
    }

    /**
     * Fills [dest] with up to [frames] frames (interleaved when stereo). Returns the frames written;
     * 0 at the end of the scene.
     */
    fun read(dest: FloatArray, frames: Int): Int {
        val n = minOf(frames.toLong(), totalSamples - position).toInt()
        if (n <= 0) return 0
        java.util.Arrays.fill(dest, 0, n * channels, 0f)
        if (temp.size < n) temp = FloatArray(n)
        val blockEnd = position + n
        for (lane in lanes) {
            val clip = lane.clip
            val clipEnd = clip.timelineStart + clip.length
            if (clipEnd <= position || clip.timelineStart >= blockEnd) continue
            val from = maxOf(position, clip.timelineStart)
            val to = minOf(blockEnd, clipEnd)
            val count = (to - from).toInt()
            val offsetInClip = from - clip.timelineStart
            if (lane.nextPosition != offsetInClip) lane.processor.reset() // after a seek the filters start fresh
            java.util.Arrays.fill(temp, 0, count, 0f)
            clip.source.read(clip.sourceStart + offsetInClip, temp, count)
            lane.processor.process(temp, count)
            lane.nextPosition = offsetInClip + count
            applyEdgeFades(temp, count, offsetInClip, clip.length)
            val destStart = (from - position).toInt()
            val gl = lane.left * masterGain
            if (channels == 1) {
                for (i in 0 until count) dest[destStart + i] += temp[i] * gl
            } else {
                val gr = lane.right * masterGain
                for (i in 0 until count) {
                    val d = (destStart + i) * 2
                    dest[d] += temp[i] * gl
                    dest[d + 1] += temp[i] * gr
                }
            }
        }
        position = blockEnd
        return n
    }

    /** 5 ms fades at both ends of every clip, so a trimmed edge never clicks. */
    private fun applyEdgeFades(buf: FloatArray, count: Int, offsetInClip: Long, clipLength: Long) {
        val fade = minOf(FADE_SAMPLES, clipLength / 2)
        if (fade <= 0) return
        for (i in 0 until count) {
            val p = offsetInClip + i
            val fromEnd = clipLength - 1 - p
            if (p < fade) buf[i] *= p.toFloat() / fade
            else if (fromEnd < fade) buf[i] *= fromEnd.toFloat() / fade
        }
    }

    companion object {
        const val FADE_SAMPLES = StudioAudio.SAMPLE_RATE / 200L
    }
}

/** In-memory source, used by tests and short previews. */
class ArraySource(private val data: FloatArray) : SampleSource {
    override val length: Long get() = data.size.toLong()

    override fun read(position: Long, dest: FloatArray, count: Int): Int {
        if (position >= data.size || position < 0) return 0
        val n = minOf(count.toLong(), data.size - position).toInt()
        System.arraycopy(data, position.toInt(), dest, 0, n)
        return n
    }
}

/** Export safety: the final peak must not pass this level (blueprint Part 14: about −1 dBTP). */
object SafetyGain {
    const val CEILING_DB = -1.0

    /** Gain that brings [peakDb] down to the ceiling. Never boosts: quiet scenes stay as recorded. */
    fun forPeak(peakDb: Double): Float =
        if (peakDb <= CEILING_DB) 1f else Decibels.toGain(CEILING_DB - peakDb).toFloat()
}
