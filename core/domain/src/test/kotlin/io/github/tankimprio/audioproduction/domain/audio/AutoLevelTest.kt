package io.github.tankimprio.audioproduction.domain.audio

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AutoLevelTest {
    private val sr = StudioAudio.SAMPLE_RATE

    private fun sine(seconds: Double, amplitude: Float, hz: Double = 997.0): FloatArray =
        FloatArray((seconds * sr).toInt()) { (amplitude * sin(2 * PI * hz * it / sr)).toFloat() }

    private fun measure(x: FloatArray) = AutoLevel.measure(ArraySource(x), sr)

    @Test
    fun fullScaleSineIsAboutMinus3Lufs() {
        // BS.1770 reference: a 997 Hz sine at 0 dBFS measures −3.01 LUFS.
        assertEquals(-3.01, measure(sine(3.0, 1f)).loudnessLufs, 0.1)
    }

    @Test
    fun quietTakeIsRaisedToTheDialogueTarget() {
        val m = measure(sine(4.0, 0.01f)) // about −43 LUFS
        val gain = AutoLevel.gainDb(m)
        assertEquals(AutoLevel.TARGET_LUFS, m.loudnessLufs + gain, 0.1)
    }

    @Test
    fun peaksLimitTheGainSoNothingDistorts() {
        val x = sine(4.0, 0.01f)
        x[sr] = 0.5f // one strong click at −6 dBFS
        val m = measure(x)
        val gain = AutoLevel.gainDb(m)
        assertEquals(AutoLevel.CEILING_DB, m.peakDb + gain, 0.01)
    }

    @Test
    fun loudTakeIsLoweredAtMostByTheCutLimit() {
        val gain = AutoLevel.gainDb(measure(sine(3.0, 0.9f)))
        assertEquals(-AutoLevel.MAX_CUT_DB, gain, 0.01)
    }

    @Test
    fun silenceAndVeryShortTakesAreLeftAlone() {
        assertEquals(0.0, AutoLevel.gainDb(measure(FloatArray(sr * 2))), 0.0)
        assertEquals(0.0, AutoLevel.gainDb(measure(FloatArray(0))), 0.0)
    }

    @Test
    fun boostNeverPassesTheMaximum() {
        val gain = AutoLevel.gainDb(AutoLevel.Measurement(loudnessLufs = -65.0, peakDb = -60.0))
        assertEquals(AutoLevel.MAX_BOOST_DB, gain, 0.0)
    }
}
