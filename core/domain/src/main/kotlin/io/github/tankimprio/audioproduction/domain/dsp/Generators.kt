package io.github.tankimprio.audioproduction.domain.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/** Audacity-style generators. Every function returns mono samples at [sampleRate]. */
object Generators {
    enum class Wave { SINE, SQUARE, SAWTOOTH, TRIANGLE }
    enum class Noise { WHITE, PINK, BROWN }

    private fun frames(sampleRate: Int, seconds: Double) = (seconds * sampleRate).toInt().coerceIn(0, sampleRate * 600)

    private fun wave(w: Wave, phase: Double): Double {
        val p = phase - kotlin.math.floor(phase)
        return when (w) {
            Wave.SINE -> sin(2 * PI * p)
            Wave.SQUARE -> if (p < 0.5) 1.0 else -1.0
            Wave.SAWTOOTH -> 2 * p - 1
            Wave.TRIANGLE -> 1 - 4 * abs(p - 0.5)
        }
    }

    fun tone(sampleRate: Int, seconds: Double, wave: Wave, freq: Double, amplitude: Double): FloatArray {
        val n = frames(sampleRate, seconds)
        return FloatArray(n) { (wave(wave, freq * it / sampleRate) * amplitude).toFloat() }.also { edgeFade(it, sampleRate) }
    }

    /** A sweep from [f0] to [f1] (logarithmic or linear) with an amplitude glide. */
    fun chirp(sampleRate: Int, seconds: Double, wave: Wave, f0: Double, f1: Double, a0: Double, a1: Double, logarithmic: Boolean): FloatArray {
        val n = frames(sampleRate, seconds)
        var phase = 0.0
        return FloatArray(n) { i ->
            val t = if (n <= 1) 0.0 else i.toDouble() / (n - 1)
            val f = if (logarithmic && f0 > 0 && f1 > 0) f0 * (f1 / f0).pow(t) else f0 + (f1 - f0) * t
            val v = wave(wave, phase) * (a0 + (a1 - a0) * t)
            phase += f / sampleRate
            v.toFloat()
        }.also { edgeFade(it, sampleRate) }
    }

    fun noise(sampleRate: Int, seconds: Double, type: Noise, amplitude: Double, seed: Long = 1): FloatArray {
        val n = frames(sampleRate, seconds)
        val rnd = java.util.Random(seed)
        var b0 = 0.0; var b1 = 0.0; var b2 = 0.0; var b3 = 0.0; var b4 = 0.0; var b5 = 0.0; var b6 = 0.0
        var brown = 0.0
        return FloatArray(n) {
            val white = rnd.nextDouble() * 2 - 1
            val v = when (type) {
                Noise.WHITE -> white
                Noise.PINK -> {
                    // Paul Kellet's refined pink filter.
                    b0 = 0.99886 * b0 + white * 0.0555179; b1 = 0.99332 * b1 + white * 0.0750759
                    b2 = 0.96900 * b2 + white * 0.1538520; b3 = 0.86650 * b3 + white * 0.3104856
                    b4 = 0.55000 * b4 + white * 0.5329522; b5 = -0.7616 * b5 - white * 0.0168980
                    val p = b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362
                    b6 = white * 0.115926
                    p * 0.11
                }
                Noise.BROWN -> { brown = (brown + white * 0.02) / 1.02; brown * 3.5 }
            }
            (v * amplitude).toFloat().coerceIn(-1f, 1f)
        }.also { edgeFade(it, sampleRate) }
    }

    fun silence(sampleRate: Int, seconds: Double): FloatArray = FloatArray(frames(sampleRate, seconds))

    private val DTMF = mapOf(
        '1' to (697 to 1209), '2' to (697 to 1336), '3' to (697 to 1477), 'A' to (697 to 1633),
        '4' to (770 to 1209), '5' to (770 to 1336), '6' to (770 to 1477), 'B' to (770 to 1633),
        '7' to (852 to 1209), '8' to (852 to 1336), '9' to (852 to 1477), 'C' to (852 to 1633),
        '*' to (941 to 1209), '0' to (941 to 1336), '#' to (941 to 1477), 'D' to (941 to 1633),
    )

    /** Telephone key tones for [digits] (0–9, *, #, A–D); other characters are skipped. */
    fun dtmf(sampleRate: Int, digits: String, toneSeconds: Double, gapSeconds: Double, amplitude: Double): FloatArray {
        val keys = digits.uppercase().filter { it in DTMF }
        val tone = frames(sampleRate, toneSeconds)
        val gap = frames(sampleRate, gapSeconds)
        val out = FloatArray(keys.length * tone + (keys.length - 1).coerceAtLeast(0) * gap)
        keys.forEachIndexed { k, ch ->
            val (lo, hi) = DTMF.getValue(ch)
            val at = k * (tone + gap)
            for (i in 0 until tone) {
                val t = i.toDouble() / sampleRate
                val env = minOf(1.0, i / (sampleRate * 0.003), (tone - i) / (sampleRate * 0.003))
                out[at + i] = ((sin(2 * PI * lo * t) + sin(2 * PI * hi * t)) * 0.5 * amplitude * env).toFloat()
            }
        }
        return out
    }

