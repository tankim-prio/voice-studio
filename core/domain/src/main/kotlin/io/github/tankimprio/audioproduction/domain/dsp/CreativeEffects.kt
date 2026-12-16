package io.github.tankimprio.audioproduction.domain.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Room reverb after the public-domain "Freeverb" design (8 comb + 4 all-pass filters per channel,
 * right channel slightly detuned for width). [preDelayMs] keeps the voice clear before the room starts.
 */
class Reverb(
    channels: Int,
    sampleRate: Int,
    roomSize: Double,
    damping: Double,
    private val wet: Float,
    private val dry: Float,
    width: Double,
    preDelayMs: Double,
) : Processor {
    private class Comb(size: Int, private val feedback: Float, private val damp: Float) {
        private val buf = FloatArray(size)
        private var i = 0
        private var store = 0f
        fun tick(x: Float): Float {
            val out = buf[i]
            store = out * (1 - damp) + store * damp
            buf[i] = x + store * feedback
            i = (i + 1) % buf.size
            return out
        }
        fun clear() { buf.fill(0f); store = 0f }
    }

    private class AllPass(size: Int) {
        private val buf = FloatArray(size)
        private var i = 0
        fun tick(x: Float): Float {
            val b = buf[i]
            buf[i] = x + b * 0.5f
            i = (i + 1) % buf.size
            return b - x
        }
        fun clear() = buf.fill(0f)
    }

    private val scale = sampleRate / 44_100.0
    private val feedback = (0.7 + 0.28 * clamp01(roomSize)).toFloat()
    private val dampV = (0.4 * clamp01(damping)).toFloat()
    private val combs = List(2) { side ->
        COMB_TUNING.map { Comb(((it + side * SPREAD) * scale).toInt(), feedback, dampV) }
    }
    private val allPasses = List(2) { side -> ALLPASS_TUNING.map { AllPass(((it + side * SPREAD) * scale).toInt()) } }
    private val w = clamp01(width / 2.0 + 0.5).toFloat()
    private val wet1 = wet * (w / 2 + 0.5f)
    private val wet2 = wet * ((1 - w) / 2)
    private val pre = DelayLine(max(1, (preDelayMs * sampleRate / 1000).toInt()) + 2)
    private val preSamples = max(1f, (preDelayMs * sampleRate / 1000).toFloat())
    private val mono = channels == 1

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            val input = if (mono) buf[0][i] else (buf[0][i] + buf[1][i]) * 0.5f
            pre.push(input * 0.015f * 2)
            val x = pre.read(preSamples)
            var l = 0f; var r = 0f
            for (c in combs[0]) l += c.tick(x)
            for (c in combs[1]) r += c.tick(x)
            for (a in allPasses[0]) l = a.tick(l)
            for (a in allPasses[1]) r = a.tick(r)
            val outL = l * wet1 + r * wet2
            val outR = r * wet1 + l * wet2
            if (mono) {
                buf[0][i] = buf[0][i] * dry + (outL + outR) * 0.5f
            } else {
                buf[0][i] = buf[0][i] * dry + outL
                buf[1][i] = buf[1][i] * dry + outR
            }
        }
    }

    override fun reset() {
        combs.flatten().forEach { it.clear() }
        allPasses.flatten().forEach { it.clear() }
        pre.clear()
    }

    private companion object {
        val COMB_TUNING = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        val ALLPASS_TUNING = intArrayOf(556, 441, 341, 225)
        const val SPREAD = 23
    }
}

/** Echo (Audacity style): each repeat is [decay] times the previous one. */
class Echo(channels: Int, sampleRate: Int, delayMs: Double, private val decay: Float) : Processor {
    private val d = max(1, (delayMs * sampleRate / 1000).toInt())
    private val lines = List(channels) { FloatArray(d) }
    private var pos = 0

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            for (c in buf.indices) {
                val line = lines[c]
                val y = buf[c][i] + line[pos] * decay
                line[pos] = y
                buf[c][i] = y
            }
            pos = (pos + 1) % d
        }
    }

    override fun reset() { lines.forEach { it.fill(0f) }; pos = 0 }
}

/** Delay with feedback and wet/dry mix; ping-pong bounces the repeats between left and right. */
class StereoDelay(channels: Int, sampleRate: Int, delayMs: Double, private val feedback: Float, private val mix: Float, private val pingPong: Boolean) : Processor {
    private val d = max(1, (delayMs * sampleRate / 1000).toInt())
    private val lines = List(max(2, channels)) { FloatArray(d) }
    private var pos = 0

