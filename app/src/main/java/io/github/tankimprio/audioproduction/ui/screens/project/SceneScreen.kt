package io.github.tankimprio.audioproduction.ui.screens.project

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.Dialogue
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.data.StudioCharacter
import io.github.tankimprio.audioproduction.domain.project.DialogueMode
import io.github.tankimprio.audioproduction.domain.project.DialogueRules
import io.github.tankimprio.audioproduction.domain.project.NameRules
import io.github.tankimprio.audioproduction.domain.project.Numbering
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.ConfirmDeleteDialog
import io.github.tankimprio.audioproduction.ui.components.FormSheet
import io.github.tankimprio.audioproduction.ui.components.MenuAction
import io.github.tankimprio.audioproduction.ui.components.OverflowMenu
import io.github.tankimprio.audioproduction.ui.components.PlannedNotice
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.ReorderButtons
import io.github.tankimprio.audioproduction.ui.components.SingleChoiceChips
import io.github.tankimprio.audioproduction.ui.components.StatusLabel
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.StudioChip
import io.github.tankimprio.audioproduction.ui.components.StudioTextField
import io.github.tankimprio.audioproduction.ui.dialogueNumber
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.label
import io.github.tankimprio.audioproduction.ui.rememberLoaded
import io.github.tankimprio.audioproduction.ui.sceneLabel
import kotlinx.coroutines.launch

/**
 * Scene Dashboard + Dialogue Setup (blueprint Parts 08–09): the scene's numbered dialogues, each with one
 * speaker (Single) or several speaking at the same time (Simultaneous). Recording arrives in the next step.
 */
@Composable
fun SceneScreen(sceneId: String, onOpenCharacters: (projectId: String) -> Unit, onGone: () -> Unit) {
    val container = LocalAppContainer.current
    val repository = container.projects
    val loadedScene = rememberLoaded(sceneId) { repository.scene(sceneId) }
    val dialogues = rememberLoaded(sceneId) { repository.dialogues(sceneId) }?.value
    val loadedCharacters = rememberLoaded(sceneId) { repository.charactersForScene(sceneId) }
    val characters = loadedCharacters?.value.orEmpty()

    var showCreate by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deletingScene by rememberSaveable { mutableStateOf(false) }

    if (loadedScene == null) return
    val scene = loadedScene.value
    if (scene == null) {
        LaunchedEffect(Unit) { onGone() }
        return
    }
    val names = characters.associate { it.id to it.name }
    val label = sceneLabel(scene.position, scene.title)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            StudioCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            label,
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.semantics { heading() },
                        )
                        StatusLabel(scene.status, Modifier.padding(top = 4.dp))
                    }
                    OverflowMenu(
                        actions = listOf(
                            MenuAction(stringResource(R.string.action_rename), StudioIcons.Edit) { renaming = true },
                            MenuAction(stringResource(R.string.action_delete), StudioIcons.Trash, destructive = true) {
                                deletingScene = true
                            },
                        ),
                        contentDescription = stringResource(R.string.cd_more_for, label),
                    )
                }
                val list = dialogues.orEmpty()
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(list.size, stringResource(R.string.scene_stat_dialogues), Modifier.weight(1f))
                    StatTile(list.flatMap { it.speakerIds }.distinct().size, stringResource(R.string.scene_stat_speakers), Modifier.weight(1f))
                    StatTile(
                        DialogueRules.requiredTakes(list.map { it.speakerIds.size }),
                        stringResource(R.string.scene_stat_takes),
                        Modifier.weight(1f),
                    )
                }
            }
        }

        if (loadedCharacters != null) item {
            if (characters.isEmpty()) {
                StudioCard(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.dialogue_needs_characters_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.dialogue_needs_characters_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
                    )
                    QuietButton(
                        text = stringResource(R.string.character_add),
                        icon = StudioIcons.Users,
                        onClick = { onOpenCharacters(scene.projectId) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                ActionButton(
                    text = stringResource(R.string.dialogue_add),
                    onClick = { showCreate = true },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        when {
            dialogues == null -> Unit
            dialogues.isEmpty() -> item {
                PlannedNotice(
                    title = stringResource(R.string.dialogue_empty_title),
                    body = stringResource(R.string.dialogue_empty_body),
                )
            }
            else -> items(dialogues, key = { it.id }) { dialogue ->
                DialogueRow(
                    dialogue = dialogue,
                    speakerNames = dialogue.speakerIds.map { names[it] ?: "?" },
                    isFirst = dialogue.position == 0,
                    isLast = dialogue.position == dialogues.lastIndex,
                    onEdit = { editingId = dialogue.id },
                    onMove = { up -> container.appScope.launch { repository.moveDialogue(scene.id, dialogue.id, up) } },
                    onDelete = { deletingId = dialogue.id },
                )
            }
        }

        item {
            PlannedNotice(
                title = stringResource(R.string.recording_planned_title),
                body = stringResource(R.string.recording_planned_body),
            )
        }
    }

    if (showCreate) {
        DialogueFormSheet(
            initial = null,
            characters = characters,
            onDismiss = { showCreate = false },
            onSave = { mode, speakers, script, done ->
                container.appScope.launch {
                    repository.saveDialogue(scene.id, null, mode, speakers, script)
                    done()
                    showCreate = false
                }
            },
        )
    }

    val editing = dialogues?.firstOrNull { it.id == editingId }
    if (editing != null) {
        DialogueFormSheet(
            initial = editing,
            characters = characters,
            onDismiss = { editingId = null },
            onSave = { mode, speakers, script, done ->
                container.appScope.launch {
                    repository.saveDialogue(scene.id, editing.id, mode, speakers, script)
                    done()
                    editingId = null
                }
            },
        )
    }

    val deleting = dialogues?.firstOrNull { it.id == deletingId }
    if (deleting != null) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.dialogue_delete_title, dialogueNumber(deleting.position)),
            message = stringResource(R.string.dialogue_delete_body),
            onConfirm = {
                deletingId = null
                container.appScope.launch { repository.deleteDialogue(deleting.id) }
            },
            onDismiss = { deletingId = null },
        )
    }

    if (renaming) {
        SceneTitleSheet(
            title = stringResource(R.string.scene_rename_title),
            action = stringResource(R.string.action_save),
            initialTitle = scene.title,
            onDismiss = { renaming = false },
            onSave = { title, done ->
                container.appScope.launch {
                    repository.renameScene(scene.id, title)
                    done()
                    renaming = false
                }
            },
        )
    }

    if (deletingScene) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.scene_delete_title, label),
            message = stringResource(R.string.scene_delete_body),
            onConfirm = {
                deletingScene = false
                container.appScope.launch { repository.deleteScene(scene.id) }
            },
            onDismiss = { deletingScene = false },
        )
    }
}

