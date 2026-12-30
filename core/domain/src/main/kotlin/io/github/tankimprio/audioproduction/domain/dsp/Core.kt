package io.github.tankimprio.audioproduction.domain.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A block effect working in place on planar audio (one array per channel, 1 or 2 channels).
 * Every effect in the Edit Studio is streaming, so long files never need to fit in memory and
 * preview, playback and export run the very same code (CLAUDE.md §4).
 */
interface Processor {
    fun process(buf: Array<FloatArray>, frames: Int)

    /** Forget the past (after a seek). */
    fun reset() {}

    /** How many samples late the output is (look-ahead effects); the renderer and mixer compensate. */
    val latency: Int get() = 0
}

/** Runs several processors one after another. */
class ProcessorChain(private val items: List<Processor>) : Processor {
    val isEmpty: Boolean get() = items.isEmpty()

    override val latency: Int get() = items.sumOf { it.latency }

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (p in items) p.process(buf, frames)
    }

    override fun reset() = items.forEach { it.reset() }
}

/** Applies one mono processor per channel, so stereo channels never share filter memory. */
class PerChannel(channels: Int, override val latency: Int = 0, factory: () -> MonoProcessor) : Processor {
    private val units = List(channels) { factory() }

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (c in units.indices) if (c < buf.size) units[c].process(buf[c], frames)
    }

    override fun reset() = units.forEach { it.reset() }
}

interface MonoProcessor {
    fun process(x: FloatArray, frames: Int)
    fun reset() {}
}

object Db {
    fun toGain(db: Double): Double = 10.0.pow(db / 20.0)
    fun fromGain(g: Double): Double = if (g <= 1e-9) -180.0 else 20.0 * log10(g)
    fun fromPower(p: Double): Double = if (p <= 1e-18) -180.0 else 10.0 * log10(p)
}

/** Time constant → one-pole smoothing coefficient. */
fun smoothing(ms: Double, sampleRate: Int): Float =
    if (ms <= 0) 0f else exp(-1.0 / (ms * 0.001 * sampleRate)).toFloat()

/**
 * RBJ "Audio EQ Cookbook" biquad, double precision state (stable at 50 Hz and below).
 * [magnitudeDb] lets the EQ sheets draw the real response curve.
 */
