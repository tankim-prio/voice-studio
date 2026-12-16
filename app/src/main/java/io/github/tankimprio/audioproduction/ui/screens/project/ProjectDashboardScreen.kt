package io.github.tankimprio.audioproduction.ui.screens.project

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.audio.SceneAudio
import io.github.tankimprio.audioproduction.audio.SequenceSource
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.domain.audio.TimeText
import io.github.tankimprio.audioproduction.domain.project.WorkStatus
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.CoverImage
import io.github.tankimprio.audioproduction.ui.components.PlayButton
import io.github.tankimprio.audioproduction.ui.components.SectionTitle
import io.github.tankimprio.audioproduction.ui.screens.export.ExportSheet
import io.github.tankimprio.audioproduction.ui.screens.export.ExportTarget
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.data.ProjectSummary
import io.github.tankimprio.audioproduction.domain.project.StatusRules
import io.github.tankimprio.audioproduction.ui.components.ConfirmDeleteDialog
import io.github.tankimprio.audioproduction.ui.components.MenuAction
import io.github.tankimprio.audioproduction.ui.components.OverflowMenu
import io.github.tankimprio.audioproduction.ui.components.PlannedNotice
import io.github.tankimprio.audioproduction.ui.components.SettingsRow
import io.github.tankimprio.audioproduction.ui.components.StatusLabel
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.label
import io.github.tankimprio.audioproduction.ui.rememberLoaded
import kotlinx.coroutines.launch

