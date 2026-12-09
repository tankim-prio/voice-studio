package io.github.tankimprio.audioproduction.ui.screens.edit

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.EditExportOptions
import io.github.tankimprio.audioproduction.audio.EditExporter
import io.github.tankimprio.audioproduction.audio.ExportFormat
import io.github.tankimprio.audioproduction.data.EditSummary
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.ConfirmDeleteDialog
import io.github.tankimprio.audioproduction.ui.components.FormSheet
import io.github.tankimprio.audioproduction.ui.components.IconBadge
import io.github.tankimprio.audioproduction.ui.components.MenuAction
import io.github.tankimprio.audioproduction.ui.components.OverflowMenu
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.SectionTitle
import io.github.tankimprio.audioproduction.ui.components.StatusBanner
import io.github.tankimprio.audioproduction.ui.components.StatusKind
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.StudioTextField
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Edit Studio home: start a new edit (empty, from files, from a video, from Project Studio, by recording),
 * batch-process many files, and reopen recent edits. [onOpen] gets the edit id and an optional start tool.
 */
@Composable
fun EditStudioHome(onOpen: (String, String?) -> Unit) {
    val container = LocalAppContainer.current
    val store = container.edits
    val edits by store.list.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val defaultName = stringResource(R.string.edh_default_name, (edits?.size ?: 0) + 1)
    var batch by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<EditSummary?>(null) }
    var deleting by remember { mutableStateOf<EditSummary?>(null) }
    val copySuffix = stringResource(R.string.ed_copy_suffix)

    LaunchedEffect(Unit) { store.refresh() }

    fun start(uris: List<Uri>?, tool: String?) {
        scope.launch {
            val p = store.create(defaultName)
            if (!uris.isNullOrEmpty()) store.setPendingImport(p.id, uris)
            onOpen(p.id, tool)
        }
    }

    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) start(uris, null)
    }
    val video = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) start(listOf(uri), null)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.edh_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ActionButton(stringResource(R.string.edh_new), { start(null, Tool.ADD.name) }, Modifier.fillMaxWidth())
        TileGrid(3, listOf(
            { m -> ToolTile(StudioIcons.Import, stringResource(R.string.edh_import), { files.launch(arrayOf("audio/*")) }, m) },
            { m -> ToolTile(StudioIcons.Video, stringResource(R.string.edh_video), { video.launch(arrayOf("video/*")) }, m) },
            { m -> ToolTile(StudioIcons.Folder, stringResource(R.string.edh_projects), { start(null, Tool.ADD.name) }, m) },
            { m -> ToolTile(StudioIcons.Mic, stringResource(R.string.edh_record), { start(null, Tool.RECORD.name) }, m) },
            { m -> ToolTile(StudioIcons.Generate, stringResource(R.string.edh_generate), { start(null, Tool.GENERATE.name) }, m) },
            { m -> ToolTile(StudioIcons.Batch, stringResource(R.string.edh_batch), { batch = true }, m) },
        ))

        SectionTitle(stringResource(R.string.edh_recent))
        val list = edits
        when {
            list == null -> Unit
            list.isEmpty() -> Text(stringResource(R.string.edh_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> list.forEach { e ->
                EditRow(
                    e,
                    onOpen = { onOpen(e.id, null) },
                    onRename = { renaming = e },
                    onDuplicate = { scope.launch { store.duplicate(e.id, "${e.name} $copySuffix") } },
                    onDelete = { deleting = e },
                )
            }
        }
    }

    renaming?.let { e ->
        var name by rememberSaveable(e.id) { mutableStateOf(e.name) }
        FormSheet(stringResource(R.string.ed_rename), onDismiss = { renaming = null }) {
            StudioTextField(name, { name = it }, stringResource(R.string.ed_name), maxLength = 80)
            ActionButton(stringResource(R.string.ed_save), {
                scope.launch { store.rename(e.id, name.trim()) }
                renaming = null
            }, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
        }
    }
    deleting?.let { e ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.edh_delete_title),
            message = stringResource(R.string.edh_delete_body, e.name),
            onConfirm = {
                scope.launch { store.delete(e.id) }
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
    if (batch) BatchSheet { batch = false }
}

@Composable
private fun EditRow(e: EditSummary, onOpen: () -> Unit, onRename: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit) {
    StudioCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(StudioIcons.Waveform)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(e.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    formatTime(e.durationFrames, 48_000, 0) + " · " + pluralStringResource(R.plurals.ed_tracks_count, e.tracks, e.tracks) + " · " +
                        DateUtils.getRelativeTimeSpanString(e.updatedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OverflowMenu(
                actions = listOf(
                    MenuAction(stringResource(R.string.ed_rename), StudioIcons.Edit, onClick = onRename),
                    MenuAction(stringResource(R.string.ed_duplicate), StudioIcons.Copy, onClick = onDuplicate),
                    MenuAction(stringResource(R.string.ed_delete), StudioIcons.Trash, destructive = true, onClick = onDelete),
                ),
                contentDescription = stringResource(R.string.edh_more, e.name),
            )
        }
    }
}

/** Batch processing: many files, one preset and format, written into a folder you pick. */
@Composable
private fun BatchSheet(onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val exporter = container.editExporter
    val status by exporter.status.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var inputs by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var preset by rememberSaveable { mutableStateOf(0) }
    var format by rememberSaveable { mutableStateOf(ExportFormat.WAV) }
    var loudness by rememberSaveable { mutableStateOf<Double?>(-16.0) }
    LaunchedEffect(Unit) { exporter.clear() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) inputs = uris
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree != null && inputs.isNotEmpty()) {
            val named = inputs.mapIndexed { i, u -> u to (displayName(context, u)?.substringBeforeLast('.') ?: "Audio ${i + 1}") }
            val effects = if (preset == 0) emptyList() else EditPresets.all[preset - 1].effects
            val options = EditExportOptions(format, 48_000, 24, true, 192, loudness, -1.0)
            exporter.exportBatch(named, container.editImporter, effects, options, tree)
        }
    }
    FormSheet(stringResource(R.string.edh_batch), onDismiss = { if (status !is EditExporter.Status.Working) onDismiss() }) {
        Text(stringResource(R.string.edh_batch_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        QuietButton(
            if (inputs.isEmpty()) stringResource(R.string.edh_batch_pick) else pluralStringResource(R.plurals.edh_batch_files, inputs.size, inputs.size),
            { pick.launch(arrayOf("audio/*")) },
            Modifier.fillMaxWidth(),
            icon = StudioIcons.Import,
        )
        Text(stringResource(R.string.ed_presets), style = MaterialTheme.typography.labelLarge)
        ChipRow((0..EditPresets.all.size).toList(), preset, { if (it == 0) stringResource(R.string.edh_no_preset) else stringResource(EditPresets.all[it - 1].label) }, { preset = it })
        Text(stringResource(R.string.ed_loudness_target), style = MaterialTheme.typography.labelLarge)
        ChipRow(listOf<Double?>(null, -14.0, -16.0, -18.0, -23.0), loudness, { it?.let { v -> String.format(Locale.ROOT, "%.0f LUFS", v).replace('-', '−') } ?: stringResource(R.string.ed_keep_level) }, { loudness = it })
        ChipRow(ExportFormat.entries.filter { it.available }, format, { stringResource(formatLabel(it)) }, { format = it })
        when (val st = status) {
            is EditExporter.Status.Working -> StatusBanner(StatusKind.WORKING, stringResource(exportStepLabel(st.step)), progress = st.fraction,
                body = stringResource(R.string.ed_tap_to_cancel), onClick = exporter::cancel)
            is EditExporter.Status.Done -> StatusBanner(
                if (st.failed > 0) StatusKind.PROBLEM else StatusKind.DONE,
                stringResource(R.string.ed_export_done, st.files),
                body = if (st.failed > 0) stringResource(R.string.edh_batch_failed, st.failed) else null,
            )
            EditExporter.Status.Failed -> StatusBanner(StatusKind.PROBLEM, stringResource(R.string.ed_export_failed))
            EditExporter.Status.NoSpace -> StatusBanner(StatusKind.PROBLEM, stringResource(R.string.ed_no_space))
            EditExporter.Status.NothingToExport -> StatusBanner(StatusKind.PROBLEM, stringResource(R.string.ed_nothing_to_export))
            null -> Unit
        }
        ActionButton(stringResource(R.string.edh_batch_start), { folder.launch(null) }, Modifier.fillMaxWidth(),
            enabled = inputs.isNotEmpty() && status !is EditExporter.Status.Working)
    }
}

private fun displayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()
