package io.github.tankimprio.audioproduction.ui.screens.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.domain.dsp.ChannelOp
import io.github.tankimprio.audioproduction.domain.edit.EditClip
import io.github.tankimprio.audioproduction.domain.edit.EditProject
import io.github.tankimprio.audioproduction.domain.edit.EnvelopePoint
import io.github.tankimprio.audioproduction.domain.edit.FadeCurve
import io.github.tankimprio.audioproduction.domain.edit.envelopeDb
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.StudioTextField
import io.github.tankimprio.audioproduction.ui.components.ValueSlider
import io.github.tankimprio.audioproduction.ui.components.signedDb
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import java.util.Locale
import kotlin.math.roundToLong

private fun EditorUi.firstClip(p: EditProject): EditClip? = selectedClipIds.firstOrNull()?.let { p.clip(it) }

private fun secondsText(frames: Long, sr: Int) = String.format(Locale.ROOT, "%.2f s", frames.toDouble() / sr)

/** Cut, copy, paste, split, keep, silence, join, nudge, ripple and snap. */
@Composable
fun EditPanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    var insertMs by rememberSaveable { mutableStateOf(1000.0) }
    ToolPanel(
        title = stringResource(R.string.ed_tool_edit),
        subtitle = ui.firstClip(project)?.name ?: ui.range?.let { stringResource(R.string.ed_on_selection) } ?: stringResource(R.string.ed_on_all_tracks),
        onClose = vm::closeTool,
        onApply = null,
    ) {
        TileGrid(4, listOf(
            { m -> ToolTile(StudioIcons.Split, stringResource(R.string.ed_split_playhead), vm::splitAtPlayhead, m) },
            { m -> ToolTile(StudioIcons.Silence, stringResource(R.string.ed_split_silence), { vm.openTool(Tool.SILENCE) }, m) },
            { m -> ToolTile(StudioIcons.Trim, stringResource(R.string.ed_keep_selection), vm::keepSelection, m) },
            { m -> ToolTile(StudioIcons.Trash, stringResource(R.string.ed_delete_selection), vm::deleteSelection, m, danger = true) },
            { m -> ToolTile(StudioIcons.Copy, stringResource(R.string.ed_copy), { vm.copySelection(false) }, m) },
            { m -> ToolTile(StudioIcons.Split, stringResource(R.string.ed_cut), { vm.copySelection(true) }, m) },
            { m -> ToolTile(StudioIcons.Paste, stringResource(R.string.ed_paste), vm::paste, m, enabled = ui.clipboard > 0) },
            { m -> ToolTile(StudioIcons.Copy, stringResource(R.string.ed_duplicate), vm::duplicateClip, m) },
            { m -> ToolTile(StudioIcons.Mute, stringResource(R.string.ed_silence_selection), vm::silenceSelection, m, enabled = ui.range != null) },
            { m -> ToolTile(StudioIcons.Merge, stringResource(R.string.ed_join), vm::joinSelected, m, enabled = ui.selectedClipIds.size > 1) },
            { m -> ToolTile(StudioIcons.ChevronLeft, stringResource(R.string.ed_nudge_left), { vm.nudgeClip(-480) }, m, enabled = ui.selectedClipIds.isNotEmpty()) },
            { m -> ToolTile(StudioIcons.ChevronRight, stringResource(R.string.ed_nudge_right), { vm.nudgeClip(480) }, m, enabled = ui.selectedClipIds.isNotEmpty()) },
        ))
        ValueSlider(
            label = stringResource(R.string.ed_insert_silence_length),
            value = insertMs, range = 100.0..30_000.0, step = 100.0,
            valueText = String.format(Locale.ROOT, "%.1f s", insertMs / 1000),
            onChange = { insertMs = it },
        )
        QuietButton(stringResource(R.string.ed_insert_silence), { vm.insertSilence((insertMs * 48).roundToLong()) }, Modifier.fillMaxWidth(), icon = StudioIcons.Plus)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchRow(stringResource(R.string.ed_ripple), ui.ripple, { vm.toggleRipple() }, Modifier.weight(1f))
            SwitchRow(stringResource(R.string.ed_snap), ui.snap, { vm.toggleSnap() }, Modifier.weight(1f))
        }
        Text(stringResource(R.string.ed_edit_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private enum class VolumeTab { VOLUME, FADE, ENVELOPE, PAN, CROSSFADE }

/** Clip volume, fades (with curve), volume points (envelope), track pan and crossfade. */
@Composable
fun VolumePanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    var tab by rememberSaveable { mutableStateOf(VolumeTab.VOLUME) }
    val clip = ui.firstClip(project)
    val sr = project.sampleRate
    ToolPanel(stringResource(R.string.ed_tool_volume), clip?.name, vm::closeTool, onApply = { vm.applyDraft(EditAction.VOLUME); vm.closeTool() }) {
        ChipRow(VolumeTab.entries, tab, {
            stringResource(
                when (it) {
                    VolumeTab.VOLUME -> R.string.ed_volume
                    VolumeTab.FADE -> R.string.ed_fade
                    VolumeTab.ENVELOPE -> R.string.ed_envelope
                    VolumeTab.PAN -> R.string.ed_pan
                    VolumeTab.CROSSFADE -> R.string.ed_crossfade
                },
            )
        }, { tab = it })
        if (clip == null) {
            Text(stringResource(R.string.ed_select_clip_first), style = MaterialTheme.typography.bodyMedium)
            return@ToolPanel
        }
        when (tab) {
            VolumeTab.VOLUME -> ValueSlider(stringResource(R.string.ed_clip_volume), clip.gainDb, -40.0..18.0, 0.5, signedDb(clip.gainDb), { v -> vm.updateClipsDraft { it.copy(gainDb = v) } })
            VolumeTab.FADE -> {
                val maxFade = (clip.length / 2).coerceAtLeast(1).toDouble()
                ValueSlider(stringResource(R.string.ed_fade_in), clip.fadeIn.toDouble().coerceAtMost(maxFade), 0.0..maxFade, sr * 0.05, secondsText(clip.fadeIn, sr), { v -> vm.updateClipsDraft { it.copy(fadeIn = v.roundToLong()) } })
                ValueSlider(stringResource(R.string.ed_fade_out), clip.fadeOut.toDouble().coerceAtMost(maxFade), 0.0..maxFade, sr * 0.05, secondsText(clip.fadeOut, sr), { v -> vm.updateClipsDraft { it.copy(fadeOut = v.roundToLong()) } })
                ChipRow(FadeCurve.entries, clip.fadeCurve, { stringResource(fadeCurveLabel(it)) }, { c -> vm.updateClipsDraft { it.copy(fadeCurve = c) } })
            }
            VolumeTab.ENVELOPE -> {
                val offset = (ui.playhead - clip.position).coerceIn(0, clip.length)
                val here = envelopeDb(clip.envelope, offset)
                Text(stringResource(R.string.ed_envelope_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ValueSlider(stringResource(R.string.ed_point_at_playhead), here, -24.0..12.0, 0.5, signedDb(here), { v ->
                    vm.updateClipsDraft { c ->
                        val off = (ui.playhead - c.position).coerceIn(0, c.length)
                        c.copy(envelope = (c.envelope.filterNot { kotlin.math.abs(it.offset - off) < sr / 50 } + EnvelopePoint(off, v)).sortedBy { it.offset })
                    }
                })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.ed_points_count, clip.envelope.size), modifier = Modifier.weight(1f))
                    QuietButton(stringResource(R.string.ed_remove_point), { vm.updateClipsDraft { c ->
                        val off = (ui.playhead - c.position).coerceIn(0, c.length)
                        c.copy(envelope = c.envelope.filterNot { kotlin.math.abs(it.offset - off) < sr / 10 })
                    } })
                    QuietButton(stringResource(R.string.ed_clear), { vm.updateClipsDraft { it.copy(envelope = emptyList()) } })
                }
            }
            VolumeTab.PAN -> {
                val track = project.trackOf(clip.id)
                if (track != null) {
                    ValueSlider(stringResource(R.string.ed_track_pan), track.pan * 100, -100.0..100.0, 5.0, panText(track.pan), { v -> vm.updateTrack(track.id, live = true) { it.copy(pan = v / 100) } })
                    ValueSlider(stringResource(R.string.ed_track_volume), track.volumeDb, -40.0..12.0, 0.5, signedDb(track.volumeDb), { v -> vm.updateTrack(track.id, live = true) { it.copy(volumeDb = v) } })
                }
            }
            VolumeTab.CROSSFADE -> {
                var ms by rememberSaveable { mutableStateOf(500.0) }
                Text(stringResource(R.string.ed_crossfade_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ValueSlider(stringResource(R.string.ed_length), ms, 20.0..5000.0, 10.0, String.format(Locale.ROOT, "%.2f s", ms / 1000), { ms = it })
                ActionButton(stringResource(R.string.ed_make_crossfade), { vm.crossfade((ms * sr / 1000).roundToLong()) }, Modifier.fillMaxWidth())
            }
        }
        AbApplyBar(ui.hearingOriginal, vm::hearOriginal, onReset = {
            vm.updateClipsDraft { it.copy(gainDb = 0.0, fadeIn = 0, fadeOut = 0, fadeCurve = FadeCurve.SMOOTH, envelope = emptyList()) }
        }, onApply = { vm.applyDraft(EditAction.VOLUME); vm.closeTool() }, applyEnabled = ui.hasDraft)
    }
}

fun panText(pan: Double): String = when {
    pan < -0.01 -> String.format(Locale.ROOT, "L %.0f", -pan * 100)
    pan > 0.01 -> String.format(Locale.ROOT, "R %.0f", pan * 100)
    else -> "C"
}

private enum class SpeedTab { SPEED, PITCH, TEMPO, CURVE, STRETCH, REPEAT }

/** Tape speed, pitch (with formant), tempo, speed curve, Paulstretch and repeat. */
@Composable
fun SpeedPanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    var tab by rememberSaveable { mutableStateOf(SpeedTab.SPEED) }
    val clip = ui.firstClip(project)
    ToolPanel(stringResource(R.string.ed_tool_speed), clip?.name, vm::closeTool, onApply = { vm.applyDraft(EditAction.SPEED); vm.closeTool() }) {
        ChipRow(SpeedTab.entries, tab, {
            stringResource(
                when (it) {
                    SpeedTab.SPEED -> R.string.ed_speed_tape
                    SpeedTab.PITCH -> R.string.ed_pitch
                    SpeedTab.TEMPO -> R.string.ed_tempo
                    SpeedTab.CURVE -> R.string.ed_speed_curve
                    SpeedTab.STRETCH -> R.string.ed_paulstretch
                    SpeedTab.REPEAT -> R.string.ed_repeat
                },
            )
        }, { tab = it })
        if (clip == null) {
            Text(stringResource(R.string.ed_select_clip_first))
            return@ToolPanel
        }
        val p = clip.process
        when (tab) {
            SpeedTab.SPEED -> {
                Text(stringResource(R.string.ed_speed_tape_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ValueSlider(stringResource(R.string.ed_speed), p.speed, 0.25..4.0, 0.01, String.format(Locale.ROOT, "%.2f×", p.speed), { v ->
                    vm.updateClipsDraft { it.copy(process = it.process.copy(speed = v, speedEndOrNull = null)) }
                })
            }
            SpeedTab.PITCH -> {
                ValueSlider(stringResource(R.string.ed_pitch), p.pitchSemis, -24.0..24.0, 0.5, String.format(Locale.ROOT, "%+.1f st", p.pitchSemis), { v ->
                    vm.updateClipsDraft { it.copy(process = it.process.copy(pitchSemis = v)) }
                })
                SwitchRow(stringResource(R.string.ed_keep_formant), p.keepFormant, { on -> vm.updateClipsDraft { it.copy(process = it.process.copy(keepFormant = on)) } })
                ValueSlider(stringResource(R.string.ed_formant_shift), p.formantSemis, -12.0..12.0, 0.5, String.format(Locale.ROOT, "%+.1f st", p.formantSemis), { v ->
                    vm.updateClipsDraft { it.copy(process = it.process.copy(formantSemis = v)) }
                })
            }
            SpeedTab.TEMPO -> {
                Text(stringResource(R.string.ed_tempo_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ValueSlider(stringResource(R.string.ed_tempo), p.tempo, 0.5..2.0, 0.01, String.format(Locale.ROOT, "%.2f×", p.tempo), { v ->
                    vm.updateClipsDraft { it.copy(process = it.process.copy(tempo = v)) }
                })
            }
            SpeedTab.CURVE -> {
                Text(stringResource(R.string.ed_speed_curve_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ValueSlider(stringResource(R.string.ed_speed_start), p.speed, 0.25..4.0, 0.01, String.format(Locale.ROOT, "%.2f×", p.speed), { v ->
                    vm.updateClipsDraft { it.copy(process = it.process.copy(speed = v, speedEndOrNull = it.process.speedEnd)) }
                })
                ValueSlider(stringResource(R.string.ed_speed_end), p.speedEnd, 0.25..4.0, 0.01, String.format(Locale.ROOT, "%.2f×", p.speedEnd), { v ->
                    vm.updateClipsDraft { it.copy(process = it.process.copy(speedEndOrNull = v)) }
                })
            }
            SpeedTab.STRETCH -> {
                Text(stringResource(R.string.ed_paulstretch_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ValueSlider(stringResource(R.string.ed_stretch_factor), p.stretch, 1.0..50.0, 0.5, String.format(Locale.ROOT, "%.1f×", p.stretch), { v ->
                    vm.updateClipsDraft { it.copy(process = it.process.copy(stretch = v)) }
                })
            }
            SpeedTab.REPEAT -> {
                ValueSlider(stringResource(R.string.ed_repeat_times), p.repeat.toDouble(), 0.0..50.0, 1.0, p.repeat.toString(), { v ->
                    vm.updateClipsDraft { it.copy(process = it.process.copy(repeat = v.toInt())) }
                })
            }
        }
        Text(stringResource(R.string.ed_length_now, secondsText(clip.length, project.sampleRate)), style = MaterialTheme.typography.labelMedium)
        AbApplyBar(ui.hearingOriginal, vm::hearOriginal, onReset = {
            vm.updateClipsDraft { it.copy(process = it.process.copy(speed = 1.0, speedEndOrNull = null, tempo = 1.0, pitchSemis = 0.0, formantSemis = 0.0, keepFormant = true, stretch = 1.0, repeat = 0)) }
        }, onApply = { vm.applyDraft(EditAction.SPEED); vm.closeTool() }, applyEnabled = ui.hasDraft)
    }
}

/** Channel tools: mono mix, left / right only, swap, split a stereo track, vocal reduce/isolate, width. */
@Composable
fun StereoPanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    val clip = ui.firstClip(project)
    val track = clip?.let { project.trackOf(it.id) } ?: project.track(ui.selectedTrackId ?: "")
    val left = stringResource(R.string.ed_left)
    val right = stringResource(R.string.ed_right)
    ToolPanel(stringResource(R.string.ed_tool_stereo), clip?.name ?: track?.name, vm::closeTool, onApply = null) {
        val stereoSource = clip?.let { project.source(it.sourceId)?.channels ?: 1 } ?: 1
        if (clip != null && stereoSource < 2) Text(stringResource(R.string.ed_mono_source_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TileGrid(4, listOf(
            { m -> ToolTile(StudioIcons.Stereo, stringResource(R.string.ed_ch_keep), { vm.setChannelOp(ChannelOp.NONE) }, m, selected = clip?.process?.channelOp == ChannelOp.NONE) },
            { m -> ToolTile(StudioIcons.Merge, stringResource(R.string.ed_ch_mono), { vm.setChannelOp(ChannelOp.MONO_MIX) }, m, selected = clip?.process?.channelOp == ChannelOp.MONO_MIX) },
            { m -> ToolTile(StudioIcons.ChevronLeft, stringResource(R.string.ed_ch_left), { vm.setChannelOp(ChannelOp.LEFT_ONLY) }, m, selected = clip?.process?.channelOp == ChannelOp.LEFT_ONLY, enabled = stereoSource > 1) },
            { m -> ToolTile(StudioIcons.ChevronRight, stringResource(R.string.ed_ch_right), { vm.setChannelOp(ChannelOp.RIGHT_ONLY) }, m, selected = clip?.process?.channelOp == ChannelOp.RIGHT_ONLY, enabled = stereoSource > 1) },
            { m -> ToolTile(StudioIcons.Reset, stringResource(R.string.ed_ch_swap), { vm.setChannelOp(ChannelOp.SWAP) }, m, selected = clip?.process?.channelOp == ChannelOp.SWAP, enabled = stereoSource > 1) },
            { m -> ToolTile(StudioIcons.Tracks, stringResource(R.string.ed_split_stereo), { track?.let { vm.splitStereo(it.id, "${it.name} · $left", "${it.name} · $right") } }, m, enabled = track != null) },
            { m -> ToolTile(StudioIcons.Voice, stringResource(R.string.ed_fx_vocal), { vm.setFxTarget(FxTarget.CLIP); vm.openTool(Tool.CLEAN) }, m, enabled = stereoSource > 1) },
            { m -> ToolTile(StudioIcons.Stereo, stringResource(R.string.ed_fx_stereo_widen), { vm.openTool(Tool.EFFECTS) }, m) },
        ))
        Text(stringResource(R.string.ed_stereo_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Precise times: type the playhead or the selection, mark in / out, select all. */
@Composable
fun TimePanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    val sr = project.sampleRate
    var at by rememberSaveable(ui.playhead) { mutableStateOf(formatTime(ui.playhead, sr, 3)) }
    var start by rememberSaveable(ui.range) { mutableStateOf(ui.range?.let { formatTime(it.first, sr, 3) } ?: "") }
    var end by rememberSaveable(ui.range) { mutableStateOf(ui.range?.let { formatTime(it.last, sr, 3) } ?: "") }
    ToolPanel(stringResource(R.string.ed_tool_time), stringResource(R.string.ed_time_format_hint), vm::closeTool, onApply = null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioTextField(at, { at = it }, stringResource(R.string.ed_playhead), Modifier.weight(1f))
            ActionButton(stringResource(R.string.ed_go), { parseTime(at, sr)?.let(vm::seek) }, enabled = parseTime(at, sr) != null)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioTextField(start, { start = it }, stringResource(R.string.ed_sel_start), Modifier.weight(1f))
            StudioTextField(end, { end = it }, stringResource(R.string.ed_sel_end), Modifier.weight(1f))
        }
        val a = parseTime(start, sr)
        val b = parseTime(end, sr)
        TileGrid(4, listOf(
            { m -> ToolTile(StudioIcons.Check, stringResource(R.string.ed_set_selection), { if (a != null && b != null) vm.setRange(minOf(a, b)..maxOf(a, b)) }, m, enabled = a != null && b != null && a != b) },
            { m -> ToolTile(StudioIcons.SkipStart, stringResource(R.string.ed_mark_in), vm::markIn, m) },
            { m -> ToolTile(StudioIcons.SkipEnd, stringResource(R.string.ed_mark_out), vm::markOut, m) },
            { m -> ToolTile(StudioIcons.Close, stringResource(R.string.ed_clear_selection), { vm.setRange(null) }, m, enabled = ui.range != null) },
            { m -> ToolTile(StudioIcons.Tracks, stringResource(R.string.ed_select_all_clips), vm::selectAll, m) },
            { m -> ToolTile(StudioIcons.ChevronLeft, "−10 ms", { vm.nudge(-sr / 100L) }, m) },
            { m -> ToolTile(StudioIcons.ChevronRight, "+10 ms", { vm.nudge(sr / 100L) }, m) },
            { m -> ToolTile(StudioIcons.Loop, stringResource(R.string.ed_loop), vm::toggleLoop, m, selected = ui.loop) },
        ))
    }
}
