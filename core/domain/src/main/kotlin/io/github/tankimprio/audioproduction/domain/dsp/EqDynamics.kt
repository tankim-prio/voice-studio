package io.github.tankimprio.audioproduction.domain.dsp

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A fixed set of filters per channel (all EQ types are built from this). */
class FilterBank(channels: Int, private val sampleRate: Int, val filters: List<Bq>, private val gain: Double = 0.0) : Processor {
    private val perChannel = List(channels) { BqCascade(filters.map { it.copyFresh() }) }
    private val g = Db.toGain(gain).toFloat()

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (c in perChannel.indices) {
            perChannel[c].process(buf[c], frames)
            if (g != 1f) for (i in 0 until frames) buf[c][i] *= g
        }
    }

    override fun reset() = perChannel.forEach { it.reset() }

    /** The total response in dB (for drawing the EQ curve). */
    fun responseDb(freq: Double): Double = filters.sumOf { it.magnitudeDb(freq, sampleRate) } + gain
}

object Eq {
    val GRAPHIC_BANDS = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)

    fun graphic(sr: Int, gainsDb: DoubleArray): List<Bq> =
        GRAPHIC_BANDS.indices.filter { gainsDb[it] != 0.0 && GRAPHIC_BANDS[it] < sr * 0.45 }
            .map { Bq.peaking(sr, GRAPHIC_BANDS[it], 1.4, gainsDb[it]) }

    /** Steep high- or low-pass: [order] of 1..4 means 12, 24, 36 or 48 dB per octave. */
    fun cut(sr: Int, freq: Double, order: Int, high: Boolean): List<Bq> =
        Bq.butterworthQs(order.coerceIn(1, 4)).map { q -> if (high) Bq.highPass(sr, freq, q) else Bq.lowPass(sr, freq, q) }

    /**
     * Match EQ: the 10-band gains that make [target]'s average spectrum sound like [reference]'s.
     * Both arrays are average magnitudes per FFT bin from [Spectrum.average]. Limited to ±12 dB.
     */
    fun match(reference: FloatArray, target: FloatArray, sampleRate: Int, fftSize: Int): DoubleArray {
        val result = DoubleArray(GRAPHIC_BANDS.size)
        for (b in GRAPHIC_BANDS.indices) {
            val lo = GRAPHIC_BANDS[b] / 1.414
            val hi = GRAPHIC_BANDS[b] * 1.414
            var r = 0.0; var t = 0.0
            for (k in reference.indices) {
                val f = k.toDouble() * sampleRate / fftSize
                if (f in lo..hi && k < target.size) { r += reference[k] * reference[k]; t += target[k] * target[k] }
            }
            result[b] = if (r <= 0 || t <= 0) 0.0 else (Db.fromPower(r / t)).coerceIn(-12.0, 12.0)
        }
        // Keep the overall level: only the tone changes.
        val mean = result.average()
        for (i in result.indices) result[i] = ((result[i] - mean) * 2).let { Math.round(it).toDouble() / 2 }.coerceIn(-12.0, 12.0)
        return result
    }
}

/** Gain computer shared by compressor and multiband bands (soft knee, dB domain). */
class GainComputer(private val thresholdDb: Double, private val ratio: Double, private val kneeDb: Double) {
    /** Gain reduction in dB (≤ 0) for an input level in dB. */
    fun reductionDb(levelDb: Double): Double {
        val over = levelDb - thresholdDb
        val slope = 1.0 / ratio - 1.0
        return when {
            kneeDb > 0 && abs(over) <= kneeDb / 2 -> slope * (over + kneeDb / 2) * (over + kneeDb / 2) / (2 * kneeDb)
            over > 0 -> slope * over
            else -> 0.0
        }
    }
}

/** Compressor: evens out loud and quiet parts. Stereo-linked, with makeup gain. */
class Compressor(
    sampleRate: Int,
    thresholdDb: Double,
    ratio: Double,
    attackMs: Double,
    releaseMs: Double,
    kneeDb: Double,
    makeupDb: Double,
) : Processor {
    private val computer = GainComputer(thresholdDb, ratio.coerceAtLeast(1.0), kneeDb)
    private val att = smoothing(attackMs, sampleRate)
    private val rel = smoothing(releaseMs, sampleRate)
    private val makeup = Db.toGain(makeupDb)
    private var reduction = 0.0

    /** Latest gain reduction in dB, for a meter. */
    val currentReductionDb: Double get() = reduction

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            var peak = 0f
            for (ch in buf) peak = max(peak, abs(ch[i]))
            val target = computer.reductionDb(Db.fromGain(peak.toDouble()))
            reduction = if (target < reduction) att * reduction + (1 - att) * target else rel * reduction + (1 - rel) * target
            val g = (Db.toGain(reduction) * makeup).toFloat()
            for (ch in buf) ch[i] *= g
        }
    }

    override fun reset() { reduction = 0.0 }
}

/** Expander: makes quiet parts (noise between words) quieter still. */
class Expander(sampleRate: Int, private val thresholdDb: Double, private val ratio: Double, releaseMs: Double) : Processor {
    private val det = EnvelopeFollower(1.0, releaseMs, sampleRate)

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            var peak = 0f
            for (ch in buf) peak = max(peak, abs(ch[i]))
            val level = Db.fromGain(det.tick(peak).toDouble())
            val under = thresholdDb - level
            val g = if (under > 0) Db.toGain(-(under * (ratio - 1)).coerceAtMost(60.0)).toFloat() else 1f
            for (ch in buf) ch[i] *= g
        }
    }

    override fun reset() = det.reset()
}

