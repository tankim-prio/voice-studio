package io.github.tankimprio.audioproduction.domain.dsp

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Spectral noise reduction (noise gate in the frequency domain, the same idea as Audacity's).
 * With a captured noise profile it uses that; without one it follows the quietest level of every
 * frequency band by itself. Bins close to the noise floor are turned down by [amountDb].
 */
class NoiseReduction(
    channels: Int,
    private val amountDb: Double,
    sensitivityDb: Double,
    private val smoothingBands: Int,
    private val profile: FloatArray?,
) : Processor {
    private val size = SIZE
    private val bins = size / 2 + 1
    private val floorGain = Db.toGain(-amountDb).toFloat()
    private val threshold = Db.toGain(sensitivityDb)
    private val units = List(channels) { Unit() }
    override val latency: Int = size

    private inner class Unit {
        val smooth = DoubleArray(bins)
        // Minimum statistics over about 1.5 s: 8 sub-windows of 18 frames each.
        val subMin = Array(8) { DoubleArray(bins) { Double.MAX_VALUE } }
        val curMin = DoubleArray(bins) { Double.MAX_VALUE }
        var subFrames = 0
        var subIndex = 0
        var tracked = 0
        val fast = DoubleArray(bins)
        var frames = 0
        val gains = FloatArray(bins) { 1f }
        val raw = FloatArray(bins)
        val stft = StftChannel(size) { re, im, _ -> frame(re, im) }

        fun frame(re: DoubleArray, im: DoubleArray) {
            var energy = 0.0
            for (k in 0 until bins) energy += re[k] * re[k] + im[k] * im[k]
            // Digital silence (e.g. the start of a file) says nothing about the noise: do not learn from it.
            val learn = profile == null && energy > 1e-12
            if (learn) {
                for (k in 0 until bins) {
                    val m = mag(re, im, k)
                    smooth[k] = if (tracked == 0) m else smooth[k] * 0.9 + m * 0.1
                    if (smooth[k] < curMin[k]) curMin[k] = smooth[k]
                }
                tracked++
                if (++subFrames == 18) {
                    System.arraycopy(curMin, 0, subMin[subIndex], 0, bins)
                    subIndex = (subIndex + 1) % subMin.size
                    curMin.fill(Double.MAX_VALUE)
                    subFrames = 0
                }
            }
            for (k in 0 until bins) {
                val m = mag(re, im, k)
                val n = if (profile != null && k < profile.size) {
                    profile[k].toDouble()
                } else {
                    // The lowest smoothed level of the last ~1.5 s, corrected for the minimum lying below the average.
                    var lowest = curMin[k]
                    for (w in subMin) if (w[k] < lowest) lowest = w[k]
                    if (lowest == Double.MAX_VALUE) smooth[k] else lowest * 1.6
                }
                // Decide on a lightly smoothed level, so single random noise peaks do not open the gate.
                fast[k] = if (frames == 0) m else fast[k] * 0.5 + m * 0.5
                raw[k] = if (fast[k] <= n * threshold) floorGain else 1f
            }
            frames++
            for (k in 0 until bins) {
                var sum = 0f
                var count = 0
                for (j in max(0, k - smoothingBands)..min(bins - 1, k + smoothingBands)) { sum += raw[j]; count++ }
                val target = sum / count
                // Open fast (no smeared speech), close slower (no "musical noise").
                gains[k] = if (target > gains[k]) target else gains[k] * 0.6f + target * 0.4f
            }
            for (k in 0 until bins) {
                val g = gains[k].toDouble()
                re[k] *= g; im[k] *= g
                if (k in 1 until size / 2) { re[size - k] *= g; im[size - k] *= g }
            }
        }
    }

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (c in units.indices) units[c].stft.process(buf[c], frames)
    }

    override fun reset() = units.forEach { u ->
        u.stft.reset(); u.frames = 0; u.gains.fill(1f); u.tracked = 0; u.subFrames = 0
        u.curMin.fill(Double.MAX_VALUE); u.subMin.forEach { it.fill(Double.MAX_VALUE) }
    }

    companion object {
        const val SIZE = 2048

        /** Average magnitude per frequency bin of a quiet "noise only" part (the noise profile). */
        fun captureProfile(samples: FloatArray): FloatArray {
            val bins = SIZE / 2 + 1
            val sum = DoubleArray(bins)
            var count = 0
            val stft = StftChannel(SIZE) { re, im, _ ->
                for (k in 0 until bins) sum[k] += mag(re, im, k)
                count++
            }
            val copy = samples.copyOf(samples.size + SIZE)
            stft.process(copy, copy.size)
            return FloatArray(bins) { if (count == 0) 0f else (sum[it] / count).toFloat() }
        }
    }
}

