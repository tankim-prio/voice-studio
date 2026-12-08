package io.github.tankimprio.audioproduction.domain.project

import java.util.Locale

/** Rules for user-typed names (projects, characters, scenes). User text is kept as typed, only tidied. */
object NameRules {
    const val MAX_NAME_LENGTH = 60
    const val MAX_DESCRIPTION_LENGTH = 200
    const val MAX_SCRIPT_LENGTH = 2000

    enum class Problem { EMPTY, TOO_LONG }

    /** Trims and collapses runs of spaces, tabs and line breaks into one space. */
    fun clean(name: String): String = name.trim().replace(Regex("\\s+"), " ")

    fun problem(name: String): Problem? {
        val cleaned = clean(name)
        return when {
            cleaned.isEmpty() -> Problem.EMPTY
            cleaned.codePointCount(0, cleaned.length) > MAX_NAME_LENGTH -> Problem.TOO_LONG
            else -> null
        }
    }

    fun isValid(name: String): Boolean = problem(name) == null

    /** Name for a duplicate, e.g. "The Wedding (copy)", shortened so it never exceeds the limit. */
    fun copyName(original: String, suffix: String): String {
        val tail = " " + clean(suffix)
        val room = (MAX_NAME_LENGTH - tail.codePointCount(0, tail.length)).coerceAtLeast(1)
        val base = clean(original)
        val cut = if (base.codePointCount(0, base.length) <= room) base else base.substring(0, base.offsetByCodePoints(0, room)).trim()
        return cut + tail
    }

    /** Optional text (description, script): trimmed and cut to the limit, never rejected. */
    fun cleanOptional(text: String, maxLength: Int): String {
        val trimmed = text.trim()
        return if (trimmed.length <= maxLength) trimmed else trimmed.substring(0, maxLength).trim()
    }

    /**
     * Up to two letters for an avatar when a character has no photo ("Kuddus Bhai" → "KB", "রাফি" → "রা").
     * Keeps a letter and its signs together, so Bangla vowel signs are never split off.
     */
    fun initials(name: String): String {
        val words = clean(name).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return "?"
        val picked = if (words.size >= 2) {
            firstGrapheme(words[0]) + firstGrapheme(words[1])
        } else {
            firstGrapheme(words[0])
        }
        return picked.uppercase(Locale.ROOT)
    }

    /**
     * The first letter together with the signs attached to it (Bangla vowel signs, hasanta, chandrabindu,
     * accents, joiners). Written by hand because java.text.BreakIterator splits Bangla vowel signs on
     * older Java versions, so the result would differ between the build machine and phones.
     */
    private fun firstGrapheme(word: String): String {
        if (word.isEmpty()) return word
        var end = Character.charCount(word.codePointAt(0))
        while (end < word.length) {
            val next = word.codePointAt(end)
            if (!isAttachedSign(next)) break
            end += Character.charCount(next)
        }
        return word.substring(0, end)
    }

    private fun isAttachedSign(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> codePoint == 0x200C || codePoint == 0x200D // zero-width non-joiner / joiner
    }
}

/** Automatic numbering: Scene 01, Dialogue 01 … (blueprint Parts 07 and 08). */
object Numbering {
    /** 1 → "01", 9 → "09", 10 → "10", 120 → "120". Position is 0-based. */
    fun label(position: Int): String = (position + 1).toString().padStart(2, '0')
}

/** Moving one item up or down in an ordered list (arrow reordering). */
object Ordering {
    fun <T> moveUp(items: List<T>, index: Int): List<T> = move(items, index, index - 1)

    fun <T> moveDown(items: List<T>, index: Int): List<T> = move(items, index, index + 1)

    fun <T> move(items: List<T>, from: Int, to: Int): List<T> {
        if (from !in items.indices || to !in items.indices || from == to) return items
        val result = items.toMutableList()
        val item = result.removeAt(from)
        result.add(to, item)
        return result
    }
}

