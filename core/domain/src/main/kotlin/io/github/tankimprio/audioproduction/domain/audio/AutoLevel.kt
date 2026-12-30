package io.github.tankimprio.audioproduction.domain.audio

import io.github.tankimprio.audioproduction.domain.dsp.kHighPass
import io.github.tankimprio.audioproduction.domain.dsp.kShelf
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max

/**
 * Automatic volume for dialogue takes (owner's request: recordings played back far too quietly).
 *
 * Each take is measured once (loudness after ITU-R BS.1770: K-weighting, 400 ms blocks, gates at −70 LUFS
 * and −10 LU) and gets one fixed gain that brings it to [TARGET_LUFS], the blueprint's dialogue level.
 * The gain is lowered where the take's highest peak would pass [CEILING_DB], so nothing is distorted; a
 * take with strong peaks therefore ends up a little below the target. The gain is applied on playback and
 * export only: the original file is never changed (CLAUDE.md §4).
 */
object AutoLevel {
    /** Dialogue loudness (blueprint Part 14: dialogue −18 LUFS). */
    const val TARGET_LUFS = -18.0

    /** No sample may pass this level after the gain. */
    const val CEILING_DB = -1.0

    /** The most a take is raised: more would mostly raise the room's noise. */
    const val MAX_BOOST_DB = 30.0

    /** The most a take is lowered. */
    const val MAX_CUT_DB = 12.0

    /** Quieter than this the take holds no voice to measure, and it is left as it is. */
    const val SILENT_LUFS = -70.0

    data class Measurement(val loudnessLufs: Double, val peakDb: Double)

    /** Measures a mono take at [sampleRate] from start to end. */
    fun measure(source: SampleSource, sampleRate: Int): Measurement {
        val shelf = kShelf(sampleRate)
        val highPass = kHighPass(sampleRate)
        val step = sampleRate / 10 // 100 ms
        val steps = ArrayList<Double>()
        var acc = 0.0
        var accCount = 0
        var peak = 0f
        val buf = FloatArray(BLOCK)
        var position = 0L
        while (position < source.length) {
            val n = source.read(position, buf, minOf(BLOCK.toLong(), source.length - position).toInt())
            if (n <= 0) break
            for (i in 0 until n) peak = max(peak, abs(buf[i]))
            shelf.process(buf, n)
            highPass.process(buf, n)
            for (i in 0 until n) {
                val y = buf[i].toDouble()
                acc += y * y
                if (++accCount == step) {
                    steps.add(acc / step)
                    acc = 0.0
                    accCount = 0
                }
            }
            position += n
        }
        return Measurement(gatedLoudness(steps), Decibels.fromAmplitude(peak.toDouble()))
    }

    /** The gain in dB for a take measured as [m]: towards [TARGET_LUFS], within the peak ceiling. */
    fun gainDb(m: Measurement): Double {
        if (!m.loudnessLufs.isFinite() || m.loudnessLufs <= SILENT_LUFS) return 0.0
        val wanted = TARGET_LUFS - m.loudnessLufs
        val headroom = CEILING_DB - m.peakDb
        return minOf(wanted, headroom, MAX_BOOST_DB).coerceAtLeast(-MAX_CUT_DB)
    }

    /** BS.1770 integrated loudness from 100 ms mean squares: 400 ms blocks, absolute and relative gate. */
    private fun gatedLoudness(steps: List<Double>): Double {
        if (steps.size < 4) {
            // Shorter than one block: the plain average is the best there is.
            if (steps.isEmpty()) return Decibels.SILENCE_DB
            return lufs(steps.average())
        }
        val blocks = (0..steps.size - 4).map { i -> (steps[i] + steps[i + 1] + steps[i + 2] + steps[i + 3]) / 4 }
        val aboveAbsolute = blocks.filter { lufs(it) > SILENT_LUFS }
        if (aboveAbsolute.isEmpty()) return Decibels.SILENCE_DB
        val relative = lufs(aboveAbsolute.average()) - 10.0
        val gated = aboveAbsolute.filter { lufs(it) > relative }
        return lufs((gated.ifEmpty { aboveAbsolute }).average())
    }

    private fun lufs(meanSquare: Double) = -0.691 + 10 * log10(max(meanSquare, 1e-20))

    private const val BLOCK = 8192
}