class Bq(
    val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double,
) : MonoProcessor {
    private var z1 = 0.0
    private var z2 = 0.0

    fun tick(x: Float): Float {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y.toFloat()
    }

    override fun process(x: FloatArray, frames: Int) {
        for (i in 0 until frames) x[i] = tick(x[i])
    }

    override fun reset() { z1 = 0.0; z2 = 0.0 }

    fun copyFresh() = Bq(b0, b1, b2, a1, a2)

    fun magnitudeDb(freq: Double, sampleRate: Int): Double {
        val w = 2 * PI * freq / sampleRate
        val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
        val nr = b0 + b1 * c1 + b2 * c2; val ni = -(b1 * s1 + b2 * s2)
        val dr = 1 + a1 * c1 + a2 * c2; val di = -(a1 * s1 + a2 * s2)
        return Db.fromPower((nr * nr + ni * ni) / (dr * dr + di * di))
    }

    companion object {
        private fun norm(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
            Bq(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)

        private fun w0(sr: Int, f: Double) = 2 * PI * f.coerceIn(1.0, sr * 0.49) / sr

        fun lowPass(sr: Int, f: Double, q: Double = 0.7071): Bq {
            val w = w0(sr, f); val al = sin(w) / (2 * q); val c = cos(w)
            return norm((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + al, -2 * c, 1 - al)
        }

        fun highPass(sr: Int, f: Double, q: Double = 0.7071): Bq {
            val w = w0(sr, f); val al = sin(w) / (2 * q); val c = cos(w)
            return norm((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al)
        }

        fun bandPass(sr: Int, f: Double, q: Double): Bq {
            val w = w0(sr, f); val al = sin(w) / (2 * q); val c = cos(w)
            return norm(al, 0.0, -al, 1 + al, -2 * c, 1 - al)
        }

        fun notch(sr: Int, f: Double, q: Double): Bq {
            val w = w0(sr, f); val al = sin(w) / (2 * q); val c = cos(w)
            return norm(1.0, -2 * c, 1.0, 1 + al, -2 * c, 1 - al)
        }

        fun allPass(sr: Int, f: Double, q: Double): Bq {
            val w = w0(sr, f); val al = sin(w) / (2 * q); val c = cos(w)
            return norm(1 - al, -2 * c, 1 + al, 1 + al, -2 * c, 1 - al)
        }

        fun peaking(sr: Int, f: Double, q: Double, db: Double): Bq {
            val a = 10.0.pow(db / 40); val w = w0(sr, f); val al = sin(w) / (2 * q); val c = cos(w)
            return norm(1 + al * a, -2 * c, 1 - al * a, 1 + al / a, -2 * c, 1 - al / a)
        }

        fun lowShelf(sr: Int, f: Double, db: Double): Bq {
            val a = 10.0.pow(db / 40); val w = w0(sr, f); val c = cos(w); val sa = 2 * sqrt(a) * sin(w) / 2 * sqrt(2.0)
            return norm(
                a * ((a + 1) - (a - 1) * c + sa), 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - sa),
                (a + 1) + (a - 1) * c + sa, -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - sa,
            )
        }

        fun highShelf(sr: Int, f: Double, db: Double): Bq {
            val a = 10.0.pow(db / 40); val w = w0(sr, f); val c = cos(w); val sa = 2 * sqrt(a) * sin(w) / 2 * sqrt(2.0)
            return norm(
                a * ((a + 1) + (a - 1) * c + sa), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - sa),
                (a + 1) - (a - 1) * c + sa, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - sa,
            )
        }

        /** Butterworth Q values for a cascade of [stages] second-order sections (order = 2 × stages). */
        fun butterworthQs(stages: Int): List<Double> =
            (0 until stages).map { k -> 1.0 / (2 * cos(PI * (2 * k + 1) / (4.0 * stages))) }
    }
}

/** Several biquads in a row, e.g. a steep high-pass. */
class BqCascade(val stages: List<Bq>) : MonoProcessor {
    override fun process(x: FloatArray, frames: Int) {
        for (s in stages) s.process(x, frames)
    }

    override fun reset() = stages.forEach { it.reset() }

    fun magnitudeDb(freq: Double, sampleRate: Int): Double = stages.sumOf { it.magnitudeDb(freq, sampleRate) }
}

/** Circular delay line with fractional (linear) read. */
class DelayLine(maxSamples: Int) {
    private val buf = FloatArray(max(4, maxSamples + 2))
    private var w = 0

    fun push(x: Float) {
        buf[w] = x
        w = (w + 1) % buf.size
    }

    /** Sample written [delay] samples ago (delay ≥ 1 for the previous one). */
    fun read(delay: Float): Float {
        val d = delay.coerceIn(1f, (buf.size - 2).toFloat())
        var pos = w - d
        while (pos < 0) pos += buf.size
        val i0 = pos.toInt()
        val frac = pos - i0
        val a = buf[i0 % buf.size]
        val b = buf[(i0 + 1) % buf.size]
        return a + (b - a) * frac
    }

    fun clear() = buf.fill(0f)
}

/** Peak envelope follower with separate attack and release (for dynamics and ducking). */
class EnvelopeFollower(attackMs: Double, releaseMs: Double, sampleRate: Int) {
    private val att = smoothing(attackMs, sampleRate)
    private val rel = smoothing(releaseMs, sampleRate)
    var value = 0f
        private set

    fun tick(x: Float): Float {
        val a = abs(x)
        value = if (a > value) att * value + (1 - att) * a else rel * value + (1 - rel) * a
        return value
    }

    fun reset() { value = 0f }
}

/** Radix-2 complex FFT on separate real/imaginary arrays (in place). */
class Fft(val size: Int) {
    private val bits = Integer.numberOfTrailingZeros(size)
    private val cosT = DoubleArray(size / 2) { cos(2 * PI * it / size) }
    private val sinT = DoubleArray(size / 2) { -sin(2 * PI * it / size) }
    private val rev = IntArray(size) { Integer.reverse(it) ushr (32 - bits) }

    init { require(size >= 2 && size and (size - 1) == 0) { "FFT size must be a power of two" } }

    fun forward(re: DoubleArray, im: DoubleArray) = transform(re, im, false)

    /** Inverse transform, scaled by 1/size. */
    fun inverse(re: DoubleArray, im: DoubleArray) {
        transform(re, im, true)
        val s = 1.0 / size
        for (i in 0 until size) { re[i] *= s; im[i] *= s }
    }

    private fun transform(re: DoubleArray, im: DoubleArray, inv: Boolean) {
        for (i in 0 until size) {
            val j = rev[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= size) {
            val half = len / 2
            val step = size / len
            var i = 0
            while (i < size) {
                var k = 0
                for (j in i until i + half) {
                    val wr = cosT[k]
                    val wi = if (inv) -sinT[k] else sinT[k]
                    val xr = re[j + half] * wr - im[j + half] * wi
                    val xi = re[j + half] * wi + im[j + half] * wr
                    re[j + half] = re[j] - xr; im[j + half] = im[j] - xi
                    re[j] += xr; im[j] += xi
                    k += step
                }
                i += len
            }
            len *= 2
        }
    }
}

object Windows {
    fun hann(n: Int): DoubleArray = DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / n) }

    /** Square-root Hann: analysis × synthesis = Hann, which sums to a constant at 50 % and 75 % overlap. */
    fun sqrtHann(n: Int): DoubleArray = DoubleArray(n) { sqrt(0.5 - 0.5 * cos(2 * PI * it / n)) }
}

