package io.github.tankimprio.audioproduction.domain.dsp

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** What to do inside a box drawn on the spectrogram. */
enum class SpectralMode { DELETE, REPAIR, GAIN }

/** A box on the spectrogram: time in source samples, frequency in Hz. */
data class SpectralBox(val start: Long, val end: Long, val lowHz: Double, val highHz: Double, val mode: SpectralMode, val gainDb: Double) {
    fun encode(): List<Double> = listOf(start.toDouble(), end.toDouble(), lowHz, highHz, mode.ordinal.toDouble(), gainDb)

    companion object {
        fun decode(data: List<Double>): List<SpectralBox> = data.chunked(6).filter { it.size == 6 }.map {
            SpectralBox(it[0].toLong(), it[1].toLong(), it[2], it[3], SpectralMode.entries[it[4].toInt().coerceIn(0, 2)], it[5])
        }
    }
}

/**
 * Spectral editing: inside each box the sound is removed, repaired (filled in from the frequencies just
 * above and below) or turned up/down — only there, the rest stays untouched. [origin] is the source sample
 * at which this stream starts.
 */
class SpectralEditor(channels: Int, private val sampleRate: Int, private val boxes: List<SpectralBox>, private val origin: Long) : Processor {
    private val size = 2048
    private val bins = size / 2 + 1
    override val latency: Int = size
    private val units = List(channels) { StftChannel(size) { re, im, f -> frame(re, im, f) } }

    private fun frame(re: DoubleArray, im: DoubleArray, index: Long) {
        // The frame covers input samples [(index+1)·hop − size, (index+1)·hop); use its centre.
        val centre = origin + (index + 1) * (size / 4) - size / 2
        for (b in boxes) {
            if (centre < b.start || centre >= b.end) continue
            val lo = (b.lowHz * size / sampleRate).toInt().coerceIn(0, bins - 1)
            val hi = (b.highHz * size / sampleRate).toInt().coerceIn(lo, bins - 1)
            when (b.mode) {
                SpectralMode.DELETE, SpectralMode.GAIN -> {
                    val g = if (b.mode == SpectralMode.DELETE) 0.0 else Db.toGain(b.gainDb)
                    for (k in lo..hi) scale(re, im, k, g)
                }
                SpectralMode.REPAIR -> {
                    val below = if (lo > 2) (mag(re, im, lo - 1) + mag(re, im, lo - 2)) / 2 else 0.0
                    val above = if (hi < bins - 3) (mag(re, im, hi + 1) + mag(re, im, hi + 2)) / 2 else below
                    for (k in lo..hi) {
                        val t = if (hi == lo) 0.5 else (k - lo).toDouble() / (hi - lo)
                        val want = below * (1 - t) + above * t
                        val have = mag(re, im, k)
                        if (have > want && have > 1e-12) scale(re, im, k, want / have)
                    }
                }
            }
        }
    }

    private fun scale(re: DoubleArray, im: DoubleArray, k: Int, g: Double) {
        re[k] *= g; im[k] *= g
        if (k in 1 until size / 2) { re[size - k] *= g; im[size - k] *= g }
    }

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (c in units.indices) units[c].process(buf[c], frames)
    }

    override fun reset() = units.forEach { it.reset() }
}

/** Spectrogram picture data for the screen. */
object Spectrogram {
    const val MIN_HZ = 50.0

    /** Frequency of row [row] of [rows] (log scale, row 0 = bottom). */
    fun rowHz(row: Int, rows: Int, sampleRate: Int): Double = MIN_HZ * (sampleRate / 2.0 / MIN_HZ).pow(row.toDouble() / rows)

    fun hzToRow(hz: Double, rows: Int, sampleRate: Int): Double =
        ln(max(hz, MIN_HZ) / MIN_HZ) / ln(sampleRate / 2.0 / MIN_HZ) * rows

    /**
     * [columns] × [rows] values 0…1 (0 = −100 dB, 1 = 0 dB), column-major, for [length] samples of mono
     * audio read through [read] from [start].
     */
    fun compute(read: (Long, FloatArray, Int) -> Int, start: Long, length: Long, columns: Int, rows: Int, sampleRate: Int): FloatArray {
        val size = 1024
        val fft = Fft(size)
        val win = Windows.hann(size)
        val out = FloatArray(columns * rows)
        val buf = FloatArray(size)
        val re = DoubleArray(size)
        val im = DoubleArray(size)
        val norm = size / 4.0
        for (c in 0 until columns) {
            val at = start + (length * c / columns) - size / 2
            java.util.Arrays.fill(buf, 0f)
            if (at >= 0) read(at, buf, size) else {
                val skip = (-at).toInt().coerceAtMost(size)
                val tmp = FloatArray(size - skip)
                read(0, tmp, tmp.size)
                System.arraycopy(tmp, 0, buf, skip, tmp.size)
            }
            for (k in 0 until size) { re[k] = buf[k] * win[k]; im[k] = 0.0 }
            fft.forward(re, im)
            for (r in 0 until rows) {
                val f0 = rowHz(r, rows, sampleRate); val f1 = rowHz(r + 1, rows, sampleRate)
                val k0 = (f0 * size / sampleRate).toInt().coerceIn(0, size / 2)
                val k1 = max(k0, min(size / 2, (f1 * size / sampleRate).toInt()))
                var m = 0.0
                for (k in k0..k1) m = max(m, mag(re, im, k))
                val db = Db.fromGain(m / norm)
                out[c * rows + r] = ((db + 100) / 100).toFloat().coerceIn(0f, 1f)
            }
        }
        return out
    }
}
