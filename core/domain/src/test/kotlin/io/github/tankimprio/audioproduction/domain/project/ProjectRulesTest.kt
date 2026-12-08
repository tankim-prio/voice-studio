package io.github.tankimprio.audioproduction.domain.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NameRulesTest {
    @Test
    fun cleanTrimsAndCollapsesSpaces() {
        assertEquals("Kuddus Bhai", NameRules.clean("  Kuddus \t  Bhai \n"))
    }

    @Test
    fun emptyAndTooLongNamesAreRejected() {
        assertEquals(NameRules.Problem.EMPTY, NameRules.problem("   "))
        assertEquals(NameRules.Problem.TOO_LONG, NameRules.problem("a".repeat(61)))
        assertNull(NameRules.problem("a".repeat(60)))
        assertNull(NameRules.problem("পারিবারিক গল্প"))
    }

    @Test
    fun banglaLengthCountsCharactersNotBytes() {
        // 60 Bangla letters are allowed even though each is several bytes in UTF-8.
        assertNull(NameRules.problem("ক".repeat(60)))
    }

    @Test
    fun initialsUseTwoWordsAndKeepBanglaSignsWhole() {
        assertEquals("KB", NameRules.initials("Kuddus Bhai"))
        assertEquals("R", NameRules.initials("rafi"))
        assertEquals("রা", NameRules.initials("রাফি"))
        assertEquals("কুমি", NameRules.initials("কুদ্দুস মিম"))
        assertEquals("চাঁ", NameRules.initials("চাঁদ"))
        assertEquals("?", NameRules.initials("   "))
    }

    @Test
    fun copyNameStaysWithinTheLimit() {
        assertEquals("The Wedding (copy)", NameRules.copyName("The Wedding", "(copy)"))
        val long = NameRules.copyName("x".repeat(60), "(copy)")
        assertTrue(long.endsWith(" (copy)"))
        assertTrue(NameRules.isValid(long))
    }

    @Test
    fun optionalTextIsCutNotRejected() {
        assertEquals("abc", NameRules.cleanOptional("  abc  ", 10))
        assertEquals(10, NameRules.cleanOptional("a".repeat(50), 10).length)
    }
}

class NumberingTest {
    @Test
    fun labelsAreTwoDigitsFromOne() {
        assertEquals("01", Numbering.label(0))
        assertEquals("09", Numbering.label(8))
        assertEquals("10", Numbering.label(9))
        assertEquals("100", Numbering.label(99))
    }
}

class OrderingTest {
    private val items = listOf("A", "B", "C")

    @Test
    fun movesUpAndDown() {
        assertEquals(listOf("B", "A", "C"), Ordering.moveUp(items, 1))
        assertEquals(listOf("A", "C", "B"), Ordering.moveDown(items, 1))
        assertEquals(listOf("B", "C", "A"), Ordering.move(items, 0, 2))
    }

    @Test
    fun movesPastTheEndsChangeNothing() {
        assertEquals(items, Ordering.moveUp(items, 0))
        assertEquals(items, Ordering.moveDown(items, 2))
        assertEquals(items, Ordering.move(items, 5, 0))
    }
}

class DialogueRulesTest {
    @Test
    fun singleNeedsExactlyOneSpeaker() {
        assertEquals(DialogueRules.Problem.NO_SPEAKER, DialogueRules.problem(DialogueMode.SINGLE, emptyList()))
        assertNull(DialogueRules.problem(DialogueMode.SINGLE, listOf("rafi")))
        assertEquals(
            DialogueRules.Problem.TOO_MANY_FOR_SINGLE,
            DialogueRules.problem(DialogueMode.SINGLE, listOf("rafi", "mim")),
        )
    }

    @Test
    fun simultaneousNeedsTwoDifferentSpeakers() {
        assertEquals(
            DialogueRules.Problem.NEEDS_TWO_SPEAKERS,
            DialogueRules.problem(DialogueMode.SIMULTANEOUS, listOf("mim", "mim")),
        )
        assertNull(DialogueRules.problem(DialogueMode.SIMULTANEOUS, listOf("mim", "rafi")))
        assertNull(DialogueRules.problem(DialogueMode.SIMULTANEOUS, listOf("mim", "rafi", "tuhin")))
    }

