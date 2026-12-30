package io.github.tankimprio.audioproduction.ui.screens.edit

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.EditExportOptions
import io.github.tankimprio.audioproduction.audio.EditExportScope
import io.github.tankimprio.audioproduction.audio.EditExporter
import io.github.tankimprio.audioproduction.audio.ExportFormat
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.domain.dsp.Generators
import io.github.tankimprio.audioproduction.domain.edit.EditOps
import io.github.tankimprio.audioproduction.domain.edit.EditProject
import io.github.tankimprio.audioproduction.domain.project.WorkStatus
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.LevelMeter
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.RecordButton
import io.github.tankimprio.audioproduction.ui.components.StatusBanner
import io.github.tankimprio.audioproduction.ui.components.StatusKind
import io.github.tankimprio.audioproduction.ui.components.StudioTextField
import io.github.tankimprio.audioproduction.ui.components.ValueSlider
import io.github.tankimprio.audioproduction.ui.components.dbText
import io.github.tankimprio.audioproduction.ui.components.signedDb
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.max

// ---------------------------------------------------------------------------------------------- add

/** Bring audio in: files, a video's sound, Project Studio scenes and takes, recording or generating. */
@Composable
fun AddPanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    val context = LocalContext.current
    val newTrack = stringResource(R.string.ed_new_track)
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        vm.importUris(context, uris, newTrack)
        vm.closeTool()
    }
    val video = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.importUris(context, listOf(uri), newTrack)
        vm.closeTool()
    }
    var fromProjects by rememberSaveable { mutableStateOf(false) }
    ToolPanel(stringResource(R.string.ed_tool_add), stringResource(R.string.ed_add_at_playhead, formatTime(ui.playhead, project.sampleRate)), vm::closeTool, onApply = null) {
        if (fromProjects) {
            ProjectScenePicker(vm) { fromProjects = false }
            return@ToolPanel
        }
        TileGrid(3, listOf(
            { m -> ToolTile(StudioIcons.Import, stringResource(R.string.ed_add_files), { files.launch(arrayOf("audio/*")) }, m) },
            { m -> ToolTile(StudioIcons.Video, stringResource(R.string.ed_add_video), { video.launch(arrayOf("video/*")) }, m) },
            { m -> ToolTile(StudioIcons.Folder, stringResource(R.string.ed_add_from_projects), { fromProjects = true }, m) },
            { m -> ToolTile(StudioIcons.Mic, stringResource(R.string.ed_tool_record), { vm.openTool(Tool.RECORD) }, m) },
            { m -> ToolTile(StudioIcons.Generate, stringResource(R.string.ed_tool_generate), { vm.openTool(Tool.GENERATE) }, m) },
            { m -> ToolTile(StudioIcons.Tracks, stringResource(R.string.ed_add_track), { vm.addTrack(""); vm.closeTool() }, m) },
        ))
        Text(stringResource(R.string.ed_add_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Projects → scenes: a scene comes in with each character on its own track. */
@Composable
private fun ProjectScenePicker(vm: EditorViewModel, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val projects by container.projects.projectSummaries.collectAsStateWithLifecycle(initialValue = emptyList())
    var projectId by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { if (projectId != null) projectId = null else onBack() }) { Icon(StudioIcons.Back, stringResource(R.string.cd_back)) }
        Text(stringResource(if (projectId == null) R.string.ed_pick_project else R.string.ed_pick_scene), style = MaterialTheme.typography.titleSmall)
    }
    val pid = projectId
    if (pid == null) {
        if (projects.isEmpty()) Text(stringResource(R.string.ed_no_projects), style = MaterialTheme.typography.bodyMedium)
        projects.forEach { p -> PickRow(p.name, null) { projectId = p.id } }
    } else {
        val scenes by remember(pid) { container.projects.scenes(pid) }.collectAsStateWithLifecycle(initialValue = emptyList())
        if (scenes.isEmpty()) Text(stringResource(R.string.ed_no_scenes), style = MaterialTheme.typography.bodyMedium)
        scenes.forEach { s ->
            val ready = s.recordedTakes > 0
            PickRow(s.title, if (s.status == WorkStatus.COMPLETED) stringResource(R.string.ed_scene_confirmed) else stringResource(R.string.ed_scene_takes, s.recordedTakes, s.requiredTakes), enabled = ready) {
                scope.launch {
                    val timeline = container.takes.timeline(s.id).filterNotNull().first()
                    vm.importScene(timeline)
                    vm.closeTool()
                }
            }
        }
    }
}

@Composable
private fun PickRow(title: String, subtitle: String?, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

// ---------------------------------------------------------------------------------------------- record

/** Record a new clip at the playhead; with a selected time, record over it (punch-in). */
@Composable
fun RecordPanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    val live by vm.recorderLive.collectAsState()
    var punch by rememberSaveable { mutableStateOf(false) }
    val name = stringResource(R.string.ed_recording_name)
    val newTrack = stringResource(R.string.ed_new_track)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startRecording(punch && ui.range != null)
    }
    val container = LocalAppContainer.current
    ToolPanel(stringResource(R.string.ed_tool_record), stringResource(R.string.ed_record_at, formatTime(ui.range?.first?.takeIf { punch } ?: ui.playhead, project.sampleRate)), {
        if (ui.recording) vm.stopRecording(name, newTrack)
        vm.closeTool()
    }, onApply = null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            RecordButton(recording = ui.recording, enabled = true, onClick = {
                if (ui.recording) vm.stopRecording(name, newTrack)
                else if (container.recorder.hasPermission()) vm.startRecording(punch && ui.range != null)
                else permission.launch(Manifest.permission.RECORD_AUDIO)
            })
            Column(Modifier.weight(1f)) {
                Text(formatTime(live.elapsedSamples, project.sampleRate), style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace)
                LevelMeter(live.peakDb)
                if (live.clipping) Text(stringResource(R.string.ed_clipping_warning), color = StudioTheme.colors.dangerText, style = MaterialTheme.typography.labelMedium)
            }
        }
        SwitchRow(stringResource(R.string.ed_overdub), ui.overdub, vm::setOverdub, enabled = !ui.recording)
        SwitchRow(stringResource(R.string.ed_punch_in), punch && ui.range != null, { punch = it }, enabled = ui.range != null && !ui.recording)
        Text(stringResource(R.string.ed_record_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------------------------------------- generate

internal enum class GenKind { TONE, CHIRP, NOISE, SILENCE, DTMF, PLUCK, DRUM, RHYTHM, ROOM_TONE }

/** Tones, chirps, noise, silence, DTMF, pluck, drum, rhythm track and room tone. */
@Composable
fun GeneratePanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    var kind by rememberSaveable { mutableStateOf(GenKind.TONE) }
    var seconds by rememberSaveable { mutableStateOf(2.0) }
    var freq by rememberSaveable { mutableStateOf(440.0) }
    var freq2 by rememberSaveable { mutableStateOf(1760.0) }
    var level by rememberSaveable { mutableStateOf(-12.0) }
    var wave by rememberSaveable { mutableStateOf(Generators.Wave.SINE) }
    var noise by rememberSaveable { mutableStateOf(Generators.Noise.PINK) }
    var digits by rememberSaveable { mutableStateOf("0123456789") }
    var bpm by rememberSaveable { mutableStateOf(100.0) }
    var bars by rememberSaveable { mutableStateOf(4.0) }
    val sr = project.sampleRate
    val newTrack = stringResource(R.string.ed_new_track)
    val label = stringResource(genLabel(kind))
    ToolPanel(stringResource(R.string.ed_tool_generate), label, vm::closeTool, onApply = null) {
        ChipRow(GenKind.entries, kind, { stringResource(genLabel(it)) }, { kind = it })
        val amp = Math.pow(10.0, level / 20)
        when (kind) {
            GenKind.TONE, GenKind.CHIRP -> ChipRow(Generators.Wave.entries, wave, { stringResource(waveLabel(it)) }, { wave = it })
            GenKind.NOISE -> ChipRow(Generators.Noise.entries, noise, { stringResource(noiseLabel(it)) }, { noise = it })
            GenKind.DTMF -> StudioTextField(digits, { v -> digits = v.filter { it in "0123456789*#ABCD" } }, stringResource(R.string.ed_gen_digits))
            else -> Unit
        }
        if (kind in setOf(GenKind.TONE, GenKind.CHIRP, GenKind.PLUCK, GenKind.DRUM)) {
            ValueSlider(stringResource(if (kind == GenKind.CHIRP) R.string.ed_gen_start_freq else R.string.ed_param_frequency), freq, 20.0..12_000.0, 10.0, formatParam(io.github.tankimprio.audioproduction.domain.dsp.ParamUnit.HZ, freq), { freq = it })
        }
        if (kind == GenKind.CHIRP) ValueSlider(stringResource(R.string.ed_gen_end_freq), freq2, 20.0..20_000.0, 10.0, formatParam(io.github.tankimprio.audioproduction.domain.dsp.ParamUnit.HZ, freq2), { freq2 = it })
        if (kind == GenKind.RHYTHM) {
            ValueSlider(stringResource(R.string.ed_gen_bpm), bpm, 30.0..240.0, 1.0, String.format(Locale.ROOT, "%.0f BPM", bpm), { bpm = it })
            ValueSlider(stringResource(R.string.ed_gen_bars), bars, 1.0..64.0, 1.0, String.format(Locale.ROOT, "%.0f", bars), { bars = it })
        }
        if (kind !in setOf(GenKind.DTMF, GenKind.RHYTHM)) {
            ValueSlider(stringResource(R.string.ed_length), seconds, 0.1..300.0, 0.1, String.format(Locale.ROOT, "%.1f s", seconds), { seconds = it })
        }
        if (kind != GenKind.SILENCE && kind != GenKind.ROOM_TONE) ValueSlider(stringResource(R.string.ed_gen_level), level, -60.0..0.0, 1.0, signedDb(level), { level = it })
        if (kind == GenKind.ROOM_TONE) Text(stringResource(R.string.ed_room_tone_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val roomSample = if (kind == GenKind.ROOM_TONE) remember(ui.range, ui.selectedClipIds) { vm.roomToneSample() } else null
        ActionButton(stringResource(R.string.ed_insert_at_playhead), {
            val samples = when (kind) {
                GenKind.TONE -> Generators.tone(sr, seconds, wave, freq, amp)
                GenKind.CHIRP -> Generators.chirp(sr, seconds, wave, freq, freq2, amp, amp, logarithmic = true)
                GenKind.NOISE -> Generators.noise(sr, seconds, noise, amp, System.nanoTime())
                GenKind.SILENCE -> Generators.silence(sr, seconds)
                GenKind.DTMF -> Generators.dtmf(sr, digits, 0.1, 0.1, amp)
                GenKind.PLUCK -> Generators.pluck(sr, freq, seconds, amp)
                GenKind.DRUM -> Generators.drum(sr, freq, seconds, 0.3, amp)
                GenKind.RHYTHM -> Generators.rhythm(sr, bpm, 4, bars.toInt(), amp)
                GenKind.ROOM_TONE -> roomSample?.let { Generators.roomTone(it, (seconds * sr).toInt(), sr) } ?: FloatArray(0)
            }
            vm.addGenerated(samples, label, newTrack)
            vm.closeTool()
        }, Modifier.fillMaxWidth(), enabled = kind != GenKind.ROOM_TONE || roomSample != null)
    }
}

// ---------------------------------------------------------------------------------------------- tracks and mixer

/** Add, rename, reorder, duplicate and delete tracks; align clips; mix & render. */
@Composable
fun TracksPanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var newName by rememberSaveable { mutableStateOf("") }
    val copy = stringResource(R.string.ed_copy_suffix)
    val mixName = stringResource(R.string.ed_mix_name)
    ToolPanel(stringResource(R.string.ed_tool_tracks), null, vm::closeTool, onApply = null) {
        project.tracks.forEachIndexed { i, t ->
            val name = t.name.ifBlank { stringResource(R.string.ed_track_n, i + 1) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(name, modifier = Modifier.weight(1f).clickable { renaming = t.id; newName = name }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (t.id == ui.selectedTrackId) StudioTheme.colors.accent else MaterialTheme.colorScheme.onSurface)
                IconButton(onClick = { vm.moveTrack(t.id, -1) }, enabled = i > 0) { Icon(StudioIcons.ArrowUp, stringResource(R.string.ed_move_up)) }
                IconButton(onClick = { vm.moveTrack(t.id, 1) }, enabled = i < project.tracks.size - 1) { Icon(StudioIcons.ArrowDown, stringResource(R.string.ed_move_down)) }
                IconButton(onClick = { vm.duplicateTrack(t.id, "$name $copy") }) { Icon(StudioIcons.Copy, stringResource(R.string.ed_duplicate)) }
                IconButton(onClick = { vm.removeTrack(t.id) }, enabled = project.tracks.size > 1) { Icon(StudioIcons.Trash, stringResource(R.string.ed_delete), tint = StudioTheme.colors.dangerText) }
            }
            if (renaming == t.id) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioTextField(newName, { newName = it }, stringResource(R.string.ed_name), Modifier.weight(1f))
                    ActionButton(stringResource(R.string.ed_save), { vm.updateTrack(t.id) { it.copy(name = newName.trim()) }; renaming = null })
                }
            }
        }
        QuietButton(stringResource(R.string.ed_add_track), { vm.addTrack("") }, Modifier.fillMaxWidth(), icon = StudioIcons.Plus)
        Text(stringResource(R.string.ed_align), style = MaterialTheme.typography.labelLarge)
        TileGrid(4, listOf(
            { m -> ToolTile(StudioIcons.SkipStart, stringResource(R.string.ed_align_zero), { vm.align(EditOps.Align.START_TO_ZERO) }, m) },
            { m -> ToolTile(StudioIcons.Align, stringResource(R.string.ed_align_start_playhead), { vm.align(EditOps.Align.START_TO_PLAYHEAD) }, m) },
            { m -> ToolTile(StudioIcons.Align, stringResource(R.string.ed_align_end_playhead), { vm.align(EditOps.Align.END_TO_PLAYHEAD) }, m) },
            { m -> ToolTile(StudioIcons.Merge, stringResource(R.string.ed_align_together), { vm.align(EditOps.Align.TOGETHER) }, m) },
        ))
        ActionButton(stringResource(R.string.ed_mix_render), { vm.mixAndRender(mixName); vm.closeTool() }, Modifier.fillMaxWidth(), enabled = project.duration > 0)
        Text(stringResource(R.string.ed_mix_render_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Track volume, pan, mute, solo and auto-duck; master effects, loudness target and the safety limiter. */
@Composable
fun MixerPanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    ToolPanel(stringResource(R.string.ed_tool_mixer), null, { vm.closeTool() }, onApply = { vm.applyDraft(EditAction.MIXER); vm.closeTool() }) {
        project.tracks.forEachIndexed { i, t ->
            Text(t.name.ifBlank { stringResource(R.string.ed_track_n, i + 1) }, style = MaterialTheme.typography.titleSmall, color = trackColor(t.colorIndex, MaterialTheme.colorScheme.background.luminance() < 0.5f))
            ValueSlider(stringResource(R.string.ed_track_volume), t.volumeDb, -40.0..12.0, 0.5, signedDb(t.volumeDb), { v -> vm.updateTrack(t.id, live = true) { it.copy(volumeDb = v) } })
            ValueSlider(stringResource(R.string.ed_track_pan), t.pan * 100, -100.0..100.0, 5.0, panText(t.pan), { v -> vm.updateTrack(t.id, live = true) { it.copy(pan = v / 100) } })
            Row {
                SwitchRow(stringResource(R.string.ed_mute_track), t.muted, { on -> vm.updateTrack(t.id, live = true) { it.copy(muted = on) } }, Modifier.weight(1f))
                SwitchRow(stringResource(R.string.ed_solo_track), t.solo, { on -> vm.updateTrack(t.id, live = true) { it.copy(solo = on) } }, Modifier.weight(1f))
            }
            SwitchRow(stringResource(R.string.ed_auto_duck), t.duck, { on -> vm.updateTrack(t.id, live = true) { it.copy(duck = on) } })
            if (t.duck) ValueSlider(stringResource(R.string.ed_duck_amount), t.duckAmountDb, 3.0..30.0, 1.0, signedDb(-t.duckAmountDb), { v -> vm.updateTrack(t.id, live = true) { it.copy(duckAmountDb = v) } })
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        Text(stringResource(R.string.ed_master), style = MaterialTheme.typography.titleSmall)
        val targets = listOf<Double?>(null, -14.0, -16.0, -18.0, -23.0)
        Text(stringResource(R.string.ed_loudness_target), style = MaterialTheme.typography.labelLarge)
        ChipRow(targets, project.master.loudnessTarget, { it?.let { v -> String.format(Locale.ROOT, "%.0f LUFS", v).replace('-', '−') } ?: stringResource(R.string.ed_off) }, vm::measureMasterLoudness)
        if (project.master.loudnessTarget != null) Text(stringResource(R.string.ed_master_gain, signedDb(project.master.appliedGainDb)), style = MaterialTheme.typography.bodySmall)
        SwitchRow(stringResource(R.string.ed_safety_limiter), project.master.limiter, { on -> vm.updateDraft { it.copy(master = it.master.copy(limiter = on)) } })
        if (project.master.limiter) ValueSlider(stringResource(R.string.ed_param_ceiling), project.master.ceilingDb, -6.0..0.0, 0.1, signedDb(project.master.ceilingDb), { v -> vm.updateDraft { it.copy(master = it.master.copy(ceilingDb = v)) } })
        QuietButton(stringResource(R.string.ed_master_effects), { vm.openTool(Tool.CHAIN, FxTarget.MASTER) }, Modifier.fillMaxWidth(), icon = StudioIcons.Sliders)
        LevelMeter(io.github.tankimprio.audioproduction.domain.dsp.Db.fromGain(max(ui.meter[0], ui.meter[1]).toDouble()))
        AbApplyBar(ui.hearingOriginal, vm::hearOriginal, onReset = vm::cancelDraft, onApply = { vm.applyDraft(EditAction.MIXER); vm.closeTool() }, applyEnabled = ui.hasDraft)
    }
}

// ---------------------------------------------------------------------------------------------- labels and silence

/** Labels: add, rename, delete, go to; regular labels and beat labels. */
@Composable
fun LabelsPanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    var text by rememberSaveable { mutableStateOf("") }
    var interval by rememberSaveable { mutableStateOf(30.0) }
    var beatThreshold by rememberSaveable { mutableStateOf(60.0) }
    val labelWord = stringResource(R.string.ed_label_word)
    val beatWord = stringResource(R.string.ed_beat_word)
    ToolPanel(stringResource(R.string.ed_tool_labels), null, vm::closeTool, onApply = null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioTextField(text, { text = it }, stringResource(R.string.ed_label_text), Modifier.weight(1f))
            ActionButton(stringResource(R.string.ed_add), {
                vm.addLabelAtSelection(text.ifBlank { "$labelWord ${project.labels.size + 1}" })
                text = ""
            })
        }
        Text(stringResource(if (ui.range != null) R.string.ed_label_on_selection else R.string.ed_label_at_playhead), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        project.labels.sortedBy { it.start }.forEach { l ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
                Text(formatTime(l.start, project.sampleRate), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 8.dp))
                Text(l.text, modifier = Modifier.weight(1f).clickable { vm.seek(l.start); if (l.end > l.start) vm.setRange(l.start..l.end) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { vm.removeLabel(l.id) }) { Icon(StudioIcons.Trash, stringResource(R.string.ed_delete), tint = StudioTheme.colors.dangerText) }
            }
        }
        HorizontalDivider()
        ValueSlider(stringResource(R.string.ed_label_every), interval, 1.0..600.0, 1.0, String.format(Locale.ROOT, "%.0f s", interval), { interval = it })
        QuietButton(stringResource(R.string.ed_add_regular_labels), { vm.regularLabels((interval * project.sampleRate).toLong()) { "$labelWord $it" } }, Modifier.fillMaxWidth())
        ValueSlider(stringResource(R.string.ed_beat_sensitivity), beatThreshold, 10.0..100.0, 5.0, String.format(Locale.ROOT, "%.0f %%", beatThreshold), { beatThreshold = it })
        QuietButton(stringResource(R.string.ed_find_beats), { vm.findBeats(beatThreshold) { "$beatWord $it" } }, Modifier.fillMaxWidth())
        Text(stringResource(R.string.ed_labels_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Find silences, then label them or the sounds, shorten long pauses or split at them. */
@Composable
fun SilencePanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    var threshold by rememberSaveable { mutableStateOf(-45.0) }
    var minSilence by rememberSaveable { mutableStateOf(500.0) }
    var minSound by rememberSaveable { mutableStateOf(100.0) }
    var keep by rememberSaveable { mutableStateOf(300.0) }
    val soundWord = stringResource(R.string.ed_sound_word)
    val silenceWord = stringResource(R.string.ed_silence_word)
    ToolPanel(stringResource(R.string.ed_tool_silence), ui.range?.let { stringResource(R.string.ed_on_selection) } ?: stringResource(R.string.ed_on_all_tracks), vm::closeTool, onApply = null) {
        ValueSlider(stringResource(R.string.ed_param_threshold), threshold, -80.0..-10.0, 1.0, signedDb(threshold), { threshold = it })
        ValueSlider(stringResource(R.string.ed_min_silence), minSilence, 50.0..5000.0, 50.0, String.format(Locale.ROOT, "%.2f s", minSilence / 1000), { minSilence = it })
        ValueSlider(stringResource(R.string.ed_min_sound), minSound, 0.0..2000.0, 50.0, String.format(Locale.ROOT, "%.2f s", minSound / 1000), { minSound = it })
        ActionButton(stringResource(R.string.ed_find_silence), { vm.findSilences(threshold, minSilence.toLong(), minSound.toLong()) }, Modifier.fillMaxWidth())
        Text(stringResource(R.string.ed_silences_found, ui.silences.size), style = MaterialTheme.typography.labelLarge)
        val has = ui.silences.isNotEmpty()
        ValueSlider(stringResource(R.string.ed_keep_pause), keep, 0.0..2000.0, 50.0, String.format(Locale.ROOT, "%.2f s", keep / 1000), { keep = it })
        TileGrid(4, listOf(
            { m -> ToolTile(StudioIcons.Silence, stringResource(R.string.ed_truncate), { vm.truncateSilences(keep.toLong()) }, m, enabled = has) },
            { m -> ToolTile(StudioIcons.Split, stringResource(R.string.ed_split_remove), { vm.splitAtSilences(true) }, m, enabled = has) },
            { m -> ToolTile(StudioIcons.Label, stringResource(R.string.ed_label_sounds), { vm.labelSounds { "$soundWord $it" } }, m, enabled = has) },
            { m -> ToolTile(StudioIcons.Label, stringResource(R.string.ed_label_silences), { vm.labelSilences { "$silenceWord $it" } }, m, enabled = has) },
        ))
        Text(stringResource(R.string.ed_silence_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------------------------------------- analyze

/** Loudness (LUFS, LRA), true peak, RMS, noise floor, contrast, clipping and the spectrum. */
@Composable
fun AnalyzePanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    var scope by rememberSaveable { mutableStateOf(if (ui.selectedClipIds.isNotEmpty()) EditorViewModel.AnalyzeScope.CLIP else EditorViewModel.AnalyzeScope.MIX) }
    ToolPanel(stringResource(R.string.ed_tool_analyze), null, vm::closeTool, onApply = null) {
        val options = buildList {
            add(EditorViewModel.AnalyzeScope.MIX)
            if (ui.range != null) add(EditorViewModel.AnalyzeScope.SELECTION)
            if (ui.selectedClipIds.isNotEmpty()) add(EditorViewModel.AnalyzeScope.CLIP)
        }
        ChipRow(options, scope, {
            stringResource(
                when (it) {
                    EditorViewModel.AnalyzeScope.MIX -> R.string.ed_scope_mix
                    EditorViewModel.AnalyzeScope.SELECTION -> R.string.ed_scope_selection
                    EditorViewModel.AnalyzeScope.CLIP -> R.string.ed_target_clip
                },
            )
        }, { scope = it })
        ActionButton(stringResource(R.string.ed_run_analysis), { vm.analyze(scope) }, Modifier.fillMaxWidth())
        val r = ui.report
        if (r != null) {
            val contrast = r.rmsDb - r.noiseFloorDb
            Metric(stringResource(R.string.ed_m_integrated), String.format(Locale.ROOT, "%.1f LUFS", r.loudness.integratedLufs).replace('-', '−'))
            Metric(stringResource(R.string.ed_m_range), String.format(Locale.ROOT, "%.1f LU", r.loudness.rangeLu))
            Metric(stringResource(R.string.ed_m_true_peak), String.format(Locale.ROOT, "%.1f dBTP", r.loudness.truePeakDb).replace('-', '−'))
            Metric(stringResource(R.string.ed_m_peak), dbText(r.peakDb))
            Metric(stringResource(R.string.ed_m_rms), dbText(r.rmsDb))
            Metric(stringResource(R.string.ed_m_noise), dbText(r.noiseFloorDb))
            Metric(stringResource(R.string.ed_m_contrast), String.format(Locale.ROOT, "%.1f dB", contrast))
            Metric(stringResource(R.string.ed_m_clipping), r.clipping.size.toString())
            if (r.clipping.isNotEmpty()) QuietButton(stringResource(R.string.ed_go_first_clip), { vm.seek(r.clipping.first().start) }, Modifier.fillMaxWidth())
            Text(stringResource(R.string.ed_spectrum), style = MaterialTheme.typography.labelLarge)
            SpectrumBars(r.spectrumDb)
            Text(stringResource(R.string.ed_analysis_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SpectrumBars(db: DoubleArray) {
    val accent = StudioTheme.colors.accent
    Canvas(Modifier.fillMaxWidth().height(60.dp)) {
        if (db.isEmpty()) return@Canvas
        val bw = size.width / db.size
        val top = db.max()
        db.forEachIndexed { i, v ->
            val h = (((v - (top - 60)) / 60).coerceIn(0.0, 1.0) * size.height).toFloat()
            drawRect(accent, Offset(i * bw, size.height - h), Size(bw * 0.8f, h))
        }
    }
}

// ---------------------------------------------------------------------------------------------- history

@Composable
fun HistoryPanel(ui: EditorUi, vm: EditorViewModel) {
    ToolPanel(stringResource(R.string.ed_tool_history), stringResource(R.string.ed_history_help), vm::closeTool, onApply = null) {
        ui.history.forEachIndexed { i, action ->
            val current = i == ui.historyIndex
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(enabled = !current) { vm.jumpTo(i) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${i + 1}.", fontFamily = FontFamily.Monospace, modifier = Modifier.padding(end = 8.dp))
                Text(stringResource(actionLabel(action)), modifier = Modifier.weight(1f), color = if (current) StudioTheme.colors.accent else MaterialTheme.colorScheme.onSurface)
                if (current) Icon(StudioIcons.Check, contentDescription = stringResource(R.string.ed_current_step), tint = StudioTheme.colors.accent)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------- export

/** Export: format, quality, channels, loudness, what to export; progress, then share. */
@Composable
fun ExportPanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    val container = LocalAppContainer.current
    val exporter = container.editExporter
    val status by exporter.status.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var format by rememberSaveable { mutableStateOf(ExportFormat.WAV) }
    var bits by rememberSaveable { mutableStateOf(24) }
    var bitrate by rememberSaveable { mutableStateOf(192) }
    var rate by rememberSaveable { mutableStateOf(48_000) }
    var stereo by rememberSaveable { mutableStateOf(project.hasStereoContent) }
    var loudness by rememberSaveable { mutableStateOf<Double?>(null) }
    var scope by rememberSaveable { mutableStateOf(EditExportScope.MIX) }
    var title by rememberSaveable { mutableStateOf(project.name) }
    LaunchedEffect(Unit) { exporter.clear() }
    val options = EditExportOptions(format, if (format == ExportFormat.OPUS) 48_000 else rate, bits, stereo, bitrate, loudness, -1.0, title, "")
    val single = scope == EditExportScope.MIX || scope == EditExportScope.SELECTION
    val one = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mime)) { uri: Uri? ->
        vm.saved?.let { p -> if (uri != null) exporter.export(p, scope, options, uri, ui.range) }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        vm.saved?.let { p -> if (uri != null) exporter.export(p, scope, options, uri, ui.range) }
    }
    ToolPanel(stringResource(R.string.ed_export), null, vm::closeTool, onApply = null) {
        ChipRow(ExportFormat.entries.filter { it.available }, format, { stringResource(formatLabel(it)) }, { format = it })
        if (!ExportFormat.OPUS.available) Text(stringResource(R.string.ed_opus_needs_10), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when (format) {
            ExportFormat.WAV -> ChipRow(listOf(16, 24, 32), bits, { if (it == 32) stringResource(R.string.ed_32_float) else "$it-bit" }, { bits = it })
            ExportFormat.FLAC -> ChipRow(listOf(16, 24), if (bits == 16) 16 else 24, { "$it-bit" }, { bits = it })
            else -> ChipRow(listOf(96, 128, 192, 256, 320), bitrate, { "$it kbps" }, { bitrate = it })
        }
        if (format != ExportFormat.OPUS) ChipRow(listOf(48_000, 44_100), rate, { if (it == 48_000) "48 kHz" else "44.1 kHz" }, { rate = it })
        ChipRow(listOf(false, true), stereo, { stringResource(if (it) R.string.ed_stereo else R.string.ed_mono) }, { stereo = it })
        Text(stringResource(R.string.ed_loudness_target), style = MaterialTheme.typography.labelLarge)
        ChipRow(listOf<Double?>(null, -14.0, -16.0, -18.0, -23.0), loudness, { it?.let { v -> String.format(Locale.ROOT, "%.0f LUFS", v).replace('-', '−') } ?: stringResource(R.string.ed_keep_level) }, { loudness = it })
        ChipRow(
            buildList {
                add(EditExportScope.MIX)
                if (ui.range != null) add(EditExportScope.SELECTION)
                if (project.tracks.size > 1) add(EditExportScope.TRACKS)
                if (project.labels.any { it.end > it.start }) add(EditExportScope.LABELS)
            },
            scope,
            {
                stringResource(
                    when (it) {
                        EditExportScope.MIX -> R.string.ed_scope_mix
                        EditExportScope.SELECTION -> R.string.ed_scope_selection
                        EditExportScope.TRACKS -> R.string.ed_scope_tracks
                        EditExportScope.LABELS -> R.string.ed_scope_labels
                    },
                )
            },
            { scope = it },
        )
        StudioTextField(title, { title = it }, stringResource(R.string.ed_title_tag))
        if (format.lossy) Text(stringResource(R.string.ed_lossy_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when (val st = status) {
            is EditExporter.Status.Working -> StatusBanner(StatusKind.WORKING, stringResource(exportStepLabel(st.step)), progress = st.fraction,
                body = stringResource(R.string.ed_tap_to_cancel), onClick = exporter::cancel)
            is EditExporter.Status.Done -> {
                StatusBanner(StatusKind.DONE, stringResource(R.string.ed_export_done, st.files))
                st.lastUri?.let { uri ->
                    QuietButton(stringResource(R.string.ed_share), {
                        val send = Intent(Intent.ACTION_SEND).setType(format.mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, null))
                    }, Modifier.fillMaxWidth(), icon = StudioIcons.Share)
                }
            }
            EditExporter.Status.Failed -> StatusBanner(StatusKind.PROBLEM, stringResource(R.string.ed_export_failed))
            EditExporter.Status.NoSpace -> StatusBanner(StatusKind.PROBLEM, stringResource(R.string.ed_no_space))
            EditExporter.Status.NothingToExport -> StatusBanner(StatusKind.PROBLEM, stringResource(R.string.ed_nothing_to_export))
            null -> Unit
        }
        ActionButton(stringResource(R.string.ed_export_now), {
            if (single) one.launch(EditExporter.fileName(title.ifBlank { project.name }, format)) else folder.launch(null)
        }, Modifier.fillMaxWidth(), enabled = status !is EditExporter.Status.Working && project.duration > 0)
    }
}
