package io.github.tankimprio.audioproduction.ui.screens.edit

// Generated from the Edit Studio string table: every effect, parameter and option has an English and a
// Bangla name in values/ and values-bn/.

import androidx.annotation.StringRes
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.EditExporter
import io.github.tankimprio.audioproduction.audio.ExportFormat
import io.github.tankimprio.audioproduction.domain.dsp.EffectType
import io.github.tankimprio.audioproduction.domain.dsp.Generators
import io.github.tankimprio.audioproduction.domain.dsp.SpectralMode
import io.github.tankimprio.audioproduction.domain.edit.FadeCurve
import io.github.tankimprio.audioproduction.domain.edit.VoiceChanger

@StringRes
fun effectLabel(type: EffectType): Int = when (type) {
    EffectType.NOISE_REDUCTION -> R.string.ed_fx_noise_reduction
    EffectType.NOISE_GATE -> R.string.ed_fx_noise_gate
    EffectType.CLICK_REMOVAL -> R.string.ed_fx_click_removal
    EffectType.HUM_REMOVAL -> R.string.ed_fx_hum_removal
    EffectType.DE_ESSER -> R.string.ed_fx_de_esser
    EffectType.DE_PLOSIVE -> R.string.ed_fx_de_plosive
    EffectType.CLIP_FIX -> R.string.ed_fx_clip_fix
    EffectType.BREATH -> R.string.ed_fx_breath
    EffectType.VOCAL -> R.string.ed_fx_vocal
    EffectType.GRAPHIC_EQ -> R.string.ed_fx_graphic_eq
    EffectType.PARAM_EQ -> R.string.ed_fx_param_eq
    EffectType.HIGH_PASS -> R.string.ed_fx_high_pass
    EffectType.LOW_PASS -> R.string.ed_fx_low_pass
    EffectType.NOTCH -> R.string.ed_fx_notch
    EffectType.BASS_TREBLE -> R.string.ed_fx_bass_treble
    EffectType.COMPRESSOR -> R.string.ed_fx_compressor
    EffectType.LIMITER -> R.string.ed_fx_limiter
    EffectType.EXPANDER -> R.string.ed_fx_expander
    EffectType.MULTIBAND -> R.string.ed_fx_multiband
    EffectType.AMPLIFY -> R.string.ed_fx_amplify
    EffectType.NORMALIZE -> R.string.ed_fx_normalize
    EffectType.LOUDNESS -> R.string.ed_fx_loudness
    EffectType.REVERB -> R.string.ed_fx_reverb
    EffectType.ECHO -> R.string.ed_fx_echo
    EffectType.DELAY -> R.string.ed_fx_delay
    EffectType.DISTORTION -> R.string.ed_fx_distortion
    EffectType.PHASER -> R.string.ed_fx_phaser
    EffectType.WAHWAH -> R.string.ed_fx_wahwah
    EffectType.TREMOLO -> R.string.ed_fx_tremolo
    EffectType.CHORUS -> R.string.ed_fx_chorus
    EffectType.FLANGER -> R.string.ed_fx_flanger
    EffectType.RING_MOD -> R.string.ed_fx_ring_mod
    EffectType.VOCODER -> R.string.ed_fx_vocoder
    EffectType.INVERT -> R.string.ed_fx_invert
    EffectType.PITCH_CORRECT -> R.string.ed_fx_pitch_correct
    EffectType.STEREO_WIDEN -> R.string.ed_fx_stereo_widen
    EffectType.SPECTRAL -> R.string.ed_fx_spectral
}

