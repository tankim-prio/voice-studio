package io.github.tankimprio.audioproduction.domain.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class RoomToneTest {
    private val sr = StudioAudio.SAMPLE_RATE

    private fun noise(n: Int, amp: Float, seed: Int): FloatArray {
        val r = Random(seed)
        return FloatArray(n) { (r.nextFloat() * 2 - 1) * amp }
    }

    private fun rms(x: FloatArray, from: Int, to: Int): Double =
        sqrt((from until to).sumOf { x[it].toDouble() * x[it] } / (to - from))

    private class ArraySource(private val data: FloatArray) : SampleSource {
        override val length: Long get() = data.size.toLong()
        override fun read(position: Long, dest: FloatArray, count: Int): Int {
            val n = minOf(count.toLong(), length - position).toInt().coerceAtLeast(0)
            System.arraycopy(data, position.toInt(), dest, 0, n)
            return n
        }
    }

    private fun cleanAll(input: FloatArray, profile: FloatArray, level: NoiseCleanLevel): FloatArray {
        val out = ArrayList<Float>(input.size)
        val ok = RoomTone.clean(ArraySource(input), profile, level, { buf, n -> for (i in 0 until n) out += buf[i] })
        assertTrue(ok)
        return out.toFloatArray()
    }

    @Test
    fun roomLevelIsTheAverageLevel() {
        // A steady sine of amplitude 0.01 has an RMS of 0.01 / sqrt(2): about −43 dBFS.
        val tone = FloatArray(sr * 4) { (0.01 * sin(2 * PI * 200 * it / sr)).toFloat() }
        assertEquals(-43.0, RoomTone.levelDb(tone, sr), 0.2)
        assertEquals(Decibels.SILENCE_DB, RoomTone.levelDb(FloatArray(0), sr), 0.0)
    }

    @Test
    fun tooShortRoomToneGivesNoProfile() {
        assertNull(RoomTone.profile(noise(sr, 0.01f, 1), sr))
        assertNotNull(RoomTone.profile(noise(sr * RoomTone.CAPTURE_SECONDS, 0.01f, 1), sr))
    }

    @Test
    fun cleanedTakeKeepsLengthAndAlignment() {
        val profile = RoomTone.profile(noise(sr * 5, 0.01f, 2), sr)!!
        // A take whose length is not a multiple of any block size.
        val take = noise(sr * 2 + 1234, 0.01f, 3)
        val click = sr + 777
        take[click] = 0.9f
        val cleaned = cleanAll(take, profile, NoiseCleanLevel.MEDIUM)
        assertEquals(take.size, cleaned.size)
        // The loudest sample stays where it was: no shift from the look-ahead.
        val peakAt = cleaned.indices.maxByOrNull { kotlin.math.abs(cleaned[it]) }!!
        assertTrue("peak moved to $peakAt", kotlin.math.abs(peakAt - click) <= 2)
    }

    @Test
    fun removesRoomNoiseAndKeepsVoice() {
        val profile = RoomTone.profile(noise(sr * RoomTone.CAPTURE_SECONDS, 0.01f, 4), sr)!!
        val take = noise(sr * 4, 0.01f, 5)
        // "Voice": a loud tone in the second half.
        for (i in sr * 2 until sr * 4) take[i] += (0.3 * sin(2 * PI * 440.0 * i / sr)).toFloat()
        val cleaned = cleanAll(take, profile, NoiseCleanLevel.MEDIUM)
        val noiseBefore = rms(take, sr / 2, sr + sr / 2)
        val noiseAfter = rms(cleaned, sr / 2, sr + sr / 2)
        val reductionDb = 20 * kotlin.math.log10(noiseBefore / noiseAfter)
        assertTrue("noise only lowered by $reductionDb dB", reductionDb > 8)
        val voiceBefore = rms(take, sr * 2 + sr / 2, sr * 3 + sr / 2)
        val voiceAfter = rms(cleaned, sr * 2 + sr / 2, sr * 3 + sr / 2)
        assertTrue("voice changed: $voiceBefore -> $voiceAfter", kotlin.math.abs(voiceAfter / voiceBefore - 1) < 0.1)
    }

    @Test
    fun strongerLevelRemovesMore() {
        val profile = RoomTone.profile(noise(sr * 5, 0.02f, 6), sr)!!
        val take = noise(sr * 3, 0.02f, 7)
        val light = cleanAll(take, profile, NoiseCleanLevel.LIGHT)
        val strong = cleanAll(take, profile, NoiseCleanLevel.STRONG)
        assertTrue(rms(strong, sr, sr * 2) < rms(light, sr, sr * 2))
    }

    @Test
    fun cancellingStops() {
        val profile = RoomTone.profile(noise(sr * 5, 0.01f, 8), sr)!!
        var calls = 0
        val ok = RoomTone.clean(ArraySource(noise(sr * 10, 0.01f, 9)), profile, NoiseCleanLevel.LIGHT, { _, _ -> calls++ }, cancelled = { calls >= 2 })
        assertTrue(!ok)
    }

    @Test
    fun roomClassification() {
        assertEquals(MicCheck.Room.QUIET, RoomTone.classify(-62.0))
        assertEquals(MicCheck.Room.SOME_NOISE, RoomTone.classify(-50.0))
        assertEquals(MicCheck.Room.NOISY, RoomTone.classify(-40.0))
        assertEquals(NoiseCleanLevel.MEDIUM, NoiseCleanLevel.fromStorageId("nonsense"))
        assertEquals(NoiseCleanLevel.OFF, NoiseCleanLevel.fromStorageId("off"))
    }
}
