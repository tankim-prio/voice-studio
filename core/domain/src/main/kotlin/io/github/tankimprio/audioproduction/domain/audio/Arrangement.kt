package io.github.tankimprio.audioproduction.domain.audio

/**
 * Automatic arrangement (blueprint Part 10, CLAUDE.md §1) — the core rule of Project Studio:
 *  - dialogues play in order; each group starts at the previous group's end + gap (default 0);
 *  - a Single group lasts as long as its clip;
 *  - a Simultaneous group starts all its clips together (each on its own track) and lasts as long as the
 *    longest clip (plus any small timing offset the user gave a clip).
 * Everything is in samples, never rounded seconds.
 */
object AutoArranger {
    /** One speaker's clip inside a dialogue group. [lengthSamples] is the length after any trimming. */
    data class ClipInput(val id: String, val lengthSamples: Long, val offsetSamples: Long = 0)

    data class PlacedClip(val id: String, val groupIndex: Int, val start: Long, val end: Long) {
        val length: Long get() = end - start
    }

    data class PlacedGroup(val index: Int, val start: Long, val end: Long)

    data class Result(val clips: List<PlacedClip>, val groups: List<PlacedGroup>, val totalSamples: Long) {
        fun clip(id: String): PlacedClip? = clips.firstOrNull { it.id == id }
    }

    /**
     * @param groups clips per dialogue, in dialogue order. A dialogue without recorded clips is skipped
     *   (it adds no time and no gap), so a preview with missing takes still plays in order.
     */
    fun arrange(groups: List<List<ClipInput>>, gapSamples: Long): Result {
        require(gapSamples >= 0) { "Gap cannot be negative" }
        val placed = mutableListOf<PlacedClip>()
        val placedGroups = mutableListOf<PlacedGroup>()
        var cursor = 0L
        var first = true
        groups.forEachIndexed { index, clips ->
            val usable = clips.filter { it.lengthSamples > 0 }
            if (usable.isEmpty()) return@forEachIndexed
            val start = if (first) 0L else cursor + gapSamples
            first = false
            var end = start
            usable.forEach { clip ->
                val clipStart = start + clip.offsetSamples.coerceAtLeast(0)
                val clipEnd = clipStart + clip.lengthSamples
                placed += PlacedClip(clip.id, index, clipStart, clipEnd)
                if (clipEnd > end) end = clipEnd
            }
            placedGroups += PlacedGroup(index, start, end)
            cursor = end
        }
        return Result(placed, placedGroups, cursor)
    }
}

/** Dialogue gap choices (blueprint Part 10: default 0.00 s, 0.10, 0.20, custom). */
object GapRules {
    const val DEFAULT_MS = 0L
    const val MAX_MS = 5_000L
    val PRESETS_MS = listOf(0L, 100L, 200L, 500L)

    fun clamp(ms: Long): Long = ms.coerceIn(0L, MAX_MS)

    /** "0.00 s" style text used everywhere a gap is shown. */
    fun format(ms: Long): String = String.format(java.util.Locale.ROOT, "%.2f s", ms / 1000.0)
}

/** Timing offset for a clip inside a simultaneous group: 0 … 2 s after the group start. */
object OffsetRules {
    const val MAX_MS = 2_000L
    fun clamp(ms: Long): Long = ms.coerceIn(0L, MAX_MS)
}

/** Clock text for durations and the timeline ruler: "0:03.2", "12:05.0". */
object TimeText {
    fun of(samples: Long, sampleRate: Int = StudioAudio.SAMPLE_RATE, tenths: Boolean = true): String {
        val totalTenths = (samples.coerceAtLeast(0) * 10 + sampleRate / 2) / sampleRate
        val minutes = totalTenths / 600
        val seconds = (totalTenths / 10) % 60
        return if (tenths) {
            "%d:%02d.%d".format(java.util.Locale.ROOT, minutes, seconds, totalTenths % 10)
        } else {
            "%d:%02d".format(java.util.Locale.ROOT, minutes, seconds)
        }
    }
}