@StringRes
fun effectHelp(type: EffectType): Int = when (type) {
    EffectType.NOISE_REDUCTION -> R.string.ed_fxh_noise_reduction
    EffectType.NOISE_GATE -> R.string.ed_fxh_noise_gate
    EffectType.CLICK_REMOVAL -> R.string.ed_fxh_click_removal
    EffectType.HUM_REMOVAL -> R.string.ed_fxh_hum_removal
    EffectType.DE_ESSER -> R.string.ed_fxh_de_esser
    EffectType.DE_PLOSIVE -> R.string.ed_fxh_de_plosive
    EffectType.CLIP_FIX -> R.string.ed_fxh_clip_fix
    EffectType.BREATH -> R.string.ed_fxh_breath
    EffectType.VOCAL -> R.string.ed_fxh_vocal
    EffectType.GRAPHIC_EQ -> R.string.ed_fxh_graphic_eq
    EffectType.PARAM_EQ -> R.string.ed_fxh_param_eq
    EffectType.HIGH_PASS -> R.string.ed_fxh_high_pass
    EffectType.LOW_PASS -> R.string.ed_fxh_low_pass
    EffectType.NOTCH -> R.string.ed_fxh_notch
    EffectType.BASS_TREBLE -> R.string.ed_fxh_bass_treble
    EffectType.COMPRESSOR -> R.string.ed_fxh_compressor
    EffectType.LIMITER -> R.string.ed_fxh_limiter
    EffectType.EXPANDER -> R.string.ed_fxh_expander
    EffectType.MULTIBAND -> R.string.ed_fxh_multiband
    EffectType.AMPLIFY -> R.string.ed_fxh_amplify
    EffectType.NORMALIZE -> R.string.ed_fxh_normalize
    EffectType.LOUDNESS -> R.string.ed_fxh_loudness
    EffectType.REVERB -> R.string.ed_fxh_reverb
    EffectType.ECHO -> R.string.ed_fxh_echo
    EffectType.DELAY -> R.string.ed_fxh_delay
    EffectType.DISTORTION -> R.string.ed_fxh_distortion
    EffectType.PHASER -> R.string.ed_fxh_phaser
    EffectType.WAHWAH -> R.string.ed_fxh_wahwah
    EffectType.TREMOLO -> R.string.ed_fxh_tremolo
    EffectType.CHORUS -> R.string.ed_fxh_chorus
    EffectType.FLANGER -> R.string.ed_fxh_flanger
    EffectType.RING_MOD -> R.string.ed_fxh_ring_mod
    EffectType.VOCODER -> R.string.ed_fxh_vocoder
    EffectType.INVERT -> R.string.ed_fxh_invert
    EffectType.PITCH_CORRECT -> R.string.ed_fxh_pitch_correct
    EffectType.STEREO_WIDEN -> R.string.ed_fxh_stereo_widen
    EffectType.SPECTRAL -> R.string.ed_fxh_spectral
}

@StringRes
fun paramLabel(key: String): Int = when (key) {
    "amount" -> R.string.ed_param_amount
    "sensitivity" -> R.string.ed_param_sensitivity
    "smoothing" -> R.string.ed_param_smoothing
    "threshold" -> R.string.ed_param_threshold
    "reduction" -> R.string.ed_param_reduction
    "attack" -> R.string.ed_param_attack
    "hold" -> R.string.ed_param_hold
    "release" -> R.string.ed_param_release
    "sensitivity_pct" -> R.string.ed_param_sensitivity_pct
    "width" -> R.string.ed_param_width
    "mains" -> R.string.ed_param_mains
    "harmonics" -> R.string.ed_param_harmonics
    "sharpness" -> R.string.ed_param_sharpness
    "frequency" -> R.string.ed_param_frequency
    "max_reduction" -> R.string.ed_param_max_reduction
    "clip_level" -> R.string.ed_param_clip_level
    "gain" -> R.string.ed_param_gain
    "reduction_amount" -> R.string.ed_param_reduction_amount
    "vocal_mode" -> R.string.ed_param_vocal_mode
    "low_cut" -> R.string.ed_param_low_cut
    "high_cut" -> R.string.ed_param_high_cut
    "freq1" -> R.string.ed_param_freq1
    "gain1" -> R.string.ed_param_gain1
    "q1" -> R.string.ed_param_q1
    "freq2" -> R.string.ed_param_freq2
    "gain2" -> R.string.ed_param_gain2
    "q2" -> R.string.ed_param_q2
    "freq3" -> R.string.ed_param_freq3
    "gain3" -> R.string.ed_param_gain3
    "q3" -> R.string.ed_param_q3
    "slope" -> R.string.ed_param_slope
    "bass" -> R.string.ed_param_bass
    "treble" -> R.string.ed_param_treble
    "volume" -> R.string.ed_param_volume
    "ratio" -> R.string.ed_param_ratio
    "knee" -> R.string.ed_param_knee
    "makeup" -> R.string.ed_param_makeup
    "ceiling" -> R.string.ed_param_ceiling
    "boost" -> R.string.ed_param_boost
    "low_cross" -> R.string.ed_param_low_cross
    "high_cross" -> R.string.ed_param_high_cross
    "low_threshold" -> R.string.ed_param_low_threshold
    "mid_threshold" -> R.string.ed_param_mid_threshold
    "high_threshold" -> R.string.ed_param_high_threshold
    "peak" -> R.string.ed_param_peak
    "remove_dc" -> R.string.ed_param_remove_dc
    "applied" -> R.string.ed_param_applied
    "target" -> R.string.ed_param_target
    "room" -> R.string.ed_param_room
    "damping" -> R.string.ed_param_damping
    "wet" -> R.string.ed_param_wet
    "dry" -> R.string.ed_param_dry
    "pre_delay" -> R.string.ed_param_pre_delay
    "delay" -> R.string.ed_param_delay
    "decay" -> R.string.ed_param_decay
    "feedback" -> R.string.ed_param_feedback
    "mix" -> R.string.ed_param_mix
    "ping_pong" -> R.string.ed_param_ping_pong
    "drive" -> R.string.ed_param_drive
    "tone" -> R.string.ed_param_tone
    "rate" -> R.string.ed_param_rate
    "depth" -> R.string.ed_param_depth
    "stages" -> R.string.ed_param_stages
    "resonance" -> R.string.ed_param_resonance
    "base" -> R.string.ed_param_base
    "base_delay" -> R.string.ed_param_base_delay
    "carrier" -> R.string.ed_param_carrier
    "bands" -> R.string.ed_param_bands
    "key" -> R.string.ed_param_key
    "scale" -> R.string.ed_param_scale
    "strength" -> R.string.ed_param_strength
    "speed" -> R.string.ed_param_speed
    else -> if (key.startsWith("band_")) R.string.ed_param_band else R.string.ed_param_value
}

