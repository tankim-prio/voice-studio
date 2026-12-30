package io.github.tankimprio.audioproduction.ui.screens.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.ui.components.waveColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.tankimprio.audioproduction.audio.Waveforms
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.domain.edit.EditJobs
import io.github.tankimprio.audioproduction.domain.edit.EditProject
import io.github.tankimprio.audioproduction.ui.components.PlannedNotice
import io.github.tankimprio.audioproduction.ui.components.StatusBanner
import io.github.tankimprio.audioproduction.ui.components.StatusKind
import io.github.tankimprio.audioproduction.ui.components.StudioTextField
import io.github.tankimprio.audioproduction.ui.components.FormSheet
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlin.math.max
import kotlin.math.min

/**
 * The Edit Studio editor: one screen, no page scrolling. Top bar, preview card with the overview and the
 * transport, the multi-track timeline, and at the bottom either the toolbar or one tool's panel.
 */
@Composable
fun EditorScreen(editId: String, startTool: String?, night: Boolean, onToggleTheme: () -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val vm: EditorViewModel = viewModel(key = "editor-$editId") { EditorViewModel(container, editId) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    var renaming by rememberSaveable { mutableStateOf(false) }
    var started by rememberSaveable { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val newTrack = stringResource(R.string.ed_new_track)

    // A start chosen on the Edit Studio home: import the picked files, or open a tool (record, add…).
    LaunchedEffect(ui.loading) {
        if (ui.loading || ui.missing || started) return@LaunchedEffect
        started = true
        container.edits.takePendingImport(editId)?.let { vm.importUris(context, it, newTrack) }
        startTool?.let { name -> Tool.entries.firstOrNull { it.name == name } }?.let { vm.openTool(it) }
    }

    BackHandler(enabled = ui.tool != null) { vm.closeTool() }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            val project = ui.project
            EditorTopBar(ui, project, night, onToggleTheme, onBack, vm, onRename = { renaming = true })
            when {
                ui.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                ui.missing || project == null -> PlannedNotice(stringResource(R.string.ed_missing_title), stringResource(R.string.ed_missing_body), Modifier.padding(16.dp))
                else -> {
                    PreviewCard(project, ui, vm)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (project.tracks.all { it.clips.isEmpty() }) {
                            EmptyEditHint(Modifier.align(Alignment.Center).padding(24.dp)) { vm.openTool(Tool.ADD) }
                        }
                        EditTimeline(project, ui, night, vm, Modifier.fillMaxSize())
                        ui.work?.let { w ->
                            StatusBanner(
                                kind = w.status,
                                title = stringResource(workTitle(w.kind)),
                                body = if (w.status == StatusKind.WORKING) stringResource(R.string.ed_tap_to_cancel) else null,
                                progress = w.progress,
                                onClick = { if (w.status == StatusKind.WORKING) vm.cancelWork() else vm.dismissWork() },
                                modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
                            )
                        }
                    }
                    val tool = ui.tool
                    if (tool == null) {
                        Toolbar(ui, vm)
                    } else {
                        ToolHost(tool, project, ui, vm)
                    }
                }
            }
        }
    }

    if (renaming) {
        var name by rememberSaveable { mutableStateOf(ui.project?.name.orEmpty()) }
        FormSheet(title = stringResource(R.string.ed_rename), onDismiss = { renaming = false }) {
            StudioTextField(value = name, onValueChange = { name = it }, label = stringResource(R.string.ed_name))
            ActionButton(stringResource(R.string.ed_save), { vm.rename(name); renaming = false }, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
        }
    }
}

