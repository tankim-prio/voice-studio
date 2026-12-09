package io.github.tankimprio.audioproduction.domain.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A character's voice settings (blueprint Part 06). They are parameters only: the original take is never
 * changed, and preview, timeline playback and export all use the same processing (CLAUDE.md §4).
 * This version shapes tone (bass / mid / treble) and loudness. Pitch, formant and speed need the audio
 * engine and come in a later update.
 */
data class VoiceProfile(
    val preset: VoicePreset = VoicePreset.NATURAL,
    val gainDb: Double = 0.0,
    val bassDb: Double = 0.0,
    val midDb: Double = 0.0,
    val trebleDb: Double = 0.0,
) {
    val isNeutral: Boolean get() = gainDb == 0.0 && bassDb == 0.0 && midDb == 0.0 && trebleDb == 0.0

    fun clamped(): VoiceProfile = copy(
        gainDb = gainDb.coerceIn(GAIN_RANGE),
        bassDb = bassDb.coerceIn(EQ_RANGE),
        midDb = midDb.coerceIn(EQ_RANGE),
        trebleDb = trebleDb.coerceIn(EQ_RANGE),
    )

    /** Moving a slider turns a preset into Custom. */
    fun edited(gain: Double = gainDb, bass: Double = bassDb, mid: Double = midDb, treble: Double = trebleDb): VoiceProfile =
        VoiceProfile(VoicePreset.CUSTOM, gain, bass, mid, treble).clamped().let { candidate ->
            VoicePreset.entries.firstOrNull { it != VoicePreset.CUSTOM && it.profile().sameSound(candidate) }
                ?.let { candidate.copy(preset = it) } ?: candidate
        }

    private fun sameSound(other: VoiceProfile) =
        gainDb == other.gainDb && bassDb == other.bassDb && midDb == other.midDb && trebleDb == other.trebleDb

    companion object {
        val GAIN_RANGE = -12.0..12.0
        val EQ_RANGE = -12.0..12.0
        const val STEP_DB = 0.5
    }
}

/** Gentle tone starting points. Natural changes nothing. */
enum class VoicePreset(val storageId: String) {
    NATURAL("natural"), WARM("warm"), DEEP("deep"), SOFT("soft"), BRIGHT("bright"), CUSTOM("custom");

    fun profile(): VoiceProfile = when (this) {
        NATURAL, CUSTOM -> VoiceProfile(this)
        WARM -> VoiceProfile(this, gainDb = 0.0, bassDb = 3.0, midDb = 0.0, trebleDb = -2.0)
        DEEP -> VoiceProfile(this, gainDb = 0.0, bassDb = 5.0, midDb = -1.0, trebleDb = -3.0)
        SOFT -> VoiceProfile(this, gainDb = -2.0, bassDb = 1.0, midDb = -1.0, trebleDb = -4.0)
        BRIGHT -> VoiceProfile(this, gainDb = 0.0, bassDb = -1.0, midDb = 1.0, trebleDb = 4.0)
    }

    companion object {
        fun fromStorageId(id: String?): VoicePreset = entries.firstOrNull { it.storageId == id } ?: NATURAL
    }
}

/** RBJ "Audio EQ Cookbook" biquad, transposed direct form II, processed in float. */
class Biquad private constructor(
    private val b0: Float, private val b1: Float, private val b2: Float,
    private val a1: Float, private val a2: Float,
) {
    private var z1 = 0f
    private var z2 = 0f

    fun process(x: Float): Float {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun reset() { z1 = 0f; z2 = 0f }

    companion object {
        private fun make(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
            Biquad((b0 / a0).toFloat(), (b1 / a0).toFloat(), (b2 / a0).toFloat(), (a1 / a0).toFloat(), (a2 / a0).toFloat())

        fun lowShelf(sampleRate: Int, freq: Double, gainDb: Double): Biquad {
            val a = 10.0.pow(gainDb / 40)
            val w = 2 * PI * freq / sampleRate
            val cw = cos(w)
            val alpha = sin(w) / 2 * sqrt(2.0) // shelf slope 1
            val sa = 2 * sqrt(a) * alpha
            return make(
                a * ((a + 1) - (a - 1) * cw + sa), 2 * a * ((a - 1) - (a + 1) * cw), a * ((a + 1) - (a - 1) * cw - sa),
                (a + 1) + (a - 1) * cw + sa, -2 * ((a - 1) + (a + 1) * cw), (a + 1) + (a - 1) * cw - sa,
            )
        }

        fun highShelf(sampleRate: Int, freq: Double, gainDb: Double): Biquad {
            val a = 10.0.pow(gainDb / 40)
            val w = 2 * PI * freq / sampleRate
            val cw = cos(w)
            val alpha = sin(w) / 2 * sqrt(2.0)
            val sa = 2 * sqrt(a) * alpha
            return make(
                a * ((a + 1) + (a - 1) * cw + sa), -2 * a * ((a - 1) + (a + 1) * cw), a * ((a + 1) + (a - 1) * cw - sa),
                (a + 1) - (a - 1) * cw + sa, 2 * ((a - 1) - (a + 1) * cw), (a + 1) - (a - 1) * cw - sa,
            )
        }

        fun peaking(sampleRate: Int, freq: Double, q: Double, gainDb: Double): Biquad {
            val a = 10.0.pow(gainDb / 40)
            val w = 2 * PI * freq / sampleRate
            val alpha = sin(w) / (2 * q)
            val cw = cos(w)
            return make(1 + alpha * a, -2 * cw, 1 - alpha * a, 1 + alpha / a, -2 * cw, 1 - alpha / a)
        }
    }
}

/** Applies a [VoiceProfile] to a mono stream: low shelf 150 Hz, peak 1 kHz, high shelf 5 kHz, then gain. */
class VoiceProcessor(profile: VoiceProfile, sampleRate: Int = StudioAudio.SAMPLE_RATE) {
    private val bypass = profile.isNeutral
    private val gain = Decibels.toGain(profile.gainDb).toFloat()
    private val filters = buildList {
        if (profile.bassDb != 0.0) add(Biquad.lowShelf(sampleRate, 150.0, profile.bassDb))
        if (profile.midDb != 0.0) add(Biquad.peaking(sampleRate, 1000.0, 0.8, profile.midDb))
        if (profile.trebleDb != 0.0) add(Biquad.highShelf(sampleRate, 5000.0, profile.trebleDb))
    }

    fun process(buffer: FloatArray, count: Int) {
        if (bypass) return
        for (i in 0 until count) {
            var s = buffer[i]
            for (f in filters) s = f.process(s)
            buffer[i] = s * gain
        }
    }

    fun reset() = filters.forEach { it.reset() }
}
