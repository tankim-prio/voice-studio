package io.github.tankimprio.audioproduction.ui.screens.project

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import io.github.tankimprio.audioproduction.domain.audio.VoicePreset
import io.github.tankimprio.audioproduction.ui.components.FormSheet
import io.github.tankimprio.audioproduction.ui.components.PhotoAvatar
import io.github.tankimprio.audioproduction.ui.components.QuietButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import io.github.tankimprio.audioproduction.data.StudioCharacter
import io.github.tankimprio.audioproduction.domain.project.AgeGroup
import io.github.tankimprio.audioproduction.domain.project.CharacterRole
import io.github.tankimprio.audioproduction.domain.project.Gender
import io.github.tankimprio.audioproduction.domain.project.NameRules
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.ConfirmDeleteDialog
import io.github.tankimprio.audioproduction.ui.components.InfoDialog
import io.github.tankimprio.audioproduction.ui.components.InitialsAvatar
import io.github.tankimprio.audioproduction.ui.components.MenuAction
import io.github.tankimprio.audioproduction.ui.components.OverflowMenu
import io.github.tankimprio.audioproduction.ui.components.PlannedNotice
import io.github.tankimprio.audioproduction.ui.components.SingleChoiceChips
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.StudioTextField
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.label
import io.github.tankimprio.audioproduction.ui.rememberLoaded
import kotlinx.coroutines.launch

/**
 * Character Management (blueprint Parts 06–07): add, edit and delete a project's characters, give them a
 * photo and voice settings, or bring characters over from other projects.
 */