@Composable
private fun EditorTopBar(ui: EditorUi, project: EditProject?, night: Boolean, onToggleTheme: () -> Unit, onBack: () -> Unit, vm: EditorViewModel, onRename: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(StudioIcons.Back, contentDescription = stringResource(R.string.cd_back)) }
        Column(
            Modifier
                .weight(1f)
                .pointerInput(Unit) { detectTapGestures { onRename() } },
        ) {
            Text(
                project?.name.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (project != null) {
                Text(
                    pluralStringResource(R.plurals.ed_tracks_count, project.tracks.size, project.tracks.size) + " · " + formatTime(project.duration, project.sampleRate, 0),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = vm::undo, enabled = ui.canUndo && !ui.hasDraft) { Icon(StudioIcons.Undo, contentDescription = stringResource(R.string.ed_undo)) }
        IconButton(onClick = vm::redo, enabled = ui.canRedo && !ui.hasDraft) { Icon(StudioIcons.Redo, contentDescription = stringResource(R.string.ed_redo)) }
        IconButton(onClick = onToggleTheme) {
            Icon(
                if (night) StudioIcons.Sun else StudioIcons.Moon,
                contentDescription = stringResource(if (night) R.string.cd_switch_to_day else R.string.cd_switch_to_night),
            )
        }
        Button(
            onClick = { vm.openTool(Tool.EXPORT) },
            colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.colors.action, contentColor = StudioTheme.colors.onAction),
            shape = MaterialTheme.shapes.medium,
            contentPadding = ButtonDefaults.ContentPadding,
            enabled = project != null && project.duration > 0,
        ) {
            Icon(StudioIcons.Export, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.ed_export), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Time, the overview of the whole edit (tap to jump) and the transport. */
@Composable
private fun PreviewCard(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    val accent = StudioTheme.colors.accent
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(formatTime(ui.playhead, project.sampleRate, 1), style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace)
                Text(" / " + formatTime(project.duration, project.sampleRate, 1), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, color = muted, modifier = Modifier.weight(1f).padding(bottom = 3.dp))
                Text(stringResource(R.string.ed_format_info, project.sampleRate / 1000), style = MaterialTheme.typography.labelSmall, color = muted)
            }
            ui.range?.let { r ->
                Text(
                    stringResource(R.string.ed_selection_info, formatTime(r.first, project.sampleRate, 2), formatTime(r.last, project.sampleRate, 2), formatTime(r.last - r.first, project.sampleRate, 2)),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                )
            }
            Overview(project, ui, vm)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                SmallIcon(StudioIcons.Loop, stringResource(R.string.ed_loop), ui.loop) { vm.toggleLoop() }
                SmallIcon(StudioIcons.SkipStart, stringResource(R.string.ed_to_start)) { vm.skipToStart() }
                SmallIcon(StudioIcons.ChevronLeft, stringResource(R.string.ed_back_1s)) { vm.nudge(-project.sampleRate.toLong()) }
                Spacer(Modifier.weight(1f))
                androidx.compose.material3.FilledIconButton(
                    onClick = vm::togglePlay,
                    modifier = Modifier.size(52.dp),
                    colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(containerColor = StudioTheme.colors.action, contentColor = StudioTheme.colors.onAction),
                ) {
                    Icon(if (ui.playing) StudioIcons.Pause else StudioIcons.Play, contentDescription = stringResource(if (ui.playing) R.string.ed_pause else R.string.ed_play))
                }
                Spacer(Modifier.weight(1f))
                SmallIcon(StudioIcons.ChevronRight, stringResource(R.string.ed_forward_1s)) { vm.nudge(project.sampleRate.toLong()) }
                SmallIcon(StudioIcons.SkipEnd, stringResource(R.string.ed_to_end)) { vm.skipToEnd() }
                SmallIcon(StudioIcons.ZoomOut, stringResource(R.string.ed_zoom_out)) { vm.setZoom(ui.framesPerDp * 1.6f) }
                SmallIcon(StudioIcons.ZoomIn, stringResource(R.string.ed_zoom_in)) { vm.setZoom(ui.framesPerDp / 1.6f) }
            }
        }
    }
}

@Composable
private fun SmallIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, on: Boolean = false, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Icon(icon, contentDescription = description + if (on) " ✓" else "", tint = if (on) StudioTheme.colors.accent else MaterialTheme.colorScheme.onSurface)
    }
}

/** A small picture of the whole edit with the visible window marked; tap or drag to jump. */
@Composable
private fun Overview(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    // The view box in white at night (owner's decision), dark by day; dragging moves them.
    val marker = MaterialTheme.colorScheme.onBackground
    val night = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bars = 160
    val levels = remember(project, ui.peaks) { overviewLevels(project, ui.peaks, bars) }
    val total = max(1L, project.duration)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .semantics { contentDescription = "overview" }
            .pointerInput(total) {
                detectTapGestures { o -> vm.seek((o.x / size.width * total).toLong()) }
            }
            .pointerInput(total) {
                detectDragGestures { change, _ -> vm.seek((change.position.x / size.width * total).toLong()) }
            },
    ) {
        val w = size.width
        val h = size.height
        val bw = w / bars
        levels.forEachIndexed { i, v ->
            val bh = max(1f, v * h * 0.9f)
            drawRect(waveColor(v, night), Offset(i * bw + bw * 0.2f, (h - bh) / 2), Size(bw * 0.6f, bh))
        }
        // The part of the edit the timeline shows.
        val visible = ui.framesPerDp * (w / density) * 1.0f
        val a = ((ui.playhead - visible / 2) / total * w).coerceIn(0f, w)
        val b = ((ui.playhead + visible / 2) / total * w).coerceIn(0f, w)
        val px = ui.playhead.toFloat() / total * w
        drawLine(PLAYHEAD_YELLOW, Offset(px, 0f), Offset(px, h), strokeWidth = 2 * density)
        // The view box is drawn over the playhead line (owner's decision).
        drawRoundRect(marker, Offset(a, 1f), Size(max(4f, b - a), h - 2), CornerRadius(6f), style = Stroke(2 * density))
    }
}