/** Noise gate: closes (turns down by [reductionDb]) when the level stays below the threshold. Stereo-linked. */
class NoiseGate(
    sampleRate: Int,
    thresholdDb: Double,
    reductionDb: Double,
    attackMs: Double,
    holdMs: Double,
    releaseMs: Double,
) : Processor {
    private val threshold = Db.toGain(thresholdDb).toFloat()
    private val closed = Db.toGain(reductionDb).toFloat()
    private val detector = EnvelopeFollower(1.0, 20.0, sampleRate)
    private val att = smoothing(attackMs, sampleRate)
    private val rel = smoothing(releaseMs, sampleRate)
    private val holdSamples = (holdMs * sampleRate / 1000).toInt()
    private var hold = 0
    private var gain = 1f

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            var peak = 0f
            for (ch in buf) peak = max(peak, abs(ch[i]))
            val env = detector.tick(peak)
            val target = if (env >= threshold) { hold = holdSamples; 1f } else if (hold > 0) { hold--; 1f } else closed
            gain = if (target > gain) att * gain + (1 - att) * target else rel * gain + (1 - rel) * target
            for (ch in buf) ch[i] *= gain
        }
    }

    override fun reset() { detector.reset(); hold = 0; gain = 1f }
}

/**
 * Click and pop removal: a sudden jump far above the local roughness is replaced by a smooth curve.
 * Works with a short look-ahead ([latency]).
 */
class ClickRemoval(channels: Int, sampleRate: Int, sensitivity: Double, widthMs: Double) : Processor {
    private val maxWidth = (widthMs * sampleRate / 1000).toInt().coerceIn(4, 1024)
    private val factor = (24.0 - sensitivity.coerceIn(0.0, 100.0) * 0.2).toFloat() // 100 % → 4×, 0 % → 24×
    private val win = maxWidth * 4
    override val latency: Int = win
    private val units = List(channels) { Unit() }

    private inner class Unit {
        val ring = FloatArray(win * 2)
        var pos = 0
        var energy = 1e-6f
        var prev1 = 0f
        var prev2 = 0f
        var cooldown = 0

        fun process(x: FloatArray, frames: Int) {
            val n = ring.size
            for (i in 0 until frames) {
                val s = x[i]
                val d = s - 2 * prev1 + prev2
                prev2 = prev1; prev1 = s
                val ad = abs(d)
                val rough = sqrt(energy)
                ring[pos] = s
                if (cooldown > 0) cooldown--
                if (cooldown == 0 && pending == 0 && ad > factor * rough && ad > 0.01f) {
                    // Repair from half a width before the click to half a width after, once those samples arrive.
                    val half = maxWidth / 2
                    pendStart = pos - half
                    pending = half + 2
                    cooldown = maxWidth
                } else if (pending > 0) {
                    pending--
                    // The two newest samples are the right-hand anchor points of the curve.
                    if (pending == 0) repair(pendStart, pos - 2, n)
                }
                energy = energy * 0.995f + d * d * 0.005f
                x[i] = ring[(pos - win + n) % n]
                pos = (pos + 1) % n
            }
        }

        var pending = 0
        var pendStart = 0

        /** Cubic (Lagrange) curve through two samples before and two after [a, b]. */
        fun repair(aIn: Int, bIn: Int, n: Int) {
            val a = aIn; val b = bIn
            val len = b - a
            if (len < 2 || len > win) return
            val p0 = ring[((a - 2) % n + n) % n]; val p1 = ring[((a - 1) % n + n) % n]
            val p2 = ring[((b + 1) % n + n) % n]; val p3 = ring[((b + 2) % n + n) % n]
            val x0 = -2.0; val x1 = -1.0; val x2 = (len + 1).toDouble(); val x3 = (len + 2).toDouble()
            for (k in 0..len) {
                val t = k.toDouble()
                val l0 = (t - x1) * (t - x2) * (t - x3) / ((x0 - x1) * (x0 - x2) * (x0 - x3))
                val l1 = (t - x0) * (t - x2) * (t - x3) / ((x1 - x0) * (x1 - x2) * (x1 - x3))
                val l2 = (t - x0) * (t - x1) * (t - x3) / ((x2 - x0) * (x2 - x1) * (x2 - x3))
                val l3 = (t - x0) * (t - x1) * (t - x2) / ((x3 - x0) * (x3 - x1) * (x3 - x2))
                val v = p0 * l0 + p1 * l1 + p2 * l2 + p3 * l3
                ring[((a + k) % n + n) % n] = v.toFloat().coerceIn(-1f, 1f)
            }
        }
    }

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (c in units.indices) units[c].process(buf[c], frames)
    }

    override fun reset() = units.forEach { it.ring.fill(0f); it.pos = 0; it.energy = 1e-6f; it.pending = 0; it.cooldown = 0 }
}

