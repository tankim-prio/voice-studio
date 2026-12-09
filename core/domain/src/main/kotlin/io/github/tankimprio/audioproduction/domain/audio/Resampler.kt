package io.github.tankimprio.audioproduction.domain.audio

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Streaming sample-rate converter (windowed-sinc, Kaiser window, ~90 dB stop band).
 * Used only when needed (CLAUDE.md §4): importing a 44.1 kHz file into a 48 kHz project, a phone that cannot
 * record at 48 kHz, or exporting at 44.1 kHz. Positions are exact fractions, so long files never drift.
 */
class Resampler(private val inRate: Int, private val outRate: Int) {
    val isPassThrough: Boolean = inRate == outRate

    private val a: Long // input samples …
    private val b: Long // … per this many output samples
    private val half: Int
    private val table: Array<FloatArray>
    private var buffer = FloatArray(0)
    private var bufLen = 0
    private var bufStart = 0L // absolute input index of buffer[0]
    private var outIndex = 0L
    private var totalIn = 0L
    private var chunk = FloatArray(4096)

    init {
        require(inRate > 0 && outRate > 0)
        val g = gcd(inRate, outRate)
        a = (inRate / g).toLong()
        b = (outRate / g).toLong()
        val cutoff = min(1.0, outRate.toDouble() / inRate) * 0.94
        half = ceil(ZERO_CROSSINGS / cutoff).toInt()
        table = Array(PHASES + 1) { p ->
            val frac = p.toDouble() / PHASES
            val row = FloatArray(2 * half)
            var sum = 0.0
            for (j in 0 until 2 * half) {
                val x = (j - (half - 1)) - frac
                val v = cutoff * sinc(cutoff * x) * kaiser(x / half)
                row[j] = v.toFloat()
                sum += v
            }
            for (j in row.indices) row[j] = (row[j] / sum).toFloat() // unity gain at DC for every phase
            row
        }
        if (!isPassThrough) {
            buffer = FloatArray(8192)
            bufLen = half - 1 // leading zeros so the first output lines up with input sample 0
            bufStart = -(half - 1).toLong()
        }
    }

    /** Feeds [count] input samples; converted samples are handed to [out] (the array is reused). */
    fun process(input: FloatArray, count: Int, out: (FloatArray, Int) -> Unit) {
        if (count <= 0) return
        totalIn += count
        if (isPassThrough) {
            out(input, count)
            return
        }
        append(input, count)
        produce(Long.MAX_VALUE, out)
        compact()
    }

    /** Ends the stream: produces the remaining samples so the output length matches the input duration. */
    fun flush(out: (FloatArray, Int) -> Unit) {
        if (isPassThrough) return
        val expected = (totalIn * b + a - 1) / a
        append(FloatArray(half + 1), half + 1)
        produce(expected, out)
    }

    private fun append(input: FloatArray, count: Int) {
        if (bufLen + count > buffer.size) buffer = buffer.copyOf(maxOf(buffer.size * 2, bufLen + count))
        System.arraycopy(input, 0, buffer, bufLen, count)
        bufLen += count
    }

    private fun produce(limit: Long, out: (FloatArray, Int) -> Unit) {
        var n = 0
        while (outIndex < limit) {
            val pos = outIndex * a
            val ip = pos / b
            if (ip + half >= bufStart + bufLen) break
            val fracPos = (pos % b).toDouble() / b * PHASES
            val p = fracPos.toInt()
            val t = (fracPos - p).toFloat()
            val r0 = table[p]
            val r1 = table[p + 1]
            val base = (ip - (half - 1) - bufStart).toInt()
            var acc = 0f
            for (j in 0 until 2 * half) {
                val h = r0[j] + (r1[j] - r0[j]) * t
                acc += buffer[base + j] * h
            }
            if (n == chunk.size) {
                out(chunk, n)
                n = 0
            }
            chunk[n++] = acc
            outIndex++
        }
        if (n > 0) out(chunk, n)
    }

    private fun compact() {
        val nextIp = outIndex * a / b
        val keepFrom = nextIp - (half - 1)
        val drop = (keepFrom - bufStart).toInt()
        if (drop > 0 && drop <= bufLen) {
            System.arraycopy(buffer, drop, buffer, 0, bufLen - drop)
            bufLen -= drop
            bufStart += drop
        }
    }

    private fun sinc(x: Double): Double = if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)

    private fun kaiser(x: Double): Double {
        if (x <= -1.0 || x >= 1.0) return 0.0
        return besselI0(BETA * sqrt(1 - x * x)) / besselI0(BETA)
    }

    private fun besselI0(x: Double): Double {
        var sum = 1.0
        var term = 1.0
        var k = 1
        while (term > 1e-12 * sum) {
            val f = x / (2 * k)
            term *= f * f
            sum += term
            k++
        }
        return sum
    }

    private companion object {
        const val PHASES = 256
        const val ZERO_CROSSINGS = 48.0
        const val BETA = 8.6

        fun gcd(x: Int, y: Int): Int = if (y == 0) x else gcd(y, x % y)
    }
}
