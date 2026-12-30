package io.github.tankimprio.audioproduction.domain.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipTrimTest {
    private val sr = StudioAudio.SAMPLE_RATE.toLong()

    @Test
    fun tenSecondTakeTrimmedToEight() {
        val trim = ClipTrim.coerce(start = sr, end = sr, length = 10 * sr)
        assertEquals(8 * sr, trim.keptLength(10 * sr))
        assertTrue(trim.isSet)
    }

    @Test
    fun negativeValuesBecomeZero() {
        assertEquals(ClipTrim(0, 0), ClipTrim.coerce(-5, -9, 10 * sr))
        assertFalse(ClipTrim.coerce(-5, -9, 10 * sr).isSet)
    }

    @Test
    fun atLeastATenthOfASecondAlwaysRemains() {
        val trim = ClipTrim.coerce(start = 9 * sr, end = 9 * sr, length = 10 * sr)
        assertEquals(ClipTrim.MIN_KEPT, trim.keptLength(10 * sr))
        assertEquals(9 * sr, trim.start)
    }

    @Test
    fun aTakeShorterThanTheMinimumIsNotTrimmed() {
        assertEquals(ClipTrim(0, 0), ClipTrim.coerce(100, 100, ClipTrim.MIN_KEPT / 2))
    }

    @Test
    fun storageTextRoundTrips() {
        val trim = ClipTrim(4_800, 96_000)
        assertEquals(trim, ClipTrim.parse(trim.format()))
        assertNull(ClipTrim.parse("abc"))
        assertNull(ClipTrim.parse("1,-2"))
        assertNull(ClipTrim.parse(null))
    }
}