@StringRes
fun choiceLabel(choice: String): Int = when (choice) {
    "reduce" -> R.string.ed_choice_reduce
    "isolate" -> R.string.ed_choice_isolate
    "chromatic" -> R.string.ed_choice_chromatic
    "major" -> R.string.ed_choice_major
    "minor" -> R.string.ed_choice_minor
    else -> R.string.ed_param_value
}

@StringRes
fun voiceLabel(v: VoiceChanger): Int = when (v) {
    VoiceChanger.NATURAL -> R.string.ed_voice_natural
    VoiceChanger.DEEP -> R.string.ed_voice_deep
    VoiceChanger.CHILD -> R.string.ed_voice_child
    VoiceChanger.ELDER -> R.string.ed_voice_elder
    VoiceChanger.ROBOT -> R.string.ed_voice_robot
    VoiceChanger.GIANT -> R.string.ed_voice_giant
    VoiceChanger.CHIPMUNK -> R.string.ed_voice_chipmunk
    VoiceChanger.TELEPHONE -> R.string.ed_voice_telephone
    VoiceChanger.RADIO -> R.string.ed_voice_radio
    VoiceChanger.CAVE -> R.string.ed_voice_cave
    VoiceChanger.ALIEN -> R.string.ed_voice_alien
    VoiceChanger.WHISPER -> R.string.ed_voice_whisper
}

@StringRes
fun fadeCurveLabel(v: FadeCurve): Int = when (v) {
    FadeCurve.LINEAR -> R.string.ed_curve_linear
    FadeCurve.SMOOTH -> R.string.ed_curve_smooth
    FadeCurve.FAST -> R.string.ed_curve_fast
    FadeCurve.SLOW -> R.string.ed_curve_slow
}

@StringRes
fun spectralModeLabel(v: SpectralMode): Int = when (v) {
    SpectralMode.DELETE -> R.string.ed_spec_delete
    SpectralMode.REPAIR -> R.string.ed_spec_repair
    SpectralMode.GAIN -> R.string.ed_spec_gain
}

@StringRes
fun workTitle(v: WorkKind): Int = when (v) {
    WorkKind.PROCESSING -> R.string.ed_work_processing
    WorkKind.IMPORTING -> R.string.ed_work_importing
    WorkKind.RECORDING -> R.string.ed_work_recording
    WorkKind.ANALYZING -> R.string.ed_work_analyzing
    WorkKind.MEASURING -> R.string.ed_work_measuring
    WorkKind.SAVED -> R.string.ed_work_saved
    WorkKind.IMPORT_FAILED -> R.string.ed_work_import_failed
    WorkKind.NO_AUDIO -> R.string.ed_work_no_audio
    WorkKind.TOO_LONG -> R.string.ed_work_too_long
    WorkKind.NO_SPACE -> R.string.ed_work_no_space
    WorkKind.MIC_FAILED -> R.string.ed_work_mic_failed
    WorkKind.NO_PERMISSION -> R.string.ed_work_no_permission
    WorkKind.MISSING_SOURCE -> R.string.ed_work_missing_source
    WorkKind.NOTHING_SELECTED -> R.string.ed_work_nothing_selected
    WorkKind.DONE -> R.string.ed_work_done
}

