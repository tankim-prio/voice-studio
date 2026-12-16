package io.github.tankimprio.audioproduction.domain.audio

/**
 * A clip's manual trim on the scene timeline (owner's request): how many samples are left out at the
 * start and at the end of the take. The take file itself is never changed (CLAUDE.md §4).
 */
data class ClipTrim(val start: Long = 0, val end: Long = 0) {
    val isSet: Boolean get() = start > 0 || end > 0

    /** Samples that remain of a take of [length]. */
    fun keptLength(length: Long): Long = (length - start - end).coerceAtLeast(0)

    /** "start,end" for storage. */
    fun format(): String = "$start,$end"

    companion object {
        /** At least this much of a take always remains (0.1 s), so a clip cannot disappear. */
        const val MIN_KEPT = StudioAudio.SAMPLE_RATE / 10L

        /** A valid trim for a take of [length]: nothing negative, at least [MIN_KEPT] left (or the whole take if shorter). */
        fun coerce(start: Long, end: Long, length: Long): ClipTrim {
            val room = (length - MIN_KEPT).coerceAtLeast(0)
            val s = start.coerceIn(0, room)
            val e = end.coerceIn(0, room - s)
            return ClipTrim(s, e)
        }

        /** Reads [format]'s text; null when it is not a trim. */
        fun parse(text: String?): ClipTrim? {
            val parts = text?.split(',') ?: return null
            if (parts.size != 2) return null
            val s = parts[0].trim().toLongOrNull() ?: return null
            val e = parts[1].trim().toLongOrNull() ?: return null
            return if (s < 0 || e < 0) null else ClipTrim(s, e)
        }
    }
}
