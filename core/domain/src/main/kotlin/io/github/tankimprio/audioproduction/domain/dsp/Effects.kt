package io.github.tankimprio.audioproduction.domain.dsp

/** How a parameter value is shown. */
enum class ParamUnit { DB, HZ, MS, PERCENT, RATIO, LUFS, COUNT, CHOICE, TOGGLE, PLAIN }

/**
 * One adjustable value of an effect. The screen builds every effect sheet from these, so each effect has
 * real limits, a default for Reset, and a step for the −/+ buttons.
 */
data class ParamSpec(
    val key: String,
    val min: Double,
    val max: Double,
    val default: Double,
    val step: Double,
    val unit: ParamUnit,
    /** For CHOICE: string keys (translated by the app) or, with [literal], text shown as is. */
    val choices: List<String> = emptyList(),
    val literal: Boolean = false,
    /** Values the app calculates (e.g. the gain Normalize found); never shown as a slider. */
    val hidden: Boolean = false,
) {
    fun clamp(v: Double): Double = v.coerceIn(min, max)
}

enum class EffectCategory { CLEAN, EQ, DYNAMICS, CREATIVE, VOICE, STEREO, INTERNAL }

private fun p(key: String, min: Double, max: Double, def: Double, step: Double, unit: ParamUnit) = ParamSpec(key, min, max, def, step, unit)
private fun choice(key: String, def: Int, vararg options: String) = ParamSpec(key, 0.0, options.size - 1.0, def.toDouble(), 1.0, ParamUnit.CHOICE, options.toList())
private fun toggle(key: String, def: Boolean) = ParamSpec(key, 0.0, 1.0, if (def) 1.0 else 0.0, 1.0, ParamUnit.TOGGLE)
private fun hidden(key: String) = ParamSpec(key, -200.0, 200.0, 0.0, 0.01, ParamUnit.DB, hidden = true)
private fun pct(key: String, def: Double) = p(key, 0.0, 100.0, def, 1.0, ParamUnit.PERCENT)
private fun rate(def: Double, max: Double = 5.0, min: Double = 0.05) = p("rate", min, max, def, 0.05, ParamUnit.HZ)

/** Every effect of the Edit Studio, with its parameters. Order inside a category is the order on screen. */
enum class EffectType(val id: String, val category: EffectCategory, val params: List<ParamSpec>, val stereoOnly: Boolean = false) {
    // Clean up
    NOISE_REDUCTION("noise_reduction", EffectCategory.CLEAN, listOf(
        p("amount", 0.0, 36.0, 12.0, 1.0, ParamUnit.DB), p("sensitivity", 0.0, 24.0, 6.0, 0.5, ParamUnit.DB), p("smoothing", 0.0, 6.0, 3.0, 1.0, ParamUnit.COUNT),
    )),
    NOISE_GATE("noise_gate", EffectCategory.CLEAN, listOf(
        p("threshold", -80.0, 0.0, -45.0, 1.0, ParamUnit.DB), p("reduction", -80.0, 0.0, -30.0, 1.0, ParamUnit.DB),
        p("attack", 1.0, 100.0, 5.0, 1.0, ParamUnit.MS), p("hold", 0.0, 500.0, 60.0, 10.0, ParamUnit.MS), p("release", 10.0, 1000.0, 150.0, 10.0, ParamUnit.MS),
    )),
    CLICK_REMOVAL("click_removal", EffectCategory.CLEAN, listOf(pct("sensitivity_pct", 60.0), p("width", 0.5, 10.0, 3.0, 0.5, ParamUnit.MS))),
    HUM_REMOVAL("hum_removal", EffectCategory.CLEAN, listOf(
        ParamSpec("mains", 0.0, 1.0, 0.0, 1.0, ParamUnit.CHOICE, listOf("50 Hz", "60 Hz"), literal = true),
        p("harmonics", 1.0, 8.0, 4.0, 1.0, ParamUnit.COUNT), p("sharpness", 5.0, 60.0, 30.0, 1.0, ParamUnit.PLAIN),
    )),
    DE_ESSER("de_esser", EffectCategory.CLEAN, listOf(
        p("frequency", 3000.0, 10000.0, 6000.0, 100.0, ParamUnit.HZ), p("threshold", -60.0, 0.0, -30.0, 1.0, ParamUnit.DB), p("max_reduction", 0.0, 24.0, 10.0, 1.0, ParamUnit.DB),
    )),
    DE_PLOSIVE("de_plosive", EffectCategory.CLEAN, listOf(p("threshold", -50.0, 0.0, -22.0, 1.0, ParamUnit.DB), p("frequency", 80.0, 300.0, 150.0, 5.0, ParamUnit.HZ))),
    CLIP_FIX("clip_fix", EffectCategory.CLEAN, listOf(p("clip_level", 50.0, 100.0, 95.0, 1.0, ParamUnit.PERCENT), p("gain", -20.0, 0.0, -6.0, 0.5, ParamUnit.DB))),
    BREATH("breath", EffectCategory.CLEAN, listOf(p("threshold", -70.0, -20.0, -40.0, 1.0, ParamUnit.DB), p("reduction_amount", 0.0, 40.0, 15.0, 1.0, ParamUnit.DB))),
    VOCAL("vocal", EffectCategory.CLEAN, listOf(
        choice("vocal_mode", 0, "reduce", "isolate"), p("low_cut", 20.0, 1000.0, 120.0, 10.0, ParamUnit.HZ), p("high_cut", 1000.0, 20000.0, 9000.0, 100.0, ParamUnit.HZ),
    ), stereoOnly = true),