/** The overview's playhead line in the accent yellow (owner's decision), under the white view box. */
private val PLAYHEAD_YELLOW = Color(0xFFF2C14E)

private fun overviewLevels(project: EditProject, peaks: Map<String, FloatArray>, bars: Int): FloatArray {
    val out = FloatArray(bars)
    val total = max(1L, project.duration)
    for (t in project.tracks) for (c in t.clips) {
        val p = (if (c.process.needsRender) peaks["r:" + EditJobs.renderKey(c)] else peaks["s:" + c.sourceId]) ?: continue
        val offset = if (c.process.needsRender) 0L else c.sourceStart
        val b0 = (c.position * bars / total).toInt()
        val b1 = min(bars - 1, ((c.end - 1) * bars / total).toInt())
        for (b in b0..b1) {
            val f0 = b * total / bars - c.position + offset
            val f1 = (b + 1) * total / bars - c.position + offset
            var i = (max(offset, f0) / Waveforms.SAMPLES_PER_PEAK).toInt()
            val iEnd = min(p.size - 1, (f1 / Waveforms.SAMPLES_PER_PEAK).toInt())
            var m = 0f
            while (i <= iEnd) { if (i >= 0) m = max(m, p[i]); i++ }
            out[b] = max(out[b], m)
        }
    }
    return out
}

@Composable
private fun EmptyEditHint(modifier: Modifier, onAdd: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.ed_empty_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.ed_empty_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ActionButton(stringResource(R.string.ed_tool_add), onAdd)
    }
}