    override fun process(buf: Array<FloatArray>, frames: Int) {
        val stereo = buf.size == 2
        for (i in 0 until frames) {
            if (stereo && pingPong) {
                val dl = lines[0][pos]; val dr = lines[1][pos]
                val inL = buf[0][i]; val inR = buf[1][i]
                lines[0][pos] = (inL + inR) * 0.5f + dr * feedback
                lines[1][pos] = dl * feedback
                buf[0][i] = inL * (1 - mix) + dl * mix
                buf[1][i] = inR * (1 - mix) + dr * mix
            } else {
                for (c in buf.indices) {
                    val delayed = lines[c][pos]
                    lines[c][pos] = buf[c][i] + delayed * feedback
                    buf[c][i] = buf[c][i] * (1 - mix) + delayed * mix
                }
            }
            pos = (pos + 1) % d
        }
    }

    override fun reset() { lines.forEach { it.fill(0f) }; pos = 0 }
}

/** Soft distortion (overdrive): drive, then a smooth tanh curve, then a tone filter. */
class Distortion(channels: Int, sampleRate: Int, driveDb: Double, toneHz: Double, private val mix: Float) : Processor {
    private val drive = Db.toGain(driveDb).toFloat()
    private val comp = (1.0 / tanh(drive.toDouble())).toFloat().coerceAtMost(1f)
    private val tone = List(channels) { Bq.lowPass(sampleRate, toneHz) }

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (c in buf.indices) for (i in 0 until frames) {
            val x = buf[c][i]
            val y = tone[c].tick(tanh(x * drive) * comp)
            buf[c][i] = x * (1 - mix) + y * mix
        }
    }

    override fun reset() = tone.forEach { it.reset() }
}

/** Sine LFO helper. */
class Lfo(private val rateHz: Double, private val sampleRate: Int, phase: Double = 0.0) {
    private var p = phase
    fun next(): Double {
        val v = sin(2 * PI * p)
        p += rateHz / sampleRate
        if (p >= 1) p -= 1
        return v
    }
    fun reset(phase: Double = 0.0) { p = phase }
}

/** Phaser: a chain of moving all-pass filters mixed with the dry sound. */
class Phaser(channels: Int, private val sampleRate: Int, rate: Double, private val depth: Double, private val feedback: Float, stages: Int, private val mix: Float) : Processor {
    private val n = stages.coerceIn(2, 12)
    private val state = List(channels) { FloatArray(n) }
    private val last = FloatArray(channels)
    private val lfos = List(channels) { Lfo(rate, sampleRate, it * 0.25) }

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (c in buf.indices) {
            val st = state[c]
            for (i in 0 until frames) {
                val m = (lfos[c].next() + 1) / 2 * depth
                val f = 200.0 * 2.0.pow(m * 4) // 200 Hz … 3.2 kHz
                val t = kotlin.math.tan(PI * f / sampleRate)
                val a = ((t - 1) / (t + 1)).toFloat()
                var x = buf[c][i] + last[c] * feedback
                for (k in 0 until n) {
                    val y = a * x + st[k]
                    st[k] = x - a * y
                    x = y
                }
                last[c] = x
                buf[c][i] = buf[c][i] * (1 - mix) + x * mix
            }
        }
    }

    override fun reset() { state.forEach { it.fill(0f) }; last.fill(0f); lfos.forEach { it.reset() } }
}

/** Wah-wah: a resonant band-pass that sweeps up and down. */
class WahWah(channels: Int, private val sampleRate: Int, rate: Double, private val depth: Double, private val resonance: Double, private val baseHz: Double) : Processor {
    private val low = FloatArray(channels)
    private val band = FloatArray(channels)
    private val lfo = Lfo(rate, sampleRate)

    override fun process(buf: Array<FloatArray>, frames: Int) {
        val q = (1.0 / resonance.coerceIn(0.5, 20.0)).toFloat()
        for (i in 0 until frames) {
            val m = (lfo.next() + 1) / 2 * depth
            val f = (baseHz * 2.0.pow(m * 3)).coerceAtMost(sampleRate * 0.2)
            val k = (2 * sin(PI * f / sampleRate)).toFloat()
            for (c in buf.indices) {
                val x = buf[c][i]
                // Chamberlin state-variable filter.
                low[c] += k * band[c]
                val high = x - low[c] - q * band[c]
                band[c] += k * high
                buf[c][i] = band[c] * 1.5f
            }
        }
    }

    override fun reset() { low.fill(0f); band.fill(0f); lfo.reset() }
}

