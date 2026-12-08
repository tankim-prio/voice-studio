package io.github.tankimprio.audioproduction.domain.audio

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/** Fixed studio format (CLAUDE.md §4): every take and scene works at 48 kHz internally. */
object StudioAudio {
    const val SAMPLE_RATE = 48_000

    /** A sample at or above this magnitude is treated as clipped (≈ −0.01 dBFS). */
    const val CLIP_LEVEL = 0.999f

    fun msToSamples(ms: Long, sampleRate: Int = SAMPLE_RATE): Long = ms * sampleRate / 1000

    fun samplesToMs(samples: Long, sampleRate: Int = SAMPLE_RATE): Long = samples * 1000 / sampleRate

    fun secondsToSamples(seconds: Double, sampleRate: Int = SAMPLE_RATE): Long = Math.round(seconds * sampleRate)
}

/** Decibel helpers. Silence is reported as [SILENCE_DB] instead of minus infinity. */
object Decibels {
    const val SILENCE_DB = -120.0

    fun fromAmplitude(amplitude: Double): Double {
        val a = abs(amplitude)
        return if (a <= 1e-6) SILENCE_DB else (20.0 * log10(a)).coerceAtLeast(SILENCE_DB)
    }

    fun toGain(db: Double): Double = 10.0.pow(db / 20.0)

    /** Position of a level on a meter that shows −60 … 0 dBFS (0 = empty, 1 = full). */
    fun meterFraction(db: Double, floorDb: Double = -60.0): Float =
        ((db - floorDb) / -floorDb).coerceIn(0.0, 1.0).toFloat()
}

/** How a recording level compares with the target of about −12 to −6 dBFS peaks (blueprint Part 09). */
enum class LevelZone {
    SILENT, TOO_QUIET, LOW, GOOD, LOUD, CLIPPING;

    companion object {
        fun of(peakDb: Double): LevelZone = when {
            peakDb >= -0.1 -> CLIPPING
            peakDb > -6.0 -> LOUD
            peakDb >= -12.0 -> GOOD
            peakDb >= -24.0 -> LOW
            peakDb > -60.0 -> TOO_QUIET
            else -> SILENT
        }
    }
}

/** Peak and RMS of one block of samples. */
data class BlockLevel(val peak: Float, val rms: Float, val clippedSamples: Int) {
    val peakDb: Double get() = Decibels.fromAmplitude(peak.toDouble())
    val rmsDb: Double get() = Decibels.fromAmplitude(rms.toDouble())

    companion object {
        fun of(samples: FloatArray, offset: Int = 0, count: Int = samples.size - offset): BlockLevel {
            if (count <= 0) return BlockLevel(0f, 0f, 0)
            var peak = 0f
            var sum = 0.0
            var clipped = 0
            for (i in offset until offset + count) {
                val s = samples[i]
                val a = abs(s)
                if (a > peak) peak = a
                if (a >= StudioAudio.CLIP_LEVEL) clipped++
                sum += s.toDouble() * s
            }
            return BlockLevel(peak, sqrt(sum / count).toFloat(), clipped)
        }
    }
}
