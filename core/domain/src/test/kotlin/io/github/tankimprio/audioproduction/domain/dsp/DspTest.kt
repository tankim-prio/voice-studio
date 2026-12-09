package io.github.tankimprio.audioproduction.domain.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

private const val SR = 48_000

private fun sine(freq: Double, seconds: Double, amp: Double = 0.5) =
    FloatArray((SR * seconds).toInt()) { (sin(2 * PI * freq * it / SR) * amp).toFloat() }

private fun rms(x: FloatArray, from: Int = 0, to: Int = x.size): Double {
    var s = 0.0
    for (i in from until to) s += x[i].toDouble() * x[i]
    return sqrt(s / (to - from))
}

/** Frequency from zero crossings (rising) in the middle part of [x]. */
private fun zeroCrossingHz(x: FloatArray): Double {
    val from = x.size / 4; val to = x.size * 3 / 4
    var count = 0; var first = -1; var last = -1
    for (i in from + 1 until to) if (x[i - 1] < 0 && x[i] >= 0) { if (first < 0) first = i; last = i; count++ }
    return if (count < 2) 0.0 else (count - 1).toDouble() * SR / (last - first)
}

private fun processAll(p: Processor, x: FloatArray): FloatArray {
    val out = ProcessedPull(ArrayPull(arrayOf(x.copyOf())), p).readAll()
    return out[0]
}

class FftTest {
    @Test
    fun `forward then inverse gives the input back and a sine peaks in its bin`() {
        val n = 1024
        val fft = Fft(n)
        val re = DoubleArray(n) { sin(2 * PI * 32 * it / n) }
        val im = DoubleArray(n)
        val orig = re.copyOf()
        fft.forward(re, im)
        val peak = (0..n / 2).maxBy { mag(re, im, it) }
        assertEquals(32, peak)
        fft.inverse(re, im)
        for (i in 0 until n) assertEquals(orig[i], re[i], 1e-9)
    }

    @Test
    fun `stft with no change passes audio through after its latency`() {
        val x = sine(440.0, 0.5)
        val st = StftChannel(2048) { _, _, _ -> }
        val y = x.copyOf(x.size + 2048)
        st.process(y, y.size)
        for (i in 4096 until x.size) assertEquals(x[i], y[i + 2048], 1e-4f)
    }
}

class FilterTest {
    @Test
    fun `low-pass is about -3 dB at its corner and EQ bands reach their gain`() {
        assertEquals(-3.0, Bq.lowPass(SR, 1000.0).magnitudeDb(1000.0, SR), 0.1)
        val eq = EffectSpec("e", EffectType.GRAPHIC_EQ).with(bandKey(1000.0), 6.0)
        assertEquals(6.0, EffectFactory.responseDb(eq, SR, 1000.0)!!, 0.6)
        val hp = EffectSpec("h", EffectType.HIGH_PASS).with("frequency", 100.0).with("slope", 3.0)
        assertTrue(EffectFactory.responseDb(hp, SR, 25.0)!! < -40)
    }

    @Test
    fun `hum removal removes 50 Hz but keeps speech band`() {
        val hum = sine(50.0, 2.0, 0.3)
        val voice = sine(1000.0, 2.0, 0.3)
        val p = EffectFactory.create(EffectSpec("h", EffectType.HUM_REMOVAL), SR, 1)!!
        val outHum = processAll(p, hum)
        val p2 = EffectFactory.create(EffectSpec("h", EffectType.HUM_REMOVAL), SR, 1)!!
        val outVoice = processAll(p2, voice)
        assertTrue(rms(outHum, SR, 2 * SR) < rms(hum) * 0.1)
        assertEquals(rms(voice), rms(outVoice, SR, 2 * SR), rms(voice) * 0.05)
    }
}

class DynamicsTest {
    @Test
    fun `limiter keeps every sample under the ceiling and the output aligned`() {
        val x = sine(200.0, 1.0, 1.5)
        val lim = Limiter(1, SR, -1.0, 50.0)
        val y = processAll(lim, x)
        assertEquals(x.size, y.size)
        val ceiling = Db.toGain(-1.0)
        assertTrue(y.all { abs(it) <= ceiling + 1e-6 })
    }

