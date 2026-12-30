package io.github.tankimprio.audioproduction.ui.screens.edit

import androidx.annotation.StringRes
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.domain.dsp.EffectSpec
import io.github.tankimprio.audioproduction.domain.dsp.EffectType

/**
 * Ready-made effect chains. They are starting points to tune by ear (CLAUDE.md §4), not guarantees.
 * Loudness presets need "Measure" (in Dynamics) or the master loudness target to set their gain.
 */
object EditPresets {
    class Preset(@StringRes val label: Int, val effects: List<EffectSpec>)

    private fun fx(type: EffectType, vararg values: Pair<String, Double>) = EffectSpec("p", type, type.defaults() + values.toMap())

    val all = listOf(
        // Owner's balanced starting point: gentle denoise, high-pass 80 Hz, ~2:1 compression, safety limiter.
        Preset(R.string.ed_preset_balanced, listOf(
            fx(EffectType.NOISE_REDUCTION, "amount" to 9.0),
            fx(EffectType.HIGH_PASS, "frequency" to 80.0),
            fx(EffectType.COMPRESSOR, "threshold" to -22.0, "ratio" to 2.0, "attack" to 10.0, "release" to 150.0, "makeup" to 2.0),
            fx(EffectType.LIMITER, "ceiling" to -1.0),
        )),
        Preset(R.string.ed_preset_podcast, listOf(
            fx(EffectType.HIGH_PASS, "frequency" to 80.0),
            fx(EffectType.DE_ESSER),
            fx(EffectType.COMPRESSOR, "threshold" to -20.0, "ratio" to 3.0, "makeup" to 4.0),
            fx(EffectType.LIMITER, "ceiling" to -1.0),
        )),
        Preset(R.string.ed_preset_clean_dialogue, listOf(
            fx(EffectType.NOISE_REDUCTION, "amount" to 12.0),
            fx(EffectType.DE_PLOSIVE),
            fx(EffectType.DE_ESSER),
            fx(EffectType.NOISE_GATE, "threshold" to -50.0, "reduction" to -18.0),
        )),
        Preset(R.string.ed_preset_radio, listOf(
            fx(EffectType.HIGH_PASS, "frequency" to 100.0),
            fx(EffectType.BASS_TREBLE, "bass" to 3.0, "treble" to 2.0),
            fx(EffectType.COMPRESSOR, "threshold" to -24.0, "ratio" to 4.0, "makeup" to 6.0),
            fx(EffectType.LIMITER, "ceiling" to -1.0),
        )),
        Preset(R.string.ed_preset_warm, listOf(
            fx(EffectType.BASS_TREBLE, "bass" to 3.0, "treble" to -1.5),
            fx(EffectType.COMPRESSOR, "threshold" to -18.0, "ratio" to 2.0, "makeup" to 1.0),
        )),
        Preset(R.string.ed_preset_music_bed, listOf(
            fx(EffectType.PARAM_EQ, "freq2" to 2500.0, "gain2" to -4.0, "q2" to 0.8),
            fx(EffectType.AMPLIFY, "gain" to -8.0),
        )),
    )
}
