package io.github.tankimprio.audioproduction.ui.screens.project

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import io.github.tankimprio.audioproduction.domain.audio.TimeText
import io.github.tankimprio.audioproduction.domain.project.WorkStatus
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.data.SceneSummary
import io.github.tankimprio.audioproduction.domain.project.NameRules
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.ConfirmDeleteDialog
import io.github.tankimprio.audioproduction.ui.components.FormSheet
import io.github.tankimprio.audioproduction.ui.components.IconBadge
import io.github.tankimprio.audioproduction.ui.components.MenuAction
import io.github.tankimprio.audioproduction.ui.components.OverflowMenu
import io.github.tankimprio.audioproduction.ui.components.PlannedNotice
import io.github.tankimprio.audioproduction.ui.components.ReorderButtons
import io.github.tankimprio.audioproduction.ui.components.StatusLabel
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.StudioTextField
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.rememberLoaded
import io.github.tankimprio.audioproduction.ui.sceneLabel
import kotlinx.coroutines.launch

/** Scene Management (blueprint Part 08): auto-numbered scenes, reorder, rename, duplicate, delete. */
@Composable
fun ScenesScreen(projectId: String, onOpenScene: (String) -> Unit) {
    val container = LocalAppContainer.current
    val repository = container.projects
    val scenes = rememberLoaded(projectId) { repository.scenes(projectId) }?.value

    var showCreate by rememberSaveable { mutableStateOf(false) }
    var renamingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    val copySuffix = stringResource(R.string.copy_suffix)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ActionButton(
                text = stringResource(R.string.scene_add),
                onClick = { showCreate = true },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        when {
            scenes == null -> Unit
            scenes.isEmpty() -> item {
                PlannedNotice(
                    title = stringResource(R.string.scene_empty_title),
                    body = stringResource(R.string.scene_empty_body),
                )
            }
            else -> items(scenes, key = { it.id }) { scene ->
                SceneRow(
                    scene = scene,
                    isFirst = scene.position == 0,
                    isLast = scene.position == scenes.lastIndex,
                    onOpen = { onOpenScene(scene.id) },
                    onMove = { up -> container.appScope.launch { repository.moveScene(projectId, scene.id, up) } },
                    onRename = { renamingId = scene.id },
                    onDuplicate = { container.appScope.launch { repository.duplicateScene(scene.id, copySuffix) } },
                    onDelete = { deletingId = scene.id },
                )
            }
        }
    }

    if (showCreate) {
        SceneTitleSheet(
            title = stringResource(R.string.scene_create_title),
            action = stringResource(R.string.scene_create_action),
            initialTitle = "",
            onDismiss = { showCreate = false },
            onSave = { title, done ->
                container.appScope.launch {
                    val defaults = container.userPreferences.recording.first()
                    val id = repository.createScene(projectId, title, defaults.defaultGapMs, defaults.trimSilence)
                    done()
                    showCreate = false
                    onOpenScene(id)
                }
            },
        )
    }

    val renaming = scenes?.firstOrNull { it.id == renamingId }
    if (renaming != null) {
        SceneTitleSheet(
            title = stringResource(R.string.scene_rename_title),
            action = stringResource(R.string.action_save),
            initialTitle = renaming.title,
            onDismiss = { renamingId = null },
            onSave = { title, done ->
                container.appScope.launch {
                    repository.renameScene(renaming.id, title)
                    done()
                    renamingId = null
                }
            },
        )
    }

    val deleting = scenes?.firstOrNull { it.id == deletingId }
    if (deleting != null) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.scene_delete_title, sceneLabel(deleting.position, deleting.title)),
            message = stringResource(R.string.scene_delete_body),
            onConfirm = {
                deletingId = null
                container.appScope.launch { repository.deleteScene(deleting.id) }
            },
            onDismiss = { deletingId = null },
        )
    }
}

@Composable
private fun SceneRow(
    scene: SceneSummary,
    isFirst: Boolean,
    isLast: Boolean,
    onOpen: () -> Unit,
    onMove: (up: Boolean) -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val label = sceneLabel(scene.position, scene.title)
    StudioCard(modifier = Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(StudioIcons.Scene)
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    pluralStringResource(R.plurals.count_dialogues, scene.dialogueCount, scene.dialogueCount) +
                        if (scene.requiredTakes > 0) {
                            " · " + stringResource(R.string.scene_row_progress, scene.recordedTakes, scene.requiredTakes, TimeText.of(scene.durationSamples, tenths = false))
                        } else {
                            ""
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StatusLabel(scene.status)
                if (scene.requiredTakes > 0) {
                    LinearProgressIndicator(
                        progress = { scene.recordedTakes.toFloat() / scene.requiredTakes },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        color = if (scene.status == WorkStatus.COMPLETED) StudioTheme.colors.successText else MaterialTheme.colorScheme.primary,
                    )
                }
            }
            OverflowMenu(
                actions = listOf(
                    MenuAction(stringResource(R.string.action_rename), StudioIcons.Edit, onClick = onRename),
                    MenuAction(stringResource(R.string.action_duplicate), StudioIcons.Copy, onClick = onDuplicate),
                    MenuAction(stringResource(R.string.action_delete), StudioIcons.Trash, destructive = true, onClick = onDelete),
                ),
                contentDescription = stringResource(R.string.cd_more_for, label),
            )
        }
        if (!(isFirst && isLast)) {
            ReorderButtons(
                canMoveUp = !isFirst,
                canMoveDown = !isLast,
                onMoveUp = { onMove(true) },
                onMoveDown = { onMove(false) },
                itemName = label,
            )
        }
    }
}

/** Scene title is optional: an untitled scene is shown as "Scene 04". */
@Composable
internal fun SceneTitleSheet(
    title: String,
    action: String,
    initialTitle: String,
    onDismiss: () -> Unit,
    onSave: (title: String, done: () -> Unit) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(initialTitle) }
    var saving by remember { mutableStateOf(false) }
    val tooLong = NameRules.clean(text).length > NameRules.MAX_NAME_LENGTH

    FormSheet(title = title, onDismiss = onDismiss) {
        StudioTextField(
            value = text,
            onValueChange = { text = it },
            label = stringResource(R.string.field_scene_title_optional),
            error = if (tooLong) stringResource(R.string.error_name_too_long, NameRules.MAX_NAME_LENGTH) else null,
            maxLength = NameRules.MAX_NAME_LENGTH + 20,
        )
        Text(
            stringResource(R.string.scene_title_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ActionButton(
            text = action,
            enabled = !saving && !tooLong,
            onClick = {
                saving = true
                onSave(text) { saving = false }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