    @Test
    fun `compressor turns loud audio down`() {
        val x = sine(300.0, 1.0, 0.9)
        val y = processAll(Compressor(SR, -20.0, 4.0, 1.0, 100.0, 0.0, 0.0), x)
        assertTrue(rms(y, SR / 2, SR) < rms(x) * 0.5)
    }

    @Test
    fun `loudness of a full-scale 1 kHz sine is -3 LUFS`() {
        val x = sine(1000.0, 5.0, 1.0)
        val m = LoudnessMeter(SR, 1)
        m.add(arrayOf(x), x.size)
        val r = m.result()
        assertEquals(-3.01, r.integratedLufs, 0.15)
        assertEquals(0.0, r.truePeakDb, 0.2)
    }
}

class CleanTest {
    @Test
    fun `noise reduction lowers steady noise a lot`() {
        val noise = Generators.noise(SR, 3.0, Generators.Noise.WHITE, 0.05)
        val nr = NoiseReduction(1, 18.0, 6.0, 2, null)
        val y = processAll(nr, noise)
        assertTrue(rms(y, SR * 2, SR * 3) < rms(noise, SR * 2, SR * 3) * 0.3)
        // Speech-like bursts (0.3 s on, 0.3 s off) in the same noise keep their level.
        val tone = sine(1000.0, 3.0, 0.3).mapIndexed { i, v -> if ((i / (SR * 3 / 10)) % 2 == 0) v else 0f }.toFloatArray()
        val mixed = FloatArray(tone.size) { tone[it] + noise[it] }
        val kept = processAll(NoiseReduction(1, 18.0, 6.0, 2, null), mixed)
        val on = (SR * 2.45).toInt() until (SR * 2.65).toInt() // a burst well inside the last second
        assertEquals(rms(tone, on.first, on.last), rms(kept, on.first, on.last), rms(tone, on.first, on.last) * 0.12)
    }

    @Test
    fun `clip fix rebuilds a flattened wave above the clip level`() {
        val x = sine(200.0, 0.5, 1.4).map { it.coerceIn(-1f, 1f) }.toFloatArray()
        val y = processAll(ClipFix(1, 99.0, 0.0), x)
        assertTrue(y.maxOf { abs(it) } > 1.1f)
    }

    @Test
    fun `click removal smooths a single spike`() {
        val x = sine(300.0, 0.5, 0.2)
        x[12_000] += 0.8f
        val y = processAll(ClickRemoval(1, SR, 60.0, 3.0), x)
        assertTrue(abs(y[12_000] - x[12_000]) > 0.5f)
        assertEquals(x[12_000] - 0.8f, y[12_000], 0.1f)
    }

    @Test
    fun `noise profile has one value per frequency bin`() {
        val p = NoiseReduction.captureProfile(Generators.noise(SR, 1.0, Generators.Noise.PINK, 0.1))
        assertEquals(NoiseReduction.SIZE / 2 + 1, p.size)
        assertTrue(p.all { it >= 0f })
    }
}

class TimePitchTest {
    @Test
    fun `speed 2x halves the length and doubles the pitch`() {
        val x = sine(300.0, 2.0)
        val y = SpeedPull(ArrayPull(arrayOf(x)), SR, 2.0, 2.0, x.size.toLong()).readAll()[0]
        assertEquals(x.size / 2.0, y.size.toDouble(), 3.0)
        assertEquals(600.0, zeroCrossingHz(y), 6.0)
    }

    @Test
    fun `speed curve length matches the formula`() {
        val x = sine(300.0, 2.0)
        val y = SpeedPull(ArrayPull(arrayOf(x)), SR, 1.0, 2.0, x.size.toLong()).readAll()[0]
        assertEquals(SpeedPull.outputLength(x.size.toLong(), 1.0, 2.0).toDouble(), y.size.toDouble(), 4.0)
    }