@StringRes
fun actionLabel(v: EditAction): Int = when (v) {
    EditAction.OPEN -> R.string.ed_act_open
    EditAction.IMPORT -> R.string.ed_act_import
    EditAction.RECORD -> R.string.ed_act_record
    EditAction.GENERATE -> R.string.ed_act_generate
    EditAction.SPLIT -> R.string.ed_act_split
    EditAction.DELETE -> R.string.ed_act_delete
    EditAction.CUT -> R.string.ed_act_cut
    EditAction.PASTE -> R.string.ed_act_paste
    EditAction.DUPLICATE -> R.string.ed_act_duplicate
    EditAction.MOVE -> R.string.ed_act_move
    EditAction.TRIM -> R.string.ed_act_trim
    EditAction.JOIN -> R.string.ed_act_join
    EditAction.CROSSFADE -> R.string.ed_act_crossfade
    EditAction.SILENCE -> R.string.ed_act_silence
    EditAction.INSERT_SILENCE -> R.string.ed_act_insert_silence
    EditAction.KEEP -> R.string.ed_act_keep
    EditAction.VOLUME -> R.string.ed_act_volume
    EditAction.FADE -> R.string.ed_act_fade
    EditAction.ENVELOPE -> R.string.ed_act_envelope
    EditAction.PAN -> R.string.ed_act_pan
    EditAction.SPEED -> R.string.ed_act_speed
    EditAction.PITCH -> R.string.ed_act_pitch
    EditAction.REVERSE -> R.string.ed_act_reverse
    EditAction.REPEAT -> R.string.ed_act_repeat
    EditAction.STEREO -> R.string.ed_act_stereo
    EditAction.EFFECTS -> R.string.ed_act_effects
    EditAction.VOICE -> R.string.ed_act_voice
    EditAction.SPECTRAL -> R.string.ed_act_spectral
    EditAction.TRACK -> R.string.ed_act_track
    EditAction.MIXER -> R.string.ed_act_mixer
    EditAction.MASTER -> R.string.ed_act_master
    EditAction.LABELS -> R.string.ed_act_labels
    EditAction.ALIGN -> R.string.ed_act_align
    EditAction.TRUNCATE -> R.string.ed_act_truncate
    EditAction.RENDER -> R.string.ed_act_render
    EditAction.RENAME -> R.string.ed_act_rename
}

@StringRes
internal fun genLabel(v: GenKind): Int = when (v) {
    GenKind.TONE -> R.string.ed_genk_tone
    GenKind.CHIRP -> R.string.ed_genk_chirp
    GenKind.NOISE -> R.string.ed_genk_noise
    GenKind.SILENCE -> R.string.ed_genk_silence
    GenKind.DTMF -> R.string.ed_genk_dtmf
    GenKind.PLUCK -> R.string.ed_genk_pluck
    GenKind.DRUM -> R.string.ed_genk_drum
    GenKind.RHYTHM -> R.string.ed_genk_rhythm
    GenKind.ROOM_TONE -> R.string.ed_genk_room_tone
}

@StringRes
fun waveLabel(v: Generators.Wave): Int = when (v) {
    Generators.Wave.SINE -> R.string.ed_wave_sine
    Generators.Wave.SQUARE -> R.string.ed_wave_square
    Generators.Wave.SAWTOOTH -> R.string.ed_wave_sawtooth
    Generators.Wave.TRIANGLE -> R.string.ed_wave_triangle
}

@StringRes
fun noiseLabel(v: Generators.Noise): Int = when (v) {
    Generators.Noise.WHITE -> R.string.ed_noise_white
    Generators.Noise.PINK -> R.string.ed_noise_pink
    Generators.Noise.BROWN -> R.string.ed_noise_brown
}

@StringRes
fun formatLabel(v: ExportFormat): Int = when (v) {
    ExportFormat.WAV -> R.string.ed_fmt_wav
    ExportFormat.FLAC -> R.string.ed_fmt_flac
    ExportFormat.M4A -> R.string.ed_fmt_m4a
    ExportFormat.MP3 -> R.string.ed_fmt_mp3
    ExportFormat.OPUS -> R.string.ed_fmt_opus
}

@StringRes
fun exportStepLabel(v: EditExporter.Step): Int = when (v) {
    EditExporter.Step.RENDERING -> R.string.ed_step_rendering
    EditExporter.Step.MEASURING -> R.string.ed_step_measuring
    EditExporter.Step.WRITING -> R.string.ed_step_writing
}