/** Tremolo: the volume goes up and down. */
class Tremolo(sampleRate: Int, rate: Double, private val depth: Float) : Processor {
    private val lfo = Lfo(rate, sampleRate)

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            val g = 1 - depth * (0.5f - 0.5f * lfo.next().toFloat())
            for (ch in buf) ch[i] *= g
        }
    }

    override fun reset() = lfo.reset()
}

/** Chorus (two moving voices) and flanger (one short moving delay with feedback). */
class Modulation(
    channels: Int,
    private val sampleRate: Int,
    rate: Double,
    private val depthMs: Double,
    private val baseMs: Double,
    private val feedback: Float,
    private val mix: Float,
    private val voices: Int,
) : Processor {
    private val lines = List(channels) { DelayLine(((baseMs + depthMs) * 2 * sampleRate / 1000).toInt() + 8) }
    private val lfos = List(channels) { c -> List(voices) { v -> Lfo(rate * (1 + v * 0.13), sampleRate, v / voices.toDouble() + c * 0.25) } }
    private val fb = FloatArray(channels)

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (c in buf.indices) {
            val line = lines[c]
            for (i in 0 until frames) {
                val x = buf[c][i]
                line.push(x + fb[c] * feedback)
                var wetSum = 0f
                for (lfo in lfos[c]) {
                    val ms = baseMs + depthMs * (lfo.next() + 1) / 2
                    wetSum += line.read((ms * sampleRate / 1000).toFloat())
                }
                val w = wetSum / voices
                fb[c] = w
                buf[c][i] = x * (1 - mix) + w * mix
            }
        }
    }

    override fun reset() { lines.forEach { it.clear() }; fb.fill(0f) }
}

/** Ring modulator (metallic, robot-like): multiplies the sound with a sine wave. */
class RingMod(private val sampleRate: Int, freq: Double, private val mix: Float) : Processor {
    private val lfo = Lfo(freq, sampleRate)

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            val m = lfo.next().toFloat()
            for (ch in buf) ch[i] = ch[i] * (1 - mix) + ch[i] * m * mix
        }
    }

    override fun reset() = lfo.reset()
}

/**
 * Vocoder with a built-in carrier (a buzzy saw wave at [carrierHz]): the voice's band levels shape the
 * carrier, giving the classic robot voice. No second track is needed.
 */
class Vocoder(private val sampleRate: Int, private val carrierHz: Double, bands: Int, private val mix: Float) : Processor {
    private val count = bands.coerceIn(4, 40)
    private val freqs = DoubleArray(count) { 120.0 * (7000.0 / 120.0).pow(it / (count - 1.0)) }
    private val q = 1.0 / (2.0.pow(ln(7000.0 / 120.0) / ln(2.0) / count) - 1) * 1.5
    private val modFilters = freqs.map { Bq.bandPass(sampleRate, it, q) }
    private val carFilters = freqs.map { Bq.bandPass(sampleRate, it, q) }
    private val envs = freqs.map { EnvelopeFollower(5.0, 30.0, sampleRate) }
    private var phase = 0.0
    private var noise = 12345

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            var input = 0f
            for (ch in buf) input += ch[i]
            input /= buf.size
            phase += carrierHz / sampleRate
            if (phase >= 1) phase -= 1
            noise = noise * 1103515245 + 12345
            val carrier = (2 * phase - 1).toFloat() * 0.8f + ((noise ushr 16) and 0x7FFF) / 32768f * 0.1f
            var out = 0f
            for (b in 0 until count) {
                val e = envs[b].tick(modFilters[b].tick(input))
                out += carFilters[b].tick(carrier) * e
            }
            out *= 6f
            for (ch in buf) ch[i] = ch[i] * (1 - mix) + out * mix
        }
    }

    override fun reset() {
        (modFilters + carFilters).forEach { it.reset() }
        envs.forEach { it.reset() }
        phase = 0.0
    }
}

/** Stereo width: 0 % = mono, 100 % = unchanged, 200 % = extra wide. Mono audio is unchanged. */
class StereoWidener(private val width: Float) : Processor {
    override fun process(buf: Array<FloatArray>, frames: Int) {
        if (buf.size < 2) return
        for (i in 0 until frames) {
            val m = (buf[0][i] + buf[1][i]) * 0.5f
            val s = (buf[0][i] - buf[1][i]) * 0.5f * width
            buf[0][i] = m + s
            buf[1][i] = m - s
        }
    }
}

/**
 * A pitch shifter for continuously changing amounts (used by pitch correction): two read heads move
 * through a short delay at the new speed and cross-fade, so it works live without look-ahead.
 */
class GrainShifter(private val sampleRate: Int, windowMs: Double = 40.0) {
    private val window = (windowMs * sampleRate / 1000).toFloat()
    private val line = DelayLine((window * 2).toInt() + 8)
    private var phase = 0f