    // EQ
    GRAPHIC_EQ("graphic_eq", EffectCategory.EQ, Eq.GRAPHIC_BANDS.map { p(bandKey(it), -12.0, 12.0, 0.0, 0.5, ParamUnit.DB) }),
    PARAM_EQ("param_eq", EffectCategory.EQ, listOf(
        p("low_cut", 20.0, 500.0, 20.0, 5.0, ParamUnit.HZ),
        p("freq1", 20.0, 20000.0, 150.0, 10.0, ParamUnit.HZ), p("gain1", -18.0, 18.0, 0.0, 0.5, ParamUnit.DB), p("q1", 0.3, 10.0, 1.0, 0.1, ParamUnit.PLAIN),
        p("freq2", 20.0, 20000.0, 1000.0, 10.0, ParamUnit.HZ), p("gain2", -18.0, 18.0, 0.0, 0.5, ParamUnit.DB), p("q2", 0.3, 10.0, 1.0, 0.1, ParamUnit.PLAIN),
        p("freq3", 20.0, 20000.0, 5000.0, 10.0, ParamUnit.HZ), p("gain3", -18.0, 18.0, 0.0, 0.5, ParamUnit.DB), p("q3", 0.3, 10.0, 1.0, 0.1, ParamUnit.PLAIN),
        p("high_cut", 2000.0, 20000.0, 20000.0, 100.0, ParamUnit.HZ),
    )),
    HIGH_PASS("high_pass", EffectCategory.EQ, listOf(p("frequency", 20.0, 2000.0, 80.0, 5.0, ParamUnit.HZ), slope())),
    LOW_PASS("low_pass", EffectCategory.EQ, listOf(p("frequency", 500.0, 20000.0, 12000.0, 100.0, ParamUnit.HZ), slope())),
    NOTCH("notch", EffectCategory.EQ, listOf(p("frequency", 20.0, 20000.0, 1000.0, 10.0, ParamUnit.HZ), p("sharpness", 1.0, 50.0, 10.0, 1.0, ParamUnit.PLAIN))),
    BASS_TREBLE("bass_treble", EffectCategory.EQ, listOf(
        p("bass", -15.0, 15.0, 0.0, 0.5, ParamUnit.DB), p("treble", -15.0, 15.0, 0.0, 0.5, ParamUnit.DB), p("volume", -15.0, 15.0, 0.0, 0.5, ParamUnit.DB),
    )),