    @Test
    fun toggleReplacesForSingleAndAddsOrRemovesForSimultaneous() {
        assertEquals(listOf("tuhin"), DialogueRules.toggle(DialogueMode.SINGLE, listOf("rafi"), "tuhin"))
        assertEquals(listOf("mim", "rafi"), DialogueRules.toggle(DialogueMode.SIMULTANEOUS, listOf("mim"), "rafi"))
        assertEquals(listOf("rafi"), DialogueRules.toggle(DialogueMode.SIMULTANEOUS, listOf("mim", "rafi"), "mim"))
    }

    @Test
    fun switchingToSingleKeepsTheFirstSpeaker() {
        assertEquals(listOf("mim"), DialogueRules.switchMode(DialogueMode.SINGLE, listOf("mim", "rafi")))
        assertEquals(listOf("mim"), DialogueRules.switchMode(DialogueMode.SIMULTANEOUS, listOf("mim")))
    }

    @Test
    fun everySpeakerNeedsATake() {
        // Blueprint example: Rafi, Tuhin, Kuddus Bhai single + Mim and Rafi together = 5 takes.
        assertEquals(5, DialogueRules.requiredTakes(listOf(1, 1, 1, 2)))
    }
}

class StatusRulesTest {
    @Test
    fun sceneStatusFollowsDialoguesAndConfirmation() {
        assertEquals(WorkStatus.DRAFT, StatusRules.sceneStatus(dialogueCount = 0, confirmed = false))
        assertEquals(WorkStatus.IN_PROGRESS, StatusRules.sceneStatus(dialogueCount = 3, confirmed = false))
        assertEquals(WorkStatus.COMPLETED, StatusRules.sceneStatus(dialogueCount = 3, confirmed = true))
    }

    @Test
    fun projectStatusFollowsItsScenes() {
        assertEquals(WorkStatus.DRAFT, StatusRules.projectStatus(emptyList(), characterCount = 0))
        assertEquals(WorkStatus.IN_PROGRESS, StatusRules.projectStatus(emptyList(), characterCount = 2))
        assertEquals(WorkStatus.IN_PROGRESS, StatusRules.projectStatus(listOf(WorkStatus.DRAFT), characterCount = 0))
        assertEquals(
            WorkStatus.IN_PROGRESS,
            StatusRules.projectStatus(listOf(WorkStatus.COMPLETED, WorkStatus.IN_PROGRESS), characterCount = 2),
        )
        assertEquals(
            WorkStatus.COMPLETED,
            StatusRules.projectStatus(listOf(WorkStatus.COMPLETED, WorkStatus.COMPLETED), characterCount = 2),
        )
    }

    @Test
    fun storageIdsRoundTripAndUnknownValuesAreSafe() {
        WorkStatus.entries.forEach { assertEquals(it, WorkStatus.fromStorageId(it.storageId)) }
        ProjectType.entries.forEach { assertEquals(it, ProjectType.fromStorageId(it.storageId)) }
        AgeGroup.entries.forEach { assertEquals(it, AgeGroup.fromStorageId(it.storageId)) }
        assertEquals(WorkStatus.DRAFT, WorkStatus.fromStorageId("unknown"))
        assertEquals(DialogueMode.SINGLE, DialogueMode.fromStorageId(null))
    }
}

class ProjectListRulesTest {
    private val projects = listOf(
        ProjectListItem("1", "Family Animation", "Rafi and Mim", createdAt = 100, updatedAt = 300),
        ProjectListItem("2", "comedy series", "", createdAt = 300, updatedAt = 200),
        ProjectListItem("3", "The Wedding Invitation", "animation", createdAt = 200, updatedAt = 100),
    )

    private fun ids(query: String, sort: ProjectSort) =
        ProjectListRules.filterAndSort(projects, query, sort) { it }.map { it.id }

    @Test
    fun sortsByLastEditedNameAndCreated() {
        assertEquals(listOf("1", "2", "3"), ids("", ProjectSort.LAST_EDITED))
        assertEquals(listOf("2", "1", "3"), ids("", ProjectSort.NAME))
        assertEquals(listOf("2", "3", "1"), ids("", ProjectSort.CREATED))
    }

    @Test
    fun searchMatchesNameOrDescriptionIgnoringCase() {
        assertEquals(listOf("1", "3"), ids("ANIMATION", ProjectSort.LAST_EDITED))
        assertEquals(listOf("1"), ids("  mim ", ProjectSort.LAST_EDITED))
        assertEquals(emptyList<String>(), ids("podcast", ProjectSort.LAST_EDITED))
    }
}