/** Mains hum removal: narrow notches at 50 or 60 Hz and its harmonics. */
class HumRemoval(channels: Int, sampleRate: Int, baseHz: Double, harmonics: Int, q: Double) :
    Processor by PerChannel(channels, 0, {
        BqCascade((1..harmonics.coerceIn(1, 10)).filter { baseHz * it < sampleRate * 0.45 }.map { Bq.notch(sampleRate, baseHz * it, q) })
    })

/** De-esser: turns down only the sharp "s / sh" band when it gets loud. */
class DeEsser(channels: Int, private val sampleRate: Int, freq: Double, thresholdDb: Double, maxReductionDb: Double) : Processor {
    private val hp = List(channels) { Bq.highPass(sampleRate, freq, 0.8) }
    private val det = EnvelopeFollower(0.5, 60.0, sampleRate)
    private val threshold = Db.toGain(thresholdDb)
    private val minGain = Db.toGain(-maxReductionDb)
    private val tmp = FloatArray(channels)

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            var peak = 0f
            for (c in buf.indices) { tmp[c] = hp[c].tick(buf[c][i]); peak = max(peak, abs(tmp[c])) }
            val env = det.tick(peak).toDouble()
            val g = if (env > threshold) max(minGain, threshold / env) else 1.0
            for (c in buf.indices) buf[c][i] = (buf[c][i] - tmp[c] + tmp[c] * g).toFloat()
        }
    }

    override fun reset() { hp.forEach { it.reset() }; det.reset() }
}

/** Plosive ("p / b" pop) reduction: a burst of deep bass is turned down while it lasts. */
class DePlosive(channels: Int, sampleRate: Int, freq: Double, thresholdDb: Double) : Processor {
    private val lp = List(channels) { BqCascade(listOf(Bq.lowPass(sampleRate, freq), Bq.lowPass(sampleRate, freq))) }
    private val det = EnvelopeFollower(1.0, 40.0, sampleRate)
    private val threshold = Db.toGain(thresholdDb)
    private val one = FloatArray(1)
    private val tmp = FloatArray(channels)

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            var peak = 0f
            for (c in buf.indices) {
                one[0] = buf[c][i]
                lp[c].process(one, 1)
                tmp[c] = one[0]
                peak = max(peak, abs(one[0]))
            }
            val env = det.tick(peak).toDouble()
            val g = if (env > threshold) max(0.1, threshold / env) else 1.0
            for (c in buf.indices) buf[c][i] = (buf[c][i] - tmp[c] * (1 - g)).toFloat()
        }
    }

    override fun reset() { lp.forEach { it.reset() }; det.reset() }
}