/**
 * Speaker rules for one dialogue (blueprint Part 08):
 * Single = exactly one speaker; Simultaneous = two or more different speakers.
 */
object DialogueRules {
    enum class Problem { NO_SPEAKER, NEEDS_TWO_SPEAKERS, TOO_MANY_FOR_SINGLE }

    fun problem(mode: DialogueMode, speakerIds: List<String>): Problem? {
        val distinct = speakerIds.distinct()
        return when {
            distinct.isEmpty() -> Problem.NO_SPEAKER
            mode == DialogueMode.SINGLE && distinct.size > 1 -> Problem.TOO_MANY_FOR_SINGLE
            mode == DialogueMode.SIMULTANEOUS && distinct.size < 2 -> Problem.NEEDS_TWO_SPEAKERS
            else -> null
        }
    }

    /** Tapping a character chip: Single replaces the speaker, Simultaneous adds or removes it (order kept). */
    fun toggle(mode: DialogueMode, selected: List<String>, characterId: String): List<String> = when (mode) {
        DialogueMode.SINGLE -> listOf(characterId)
        DialogueMode.SIMULTANEOUS ->
            if (characterId in selected) selected - characterId else selected + characterId
    }

    /** Switching mode keeps what fits: Single keeps only the first chosen speaker. */
    fun switchMode(newMode: DialogueMode, selected: List<String>): List<String> = when (newMode) {
        DialogueMode.SINGLE -> selected.take(1)
        DialogueMode.SIMULTANEOUS -> selected.distinct()
    }

    /** Each speaker in a dialogue needs their own take, so this is the number of takes to record. */
    fun requiredTakes(speakerCountsPerDialogue: List<Int>): Int = speakerCountsPerDialogue.sum()
}

/** Status shown on scenes and projects until recording and confirmation exist. */
object StatusRules {
    /**
     * A scene with no dialogues is a Draft. Once it has dialogues it is In Progress.
     * Completed is set only when the user confirms the finished scene (automatic timeline step).
     */
    fun sceneStatus(dialogueCount: Int, confirmed: Boolean): WorkStatus = when {
        confirmed -> WorkStatus.COMPLETED
        dialogueCount > 0 -> WorkStatus.IN_PROGRESS
        else -> WorkStatus.DRAFT
    }

    /** A project is Completed when it has scenes and all of them are Completed. */
    fun projectStatus(sceneStatuses: List<WorkStatus>, characterCount: Int): WorkStatus = when {
        sceneStatuses.isNotEmpty() && sceneStatuses.all { it == WorkStatus.COMPLETED } -> WorkStatus.COMPLETED
        sceneStatuses.isNotEmpty() || characterCount > 0 -> WorkStatus.IN_PROGRESS
        else -> WorkStatus.DRAFT
    }
}

/** My Projects sorting (blueprint Part 05): last edited, name, date created. */
enum class ProjectSort { LAST_EDITED, NAME, CREATED }

data class ProjectListItem(
    val id: String,
    val name: String,
    val description: String,
    val createdAt: Long,
    val updatedAt: Long,
)

object ProjectListRules {
    fun <T> filterAndSort(
        items: List<T>,
        query: String,
        sort: ProjectSort,
        key: (T) -> ProjectListItem,
    ): List<T> {
        val needle = NameRules.clean(query).lowercase(Locale.ROOT)
        val filtered = if (needle.isEmpty()) {
            items
        } else {
            items.filter {
                val item = key(it)
                item.name.lowercase(Locale.ROOT).contains(needle) ||
                    item.description.lowercase(Locale.ROOT).contains(needle)
            }
        }
        return when (sort) {
            ProjectSort.LAST_EDITED -> filtered.sortedByDescending { key(it).updatedAt }
            ProjectSort.CREATED -> filtered.sortedByDescending { key(it).createdAt }
            ProjectSort.NAME -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { key(it).name })
        }
    }
}
