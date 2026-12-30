package io.github.tankimprio.audioproduction.domain.dsp

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A found region, in samples (used for labels, clipping marks, silences). */
data class Region(val start: Long, val end: Long) {
    val length: Long get() = end - start
}

/**
 * Loudness meter after ITU-R BS.1770-4 / EBU R128: K-weighting, 400 ms blocks with 75 % overlap,
 * absolute gate −70 LUFS and relative gate −10 LU (integrated loudness); 3 s short-term values for the
 * loudness range (LRA); true peak with 4× oversampling. Feed planar audio with [add], then read [result].
 */
class LoudnessMeter(private val sampleRate: Int, private val channels: Int) {
    private val pre = List(channels) { kShelf(sampleRate) }
    private val rlb = List(channels) { kHighPass(sampleRate) }
    private val step = sampleRate / 10 // 100 ms
    private val sums = ArrayList<Double>() // mean square per 100 ms step (sum over channels)
    private var acc = 0.0
    private var accCount = 0
    private val truePeak = TruePeak(channels)
    private var samplePeak = 0f

    fun add(buf: Array<FloatArray>, frames: Int) {
        truePeak.add(buf, frames)
        for (i in 0 until frames) {
            var ms = 0.0
            for (c in 0 until channels) {
                val x = buf[c][i]
                samplePeak = max(samplePeak, abs(x))
                val y = rlb[c].tick(pre[c].tick(x))
                ms += y.toDouble() * y
            }
            acc += ms
            if (++accCount == step) { sums.add(acc / step); acc = 0.0; accCount = 0 }
        }
    }

    data class Result(
        val integratedLufs: Double,
        val rangeLu: Double,
        val truePeakDb: Double,
        val samplePeakDb: Double,
        val maxShortTermLufs: Double,
    )

    fun result(): Result {
        // Mono content counts as both channels would on a stereo system? No: BS.1770 weights each channel 1.0.
        val blocks = (0..sums.size - 4).map { i -> (sums[i] + sums[i + 1] + sums[i + 2] + sums[i + 3]) / 4 }
        val integrated = gated(blocks, -10.0)
        val short = (0..sums.size - 30).map { i -> var s = 0.0; for (k in 0 until 30) s += sums[i + k]; s / 30 }
        val lra = range(short)
        val maxShort = short.maxOfOrNull { lufs(it) } ?: integrated
        return Result(integrated, lra, Db.fromGain(truePeak.peak.toDouble()), Db.fromGain(samplePeak.toDouble()), maxShort)
    }

    private fun lufs(ms: Double) = -0.691 + 10 * log10(max(ms, 1e-20))

    private fun gated(blocks: List<Double>, relative: Double): Double {
        val abs = blocks.filter { lufs(it) > -70 }
        if (abs.isEmpty()) return -70.0
        val gate = lufs(abs.average()) + relative
        val rel = abs.filter { lufs(it) > gate }
        return if (rel.isEmpty()) -70.0 else lufs(rel.average())
    }

    private fun range(short: List<Double>): Double {
        val abs = short.filter { lufs(it) > -70 }
        if (abs.size < 2) return 0.0
        val gate = lufs(abs.average()) - 20
        val values = abs.map { lufs(it) }.filter { it > gate }.sorted()
        if (values.size < 2) return 0.0
        fun pct(p: Double) = values[min(values.size - 1, (p * (values.size - 1)).toInt())]
        return pct(0.95) - pct(0.10)
    }
}

