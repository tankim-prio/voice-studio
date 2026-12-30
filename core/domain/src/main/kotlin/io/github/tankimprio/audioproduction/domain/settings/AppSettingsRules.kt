package io.github.tankimprio.audioproduction.domain.settings

/**
 * Global day/night theme (blueprint Part 03 and Part 16).
 * SYSTEM is only the first-launch state: the sun/moon toggle always stores an explicit choice.
 */
enum class ThemeMode {
    SYSTEM,
    DAY,
    NIGHT,
    ;

    /** The sun/moon toggle: from whatever is on screen now to the opposite theme. */
    fun toggled(currentlyNight: Boolean): ThemeMode = if (currentlyNight) DAY else NIGHT

    companion object {
        fun fromStored(value: String?): ThemeMode = entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

/**
 * Interface language (blueprint Part 16): English, Bangla, or Default (follow the phone;
 * any language other than Bangla falls back to English). User content is never translated.
 */
enum class AppLanguage(val tag: String?) {
    SYSTEM(null),
    ENGLISH("en"),
    BANGLA("bn"),
    ;

    companion object {
        fun fromTag(tag: String?): AppLanguage {
            if (tag.isNullOrBlank()) return SYSTEM
            val language = tag.substringBefore('-').substringBefore('_').lowercase()
            return entries.firstOrNull { it.tag == language } ?: SYSTEM
        }
    }
}

/**
 * The three text sizes the owner chose for Settings (Small / Medium / Large). Stored as a percent, so
 * older saved values still work: they show as the nearest of the three.
 */
enum class TextSize(val percent: Int) {
    SMALL(90),
    MEDIUM(100),
    LARGE(120),
    ;

    companion object {
        fun fromPercent(percent: Int?): TextSize =
            if (percent == null) MEDIUM else entries.minBy { kotlin.math.abs(it.percent - percent) }
    }
}

/**
 * App-wide text size in percent (blueprint Part 16 and Part 41): 85–140 %, default 100 %.
 * It multiplies the phone's own font size, so the phone's accessibility setting is respected too.
 */
object TextScale {
    const val MIN_PERCENT = 85
    const val MAX_PERCENT = 140
    const val DEFAULT_PERCENT = 100
    const val STEP_PERCENT = 5

    fun coerce(percent: Int): Int = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)

    /** A stored value that is missing or out of range falls back safely instead of breaking the layout. */
    fun fromStored(percent: Int?): Int = if (percent == null) DEFAULT_PERCENT else coerce(percent)

    fun increase(percent: Int): Int = coerce(snap(percent) + STEP_PERCENT)

    fun decrease(percent: Int): Int = coerce(snap(percent) - STEP_PERCENT)

    fun canIncrease(percent: Int): Boolean = coerce(percent) < MAX_PERCENT

    fun canDecrease(percent: Int): Boolean = coerce(percent) > MIN_PERCENT

    /** Multiplier applied to the phone's font scale. */
    fun factor(percent: Int): Float = coerce(percent) / 100f

    private fun snap(percent: Int): Int = coerce(percent) / STEP_PERCENT * STEP_PERCENT
}
