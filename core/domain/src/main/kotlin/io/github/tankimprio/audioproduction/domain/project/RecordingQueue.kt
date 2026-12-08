package io.github.tankimprio.audioproduction.domain.project

/**
 * The recording order (blueprint Part 08): top to bottom through the dialogues, and inside a
 * simultaneous dialogue each speaker in turn. Every speaker records their own take.
 */
object RecordingQueue {
    data class Slot(val dialogueId: String, val characterId: String, val dialogueIndex: Int, val speakerIndex: Int)

    data class DialogueSpeakers(val dialogueId: String, val speakerIds: List<String>)

    fun slots(dialogues: List<DialogueSpeakers>): List<Slot> = dialogues.flatMapIndexed { dialogueIndex, dialogue ->
        dialogue.speakerIds.mapIndexed { speakerIndex, characterId ->
            Slot(dialogue.dialogueId, characterId, dialogueIndex, speakerIndex)
        }
    }

    /** Position of a slot, or 0 when it no longer exists (e.g. the dialogue was edited). */
    fun indexOf(slots: List<Slot>, dialogueId: String?, characterId: String?): Int =
        slots.indexOfFirst { it.dialogueId == dialogueId && it.characterId == characterId }.coerceAtLeast(0)

    /** The next slot without a chosen take after [fromIndex], wrapping round; null when all are done. */
    fun nextMissing(slots: List<Slot>, done: Set<Pair<String, String>>, fromIndex: Int): Int? {
        if (slots.isEmpty()) return null
        for (step in 1..slots.size) {
            val index = (fromIndex + step) % slots.size
            val slot = slots[index]
            if ((slot.dialogueId to slot.characterId) !in done) return index
        }
        return null
    }

    fun firstMissing(slots: List<Slot>, done: Set<Pair<String, String>>): Int? =
        slots.indexOfFirst { (it.dialogueId to it.characterId) !in done }.takeIf { it >= 0 }
}

/** Take numbering: Take 01, 02, … never reused, so a retake never overwrites an earlier take (Part 09). */
object TakeNumbering {
    fun next(existingNumbers: Collection<Int>): Int = (existingNumbers.maxOrNull() ?: 0) + 1
}