/**
 * Look-ahead brick-wall limiter: the output never goes above [ceilingDb] (sample peak), and turning down
 * starts just before a peak arrives so it does not distort. Latency: the look-ahead.
 */
class Limiter(channels: Int, sampleRate: Int, ceilingDb: Double, releaseMs: Double, inputGainDb: Double = 0.0) : Processor {
    private val ceiling = Db.toGain(ceilingDb).toFloat()
    private val inputGain = Db.toGain(inputGainDb).toFloat()
    private val look = max(16, sampleRate * 3 / 1000)
    override val latency: Int = look
    private val delays = List(channels) { FloatArray(look) }
    private var pos = 0
    private val need = FloatArray(look) { 1f }
    private val rel = smoothing(releaseMs, sampleRate)
    private val att = smoothing(look * 1000.0 / sampleRate / 3, sampleRate)
    private var gain = 1f

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            var peak = 0f
            for (ch in buf) peak = max(peak, abs(ch[i] * inputGain))
            need[pos] = if (peak > ceiling) ceiling / peak else 1f
            var minNeed = 1f
            for (v in need) if (v < minNeed) minNeed = v
            gain = if (minNeed < gain) att * gain + (1 - att) * minNeed else rel * gain + (1 - rel) * minNeed
            for (c in buf.indices) {
                val d = delays[c]
                val out = d[pos]
                d[pos] = buf[c][i] * inputGain
                buf[c][i] = (out * gain).coerceIn(-ceiling, ceiling)
            }
            pos = (pos + 1) % look
        }
    }

    override fun reset() { delays.forEach { it.fill(0f) }; need.fill(1f); gain = 1f; pos = 0 }
}

/** Plain gain (Amplify, and the stored result of Normalize and Loudness). */
class Gain(db: Double, private val invert: Boolean = false) : Processor {
    private val g = Db.toGain(db).toFloat() * if (invert) -1f else 1f

    override fun process(buf: Array<FloatArray>, frames: Int) {
        if (g == 1f) return
        for (ch in buf) for (i in 0 until frames) ch[i] *= g
    }
}

/** Removes a constant offset (DC), used by Normalize. */
class DcBlocker(channels: Int) : Processor {
    private val x1 = FloatArray(channels)
    private val y1 = FloatArray(channels)

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (c in buf.indices) for (i in 0 until frames) {
            val x = buf[c][i]
            val y = x - x1[c] + 0.9995f * y1[c]
            x1[c] = x; y1[c] = y
            buf[c][i] = y
        }
    }

    override fun reset() { x1.fill(0f); y1.fill(0f) }
}

/** Three-band compressor with Linkwitz–Riley crossovers (the bands add back to a flat response). */
class MultibandCompressor(
    private val channels: Int,
    private val sampleRate: Int,
    lowX: Double,
    highX: Double,
    thresholds: DoubleArray,
    ratio: Double,
    makeupDb: Double,
) : Processor {
    private fun lr4(f: Double, high: Boolean) = List(channels) {
        BqCascade(List(2) { if (high) Bq.highPass(sampleRate, f) else Bq.lowPass(sampleRate, f) })
    }

    private val lowLp = lr4(lowX, false)
    private val lowHp = lr4(lowX, true)
    private val midLp = lr4(highX, false)
    private val midHp = lr4(highX, true)
    private val comps = thresholds.map { Compressor(sampleRate, it, ratio, 10.0, 150.0, 6.0, 0.0) }
    private var bands = Array(3) { Array(channels) { FloatArray(0) } }
    private val makeup = Db.toGain(makeupDb).toFloat()

    override fun process(buf: Array<FloatArray>, frames: Int) {
        if (bands[0][0].size < frames) bands = Array(3) { Array(buf.size) { FloatArray(frames) } }
        for (c in buf.indices) {
            val low = bands[0][c]; val mid = bands[1][c]; val high = bands[2][c]
            System.arraycopy(buf[c], 0, low, 0, frames)
            System.arraycopy(buf[c], 0, mid, 0, frames)
            lowLp[c].process(low, frames)
            lowHp[c].process(mid, frames)
            System.arraycopy(mid, 0, high, 0, frames)
            midLp[c].process(mid, frames)
            midHp[c].process(high, frames)
        }
        for (b in 0 until 3) comps[b].process(bands[b], frames)
        for (c in buf.indices) for (i in 0 until frames) {
            buf[c][i] = (bands[0][c][i] + bands[1][c][i] + bands[2][c][i]) * makeup
        }
    }

    override fun reset() {
        (lowLp + lowHp + midLp + midHp).forEach { it.reset() }
        comps.forEach { it.reset() }
    }
}

/** Volume ducking helper used by the mixer: [keyLevel] (peak of the voice tracks) turns this track down. */
class Ducker(sampleRate: Int, private val thresholdDb: Double, private val amountDb: Double, attackMs: Double = 20.0, releaseMs: Double = 350.0) {
    private val att = smoothing(attackMs, sampleRate)
    private val rel = smoothing(releaseMs, sampleRate)
    private val det = EnvelopeFollower(2.0, 120.0, sampleRate)
    private var gainDb = 0.0

    fun gainFor(keyPeak: Float): Float {
        val level = Db.fromGain(det.tick(keyPeak).toDouble())
        val target = if (level > thresholdDb) -amountDb else 0.0
        gainDb = if (target < gainDb) att * gainDb + (1 - att) * target else rel * gainDb + (1 - rel) * target
        return Db.toGain(gainDb).toFloat()
    }

    fun reset() { det.reset(); gainDb = 0.0 }
}

internal fun clamp01(x: Double) = min(1.0, max(0.0, x))