    @Test
    fun `tempo change keeps the pitch`() {
        val x = sine(440.0, 3.0)
        val y = StretchPull(ArrayPull(arrayOf(x)), SR, 1.5).readAll()[0]
        assertEquals(x.size / 1.5, y.size.toDouble(), x.size * 0.03)
        assertEquals(440.0, zeroCrossingHz(y), 8.0)
    }

    @Test
    fun `pitch shift by an octave doubles the frequency and keeps the length`() {
        val x = sine(220.0, 2.0)
        val y = ProcessedPull(ArrayPull(arrayOf(x)), PitchShifter(1, 12.0, keepFormant = false)).readAll()[0]
        assertEquals(x.size, y.size)
        assertEquals(440.0, zeroCrossingHz(y), 10.0)
    }

    @Test
    fun `pitch detector finds 220 Hz`() {
        val d = PitchDetector(SR)
        val hz = d.detect(sine(220.0, 0.05).copyOf(1024))
        assertEquals(220.0, hz, 2.0)
    }

    @Test
    fun `paulstretch makes audio longer`() {
        val x = sine(440.0, 1.0)
        val y = PaulStretchPull(ArrayPull(arrayOf(x)), SR, 4.0).readAll()[0]
        assertTrue(y.size > x.size * 3)
    }
}

class GeneratorAnalysisTest {
    @Test
    fun `generators make the asked length and pitch`() {
        val t = Generators.tone(SR, 1.0, Generators.Wave.SINE, 500.0, 0.5)
        assertEquals(SR, t.size)
        assertEquals(500.0, zeroCrossingHz(t), 2.0)
        val d = Generators.dtmf(SR, "12x3", 0.1, 0.05, 0.5)
        assertEquals((3 * 0.1 * SR + 2 * 0.05 * SR).toInt(), d.size)
        assertTrue(Generators.pluck(SR, 220.0, 1.0, 0.8).maxOf { abs(it) } > 0.1f)
        assertTrue(Generators.rhythm(SR, 120.0, 4, 2, 0.8).size == SR * 4)
    }

    @Test
    fun `silence finder and clipping finder find regions`() {
        val x = FloatArray(SR * 3)
        sine(300.0, 1.0).copyInto(x, 0)
        sine(300.0, 1.0).copyInto(x, SR * 2)
        val f = SilenceFinder(SR, -40.0, SR / 2L)
        f.add(x, x.size)
        val s = f.silences()
        assertEquals(1, s.size)
        assertEquals(SR.toDouble(), s[0].start.toDouble(), SR * 0.02)
        assertEquals(2, f.sounds().size)
        val c = ClippingFinder()
        val clipped = sine(100.0, 0.1, 2.0).map { it.coerceIn(-1f, 1f) }.toFloatArray()
        c.add(clipped, clipped.size)
        assertTrue(c.regions.size >= 18)
    }

    @Test
    fun `match eq points toward the reference`() {
        val ref = Spectrum(); val tgt = Spectrum()
        val a = sine(1000.0, 1.0, 0.3); val b = sine(4000.0, 1.0, 0.3); val weak = sine(4000.0, 1.0, 0.05)
        ref.add(FloatArray(SR) { a[it] + b[it] }, SR)
        tgt.add(FloatArray(SR) { a[it] + weak[it] }, SR)
        val gains = Eq.match(ref.average(), tgt.average(), SR, ref.size)
        assertTrue(gains[7] > gains[5] + 6) // the 4 kHz band goes up compared with 1 kHz
    }

    @Test
    fun `voice changer and every effect build and run`() {
        for (type in EffectType.entries) {
            val spec = EffectSpec("x", type)
            val p = EffectFactory.create(spec, SR, 2) ?: continue
            val buf = arrayOf(sine(440.0, 0.1), sine(440.0, 0.1))
            p.process(buf, buf[0].size)
            assertTrue("${type.id} produced NaN", buf.all { ch -> ch.none { it.isNaN() } })
        }
    }
}