/** Project Dashboard (blueprint Part 05/06): the project's details and the way into characters and scenes. */
@Composable
fun ProjectDashboardScreen(
    projectId: String,
    onOpenCharacters: () -> Unit,
    onOpenScenes: () -> Unit,
    onOpenProject: (String) -> Unit,
    onGone: () -> Unit,
) {
    val container = LocalAppContainer.current
    val repository = container.projects
    val loadedProject = rememberLoaded(projectId) { repository.project(projectId) }
    val characters = rememberLoaded(projectId) { repository.characters(projectId) }?.value.orEmpty()
    val scenes = rememberLoaded(projectId) { repository.scenes(projectId) }?.value.orEmpty()

    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var coverFailed by remember { mutableStateOf(false) }
    val copySuffix = stringResource(R.string.copy_suffix)
    val player = container.player
    val playerState by player.state.collectAsStateWithLifecycle()
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            container.appScope.launch {
                val name = container.images.importImage(projectId, uri)
                coverFailed = name == null
                if (name != null) repository.setProjectCover(projectId, name)
            }
        }
    }
    DisposableEffect(Unit) { onDispose { if (player.state.value.key == "project:$projectId") player.stop() } }

    if (loadedProject == null) return
    val project = loadedProject.value
    if (project == null) {
        // Deleted (here or elsewhere): leave the screen instead of showing an empty page.
        LaunchedEffect(Unit) { onGone() }
        return
    }

    val dialogueCount = scenes.sumOf { it.dialogueCount }
    val status = StatusRules.projectStatus(scenes.map { it.status }, characters.size)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverImage(project.cover)
        StudioCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        project.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        project.type.label(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    StatusLabel(status, Modifier.padding(top = 4.dp))
                }
                OverflowMenu(
                    actions = listOf(
                        MenuAction(stringResource(R.string.action_edit), StudioIcons.Edit) { editing = true },
                        MenuAction(stringResource(R.string.cover_choose), StudioIcons.Photo) {
                            coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        *(if (project.cover != null) arrayOf(MenuAction(stringResource(R.string.cover_remove), StudioIcons.Close) {
                            container.appScope.launch { repository.setProjectCover(project.id, null) }
                        }) else emptyArray()),
                        MenuAction(stringResource(R.string.action_duplicate), StudioIcons.Copy) {
                            container.appScope.launch {
                                repository.duplicateProject(project.id, copySuffix)?.let(onOpenProject)
                            }
                        },
                        MenuAction(stringResource(R.string.action_delete), StudioIcons.Trash, destructive = true) {
                            deleting = true
                        },
                    ),
                    contentDescription = stringResource(R.string.cd_more_for, project.name),
                )
            }
            if (project.description.isNotBlank()) {
                Text(
                    project.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            Text(
                pluralStringResource(R.plurals.count_dialogues, dialogueCount, dialogueCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
        }

        if (coverFailed) {
            Text(stringResource(R.string.photo_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        SettingsRow(
            icon = StudioIcons.Users,
            title = stringResource(R.string.characters_title),
            value = pluralStringResource(R.plurals.count_characters, characters.size, characters.size),
            onClick = onOpenCharacters,
        )
        SettingsRow(
            icon = StudioIcons.Scene,
            title = stringResource(R.string.scenes_title),
            value = pluralStringResource(R.plurals.count_scenes, scenes.size, scenes.size),
            onClick = onOpenScenes,
        )

        val hint = when {
            characters.isEmpty() -> stringResource(R.string.project_hint_characters)
            scenes.isEmpty() -> stringResource(R.string.project_hint_scenes)
            dialogueCount == 0 -> stringResource(R.string.project_hint_dialogues)
            else -> null
        }
        if (hint != null) {
            PlannedNotice(title = stringResource(R.string.project_hint_title), body = hint)
        }

        // Progress of the whole production, with play and export, at the bottom (owner's order:
        // project, characters, scenes, progress; blueprint Part 05).
        if (scenes.isNotEmpty()) {
            val completed = scenes.count { it.status == WorkStatus.COMPLETED }
            val required = scenes.sumOf { it.requiredTakes }
            val recorded = scenes.sumOf { it.recordedTakes }
            val key = "project:${project.id}"
            val playing = playerState.key == key && playerState.playing
            StudioCard(modifier = Modifier.fillMaxWidth()) {
                SectionTitle(stringResource(R.string.project_progress))
                Text(
                    stringResource(R.string.project_progress_scenes, completed, scenes.size),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    stringResource(
                        R.string.project_progress_takes,
                        recorded,
                        required,
                        TimeText.of(scenes.sumOf { it.durationSamples }, tenths = false),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LinearProgressIndicator(
                    progress = { if (required == 0) 0f else recorded.toFloat() / required },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    color = if (completed == scenes.size) StudioTheme.colors.successText else MaterialTheme.colorScheme.primary,
                )
                if (completed > 0) {
                    Row(
                        modifier = Modifier.padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayButton(
                            playing = playing,
                            onClick = {
                                if (playerState.key == key) {
                                    if (playing) player.pause() else player.resume()
                                } else {
                                    container.appScope.launch {
                                        val timelines = container.exporter.completedTimelines(project.id)
                                        if (timelines.isNotEmpty()) {
                                            val channels = if (timelines.any { SceneAudio.needsStereo(it) }) 2 else 1
                                            player.play(
                                                key,
                                                SequenceSource(timelines.map { SceneAudio.openScene(it, channels) }, StudioAudio.SAMPLE_RATE.toLong(), channels),
                                            )
                                        }
                                    }
                                }
                            },
                            contentDescription = stringResource(if (playing) R.string.cd_pause_project else R.string.cd_play_project),
                        )
                        Text(
                            if (playerState.key == key) "${TimeText.of(playerState.positionSamples)} / ${TimeText.of(playerState.totalSamples)}"
                            else stringResource(R.string.project_play_completed),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    ActionButton(
                        text = stringResource(R.string.project_export),
                        onClick = { exporting = true },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                }
            }
        }
    }

    if (exporting) {
        ExportSheet(
            ExportTarget.Project(
                projectId = project.id,
                baseName = project.name,
                completedScenes = scenes.count { it.status == WorkStatus.COMPLETED },
                totalScenes = scenes.size,
            ),
            onDismiss = { exporting = false },
        )
    }

    if (editing) {
        ProjectFormSheet(
            initial = ProjectSummary(
                id = project.id,
                name = project.name,
                type = project.type,
                description = project.description,
                createdAt = 0,
                updatedAt = 0,
                characterCount = characters.size,
                sceneCount = scenes.size,
                dialogueCount = dialogueCount,
                status = status,
            ),
            onDismiss = { editing = false },
            onSave = { name, type, description, done ->
                container.appScope.launch {
                    repository.updateProject(project.id, name, type, description)
                    done()
                    editing = false
                }
            },
        )
    }

    if (deleting) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.project_delete_title, project.name),
            message = stringResource(R.string.project_delete_body),
            onConfirm = {
                deleting = false
                container.appScope.launch { repository.deleteProject(project.id) }
            },
            onDismiss = { deleting = false },
        )
    }
}