    /** Plucked string (Karplus–Strong) at [freq], fading over [seconds]. */
    fun pluck(sampleRate: Int, freq: Double, seconds: Double, amplitude: Double): FloatArray {
        val n = frames(sampleRate, seconds)
        val period = (sampleRate / freq.coerceIn(20.0, 5000.0)).toInt().coerceAtLeast(2)
        val rnd = java.util.Random(3)
        val ring = FloatArray(period) { (rnd.nextFloat() * 2 - 1) }
        val decay = exp(ln(0.001) / n).toFloat()
        var env = 1f
        val out = FloatArray(n)
        for (i in 0 until n) {
            val a = ring[i % period]
            val b = ring[(i + 1) % period]
            ring[i % period] = 0.5f * (a + b) * 0.998f
            out[i] = a * env * amplitude.toFloat()
            env *= decay
        }
        edgeFade(out, sampleRate)
        return out
    }

    /** Risset-style drum: an inharmonic tone plus a band of noise, decaying exponentially. */
    fun drum(sampleRate: Int, freq: Double, seconds: Double, noiseMix: Double, amplitude: Double): FloatArray {
        val n = frames(sampleRate, seconds)
        val rnd = java.util.Random(5)
        val bp = Bq.bandPass(sampleRate, freq * 2, 1.0)
        val partials = doubleArrayOf(1.0, 1.6, 2.2, 2.3)
        return FloatArray(n) { i ->
            val t = i.toDouble() / sampleRate
            val env = exp(-t * 6 / seconds.coerceAtLeast(0.05))
            var tone = 0.0
            for (p in partials) tone += sin(2 * PI * freq * p * t) / p
            val noise = bp.tick((rnd.nextFloat() * 2 - 1)).toDouble()
            ((tone * 0.4 * (1 - noiseMix) + noise * 2 * noiseMix) * env * amplitude).toFloat().coerceIn(-1f, 1f)
        }
    }

    /** Rhythm track: a click every beat at [bpm], accented on the first beat of each bar. */
    fun rhythm(sampleRate: Int, bpm: Double, beatsPerBar: Int, bars: Int, amplitude: Double): FloatArray {
        val beat = (60.0 / bpm.coerceIn(20.0, 400.0) * sampleRate).toInt()
        val total = beat * beatsPerBar.coerceIn(1, 16) * bars.coerceIn(1, 1000)
        val out = FloatArray(total.coerceAtMost(sampleRate * 600))
        val click = (sampleRate * 0.03).toInt()
        var b = 0
        var at = 0
        while (at < out.size) {
            val accent = b % beatsPerBar == 0
            val f = if (accent) 1600.0 else 1000.0
            for (i in 0 until click) {
                if (at + i >= out.size) break
                val env = exp(-i.toDouble() / (click / 6.0))
                out[at + i] = (sin(2 * PI * f * i / sampleRate) * env * amplitude * if (accent) 1.0 else 0.7).toFloat()
            }
            b++; at += beat
        }
        return out
    }

    /**
     * Room tone fill: repeats a short piece of the room's own background sound for [length] samples,
     * cross-fading each repeat from a slightly different point so no loop is heard.
     */
    fun roomTone(sample: FloatArray, length: Int, sampleRate: Int): FloatArray {
        val out = FloatArray(length)
        if (sample.isEmpty()) return out
        val fade = minOf(sampleRate / 20, sample.size / 4).coerceAtLeast(1)
        val piece = sample.size
        val rnd = java.util.Random(11)
        var at = 0
        while (at < length) {
            val start = if (piece > fade * 3) rnd.nextInt(piece - fade * 2) else 0
            val len = minOf(piece - start, length - at + fade)
            for (i in 0 until len) {
                val idx = at + i - (if (at == 0) 0 else fade)
                if (idx < 0 || idx >= length) continue
                val inGain = if (at > 0 && i < fade) i.toFloat() / fade else 1f
                val outGain = if (i >= len - fade) (len - i).toFloat() / fade else 1f
                out[idx] += sample[start + i] * inGain * outGain
            }
            at += len - fade
            if (len <= fade) break
        }
        return out
    }

    /** 3 ms fades at both ends so generated audio never clicks. */
    private fun edgeFade(x: FloatArray, sampleRate: Int) {
        val f = minOf(x.size / 2, sampleRate * 3 / 1000)
        for (i in 0 until f) { val g = i.toFloat() / f; x[i] *= g; x[x.size - 1 - i] *= g }
    }
}