    // Dynamics
    COMPRESSOR("compressor", EffectCategory.DYNAMICS, listOf(
        p("threshold", -60.0, 0.0, -18.0, 1.0, ParamUnit.DB), p("ratio", 1.0, 20.0, 3.0, 0.5, ParamUnit.RATIO),
        p("attack", 0.1, 100.0, 10.0, 0.5, ParamUnit.MS), p("release", 10.0, 1000.0, 150.0, 10.0, ParamUnit.MS),
        p("knee", 0.0, 12.0, 6.0, 1.0, ParamUnit.DB), p("makeup", 0.0, 24.0, 2.0, 0.5, ParamUnit.DB),
    )),
    LIMITER("limiter", EffectCategory.DYNAMICS, listOf(
        p("ceiling", -12.0, 0.0, -1.0, 0.1, ParamUnit.DB), p("release", 1.0, 500.0, 50.0, 1.0, ParamUnit.MS), p("boost", 0.0, 18.0, 0.0, 0.5, ParamUnit.DB),
    )),
    EXPANDER("expander", EffectCategory.DYNAMICS, listOf(
        p("threshold", -80.0, 0.0, -45.0, 1.0, ParamUnit.DB), p("ratio", 1.0, 10.0, 2.0, 0.5, ParamUnit.RATIO), p("release", 10.0, 1000.0, 100.0, 10.0, ParamUnit.MS),
    )),
    MULTIBAND("multiband", EffectCategory.DYNAMICS, listOf(
        p("low_cross", 80.0, 500.0, 200.0, 10.0, ParamUnit.HZ), p("high_cross", 1000.0, 8000.0, 3000.0, 100.0, ParamUnit.HZ),
        p("low_threshold", -60.0, 0.0, -24.0, 1.0, ParamUnit.DB), p("mid_threshold", -60.0, 0.0, -24.0, 1.0, ParamUnit.DB),
        p("high_threshold", -60.0, 0.0, -24.0, 1.0, ParamUnit.DB), p("ratio", 1.0, 10.0, 3.0, 0.5, ParamUnit.RATIO), p("makeup", 0.0, 12.0, 2.0, 0.5, ParamUnit.DB),
    )),
    AMPLIFY("amplify", EffectCategory.DYNAMICS, listOf(p("gain", -24.0, 24.0, 0.0, 0.5, ParamUnit.DB))),
    NORMALIZE("normalize", EffectCategory.DYNAMICS, listOf(p("peak", -12.0, 0.0, -1.0, 0.1, ParamUnit.DB), toggle("remove_dc", true), hidden("applied"))),
    LOUDNESS("loudness", EffectCategory.DYNAMICS, listOf(p("target", -30.0, -8.0, -16.0, 0.5, ParamUnit.LUFS), hidden("applied"))),

    // Creative
    REVERB("reverb", EffectCategory.CREATIVE, listOf(
        pct("room", 50.0), pct("damping", 50.0), pct("wet", 25.0), pct("dry", 100.0), pct("width", 100.0), p("pre_delay", 0.0, 200.0, 10.0, 1.0, ParamUnit.MS),
    )),
    ECHO("echo", EffectCategory.CREATIVE, listOf(p("delay", 10.0, 2000.0, 300.0, 10.0, ParamUnit.MS), p("decay", 0.0, 95.0, 40.0, 1.0, ParamUnit.PERCENT))),
    DELAY("delay", EffectCategory.CREATIVE, listOf(
        p("delay", 10.0, 2000.0, 250.0, 10.0, ParamUnit.MS), p("feedback", 0.0, 90.0, 35.0, 1.0, ParamUnit.PERCENT), pct("mix", 30.0), toggle("ping_pong", false),
    )),
    DISTORTION("distortion", EffectCategory.CREATIVE, listOf(p("drive", 0.0, 40.0, 12.0, 0.5, ParamUnit.DB), p("tone", 500.0, 12000.0, 4000.0, 100.0, ParamUnit.HZ), pct("mix", 100.0))),
    PHASER("phaser", EffectCategory.CREATIVE, listOf(rate(0.5), pct("depth", 70.0), p("feedback", 0.0, 90.0, 40.0, 1.0, ParamUnit.PERCENT), p("stages", 2.0, 12.0, 6.0, 2.0, ParamUnit.COUNT), pct("mix", 50.0))),
    WAHWAH("wahwah", EffectCategory.CREATIVE, listOf(rate(1.5, 5.0, 0.1), pct("depth", 70.0), p("resonance", 1.0, 10.0, 4.0, 0.5, ParamUnit.PLAIN), p("base", 200.0, 1500.0, 450.0, 10.0, ParamUnit.HZ))),
    TREMOLO("tremolo", EffectCategory.CREATIVE, listOf(rate(5.0, 20.0, 0.5), pct("depth", 50.0))),
    CHORUS("chorus", EffectCategory.CREATIVE, listOf(rate(0.8, 5.0, 0.1), pct("depth", 40.0), pct("mix", 40.0), p("base_delay", 5.0, 40.0, 18.0, 1.0, ParamUnit.MS))),
    FLANGER("flanger", EffectCategory.CREATIVE, listOf(rate(0.3), pct("depth", 70.0), p("feedback", -90.0, 90.0, 50.0, 1.0, ParamUnit.PERCENT), pct("mix", 50.0))),
    RING_MOD("ring_mod", EffectCategory.CREATIVE, listOf(p("frequency", 10.0, 2000.0, 60.0, 5.0, ParamUnit.HZ), pct("mix", 100.0))),
    VOCODER("vocoder", EffectCategory.CREATIVE, listOf(p("carrier", 40.0, 400.0, 110.0, 5.0, ParamUnit.HZ), p("bands", 8.0, 32.0, 16.0, 1.0, ParamUnit.COUNT), pct("mix", 100.0))),
    INVERT("invert", EffectCategory.CREATIVE, emptyList()),