/**
 * Overlap-add short-time Fourier processing for one channel: frames of [size] samples, hop size/4,
 * sqrt-Hann windows on both sides. [onFrame] edits the spectrum in place; it gets the frame index so
 * effects can know where in the file they are. Latency = [size] samples, compensated by [StftProcessor].
 */
class StftChannel(val size: Int, private val onFrame: (re: DoubleArray, im: DoubleArray, frameIndex: Long) -> Unit) {
    val hop = size / 4
    private val fft = Fft(size)
    private val win = Windows.sqrtHann(size)
    private val re = DoubleArray(size)
    private val im = DoubleArray(size)
    private var frameIndex = 0L
    // Analysis × synthesis window = periodic Hann, which sums to 2 at 75 % overlap.
    private val norm = 0.5

    private val ring = FloatArray(size)
    private var ringPos = 0
    private var sinceFrame = 0
    private val outRing = DoubleArray(size)
    private var outPos = 0

    fun process(x: FloatArray, frames: Int) {
        for (i in 0 until frames) {
            ring[ringPos] = x[i]
            ringPos = (ringPos + 1) % size
            val y = outRing[outPos]
            outRing[outPos] = 0.0
            outPos = (outPos + 1) % size
            x[i] = y.toFloat()
            sinceFrame++
            if (sinceFrame == hop) {
                sinceFrame = 0
                runFrame()
            }
        }
    }

    private fun runFrame() {
        for (k in 0 until size) {
            re[k] = ring[(ringPos + k) % size] * win[k]
            im[k] = 0.0
        }
        fft.forward(re, im)
        onFrame(re, im, frameIndex++)
        fft.inverse(re, im)
        for (k in 0 until size) {
            val idx = (outPos + k) % size
            outRing[idx] += re[k] * win[k] * norm
        }
    }

    fun reset() {
        ring.fill(0f); outRing.fill(0.0); ringPos = 0; outPos = 0; sinceFrame = 0; frameIndex = 0
    }
}

/** Utility: magnitude of bin k. */
fun mag(re: DoubleArray, im: DoubleArray, k: Int): Double = sqrt(re[k] * re[k] + im[k] * im[k])

/** Natural log helper that never returns -Infinity. */
fun safeLn(x: Double): Double = ln(max(x, 1e-30))