/** Clip fix: rebuilds the tops of clipped (flattened) waves with a smooth curve, then lowers the level. */
class ClipFix(channels: Int, thresholdPercent: Double, gainDb: Double) : Processor {
    private val threshold = (thresholdPercent / 100.0).toFloat().coerceIn(0.3f, 1f)
    private val gain = Db.toGain(gainDb).toFloat()
    private val window = 2048
    override val latency: Int = window
    private val units = List(channels) { FloatArray(window * 2) }
    private val positions = IntArray(channels)

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (c in buf.indices) {
            val ring = units[c]
            val n = ring.size
            var pos = positions[c]
            val x = buf[c]
            for (i in 0 until frames) {
                ring[pos] = x[i]
                // Look at the sample entering the second half: when a clipped run ends there, rebuild it.
                val check = (pos - 2 + n) % n
                val nowClipped = abs(ring[(pos - 1 + n) % n]) >= threshold
                if (!nowClipped && abs(ring[check]) >= threshold) rebuild(ring, (pos - 1 + n) % n, n)
                x[i] = ring[(pos - window + n) % n] * gain
                pos = (pos + 1) % n
            }
            positions[c] = pos
        }
    }

    /** [end] is the first unclipped sample after a run. */
    private fun rebuild(ring: FloatArray, end: Int, n: Int) {
        var start = (end - 1 + n) % n
        var len = 0
        while (abs(ring[(start - 1 + n) % n]) >= threshold && len < window - 4) { start = (start - 1 + n) % n; len++ }
        len++
        if (len < 2) return
        val p0 = ring[(start - 2 + n) % n]; val p1 = ring[(start - 1 + n) % n]
        val p2 = ring[end]; val p3 = ring[(end + 1) % n]
        val x0 = -2.0; val x1 = -1.0; val x2 = len.toDouble(); val x3 = len + 1.0
        for (k in 0 until len) {
            val t = k.toDouble()
            val l0 = (t - x1) * (t - x2) * (t - x3) / ((x0 - x1) * (x0 - x2) * (x0 - x3))
            val l1 = (t - x0) * (t - x2) * (t - x3) / ((x1 - x0) * (x1 - x2) * (x1 - x3))
            val l2 = (t - x0) * (t - x1) * (t - x3) / ((x2 - x0) * (x2 - x1) * (x2 - x3))
            val l3 = (t - x0) * (t - x1) * (t - x2) / ((x3 - x0) * (x3 - x1) * (x3 - x2))
            val v = (p0 * l0 + p1 * l1 + p2 * l2 + p3 * l3).toFloat()
            val idx = (start + k) % n
            // The rebuilt top is at least as tall as the flat part, never flipped.
            ring[idx] = if (ring[idx] >= 0) max(v, ring[idx]).coerceAtMost(2f) else min(v, ring[idx]).coerceAtLeast(-2f)
        }
    }

    override fun reset() { units.forEach { it.fill(0f) }; positions.fill(0) }
}

/**
 * Breath reduction: quiet, noisy sounds between words (breaths) are turned down.
 * A breath is detected as low level together with a high zero-crossing rate (it has no clear pitch).
 */
class BreathReducer(sampleRate: Int, thresholdDb: Double, reductionDb: Double) : Processor {
    private val threshold = Db.toGain(thresholdDb).toFloat()
    private val low = Db.toGain(-reductionDb).toFloat()
    private val det = EnvelopeFollower(2.0, 30.0, sampleRate)
    private val smooth = smoothing(15.0, sampleRate)
    private val zcrWindow = sampleRate / 100
    private var crossings = 0
    private var count = 0
    private var zcr = 0f
    private var last = 0f
    private var gain = 1f

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            var mix = 0f
            var peak = 0f
            for (ch in buf) { mix += ch[i]; peak = max(peak, abs(ch[i])) }
            if ((mix >= 0) != (last >= 0)) crossings++
            last = mix
            if (++count >= zcrWindow) { zcr = crossings.toFloat() / count; crossings = 0; count = 0 }
            val env = det.tick(peak)
            val target = if (env < threshold && env > threshold * 0.03f && zcr > 0.1f) low else 1f
            gain = smooth * gain + (1 - smooth) * target
            for (ch in buf) ch[i] *= gain
        }
    }

    override fun reset() { det.reset(); gain = 1f; crossings = 0; count = 0 }
}

/**
 * Vocal reduction / isolation for stereo music where the voice sits in the centre (Audacity's classic
 * method, no AI). Reduce: the centre within [lowHz]–[highHz] is removed. Isolate: only that centre band stays.
 * Mono audio passes unchanged.
 */
class VocalCenter(sampleRate: Int, private val isolate: Boolean, lowHz: Double, highHz: Double) : Processor {
    private val band = BqCascade(listOf(Bq.highPass(sampleRate, lowHz), Bq.lowPass(sampleRate, highHz)))
    private val one = FloatArray(1)

    override fun process(buf: Array<FloatArray>, frames: Int) {
        if (buf.size < 2) return
        val l = buf[0]; val r = buf[1]
        for (i in 0 until frames) {
            one[0] = (l[i] + r[i]) * 0.5f
            band.process(one, 1)
            val centre = one[0]
            if (isolate) { l[i] = centre; r[i] = centre } else { l[i] -= centre; r[i] -= centre }
        }
    }

    override fun reset() = band.reset()
}