    // Voice
    PITCH_CORRECT("pitch_correct", EffectCategory.VOICE, listOf(
        ParamSpec("key", 0.0, 11.0, 0.0, 1.0, ParamUnit.CHOICE, listOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B"), literal = true),
        choice("scale", 0, "chromatic", "major", "minor"), pct("strength", 80.0), p("speed", 0.0, 200.0, 30.0, 5.0, ParamUnit.MS),
    )),

    // Stereo
    STEREO_WIDEN("stereo_widen", EffectCategory.STEREO, listOf(p("width", 0.0, 200.0, 150.0, 5.0, ParamUnit.PERCENT)), stereoOnly = true),

    // Made by the spectrogram view, not chosen from a list.
    SPECTRAL("spectral", EffectCategory.INTERNAL, emptyList()),
    ;

    fun defaults(): Map<String, Double> = params.associate { it.key to it.default }

    companion object {
        fun fromId(id: String): EffectType? = entries.firstOrNull { it.id == id }
        fun inCategory(c: EffectCategory): List<EffectType> = entries.filter { it.category == c }
    }
}

private fun slope() = ParamSpec("slope", 0.0, 3.0, 1.0, 1.0, ParamUnit.CHOICE, listOf("12 dB/oct", "24 dB/oct", "36 dB/oct", "48 dB/oct"), literal = true)

/** Key of a graphic EQ band, e.g. "band_1000". */
fun bandKey(hz: Double): String = "band_" + hz.toInt()

/** An effect placed on a clip, a track or the master: its type, values, on/off and any measured data. */
data class EffectSpec(
    val id: String,
    val type: EffectType,
    val params: Map<String, Double> = type.defaults(),
    val enabled: Boolean = true,
    /** Noise profile (noise reduction) or boxes (spectral editing). */
    val data: List<Double> = emptyList(),
) {
    fun value(key: String): Double = params[key] ?: type.params.firstOrNull { it.key == key }?.default ?: 0.0

    fun with(key: String, v: Double): EffectSpec {
        val spec = type.params.firstOrNull { it.key == key }
        return copy(params = params + (key to (spec?.clamp(v) ?: v)))
    }

    fun reset(): EffectSpec = copy(params = type.defaults(), data = if (type == EffectType.SPECTRAL) data else emptyList())

    /** True when this effect would change nothing (e.g. an EQ with every band at 0 dB). */
    val isNeutral: Boolean
        get() = when (type) {
            EffectType.GRAPHIC_EQ -> params.values.all { it == 0.0 }
            EffectType.AMPLIFY -> value("gain") == 0.0
            EffectType.BASS_TREBLE -> value("bass") == 0.0 && value("treble") == 0.0 && value("volume") == 0.0
            EffectType.SPECTRAL -> data.isEmpty()
            else -> false
        }
}

/** Builds the real processor for an [EffectSpec]. [origin] = source sample where the stream starts. */
object EffectFactory {
    fun create(spec: EffectSpec, sampleRate: Int, channels: Int, origin: Long = 0): Processor? {
        if (!spec.enabled || spec.isNeutral) return null
        if (spec.type.stereoOnly && channels < 2) return null
        val v = spec::value
        val sr = sampleRate
        return when (spec.type) {
            EffectType.NOISE_REDUCTION -> NoiseReduction(channels, v("amount"), v("sensitivity"), v("smoothing").toInt(),
                spec.data.takeIf { it.size == NoiseReduction.SIZE / 2 + 1 }?.let { d -> FloatArray(d.size) { d[it].toFloat() } })
            EffectType.NOISE_GATE -> NoiseGate(sr, v("threshold"), v("reduction"), v("attack"), v("hold"), v("release"))
            EffectType.CLICK_REMOVAL -> ClickRemoval(channels, sr, v("sensitivity_pct"), v("width"))
            EffectType.HUM_REMOVAL -> HumRemoval(channels, sr, if (v("mains") >= 0.5) 60.0 else 50.0, v("harmonics").toInt(), v("sharpness"))
            EffectType.DE_ESSER -> DeEsser(channels, sr, v("frequency"), v("threshold"), v("max_reduction"))
            EffectType.DE_PLOSIVE -> DePlosive(channels, sr, v("frequency"), v("threshold"))
            EffectType.CLIP_FIX -> ClipFix(channels, v("clip_level"), v("gain"))
            EffectType.BREATH -> BreathReducer(sr, v("threshold"), v("reduction_amount"))
            EffectType.VOCAL -> VocalCenter(sr, v("vocal_mode") >= 0.5, v("low_cut"), v("high_cut"))
            EffectType.GRAPHIC_EQ -> FilterBank(channels, sr, Eq.graphic(sr, DoubleArray(Eq.GRAPHIC_BANDS.size) { v(bandKey(Eq.GRAPHIC_BANDS[it])) }))
            EffectType.PARAM_EQ -> FilterBank(channels, sr, paramEq(spec, sr))
            EffectType.HIGH_PASS -> FilterBank(channels, sr, Eq.cut(sr, v("frequency"), v("slope").toInt() + 1, high = true))
            EffectType.LOW_PASS -> FilterBank(channels, sr, Eq.cut(sr, v("frequency"), v("slope").toInt() + 1, high = false))
            EffectType.NOTCH -> FilterBank(channels, sr, listOf(Bq.notch(sr, v("frequency"), v("sharpness"))))
            EffectType.BASS_TREBLE -> FilterBank(channels, sr, listOfNotNull(
                v("bass").takeIf { it != 0.0 }?.let { Bq.lowShelf(sr, 250.0, it) },
                v("treble").takeIf { it != 0.0 }?.let { Bq.highShelf(sr, 4000.0, it) },
            ), v("volume"))
            EffectType.COMPRESSOR -> Compressor(sr, v("threshold"), v("ratio"), v("attack"), v("release"), v("knee"), v("makeup"))
            EffectType.LIMITER -> Limiter(channels, sr, v("ceiling"), v("release"), v("boost"))
            EffectType.EXPANDER -> Expander(sr, v("threshold"), v("ratio"), v("release"))
            EffectType.MULTIBAND -> MultibandCompressor(channels, sr, v("low_cross"), v("high_cross"),
                doubleArrayOf(v("low_threshold"), v("mid_threshold"), v("high_threshold")), v("ratio"), v("makeup"))
            EffectType.AMPLIFY -> Gain(v("gain"))
            EffectType.NORMALIZE -> if (v("remove_dc") >= 0.5) ProcessorChain(listOf(DcBlocker(channels), Gain(v("applied")))) else Gain(v("applied"))
            EffectType.LOUDNESS -> ProcessorChain(listOf(Gain(v("applied")), Limiter(channels, sr, -1.0, 50.0)))
            EffectType.REVERB -> Reverb(channels, sr, v("room") / 100, v("damping") / 100, (v("wet") / 100).toFloat(), (v("dry") / 100).toFloat(), v("width") / 100, v("pre_delay"))
            EffectType.ECHO -> Echo(channels, sr, v("delay"), (v("decay") / 100).toFloat())
            EffectType.DELAY -> StereoDelay(channels, sr, v("delay"), (v("feedback") / 100).toFloat(), (v("mix") / 100).toFloat(), v("ping_pong") >= 0.5)
            EffectType.DISTORTION -> Distortion(channels, sr, v("drive"), v("tone"), (v("mix") / 100).toFloat())
            EffectType.PHASER -> Phaser(channels, sr, v("rate"), v("depth") / 100, (v("feedback") / 100).toFloat(), v("stages").toInt(), (v("mix") / 100).toFloat())
            EffectType.WAHWAH -> WahWah(channels, sr, v("rate"), v("depth") / 100, v("resonance"), v("base"))
            EffectType.TREMOLO -> Tremolo(sr, v("rate"), (v("depth") / 100).toFloat())
            EffectType.CHORUS -> Modulation(channels, sr, v("rate"), 6.0 * v("depth") / 100, v("base_delay"), 0f, (v("mix") / 100).toFloat(), 2)
            EffectType.FLANGER -> Modulation(channels, sr, v("rate"), 4.0 * v("depth") / 100, 0.5, (v("feedback") / 100).toFloat(), (v("mix") / 100).toFloat(), 1)
            EffectType.RING_MOD -> RingMod(sr, v("frequency"), (v("mix") / 100).toFloat())
            EffectType.VOCODER -> Vocoder(sr, v("carrier"), v("bands").toInt(), (v("mix") / 100).toFloat())
            EffectType.INVERT -> Gain(0.0, invert = true)
            EffectType.PITCH_CORRECT -> PitchCorrector(channels, sr, v("key").toInt(), v("scale").toInt(), v("strength") / 100, v("speed"))
            EffectType.STEREO_WIDEN -> StereoWidener((v("width") / 100).toFloat())
            EffectType.SPECTRAL -> SpectralEditor(channels, sr, SpectralBox.decode(spec.data), origin)
        }
    }

