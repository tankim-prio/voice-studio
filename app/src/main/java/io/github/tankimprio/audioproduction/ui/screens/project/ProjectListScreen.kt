package io.github.tankimprio.audioproduction.ui.screens.project

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.data.ProjectSummary
import io.github.tankimprio.audioproduction.data.SaveResult
import io.github.tankimprio.audioproduction.domain.project.NameRules
import io.github.tankimprio.audioproduction.domain.project.ProjectListRules
import io.github.tankimprio.audioproduction.domain.project.ProjectSort
import io.github.tankimprio.audioproduction.domain.project.ProjectType
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.ConfirmDeleteDialog
import io.github.tankimprio.audioproduction.ui.components.FormSheet
import io.github.tankimprio.audioproduction.ui.components.IconBadge
import io.github.tankimprio.audioproduction.ui.components.MenuAction
import io.github.tankimprio.audioproduction.ui.components.OverflowMenu
import io.github.tankimprio.audioproduction.ui.components.PlannedNotice
import io.github.tankimprio.audioproduction.ui.components.SingleChoiceChips
import io.github.tankimprio.audioproduction.ui.components.StatusLabel
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.StudioChip
import io.github.tankimprio.audioproduction.ui.components.StudioTextField
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.label
import kotlinx.coroutines.launch

/** My Projects (blueprint Part 05): search, sort, create, edit, duplicate, delete. */
@Composable
fun ProjectsScreen(onOpenProject: (String) -> Unit) {
    val container = LocalAppContainer.current
    val repository = container.projects
    val projects by repository.projectSummaries.collectAsStateWithLifecycle(initialValue = null)

    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(ProjectSort.LAST_EDITED) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    val copySuffix = stringResource(R.string.copy_suffix)

    val all = projects
    val shown = remember(all, query, sort) {
        all?.let { ProjectListRules.filterAndSort(it, query, sort) { item -> item.listItem } }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ActionButton(
                text = stringResource(R.string.project_new),
                onClick = { showCreate = true },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!all.isNullOrEmpty()) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = { Icon(StudioIcons.Search, contentDescription = null) },
                    placeholder = { Text(stringResource(R.string.project_search)) },
                    shape = MaterialTheme.shapes.medium,
                )
            }
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(StudioIcons.Sort, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    ProjectSort.entries.forEach { option ->
                        StudioChip(text = option.label(), selected = sort == option, onClick = { sort = option })
                    }
                }
            }
        }
        when {
            all == null -> Unit
            all.isEmpty() -> item {
                PlannedNotice(
                    title = stringResource(R.string.project_empty_title),
                    body = stringResource(R.string.project_empty_body),
                )
            }
            shown.isNullOrEmpty() -> item {
                Text(
                    stringResource(R.string.project_no_match),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp),
                )
            }
            else -> items(shown, key = { it.id }) { project ->
                ProjectRow(
                    project = project,
                    onOpen = { onOpenProject(project.id) },
                    onEdit = { editingId = project.id },
                    onDuplicate = { container.appScope.launch { repository.duplicateProject(project.id, copySuffix) } },
                    onDelete = { deletingId = project.id },
                )
            }
        }
    }

    if (showCreate) {
        ProjectFormSheet(
            initial = null,
            onDismiss = { showCreate = false },
            onSave = { name, type, description, done ->
                container.appScope.launch {
                    val result = repository.createProject(name, type, description)
                    done()
                    if (result is SaveResult.Saved) {
                        showCreate = false
                        onOpenProject(result.id)
                    }
                }
            },
        )
    }

    val editing = all?.firstOrNull { it.id == editingId }
    if (editing != null) {
        ProjectFormSheet(
            initial = editing,
            onDismiss = { editingId = null },
            onSave = { name, type, description, done ->
                container.appScope.launch {
                    repository.updateProject(editing.id, name, type, description)
                    done()
                    editingId = null
                }
            },
        )
    }

    val deleting = all?.firstOrNull { it.id == deletingId }
    if (deleting != null) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.project_delete_title, deleting.name),
            message = stringResource(R.string.project_delete_body),
            onConfirm = {
                deletingId = null
                container.appScope.launch { repository.deleteProject(deleting.id) }
            },
            onDismiss = { deletingId = null },
        )
    }
}

@Composable
fun ProjectRow(
    project: ProjectSummary,
    onOpen: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDuplicate: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    StudioCard(modifier = Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(StudioIcons.Folder)
            Column(Modifier.weight(1f)) {
                Text(
                    project.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    projectCounts(project),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                StatusLabel(project.status, Modifier.padding(top = 2.dp))
            }
            val actions = buildList {
                onEdit?.let { add(MenuAction(stringResource(R.string.action_edit), StudioIcons.Edit, onClick = it)) }
                onDuplicate?.let { add(MenuAction(stringResource(R.string.action_duplicate), StudioIcons.Copy, onClick = it)) }
                onDelete?.let { add(MenuAction(stringResource(R.string.action_delete), StudioIcons.Trash, destructive = true, onClick = it)) }
            }
            if (actions.isNotEmpty()) {
                OverflowMenu(actions, contentDescription = stringResource(R.string.cd_more_for, project.name))
            }
        }
    }
}

@Composable
private fun projectCounts(project: ProjectSummary): String {
    val characters = pluralStringResource(R.plurals.count_characters, project.characterCount, project.characterCount)
    val scenes = pluralStringResource(R.plurals.count_scenes, project.sceneCount, project.sceneCount)
    return stringResource(R.string.project_row_details, project.type.label(), characters, scenes)
}

/**
 * Create or edit a project (blueprint Part 05): name required, type, optional description.
 * [onSave] receives a `done` callback so the Save button can be re-enabled after the write.
 */
@Composable
fun ProjectFormSheet(
    initial: ProjectSummary?,
    onDismiss: () -> Unit,
    onSave: (name: String, type: ProjectType, description: String, done: () -> Unit) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(initial?.type ?: ProjectType.ANIMATION) }
    var description by rememberSaveable { mutableStateOf(initial?.description.orEmpty()) }
    var triedSave by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val problem = NameRules.problem(name)
    val nameError = when {
        !triedSave || problem == null -> null
        problem == NameRules.Problem.EMPTY -> stringResource(R.string.error_name_required)
        else -> stringResource(R.string.error_name_too_long, NameRules.MAX_NAME_LENGTH)
    }

    FormSheet(
        title = stringResource(if (initial == null) R.string.project_create_title else R.string.project_edit_title),
        onDismiss = onDismiss,
    ) {
        StudioTextField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(R.string.field_project_name),
            error = nameError,
            maxLength = NameRules.MAX_NAME_LENGTH + 20,
        )
        SingleChoiceChips(
            label = stringResource(R.string.field_project_type),
            options = ProjectType.entries,
            selected = type,
            optionLabel = { it.label() },
            onSelect = { type = it },
        )
        StudioTextField(
            value = description,
            onValueChange = { description = it },
            label = stringResource(R.string.field_description_optional),
            maxLength = NameRules.MAX_DESCRIPTION_LENGTH,
            singleLine = false,
            minLines = 2,
        )
        ActionButton(
            text = stringResource(if (initial == null) R.string.project_create_action else R.string.action_save),
            enabled = !saving,
            onClick = {
                triedSave = true
                if (problem == null) {
                    saving = true
                    onSave(name, type, description) { saving = false }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
