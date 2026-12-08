package io.github.tankimprio.audioproduction.domain.project

/**
 * Choices from the blueprint (Parts 05–08). Each value has a stable [storageId] that is written to the
 * database; display names come from string resources, so renaming a label never breaks saved data.
 */
enum class ProjectType(val storageId: String) {
    ANIMATION("animation"),
    DRAMA("drama"),
    COMEDY("comedy"),
    PODCAST("podcast"),
    OTHER("other"),
    ;

    companion object {
        fun fromStorageId(id: String?): ProjectType = entries.firstOrNull { it.storageId == id } ?: OTHER
    }
}

enum class Gender(val storageId: String) {
    MALE("male"),
    FEMALE("female"),
    OTHER("other"),
    ;

    companion object {
        fun fromStorageId(id: String?): Gender = entries.firstOrNull { it.storageId == id } ?: OTHER
    }
}

/** Age groups are metadata only in V1: the app does not change a voice's real age or gender. */
enum class AgeGroup(val storageId: String) {
    CHILD("child"),
    TEENAGER("teenager"),
    YOUNG("young"),
    ADULT("adult"),
    MIDDLE_AGED("middle_aged"),
    ELDERLY("elderly"),
    ;

    companion object {
        fun fromStorageId(id: String?): AgeGroup = entries.firstOrNull { it.storageId == id } ?: ADULT
    }
}

enum class CharacterRole(val storageId: String) {
    MAIN("main"),
    SUPPORTING("supporting"),
    NARRATOR("narrator"),
    OTHER("other"),
    ;

    companion object {
        fun fromStorageId(id: String?): CharacterRole = entries.firstOrNull { it.storageId == id } ?: OTHER
    }
}

/** Single: one speaker. Simultaneous: two or more speakers who talk at the same time (same start point). */
enum class DialogueMode(val storageId: String) {
    SINGLE("single"),
    SIMULTANEOUS("simultaneous"),
    ;

    companion object {
        fun fromStorageId(id: String?): DialogueMode = entries.firstOrNull { it.storageId == id } ?: SINGLE
    }
}

/** Draft / In Progress / Completed for projects and scenes (blueprint Parts 05 and 07). */
enum class WorkStatus(val storageId: String) {
    DRAFT("draft"),
    IN_PROGRESS("in_progress"),
    COMPLETED("completed"),
    ;

    companion object {
        fun fromStorageId(id: String?): WorkStatus = entries.firstOrNull { it.storageId == id } ?: DRAFT
    }
}
