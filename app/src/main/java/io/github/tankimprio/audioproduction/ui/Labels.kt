package io.github.tankimprio.audioproduction.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.domain.project.AgeGroup
import io.github.tankimprio.audioproduction.domain.project.CharacterRole
import io.github.tankimprio.audioproduction.domain.project.DialogueMode
import io.github.tankimprio.audioproduction.domain.project.Gender
import io.github.tankimprio.audioproduction.domain.project.Numbering
import io.github.tankimprio.audioproduction.domain.project.ProjectSort
import io.github.tankimprio.audioproduction.domain.project.ProjectType

/** Display names for stored choices. The database holds storage IDs, so wording can change freely. */
@Composable
fun ProjectType.label(): String = stringResource(
    when (this) {
        ProjectType.ANIMATION -> R.string.type_animation
        ProjectType.DRAMA -> R.string.type_drama
        ProjectType.COMEDY -> R.string.type_comedy
        ProjectType.PODCAST -> R.string.type_podcast
        ProjectType.OTHER -> R.string.type_other
    },
)

@Composable
fun Gender.label(): String = stringResource(
    when (this) {
        Gender.MALE -> R.string.gender_male
        Gender.FEMALE -> R.string.gender_female
        Gender.OTHER -> R.string.gender_other
    },
)

@Composable
fun AgeGroup.label(): String = stringResource(
    when (this) {
        AgeGroup.CHILD -> R.string.age_child
        AgeGroup.TEENAGER -> R.string.age_teenager
        AgeGroup.YOUNG -> R.string.age_young
        AgeGroup.ADULT -> R.string.age_adult
        AgeGroup.MIDDLE_AGED -> R.string.age_middle_aged
        AgeGroup.ELDERLY -> R.string.age_elderly
    },
)

@Composable
fun CharacterRole.label(): String = stringResource(
    when (this) {
        CharacterRole.MAIN -> R.string.role_main
        CharacterRole.SUPPORTING -> R.string.role_supporting
        CharacterRole.NARRATOR -> R.string.role_narrator
        CharacterRole.OTHER -> R.string.role_other
    },
)

@Composable
fun DialogueMode.label(): String = stringResource(
    when (this) {
        DialogueMode.SINGLE -> R.string.mode_single
        DialogueMode.SIMULTANEOUS -> R.string.mode_simultaneous
    },
)

@Composable
fun ProjectSort.label(): String = stringResource(
    when (this) {
        ProjectSort.LAST_EDITED -> R.string.sort_last_edited
        ProjectSort.NAME -> R.string.sort_name
        ProjectSort.CREATED -> R.string.sort_created
    },
)

/** "Scene 03" or "Scene 03 · The Wedding". */
@Composable
fun sceneLabel(position: Int, title: String): String {
    val number = stringResource(R.string.scene_number, Numbering.label(position))
    // A title that only repeats the number ("Scene 01") is shown once.
    val same = title.isBlank() || title.trim().equals(number, ignoreCase = true) ||
        title.trim().equals("Scene ${Numbering.label(position)}", ignoreCase = true)
    return if (same) number else stringResource(R.string.scene_number_and_title, number, title)
}

@Composable
fun dialogueNumber(position: Int): String = stringResource(R.string.dialogue_number, Numbering.label(position))