@Composable
fun CharactersScreen(projectId: String, onOpenVoice: (characterId: String) -> Unit) {
    val container = LocalAppContainer.current
    val repository = container.projects
    val characters = rememberLoaded(projectId) { repository.characters(projectId) }?.value
    val voices = rememberLoaded(projectId) { container.takes.voiceProfiles(projectId) }?.value.orEmpty()
    var showLibrary by rememberSaveable { mutableStateOf(false) }
    var photoFor by rememberSaveable { mutableStateOf<String?>(null) }
    var photoFailed by remember { mutableStateOf(false) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        val characterId = photoFor
        photoFor = null
        if (uri != null && characterId != null) {
            container.appScope.launch {
                val name = container.images.importImage(projectId, uri)
                if (name == null) photoFailed = true else repository.setCharacterPhoto(characterId, name)
            }
        }
    }

    var showCreate by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var blockedName by rememberSaveable { mutableStateOf<String?>(null) }
    var blockedCount by rememberSaveable { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ActionButton(
                text = stringResource(R.string.character_add),
                onClick = { showCreate = true },
                modifier = Modifier.fillMaxWidth(),
            )
            QuietButton(
                text = stringResource(R.string.character_from_library),
                icon = StudioIcons.Users,
                onClick = { showLibrary = true },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            if (photoFailed) {
                Text(
                    stringResource(R.string.photo_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        when {
            characters == null -> Unit
            characters.isEmpty() -> item {
                PlannedNotice(
                    title = stringResource(R.string.character_empty_title),
                    body = stringResource(R.string.character_empty_body),
                )
            }
            else -> items(characters, key = { it.id }) { character ->
                CharacterRow(
                    character = character,
                    preset = voices[character.id]?.preset ?: VoicePreset.NATURAL,
                    onEdit = { editingId = character.id },
                    onVoice = { onOpenVoice(character.id) },
                    onPhoto = {
                        photoFailed = false
                        photoFor = character.id
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onRemovePhoto = { container.appScope.launch { repository.setCharacterPhoto(character.id, null) } },
                    onDelete = {
                        if (character.dialogueCount > 0) {
                            blockedName = character.name
                            blockedCount = character.dialogueCount
                        } else {
                            deletingId = character.id
                        }
                    },
                )
            }
        }
    }

    if (showCreate) {
        CharacterFormSheet(
            initial = null,
            onDismiss = { showCreate = false },
            onSave = { name, gender, age, role, done ->
                container.appScope.launch {
                    repository.saveCharacter(projectId, null, name, gender, age, role)
                    done()
                    showCreate = false
                }
            },
        )
    }

    val editing = characters?.firstOrNull { it.id == editingId }
    if (editing != null) {
        CharacterFormSheet(
            initial = editing,
            onDismiss = { editingId = null },
            onSave = { name, gender, age, role, done ->
                container.appScope.launch {
                    repository.saveCharacter(projectId, editing.id, name, gender, age, role)
                    done()
                    editingId = null
                }
            },
        )
    }

    val deleting = characters?.firstOrNull { it.id == deletingId }
    if (deleting != null) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.character_delete_title, deleting.name),
            message = stringResource(R.string.character_delete_body),
            onConfirm = {
                deletingId = null
                container.appScope.launch {
                    // The repository refuses if the character was added to a dialogue in the meantime.
                    if (!repository.deleteCharacter(deleting.id)) {
                        blockedName = deleting.name
                        blockedCount = deleting.dialogueCount.coerceAtLeast(1)
                    }
                }
            },
            onDismiss = { deletingId = null },
        )
    }

    if (showLibrary) {
        LibrarySheet(
            projectId = projectId,
            onDismiss = { showLibrary = false },
            onImport = { ids ->
                showLibrary = false
                container.appScope.launch { repository.importCharacters(projectId, ids) }
            },
        )
    }

    val blocked = blockedName
    if (blocked != null) {
        InfoDialog(
            title = stringResource(R.string.character_in_use_title, blocked),
            message = pluralStringResource(R.plurals.character_in_use_body, blockedCount, blockedCount),
            onDismiss = { blockedName = null },
        )
    }
}

@Composable
private fun CharacterRow(
    character: StudioCharacter,
    preset: VoicePreset,
    onEdit: () -> Unit,
    onVoice: () -> Unit,
    onPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onDelete: () -> Unit,
) {
    StudioCard(modifier = Modifier.fillMaxWidth(), onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PhotoAvatar(character.photo, NameRules.initials(character.name), size = 48, colorIndex = character.order)
            Column(Modifier.weight(1f)) {
                Text(
                    character.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(
                        R.string.character_details,
                        character.gender.label(),
                        character.ageGroup.label(),
                        character.role.label(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    pluralStringResource(R.plurals.character_speaks_in, character.dialogueCount, character.dialogueCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OverflowMenu(
                actions = buildList {
                    add(MenuAction(stringResource(R.string.action_edit), StudioIcons.Edit, onClick = onEdit))
                    add(MenuAction(stringResource(R.string.voice_settings), StudioIcons.Sliders, onClick = onVoice))
                    add(MenuAction(stringResource(R.string.photo_choose), StudioIcons.Photo, onClick = onPhoto))
                    if (character.photo != null) {
                        add(MenuAction(stringResource(R.string.photo_remove), StudioIcons.Close, onClick = onRemovePhoto))
                    }
                    add(MenuAction(stringResource(R.string.action_delete), StudioIcons.Trash, destructive = true, onClick = onDelete))
                },
                contentDescription = stringResource(R.string.cd_more_for, character.name),
            )
        }
        // The voice settings are one tap away (blueprint Part 06).
        Row(
            modifier = Modifier
                .padding(top = 10.dp)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                .clickable(role = Role.Button, onClick = onVoice)
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(StudioIcons.Sliders, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(
                stringResource(R.string.voice_row, preset.label()),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Icon(StudioIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Characters from the user's other projects, copied (not shared) into this one (blueprint Part 07 "Library"). */
@Composable
private fun LibrarySheet(projectId: String, onDismiss: () -> Unit, onImport: (List<String>) -> Unit) {
    val container = LocalAppContainer.current
    val library = rememberLoaded(projectId) { container.projects.libraryCharacters(projectId) }?.value
    var chosen by remember { mutableStateOf(setOf<String>()) }
    FormSheet(title = stringResource(R.string.library_title), onDismiss = onDismiss) {
        when {
            library == null -> Unit
            library.isEmpty() -> Text(
                stringResource(R.string.library_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                Text(
                    stringResource(R.string.library_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                library.forEach { item ->
                    val id = item.character.id
                    val checked = id in chosen
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { chosen = if (it) chosen + id else chosen - id })
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        PhotoAvatar(item.character.photo, NameRules.initials(item.character.name), size = 36, colorIndex = item.character.order)
                        Column(Modifier.weight(1f)) {
                            Text(item.character.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.projectName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
                ActionButton(
                    text = pluralStringResource(R.plurals.library_add, chosen.size, chosen.size),
                    enabled = chosen.isNotEmpty(),
                    onClick = { onImport(chosen.toList()) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Add or edit a character: name (required), gender, age group, role. */
@Composable
private fun CharacterFormSheet(
    initial: StudioCharacter?,
    onDismiss: () -> Unit,
    onSave: (name: String, gender: Gender, age: AgeGroup, role: CharacterRole, done: () -> Unit) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var gender by rememberSaveable { mutableStateOf(initial?.gender ?: Gender.MALE) }
    var age by rememberSaveable { mutableStateOf(initial?.ageGroup ?: AgeGroup.ADULT) }
    var role by rememberSaveable { mutableStateOf(initial?.role ?: CharacterRole.MAIN) }
    var triedSave by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val problem = NameRules.problem(name)
    val nameError = when {
        !triedSave || problem == null -> null
        problem == NameRules.Problem.EMPTY -> stringResource(R.string.error_name_required)
        else -> stringResource(R.string.error_name_too_long, NameRules.MAX_NAME_LENGTH)
    }

    FormSheet(
        title = stringResource(if (initial == null) R.string.character_create_title else R.string.character_edit_title),
        onDismiss = onDismiss,
    ) {
        StudioTextField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(R.string.field_character_name),
            error = nameError,
            maxLength = NameRules.MAX_NAME_LENGTH + 20,
        )
        SingleChoiceChips(
            label = stringResource(R.string.field_gender),
            options = Gender.entries,
            selected = gender,
            optionLabel = { it.label() },
            onSelect = { gender = it },
        )
        SingleChoiceChips(
            label = stringResource(R.string.field_age_group),
            options = AgeGroup.entries,
            selected = age,
            optionLabel = { it.label() },
            onSelect = { age = it },
        )
        SingleChoiceChips(
            label = stringResource(R.string.field_role),
            options = CharacterRole.entries,
            selected = role,
            optionLabel = { it.label() },
            onSelect = { role = it },
        )
        Text(
            stringResource(R.string.character_voice_later),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ActionButton(
            text = stringResource(if (initial == null) R.string.character_create_action else R.string.action_save),
            enabled = !saving,
            onClick = {
                triedSave = true
                if (problem == null) {
                    saving = true
                    onSave(name, gender, age, role) { saving = false }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