/** BS.1770 K-weighting stage 1 (head shelf), exact at any rate (same formulas as libebur128). */
internal fun kShelf(sr: Int): Bq {
    val f0 = 1681.974450955533; val g = 3.999843853973347; val q = 0.7071752369554196
    val k = kotlin.math.tan(Math.PI * f0 / sr)
    val vh = Math.pow(10.0, g / 20); val vb = Math.pow(vh, 0.4996667741545416)
    val a0 = 1 + k / q + k * k
    return Bq((vh + vb * k / q + k * k) / a0, 2 * (k * k - vh) / a0, (vh - vb * k / q + k * k) / a0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
}

/** BS.1770 K-weighting stage 2 (RLB high-pass). */
internal fun kHighPass(sr: Int): Bq {
    val f0 = 38.13547087602444; val q = 0.5003270373238773
    val k = kotlin.math.tan(Math.PI * f0 / sr)
    val a0 = 1 + k / q + k * k
    return Bq(1.0, -2.0, 1.0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
}

/** True-peak estimate: 4× oversampling with a short windowed-sinc filter (inter-sample peaks). */
class TruePeak(channels: Int) {
    private val taps = 12
    private val hist = List(channels) { FloatArray(taps) }
    private var pos = 0
    private val coeffs = Array(3) { phase ->
        val frac = (phase + 1) / 4.0
        DoubleArray(taps) { k ->
            val x = (k - taps / 2 + 1) - frac
            val sinc = if (x == 0.0) 1.0 else kotlin.math.sin(Math.PI * x) / (Math.PI * x)
            val w = 0.5 + 0.5 * kotlin.math.cos(Math.PI * x / (taps / 2))
            sinc * w
        }
    }
    var peak = 0f
        private set

    fun add(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            for (c in buf.indices) {
                val h = hist[c]
                h[pos] = buf[c][i]
                peak = max(peak, abs(buf[c][i]))
                for (cf in coeffs) {
                    var s = 0.0
                    for (k in 0 until taps) s += h[(pos - (taps - 1 - k) + taps * 2) % taps] * cf[k]
                    peak = max(peak, abs(s).toFloat())
                }
            }
            pos = (pos + 1) % taps
        }
    }
}

/** Average spectrum (for the spectrum plot and Match EQ). */
class Spectrum(val size: Int = 4096) {
    private val fft = Fft(size)
    private val win = Windows.hann(size)
    private val sum = DoubleArray(size / 2 + 1)
    private val frame = FloatArray(size)
    private var filled = 0
    private var count = 0
    private val re = DoubleArray(size)
    private val im = DoubleArray(size)

    fun add(mono: FloatArray, frames: Int) {
        for (i in 0 until frames) {
            frame[filled++] = mono[i]
            if (filled == size) {
                for (k in 0 until size) { re[k] = frame[k] * win[k]; im[k] = 0.0 }
                fft.forward(re, im)
                for (k in 0..size / 2) sum[k] += mag(re, im, k)
                count++
                // 50 % overlap
                System.arraycopy(frame, size / 2, frame, 0, size / 2)
                filled = size / 2
            }
        }
    }

    /** Average magnitude per bin. */
    fun average(): FloatArray = FloatArray(size / 2 + 1) { if (count == 0) 0f else (sum[it] / count).toFloat() }

    /** Level in dB (relative to full scale) in [bands] log-spaced bands from 20 Hz to [maxHz]. */
    fun bandsDb(sampleRate: Int, bands: Int, maxHz: Double = 20_000.0): DoubleArray {
        val avg = average()
        val norm = size / 4.0 // Hann coherent gain × size/2
        return DoubleArray(bands) { b ->
            val lo = 20.0 * Math.pow(maxHz / 20.0, b.toDouble() / bands)
            val hi = 20.0 * Math.pow(maxHz / 20.0, (b + 1.0) / bands)
            var p = 0.0; var n = 0
            for (k in avg.indices) {
                val f = k.toDouble() * sampleRate / size
                if (f >= lo && f < hi) { p += avg[k].toDouble() * avg[k]; n++ }
            }
            if (n == 0) {
                val k = ((lo + hi) / 2 * size / sampleRate).toInt().coerceIn(0, avg.size - 1)
                p = avg[k].toDouble() * avg[k]; n = 1
            }
            Db.fromGain(sqrt(p / n) / norm)
        }
    }
}

/** Streaming finders that turn audio into regions (labels). Feed mono blocks; read results at the end. */
class ClippingFinder(private val threshold: Float = 0.999f, private val minRun: Int = 3) {
    private var pos = 0L
    private var runStart = -1L
    val regions = ArrayList<Region>()

    fun add(mono: FloatArray, frames: Int) {
        for (i in 0 until frames) {
            if (abs(mono[i]) >= threshold) {
                if (runStart < 0) runStart = pos
            } else if (runStart >= 0) {
                if (pos - runStart >= minRun) regions.add(Region(runStart, pos))
                runStart = -1
            }
            pos++
        }
    }
}

/**
 * Sound/silence detector (Label Sounds, Truncate Silence, Split at Silence): level in 10 ms steps against
 * [thresholdDb]; silences shorter than [minSilence] samples are ignored, as are sounds shorter than [minSound].
 */
class SilenceFinder(private val sampleRate: Int, private val thresholdDb: Double, private val minSilence: Long, private val minSound: Long = 0) {
    private val step = sampleRate / 100
    private var stepPeak = 0f
    private var stepCount = 0
    private var pos = 0L
    private var silentSince = -1L
    private val silences = ArrayList<Region>()
    private val threshold = Db.toGain(thresholdDb).toFloat()

    fun add(mono: FloatArray, frames: Int) {
        for (i in 0 until frames) {
            stepPeak = max(stepPeak, abs(mono[i]))
            if (++stepCount == step) {
                val start = pos - step + 1
                if (stepPeak < threshold) { if (silentSince < 0) silentSince = start } else closeSilence(start)
                stepPeak = 0f; stepCount = 0
            }
            pos++
        }
    }

    private fun closeSilence(end: Long) {
        if (silentSince >= 0 && end - silentSince >= minSilence) silences.add(Region(silentSince, end))
        silentSince = -1
    }

    /** Silent regions. */
    fun silences(): List<Region> {
        closeSilence(pos)
        return silences.toList()
    }

    /** Sound regions between the silences. */
    fun sounds(): List<Region> {
        val s = silences()
        val out = ArrayList<Region>()
        var cursor = 0L
        for (r in s) {
            if (r.start - cursor >= max(1, minSound)) out.add(Region(cursor, r.start))
            cursor = r.end
        }
        if (pos - cursor >= max(1, minSound)) out.add(Region(cursor, pos))
        return out
    }
}

/** Beat finder: sudden rises in energy above [thresholdPercent] of the loudest rise (Audacity "Beat Finder"). */
class BeatFinder(private val sampleRate: Int, private val thresholdPercent: Double) {
    private val step = sampleRate / 100
    private val energies = ArrayList<Float>()
    private var acc = 0f
    private var count = 0

    fun add(mono: FloatArray, frames: Int) {
        for (i in 0 until frames) {
            acc += mono[i] * mono[i]
            if (++count == step) { energies.add(acc / step); acc = 0f; count = 0 }
        }
    }

    fun beats(): List<Long> {
        if (energies.size < 3) return emptyList()
        val rises = FloatArray(energies.size) { i -> if (i == 0) 0f else max(0f, energies[i] - energies[i - 1]) }
        val maxRise = rises.maxOrNull() ?: 0f
        if (maxRise <= 0f) return emptyList()
        val thr = maxRise * (thresholdPercent / 100.0).toFloat()
        val out = ArrayList<Long>()
        var last = -100
        for (i in 1 until rises.size - 1) {
            if (rises[i] >= thr && rises[i] >= rises[i - 1] && rises[i] >= rises[i + 1] && i - last >= 10) {
                out.add(i.toLong() * step); last = i
            }
        }
        return out
    }
}

object Measure {
    /** RMS level in dB of planar audio (for Contrast). */
    fun rmsDb(buf: Array<FloatArray>): Double {
        var sum = 0.0; var n = 0L
        for (ch in buf) for (v in ch) { sum += v.toDouble() * v; n++ }
        return if (n == 0L) -180.0 else Db.fromPower(sum / n)
    }

    /** Peak in dB of planar audio. */
    fun peakDb(buf: Array<FloatArray>): Double {
        var p = 0f
        for (ch in buf) for (v in ch) p = max(p, abs(v))
        return Db.fromGain(p.toDouble())
    }

    /**
     * Contrast (Audacity / WCAG 1.4.7): foreground speech should be at least 20 dB louder than the
     * background. Returns the difference in dB.
     */
    fun contrast(foregroundDb: Double, backgroundDb: Double): Double = foregroundDb - backgroundDb

    /** Nearest place where the wave crosses zero, within [radius] samples of [index] (no click when cutting). */
    fun nearestZeroCrossing(mono: FloatArray, index: Int, radius: Int = 480): Int {
        var best = index
        var bestDist = Int.MAX_VALUE
        val lo = max(1, index - radius)
        val hi = min(mono.size - 1, index + radius)
        for (i in lo..hi) {
            if ((mono[i - 1] <= 0f && mono[i] >= 0f) || (mono[i - 1] >= 0f && mono[i] <= 0f)) {
                val d = abs(i - index)
                if (d < bestDist) { bestDist = d; best = i }
            }
        }
        return best
    }

    /** Labels every [interval] samples from [start] to [end] (Regular Interval Labels). */
    fun regularLabels(start: Long, end: Long, interval: Long): List<Long> {
        if (interval <= 0) return emptyList()
        val out = ArrayList<Long>()
        var t = start
        while (t < end && out.size < 1000) { out.add(t); t += interval }
        return out
    }
}
