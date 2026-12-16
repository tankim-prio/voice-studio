package io.github.tankimprio.audioproduction.ui.screens.project

import androidx.compose.foundation.background
import io.github.tankimprio.audioproduction.ui.components.WorkProgress
import io.github.tankimprio.audioproduction.domain.project.WorkStatus
import io.github.tankimprio.audioproduction.audio.FileChoice
import io.github.tankimprio.audioproduction.audio.Exporter
import io.github.tankimprio.audioproduction.audio.ExportFormat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.net.Uri
import io.github.tankimprio.audioproduction.audio.SceneAudio
import androidx.compose.material3.IconButton
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import io.github.tankimprio.audioproduction.data.SpeakerSlot
import io.github.tankimprio.audioproduction.domain.audio.TimeText
import io.github.tankimprio.audioproduction.ui.components.PhotoAvatar
import io.github.tankimprio.audioproduction.ui.components.SectionHeader
import io.github.tankimprio.audioproduction.ui.screens.record.takeNumber
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlinx.coroutines.launch

/**
 * Scene Dashboard (blueprint Parts 08–10): progress, Record / Timeline / Export, and the numbered
 * dialogues with each speaker's take status. Tapping a speaker opens the recorder at that speaker.
 */
@Composable
fun SceneScreen(
    sceneId: String,
    onOpenCharacters: (projectId: String) -> Unit,
    onRecord: (dialogueId: String?, characterId: String?) -> Unit,
    onOpenTimeline: () -> Unit,
    onGone: () -> Unit,
) {
    val container = LocalAppContainer.current
    val repository = container.projects
    val loadedScene = rememberLoaded(sceneId) { repository.scene(sceneId) }
    val dialogues = rememberLoaded(sceneId) { repository.dialogues(sceneId) }?.value
    val loadedCharacters = rememberLoaded(sceneId) { repository.charactersForScene(sceneId) }
    val timeline = rememberLoaded(sceneId) { container.takes.timeline(sceneId) }?.value
    val player = container.player
    val playerState by player.state.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { onDispose { player.stop() } }
    val exporter = container.exporter
    val exportStatus by exporter.status.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { exporter.clear() }
    // The scene's name for the saved file's metadata, set when ⬇ is pressed (the callback is not composable).
    val saveLabel = remember { mutableStateOf("") }
    val saveWav = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.WAV.mime)) { uri: Uri? ->
        val t = timeline
        if (uri != null && t != null) {
            exporter.exportSceneAs(t, uri, FileChoice(ExportFormat.WAV, 24), saveLabel.value)
        }
    }
    val characters = loadedCharacters?.value.orEmpty()

    var showCreate by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deletingScene by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var pendingSave by remember { mutableStateOf<PendingSave?>(null) }

    if (loadedScene == null) return
    val scene = loadedScene.value
    if (scene == null) {
        LaunchedEffect(Unit) { onGone() }
        return
    }
    val names = characters.associate { it.id to it.name }
    val label = sceneLabel(scene.position, scene.title)
    val slotsByDialogue = timeline?.dialogues?.associate { it.id to it.speakers }.orEmpty()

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
                    // A rendered scene: play the final audio, or save it straight away as WAV (owner's decision).
                    val done = timeline?.takeIf { it.scene.confirmed && it.scene.status == WorkStatus.COMPLETED }
                    val rendered = done?.scene?.render?.takeIf { it.isFile }
                    if (done != null && rendered != null) {
                        val key = "result:${scene.id}"
                        val playingScene = playerState.playing && playerState.key == key
                        IconButton(onClick = { player.toggle(key) { SceneAudio.openFile(rendered) ?: error("Missing scene file") } }) {
                            Icon(
                                if (playingScene) StudioIcons.Pause else StudioIcons.Play,
                                contentDescription = stringResource(if (playingScene) R.string.cd_pause_scene else R.string.cd_play_scene),
                            )
                        }
                        IconButton(
                            onClick = {
                                player.pause()
                                exporter.clear()
                                saveLabel.value = label
                                saveWav.launch(Exporter.fileName("${done.projectName} - $label", ExportFormat.WAV))
                            },
                            enabled = exportStatus !is Exporter.Status.Working,
                        ) {
                            Icon(StudioIcons.Download, contentDescription = stringResource(R.string.cd_save_scene_wav))
                        }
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
                when (val st = exportStatus) {
                    is Exporter.Status.Working -> WorkProgress(stringResource(R.string.export_working), st.fraction, Modifier.padding(top = 8.dp))
                    is Exporter.Status.Done -> Text(
                        "✓ " + stringResource(R.string.result_saved, "WAV"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioTheme.colors.successText,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Exporter.Status.Failed -> Text(
                        stringResource(R.string.export_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioTheme.colors.dangerText,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    else -> Unit
                }
                val list = dialogues.orEmpty()
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(list.size.toString(), stringResource(R.string.scene_stat_dialogues), Modifier.weight(1f))
                    StatTile(list.flatMap { it.speakerIds }.distinct().size.toString(), stringResource(R.string.scene_stat_speakers), Modifier.weight(1f))
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(
                        "${timeline?.recordedTakes ?: 0}/${timeline?.requiredTakes ?: DialogueRules.requiredTakes(list.map { it.speakerIds.size })}",
                        stringResource(R.string.scene_stat_recorded),
                        Modifier.weight(1f),
                    )
                    StatTile(
                        TimeText.of(timeline?.arrangement?.totalSamples ?: 0, tenths = false),
                        stringResource(R.string.scene_stat_duration),
                        Modifier.weight(1f),
                    )
                }
                if (timeline != null && timeline.requiredTakes > 0) {
                    LinearProgressIndicator(
                        progress = { timeline.recordedTakes.toFloat() / timeline.requiredTakes },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        color = if (timeline.isComplete) StudioTheme.colors.successText else MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // Main actions: record, timeline and edit (blueprint Part 08 Scene Dashboard).
        if (!dialogues.isNullOrEmpty()) item {
            StudioCard(modifier = Modifier.fillMaxWidth()) {
                val complete = timeline?.isComplete == true
                if (!complete) {
                    RecordActionButton(
                        text = stringResource(
                            if ((timeline?.recordedTakes ?: 0) == 0) R.string.scene_start_recording else R.string.scene_continue_recording,
                        ),
                        onClick = { onRecord(null, null) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = if (complete) 0.dp else 8.dp),
                ) {
                    QuietButton(
                        text = stringResource(R.string.scene_open_timeline),
                        icon = StudioIcons.Timeline,
                        onClick = onOpenTimeline,
                        enabled = (timeline?.recordedTakes ?: 0) > 0,
                        modifier = Modifier.weight(1f),
                    )
                    if (complete) {
                        QuietButton(
                            text = stringResource(R.string.scene_edit),
                            icon = StudioIcons.Edit,
                            onClick = { onRecord(null, null) },
                            modifier = Modifier.weight(1f),
                        )
                    }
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
                SectionHeader(title = stringResource(R.string.scene_dialogues_title))
                // Add sits in the middle of the screen, above the dialogues (owner's decision).
                Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                    QuietButton(
                        text = stringResource(R.string.dialogue_add_short),
                        icon = StudioIcons.Plus,
                        onClick = { showCreate = true },
                    )
                }
            }
        }

        if ((dialogues?.size ?: 0) > 4) item {
            StudioTextField(
                value = query,
                onValueChange = { query = it },
                label = stringResource(R.string.dialogue_search),
            )
        }

        when {
            dialogues == null -> Unit
            dialogues.isEmpty() -> item {
                PlannedNotice(
                    title = stringResource(R.string.dialogue_empty_title),
                    body = stringResource(R.string.dialogue_empty_body),
                )
            }
            else -> {
                val q = query.trim()
                val shown = if (q.isEmpty()) dialogues else dialogues.filter { d ->
                    d.script.contains(q, ignoreCase = true) || d.speakerIds.any { names[it]?.contains(q, ignoreCase = true) == true }
                }
                if (shown.isEmpty()) item {
                    Text(
                        stringResource(R.string.dialogue_search_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // Newest dialogue on top, Dialogue 01 at the bottom (owner's decision); recording keeps 1, 2, 3 ….
                items(shown.asReversed(), key = { it.id }) { dialogue ->
                    DialogueRow(
                        dialogue = dialogue,
                        speakerNames = dialogue.speakerIds.map { names[it] ?: "?" },
                        slots = slotsByDialogue[dialogue.id].orEmpty(),
                        // Shown newest first, so "up" on screen is a later place in the scene.
                        isFirst = dialogue.position == dialogues.lastIndex,
                        isLast = dialogue.position == 0,
                        canReorder = q.isEmpty(),
                        onEdit = { editingId = dialogue.id },
                        onRecord = { characterId -> onRecord(dialogue.id, characterId) },
                        onMove = { up -> container.appScope.launch { repository.moveDialogue(scene.id, dialogue.id, !up) } },
                        onDelete = { deletingId = dialogue.id },
                        playing = playerState.playing && playerState.key == "dialogue:${dialogue.id}",
                        onPlay = timeline?.takeIf { t -> t.dialogues.any { it.id == dialogue.id && it.speakers.any { s -> s.selected != null } } }?.let { t ->
                            { player.toggle("dialogue:${dialogue.id}") { SceneAudio.openDialogue(t, dialogue.id) ?: error("Missing take file") } }
                        },
                    )
                }
            }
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
                    // Removing a speaker who already has takes deletes those takes: ask first.
                    val lost = repository.takesLostBySaving(editing.id, speakers)
                    if (lost > 0) {
                        pendingSave = PendingSave(editing.id, mode, speakers, script, lost)
                        done()
                    } else {
                        repository.saveDialogue(scene.id, editing.id, mode, speakers, script)
                        done()
                        editingId = null
                    }
                }
            },
        )
    }

    pendingSave?.let { pending ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.dialogue_remove_speakers_title),
            message = pluralStringResource(R.plurals.dialogue_remove_speakers_body, pending.lostTakes, pending.lostTakes),
            onConfirm = {
                pendingSave = null
                editingId = null
                container.appScope.launch {
                    repository.saveDialogue(scene.id, pending.dialogueId, pending.mode, pending.speakers, pending.script)
                }
            },
            onDismiss = { pendingSave = null },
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

private data class PendingSave(
    val dialogueId: String,
    val mode: DialogueMode,
    val speakers: List<String>,
    val script: String,
    val lostTakes: Int,
)

/** The red Record button (red is only for Record and Delete). */
@Composable
private fun RecordActionButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.colors.startRecord, contentColor = StudioTheme.colors.onStartRecord),
        shape = MaterialTheme.shapes.medium,
    ) {
        Icon(StudioIcons.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DialogueRow(
    dialogue: Dialogue,
    speakerNames: List<String>,
    slots: List<SpeakerSlot>,
    isFirst: Boolean,
    isLast: Boolean,
    canReorder: Boolean,
    onEdit: () -> Unit,
    onRecord: (characterId: String) -> Unit,
    onMove: (up: Boolean) -> Unit,
    onDelete: () -> Unit,
    /** Plays this dialogue's chosen takes; null until it is recorded. */
    playing: Boolean = false,
    onPlay: (() -> Unit)? = null,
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
            if (onPlay != null) {
                IconButton(onClick = onPlay) {
                    Icon(
                        if (playing) StudioIcons.Pause else StudioIcons.Play,
                        contentDescription = stringResource(if (playing) R.string.cd_pause_dialogue else R.string.cd_play_dialogue, number),
                    )
                }
            }
            // Straight into recording this dialogue: its first speaker still without a take, else the first one.
            (slots.firstOrNull { it.takes.isEmpty() } ?: slots.firstOrNull())?.let { slot ->
                IconButton(onClick = { onRecord(slot.character.id) }) {
                    Icon(StudioIcons.Mic, contentDescription = stringResource(R.string.cd_record_dialogue, number))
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
        // One line per speaker: take status, tap to record (blueprint Part 09).
        if (slots.isNotEmpty()) {
            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                slots.forEach { slot ->
                    SpeakerTakeLine(slot) { onRecord(slot.character.id) }
                }
            }
        }
        if (canReorder && !(isFirst && isLast)) {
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

@Composable
private fun SpeakerTakeLine(slot: SpeakerSlot, onRecord: () -> Unit) {
    val take = slot.selected
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .clickable(role = Role.Button, onClick = onRecord)
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PhotoAvatar(slot.character.photo, NameRules.initials(slot.character.name), size = 28, colorIndex = slot.character.order)
        Text(slot.character.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (take != null) {
            Icon(StudioIcons.Check, contentDescription = null, tint = StudioTheme.colors.successText, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.slot_take_info, takeNumber(take.number), TimeText.of(take.lengthSamples)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(stringResource(R.string.slot_missing), style = MaterialTheme.typography.labelMedium, color = StudioTheme.colors.warningText)
            Icon(StudioIcons.Mic, contentDescription = null, tint = StudioTheme.colors.record, modifier = Modifier.size(18.dp))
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