/** The bottom toolbar: main tools, or clip tools while a clip is selected. Scrolls sideways. */
@Composable
private fun Toolbar(ui: EditorUi, vm: EditorViewModel) {
    val clip = ui.selectedClipIds.isNotEmpty()
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (clip) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, top = 4.dp)) {
                Text(
                    pluralStringResource(R.plurals.ed_clips_selected, ui.selectedClipIds.size, ui.selectedClipIds.size) +
                        if (ui.multiSelect) " · " + stringResource(R.string.ed_tap_to_add) else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioTheme.colors.accent,
                    modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.TextButton(onClick = { vm.selectClip(null) }) { Text(stringResource(R.string.ed_done)) }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
        ) {
            if (clip) {
                ToolButton(StudioIcons.Split, stringResource(R.string.ed_tool_split), vm::splitAtPlayhead)
                ToolButton(StudioIcons.Trim, stringResource(R.string.ed_tool_edit), { vm.openTool(Tool.EDIT) })
                ToolButton(StudioIcons.Volume, stringResource(R.string.ed_tool_volume), { vm.openTool(Tool.VOLUME) })
                ToolButton(StudioIcons.Speed, stringResource(R.string.ed_tool_speed), { vm.openTool(Tool.SPEED) })
                ToolButton(StudioIcons.Clean, stringResource(R.string.ed_tool_clean), { vm.openTool(Tool.CLEAN) })
                ToolButton(StudioIcons.Equalizer, stringResource(R.string.ed_tool_eq), { vm.openTool(Tool.EQ) })
                ToolButton(StudioIcons.Dynamics, stringResource(R.string.ed_tool_dynamics), { vm.openTool(Tool.DYNAMICS) })
                ToolButton(StudioIcons.Effects, stringResource(R.string.ed_tool_effects), { vm.openTool(Tool.EFFECTS) })
                ToolButton(StudioIcons.Voice, stringResource(R.string.ed_tool_voice), { vm.openTool(Tool.VOICE) })
                ToolButton(StudioIcons.Sliders, stringResource(R.string.ed_tool_chain), { vm.openTool(Tool.CHAIN) })
                ToolButton(StudioIcons.Spectrum, stringResource(R.string.ed_tool_spectral), { vm.openTool(Tool.SPECTRAL) })
                ToolButton(StudioIcons.Stereo, stringResource(R.string.ed_tool_stereo), { vm.openTool(Tool.STEREO) })
                ToolButton(StudioIcons.Reverse, stringResource(R.string.ed_tool_reverse), vm::reverseClip)
                ToolButton(StudioIcons.Copy, stringResource(R.string.ed_duplicate), vm::duplicateClip)
                ToolButton(StudioIcons.Analyze, stringResource(R.string.ed_tool_analyze), { vm.openTool(Tool.ANALYZE) })
                ToolButton(StudioIcons.Trash, stringResource(R.string.ed_delete), vm::deleteClipsOnly, danger = true)
            } else {
                ToolButton(StudioIcons.Plus, stringResource(R.string.ed_tool_add), { vm.openTool(Tool.ADD) })
                ToolButton(StudioIcons.Mic, stringResource(R.string.ed_tool_record), { vm.openTool(Tool.RECORD) })
                ToolButton(StudioIcons.Split, stringResource(R.string.ed_tool_split), vm::splitAtPlayhead)
                ToolButton(StudioIcons.Trim, stringResource(R.string.ed_tool_edit), { vm.openTool(Tool.EDIT) })
                ToolButton(StudioIcons.Timeline, stringResource(R.string.ed_tool_time), { vm.openTool(Tool.TIME) })
                ToolButton(StudioIcons.Tracks, stringResource(R.string.ed_tool_tracks), { vm.openTool(Tool.TRACKS) })
                ToolButton(StudioIcons.Mixer, stringResource(R.string.ed_tool_mixer), { vm.openTool(Tool.MIXER) })
                ToolButton(StudioIcons.Clean, stringResource(R.string.ed_tool_clean), { vm.openTool(Tool.CLEAN) })
                ToolButton(StudioIcons.Equalizer, stringResource(R.string.ed_tool_eq), { vm.openTool(Tool.EQ) })
                ToolButton(StudioIcons.Dynamics, stringResource(R.string.ed_tool_dynamics), { vm.openTool(Tool.DYNAMICS) })
                ToolButton(StudioIcons.Effects, stringResource(R.string.ed_tool_effects), { vm.openTool(Tool.EFFECTS) })
                ToolButton(StudioIcons.Sliders, stringResource(R.string.ed_tool_chain), { vm.openTool(Tool.CHAIN) })
                ToolButton(StudioIcons.Silence, stringResource(R.string.ed_tool_silence), { vm.openTool(Tool.SILENCE) })
                ToolButton(StudioIcons.Label, stringResource(R.string.ed_tool_labels), { vm.openTool(Tool.LABELS) })
                ToolButton(StudioIcons.Generate, stringResource(R.string.ed_tool_generate), { vm.openTool(Tool.GENERATE) })
                ToolButton(StudioIcons.Analyze, stringResource(R.string.ed_tool_analyze), { vm.openTool(Tool.ANALYZE) })
                ToolButton(StudioIcons.Paste, stringResource(R.string.ed_paste), vm::paste, enabled = ui.clipboard > 0)
                ToolButton(StudioIcons.History, stringResource(R.string.ed_tool_history), { vm.openTool(Tool.HISTORY) })
            }
        }
    }
}

/** Shows the open tool's panel. */
@Composable
private fun ToolHost(tool: Tool, project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    LaunchedEffect(tool) { /* panels start from the saved edit */ }
    when (tool) {
        Tool.EDIT -> EditPanel(project, ui, vm)
        Tool.VOLUME -> VolumePanel(project, ui, vm)
        Tool.SPEED -> SpeedPanel(project, ui, vm)
        Tool.CLEAN -> EffectCategoryPanel(Tool.CLEAN, project, ui, vm)
        Tool.EQ -> EffectCategoryPanel(Tool.EQ, project, ui, vm)
        Tool.DYNAMICS -> EffectCategoryPanel(Tool.DYNAMICS, project, ui, vm)
        Tool.EFFECTS -> EffectCategoryPanel(Tool.EFFECTS, project, ui, vm)
        Tool.VOICE -> VoicePanel(project, ui, vm)
        Tool.CHAIN -> ChainPanel(project, ui, vm)
        Tool.SPECTRAL -> SpectralPanel(project, ui, vm)
        Tool.STEREO -> StereoPanel(project, ui, vm)
        Tool.ADD -> AddPanel(project, ui, vm)
        Tool.RECORD -> RecordPanel(project, ui, vm)
        Tool.GENERATE -> GeneratePanel(project, ui, vm)
        Tool.TRACKS -> TracksPanel(project, ui, vm)
        Tool.MIXER -> MixerPanel(project, ui, vm)
        Tool.LABELS -> LabelsPanel(project, ui, vm)
        Tool.SILENCE -> SilencePanel(project, ui, vm)
        Tool.ANALYZE -> AnalyzePanel(project, ui, vm)
        Tool.HISTORY -> HistoryPanel(ui, vm)
        Tool.EXPORT -> ExportPanel(project, ui, vm)
        Tool.TIME -> TimePanel(project, ui, vm)
    }
}