    fun chain(specs: List<EffectSpec>, sampleRate: Int, channels: Int, origin: Long = 0): ProcessorChain =
        ProcessorChain(specs.mapNotNull { create(it, sampleRate, channels, origin) })

    fun paramEq(spec: EffectSpec, sr: Int): List<Bq> = buildList {
        val low = spec.value("low_cut")
        if (low > 21) addAll(Eq.cut(sr, low, 2, high = true))
        for (i in 1..3) {
            val g = spec.value("gain$i")
            if (g != 0.0) add(Bq.peaking(sr, spec.value("freq$i"), spec.value("q$i"), g))
        }
        val high = spec.value("high_cut")
        if (high < 19_900) addAll(Eq.cut(sr, high, 2, high = false))
    }

    /** The response curve in dB for drawing an EQ effect (null for non-EQ effects). */
    fun responseDb(spec: EffectSpec, sr: Int, freq: Double): Double? {
        val filters: List<Bq> = when (spec.type) {
            EffectType.GRAPHIC_EQ -> Eq.graphic(sr, DoubleArray(Eq.GRAPHIC_BANDS.size) { spec.value(bandKey(Eq.GRAPHIC_BANDS[it])) })
            EffectType.PARAM_EQ -> paramEq(spec, sr)
            EffectType.HIGH_PASS -> Eq.cut(sr, spec.value("frequency"), spec.value("slope").toInt() + 1, true)
            EffectType.LOW_PASS -> Eq.cut(sr, spec.value("frequency"), spec.value("slope").toInt() + 1, false)
            EffectType.NOTCH -> listOf(Bq.notch(sr, spec.value("frequency"), spec.value("sharpness")))
            EffectType.BASS_TREBLE -> listOfNotNull(
                spec.value("bass").takeIf { it != 0.0 }?.let { Bq.lowShelf(sr, 250.0, it) },
                spec.value("treble").takeIf { it != 0.0 }?.let { Bq.highShelf(sr, 4000.0, it) },
            )
            else -> return null
        }
        return filters.sumOf { it.magnitudeDb(freq, sr) } + if (spec.type == EffectType.BASS_TREBLE) spec.value("volume") else 0.0
    }
}