    fun tick(x: Float, ratio: Float): Float {
        line.push(x)
        phase += (1 - ratio) / window
        while (phase >= 1) phase -= 1
        while (phase < 0) phase += 1
        val p2 = (phase + 0.5f) % 1f
        val g1 = 1 - abs(2 * phase - 1)
        val g2 = 1 - abs(2 * p2 - 1)
        return line.read(1 + phase * window) * g1 + line.read(1 + p2 * window) * g2
    }

    fun reset() { line.clear(); phase = 0f }
}

/**
 * Pitch correction ("auto-tune" style, no AI): finds the sung or spoken pitch and pulls it to the nearest
 * note of the chosen key and scale. [strength] 0…1, [speedMs] how fast it pulls (0 = hard, robotic).
 */
class PitchCorrector(channels: Int, private val sampleRate: Int, key: Int, scale: Int, private val strength: Double, speedMs: Double) : Processor {
    private val allowed: Set<Int> = when (scale) {
        1 -> setOf(0, 2, 4, 5, 7, 9, 11).map { (it + key) % 12 }.toSet()
        2 -> setOf(0, 2, 3, 5, 7, 8, 10).map { (it + key) % 12 }.toSet()
        else -> (0 until 12).toSet()
    }
    private val shifters = List(channels) { GrainShifter(sampleRate) }
    private val detector = PitchDetector(sampleRate)
    private val smooth = smoothing(speedMs, sampleRate)
    private var ratio = 1f
    private var target = 1f

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (i in 0 until frames) {
            var mono = 0f
            for (ch in buf) mono += ch[i]
            detector.push(mono / buf.size)?.let { hz -> target = if (hz > 0) correctionRatio(hz) else 1f }
            ratio = smooth * ratio + (1 - smooth) * target
            for (c in buf.indices) buf[c][i] = shifters[c].tick(buf[c][i], ratio)
        }
    }

    private fun correctionRatio(hz: Double): Float {
        val midi = 69 + 12 * ln(hz / 440.0) / ln(2.0)
        var best = midi
        var bestDist = Double.MAX_VALUE
        val base = kotlin.math.floor(midi).toInt()
        for (n in base - 2..base + 2) {
            if (((n % 12) + 12) % 12 in allowed) {
                val d = abs(n - midi)
                if (d < bestDist) { bestDist = d; best = n.toDouble() }
            }
        }
        val semis = (best - midi) * strength
        return 2.0.pow(semis / 12).toFloat()
    }

    override fun reset() { shifters.forEach { it.reset() }; ratio = 1f; target = 1f }
}

/**
 * Streaming pitch detector (YIN difference function on 1024-sample windows every 256 samples).
 * Returns a frequency in Hz when a new estimate is ready, 0 when unvoiced, null when no new estimate.
 */
class PitchDetector(private val sampleRate: Int, private val size: Int = 1024) {
    private val ring = FloatArray(size)
    private var pos = 0
    private var count = 0
    private val frame = FloatArray(size)
    private val diff = FloatArray(size / 2)

    fun push(x: Float): Double? {
        ring[pos] = x
        pos = (pos + 1) % size
        if (++count < size / 4) return null
        count = 0
        for (k in 0 until size) frame[k] = ring[(pos + k) % size]
        return detect(frame)
    }

    fun detect(f: FloatArray): Double {
        val half = f.size / 2
        var energy = 0f
        for (v in f) energy += v * v
        if (energy / f.size < 1e-6f) return 0.0
        diff[0] = 1f
        var running = 0f
        for (tau in 1 until half) {
            var sum = 0f
            for (j in 0 until half) { val d = f[j] - f[j + tau]; sum += d * d }
            running += sum
            diff[tau] = if (running == 0f) 1f else sum * tau / running
        }
        val minTau = sampleRate / 1000 // up to 1 kHz
        val maxTau = minOf(half - 1, sampleRate / 60) // down to 60 Hz
        for (tau in max(2, minTau) until maxTau) {
            if (diff[tau] < 0.15f && diff[tau] <= diff[tau + 1]) {
                // Parabolic interpolation for a sub-sample estimate.
                val a = diff[tau - 1]; val b = diff[tau]; val c = diff[tau + 1]
                val denom = a - 2 * b + c
                val shift = if (abs(denom) > 1e-9f) 0.5f * (a - c) / denom else 0f
                return sampleRate / (tau + shift).toDouble()
            }
        }
        return 0.0
    }
}

internal fun expDecay(x: Double) = exp(-x)