@Composable
private fun StatTile(value: Int, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(value.toString(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DialogueRow(
    dialogue: Dialogue,
    speakerNames: List<String>,
    isFirst: Boolean,
    isLast: Boolean,
    onEdit: () -> Unit,
    onMove: (up: Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val number = dialogueNumber(dialogue.position)
    StudioCard(modifier = Modifier.fillMaxWidth(), onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    Numbering.label(dialogue.position),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    speakerNames.joinToString(" + "),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.dialogue_row_details, number, dialogue.mode.label()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (dialogue.script.isNotBlank()) {
                    Text(
                        dialogue.script,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            OverflowMenu(
                actions = listOf(
                    MenuAction(stringResource(R.string.action_edit), StudioIcons.Edit, onClick = onEdit),
                    MenuAction(stringResource(R.string.action_delete), StudioIcons.Trash, destructive = true, onClick = onDelete),
                ),
                contentDescription = stringResource(R.string.cd_more_for, number),
            )
        }
        if (!(isFirst && isLast)) {
            ReorderButtons(
                canMoveUp = !isFirst,
                canMoveDown = !isLast,
                onMoveUp = { onMove(true) },
                onMoveDown = { onMove(false) },
                itemName = number,
            )
        }
    }
}

/** Add or edit a dialogue: Single (one speaker) or Simultaneous (two or more), plus optional script text. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogueFormSheet(
    initial: Dialogue?,
    characters: List<StudioCharacter>,
    onDismiss: () -> Unit,
    onSave: (mode: DialogueMode, speakerIds: List<String>, script: String, done: () -> Unit) -> Unit,
) {
    var mode by rememberSaveable { mutableStateOf(initial?.mode ?: DialogueMode.SINGLE) }
    var speakers by rememberSaveable { mutableStateOf(initial?.speakerIds.orEmpty()) }
    var script by rememberSaveable { mutableStateOf(initial?.script.orEmpty()) }
    var triedSave by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    // Characters removed from the project meanwhile are dropped from the selection.
    val validSpeakers = speakers.filter { id -> characters.any { it.id == id } }
    val problem = DialogueRules.problem(mode, validSpeakers)
    val speakerError = when {
        !triedSave || problem == null -> null
        problem == DialogueRules.Problem.NEEDS_TWO_SPEAKERS -> stringResource(R.string.error_needs_two_speakers)
        problem == DialogueRules.Problem.TOO_MANY_FOR_SINGLE -> stringResource(R.string.error_single_one_speaker)
        else -> stringResource(R.string.error_choose_speaker)
    }

    FormSheet(
        title = stringResource(if (initial == null) R.string.dialogue_create_title else R.string.dialogue_edit_title),
        onDismiss = onDismiss,
    ) {
        SingleChoiceChips(
            label = stringResource(R.string.field_dialogue_mode),
            options = DialogueMode.entries,
            selected = mode,
            optionLabel = { it.label() },
            onSelect = {
                mode = it
                speakers = DialogueRules.switchMode(it, validSpeakers)
            },
        )
        Text(
            stringResource(if (mode == DialogueMode.SINGLE) R.string.mode_single_hint else R.string.mode_simultaneous_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.field_speakers),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                characters.forEach { character ->
                    StudioChip(
                        text = character.name,
                        selected = character.id in validSpeakers,
                        onClick = { speakers = DialogueRules.toggle(mode, validSpeakers, character.id) },
                    )
                }
            }
            if (speakerError != null) {
                Text(speakerError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        StudioTextField(
            value = script,
            onValueChange = { script = it },
            label = stringResource(R.string.field_script_optional),
            maxLength = NameRules.MAX_SCRIPT_LENGTH,
            singleLine = false,
            minLines = 3,
        )
        ActionButton(
            text = stringResource(if (initial == null) R.string.dialogue_create_action else R.string.action_save),
            enabled = !saving,
            onClick = {
                triedSave = true
                if (problem == null) {
                    saving = true
                    onSave(mode, validSpeakers, script) { saving = false }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
