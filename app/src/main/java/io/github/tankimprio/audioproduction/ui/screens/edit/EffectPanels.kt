package io.github.tankimprio.audioproduction.ui.screens.edit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.domain.dsp.EffectCategory
import io.github.tankimprio.audioproduction.domain.dsp.EffectFactory
import io.github.tankimprio.audioproduction.domain.dsp.EffectSpec
import io.github.tankimprio.audioproduction.domain.dsp.EffectType
import io.github.tankimprio.audioproduction.domain.dsp.Eq
import io.github.tankimprio.audioproduction.domain.dsp.SpectralBox
import io.github.tankimprio.audioproduction.domain.dsp.SpectralMode
import io.github.tankimprio.audioproduction.domain.dsp.Spectrogram
import io.github.tankimprio.audioproduction.domain.dsp.bandKey
import io.github.tankimprio.audioproduction.domain.edit.EditProject
import io.github.tankimprio.audioproduction.domain.edit.VoiceChanger
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.ValueSlider
import io.github.tankimprio.audioproduction.ui.components.signedDb
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

private fun typesFor(tool: Tool): List<EffectType> = when (tool) {
    Tool.CLEAN -> EffectType.inCategory(EffectCategory.CLEAN)
    Tool.EQ -> EffectType.inCategory(EffectCategory.EQ)
    Tool.DYNAMICS -> EffectType.inCategory(EffectCategory.DYNAMICS)
    else -> EffectType.inCategory(EffectCategory.CREATIVE) + EffectType.inCategory(EffectCategory.STEREO)
}

private fun toolTitle(tool: Tool): Int = when (tool) {
    Tool.CLEAN -> R.string.ed_tool_clean
    Tool.EQ -> R.string.ed_tool_eq
    Tool.DYNAMICS -> R.string.ed_tool_dynamics
    else -> R.string.ed_tool_effects
}

/** Clip / Track / Master: where the effects of this panel go. */
@Composable
fun TargetChips(ui: EditorUi, vm: EditorViewModel) {
    val options = buildList {
        if (ui.selectedClipIds.isNotEmpty()) add(FxTarget.CLIP)
        if (ui.selectedTrackId != null) add(FxTarget.TRACK)
        add(FxTarget.MASTER)
    }
    ChipRow(options, ui.fxTarget, {
        stringResource(
            when (it) {
                FxTarget.CLIP -> R.string.ed_target_clip
                FxTarget.TRACK -> R.string.ed_target_track
                FxTarget.MASTER -> R.string.ed_target_master
            },
        )
    }, vm::setFxTarget)
}

/** One panel per effect group: choose an effect, switch it on, set its values; A/B, reset, apply. */
@Composable
fun EffectCategoryPanel(tool: Tool, project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    val types = typesFor(tool)
    var typeName by rememberSaveable(tool) { mutableStateOf(types.first().name) }
    val type = EffectType.valueOf(typeName)
    val effects = vm.currentEffects(project)
    val spec = effects.firstOrNull { it.type == type && !it.id.startsWith(VoiceChanger.TAG) }
    val stereo = project.hasStereoContent || ui.fxTarget != FxTarget.CLIP
    ToolPanel(stringResource(toolTitle(tool)), stringResource(effectLabel(type)), vm::closeTool, onApply = { vm.applyDraft(EditAction.EFFECTS); vm.closeTool() }) {
        TargetChips(ui, vm)
        ChipRow(types, type, { t ->
            val on = effects.any { it.type == t && it.enabled }
            stringResource(effectLabel(t)) + if (on) " •" else ""
        }, { typeName = it.name })
        SwitchRow(stringResource(R.string.ed_effect_on), spec?.enabled == true, { on ->
            if (spec == null) vm.ensureEffect(type) else vm.setEffectEnabled(spec.id, on)
        })
        if (type.stereoOnly && !stereo) Text(stringResource(R.string.ed_needs_stereo), style = MaterialTheme.typography.bodySmall, color = StudioTheme.colors.warningText)
        Text(stringResource(effectHelp(type)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val shown = spec ?: EffectSpec("preview", type)
        if (type.category == EffectCategory.EQ) EqCurve(shown, project.sampleRate)
        when (type) {
            EffectType.GRAPHIC_EQ -> GraphicEqControls(shown, project, ui, vm)
            else -> type.params.filter { !it.hidden }.forEach { ps ->
                ParamControl(ps, shown.value(ps.key)) { v ->
                    val id = spec?.id ?: vm.ensureEffect(type)
                    vm.setEffectParam(id, ps.key, v)
                }
            }
        }
        when (type) {
            EffectType.NOISE_REDUCTION -> {
                val learned = spec?.data?.isNotEmpty() == true
                Text(stringResource(if (learned) R.string.ed_noise_learned else R.string.ed_noise_adaptive), style = MaterialTheme.typography.bodySmall)
                QuietButton(
                    stringResource(R.string.ed_learn_noise),
                    { vm.captureNoiseProfile(spec?.id ?: vm.ensureEffect(type)) },
                    Modifier.fillMaxWidth(),
                    enabled = ui.fxTarget == FxTarget.CLIP && ui.range != null,
                )
            }
            EffectType.NORMALIZE, EffectType.LOUDNESS -> {
                val applied = spec?.value("applied") ?: 0.0
                Text(stringResource(R.string.ed_measured_gain, signedDb(applied)), style = MaterialTheme.typography.bodySmall)
                QuietButton(stringResource(R.string.ed_measure_now), { spec ?: vm.ensureEffect(type); vm.measureForEffects() }, Modifier.fillMaxWidth())
            }
            else -> Unit
        }
        AbApplyBar(ui.hearingOriginal, vm::hearOriginal, onReset = { spec?.let { vm.resetEffect(it.id) } },
            onApply = { vm.applyDraft(EditAction.EFFECTS); vm.closeTool() }, applyEnabled = ui.hasDraft)
    }
}

/** Ten-band graphic EQ: pick a band, set it; Match EQ copies the sound of another clip. */
@Composable
private fun GraphicEqControls(spec: EffectSpec, project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    var band by rememberSaveable { mutableIntStateOf(5) }
    val bands = Eq.GRAPHIC_BANDS.toList()
    ChipRow(bands.indices.toList(), band, { i -> hzText(bands[i]) + if (spec.value(bandKey(bands[i])) != 0.0) " •" else "" }, { band = it })
    val key = bandKey(bands[band])
    ValueSlider(hzText(bands[band]), spec.value(key), -12.0..12.0, 0.5, signedDb(spec.value(key)), { v ->
        val id = if (spec.id == "preview") vm.ensureEffect(EffectType.GRAPHIC_EQ) else spec.id
        vm.setEffectParam(id, key, v)
    })
    val selected = ui.selectedClipIds.firstOrNull()
    val others = project.tracks.flatMap { it.clips }.filter { it.id != selected }
    if (ui.fxTarget == FxTarget.CLIP && selected != null && others.isNotEmpty()) {
        Text(stringResource(R.string.ed_match_eq_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChipRow(others.take(12), null, { it.name }, { ref ->
            val id = if (spec.id == "preview") vm.ensureEffect(EffectType.GRAPHIC_EQ) else spec.id
            vm.matchEq(ref.id, id)
        })
    }
}

private fun hzText(hz: Double) = if (hz >= 1000) "${(hz / 1000).let { if (it == it.toInt().toDouble()) it.toInt().toString() else it.toString() }}k" else hz.toInt().toString()

/** Frequency response of an EQ effect, 20 Hz – 20 kHz, ±18 dB. */
@Composable
fun EqCurve(spec: EffectSpec, sampleRate: Int) {
    val accent = StudioTheme.colors.accent
    val grid = MaterialTheme.colorScheme.outlineVariant
    val points = remember(spec) {
        FloatArray(96) { i ->
            val f = 20.0 * (1000.0).pow(i / 95.0)
            (EffectFactory.responseDb(spec, sampleRate, f) ?: 0.0).toFloat()
        }
    }
    Canvas(Modifier.fillMaxWidth().height(64.dp).semantics { contentDescription = "EQ curve" }) {
        val w = size.width
        val h = size.height
        drawLine(grid, Offset(0f, h / 2), Offset(w, h / 2))
        for (f in listOf(100.0, 1000.0, 10000.0)) {
            val x = (ln(f / 20) / ln(1000.0)).toFloat() * w
            drawLine(grid, Offset(x, 0f), Offset(x, h))
        }
        val path = Path()
        points.forEachIndexed { i, db ->
            val x = i / 95f * w
            val y = h / 2 - (db.coerceIn(-18f, 18f) / 18f) * (h / 2 - 2)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, accent, style = Stroke(2 * density))
    }
}

/** Voice changer presets (no AI: pitch, formant and classic effects) and pitch correction. */
@Composable
fun VoicePanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    val clip = ui.selectedClipIds.firstOrNull()?.let { project.clip(it) }
    ToolPanel(stringResource(R.string.ed_tool_voice), clip?.name, vm::closeTool, onApply = { vm.applyDraft(EditAction.VOICE); vm.closeTool() }) {
        if (clip == null) {
            Text(stringResource(R.string.ed_select_clip_first))
            return@ToolPanel
        }
        TileGrid(4, VoiceChanger.entries.map<VoiceChanger, @Composable (Modifier) -> Unit> { preset ->
            { m ->
                val selected = preset.applyTo(clip.process) == clip.process
                ToolTile(StudioIcons.Voice, stringResource(voiceLabel(preset)), { vm.updateClipsDraft { c -> c.copy(process = preset.applyTo(c.process)) } }, m, selected = selected)
            }
        })
        HorizontalDivider()
        val pc = clip.process.effects.firstOrNull { it.type == EffectType.PITCH_CORRECT }
        SwitchRow(stringResource(R.string.ed_fx_pitch_correct), pc?.enabled == true, { on ->
            if (ui.fxTarget != FxTarget.CLIP) vm.setFxTarget(FxTarget.CLIP)
            if (pc == null) vm.ensureEffect(EffectType.PITCH_CORRECT) else vm.setEffectEnabled(pc.id, on)
        })
        if (pc != null) EffectType.PITCH_CORRECT.params.forEach { ps -> ParamControl(ps, pc.value(ps.key)) { v -> vm.setEffectParam(pc.id, ps.key, v) } }
        Text(stringResource(R.string.ed_voice_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AbApplyBar(ui.hearingOriginal, vm::hearOriginal, onReset = { vm.updateClipsDraft { c -> c.copy(process = VoiceChanger.NATURAL.applyTo(c.process)) } },
            onApply = { vm.applyDraft(EditAction.VOICE); vm.closeTool() }, applyEnabled = ui.hasDraft)
    }
}

/** The effect chain of the clip, track or master: order, bypass, remove, presets. */
@Composable
fun ChainPanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    val effects = vm.currentEffects(project)
    ToolPanel(stringResource(R.string.ed_tool_chain), null, vm::closeTool, onApply = { vm.applyDraft(EditAction.EFFECTS); vm.closeTool() }) {
        TargetChips(ui, vm)
        Text(stringResource(R.string.ed_presets), style = MaterialTheme.typography.labelLarge)
        ChipRow(EditPresets.all, null, { stringResource(it.label) }, { vm.applyPreset(it.effects) })
        if (effects.isEmpty()) Text(stringResource(R.string.ed_chain_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        effects.forEachIndexed { i, e ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("${i + 1}. " + stringResource(effectLabel(e.type)), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Switch(checked = e.enabled, onCheckedChange = { vm.setEffectEnabled(e.id, it) })
                IconButton(onClick = { vm.moveEffect(e.id, -1) }, enabled = i > 0) { Icon(StudioIcons.ArrowUp, stringResource(R.string.ed_move_up)) }
                IconButton(onClick = { vm.moveEffect(e.id, 1) }, enabled = i < effects.size - 1) { Icon(StudioIcons.ArrowDown, stringResource(R.string.ed_move_down)) }
                IconButton(onClick = { vm.removeEffect(e.id) }) { Icon(StudioIcons.Trash, stringResource(R.string.ed_remove), tint = StudioTheme.colors.dangerText) }
            }
        }
        Text(stringResource(R.string.ed_chain_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AbApplyBar(ui.hearingOriginal, vm::hearOriginal, onReset = { vm.updateEffects { emptyList() } },
            onApply = { vm.applyDraft(EditAction.EFFECTS); vm.closeTool() }, applyEnabled = ui.hasDraft)
    }
}

/** Spectrogram of the selected clip; draw a box to delete, repair or change one sound. */
@Composable
fun SpectralPanel(project: EditProject, ui: EditorUi, vm: EditorViewModel) {
    val img = ui.spectrogram
    val clip = ui.selectedClipIds.firstOrNull()?.let { project.clip(it) }
    var mode by rememberSaveable { mutableStateOf(SpectralMode.DELETE) }
    var gain by rememberSaveable { mutableStateOf(-12.0) }
    var box by remember { mutableStateOf<FloatArray?>(null) } // x0, y0, x1, y1 as 0…1
    val existing = clip?.process?.effects?.firstOrNull { it.type == EffectType.SPECTRAL }
    val boxes = existing?.let { SpectralBox.decode(it.data) }.orEmpty()
    ToolPanel(stringResource(R.string.ed_tool_spectral), clip?.name, vm::closeTool, onApply = { vm.applyDraft(EditAction.SPECTRAL); vm.closeTool() }) {
        if (clip == null) {
            Text(stringResource(R.string.ed_select_clip_first))
            return@ToolPanel
        }
        if (img == null || img.clipId != clip.id) {
            Text(stringResource(R.string.ed_spectrogram_loading), style = MaterialTheme.typography.bodySmall)
        } else {
            val sr = project.sampleRate
            var dragStart by remember { mutableStateOf(Offset.Zero) }
            val accent = StudioTheme.colors.accent
            val gold = StudioTheme.colors.warningText
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .semantics { contentDescription = "spectrogram" }
                    .pointerInput(img) {
                        detectDragGestures(
                            onDragStart = { o -> dragStart = o; box = floatArrayOf(o.x / size.width, o.y / size.height, o.x / size.width, o.y / size.height) },
                            onDrag = { change, _ ->
                                box = floatArrayOf(dragStart.x / size.width, dragStart.y / size.height,
                                    (change.position.x / size.width).coerceIn(0f, 1f), (change.position.y / size.height).coerceIn(0f, 1f))
                            },
                        )
                    },
            ) {
                val cw = size.width / img.columns
                val rh = size.height / img.rows
                for (c in 0 until img.columns) for (r in 0 until img.rows) {
                    val v = img.values[c * img.rows + r]
                    if (v < 0.03f) continue
                    drawRect(heat(v), Offset(c * cw, size.height - (r + 1) * rh), Size(cw + 0.5f, rh + 0.5f))
                }
                fun xOf(frame: Long) = ((frame - img.start).toFloat() / img.length) * size.width
                fun yOf(hz: Double) = size.height - (Spectrogram.hzToRow(hz, img.rows, sr) / img.rows).toFloat() * size.height
                for (b in boxes) {
                    drawRect(gold, Offset(xOf(b.start), yOf(b.highHz)), Size(xOf(b.end) - xOf(b.start), yOf(b.lowHz) - yOf(b.highHz)), style = Stroke(2 * density))
                }
                box?.let { bx ->
                    val x0 = min(bx[0], bx[2]) * size.width; val x1 = max(bx[0], bx[2]) * size.width
                    val y0 = min(bx[1], bx[3]) * size.height; val y1 = max(bx[1], bx[3]) * size.height
                    drawRect(accent, Offset(x0, y0), Size(x1 - x0, y1 - y0), style = Stroke(2 * density))
                }
            }
            Text(stringResource(R.string.ed_spectral_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ChipRow(SpectralMode.entries, mode, { stringResource(spectralModeLabel(it)) }, { mode = it })
            if (mode == SpectralMode.GAIN) ValueSlider(stringResource(R.string.ed_param_gain), gain, -40.0..12.0, 1.0, signedDb(gain), { gain = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton(stringResource(R.string.ed_clear), {
                    box = null
                    existing?.let { vm.removeEffect(it.id) }
                }, Modifier.weight(1f))
                io.github.tankimprio.audioproduction.ui.components.ActionButton(stringResource(R.string.ed_add_box), {
                    val bx = box ?: return@ActionButton
                    val x0 = min(bx[0], bx[2]); val x1 = max(bx[0], bx[2])
                    val yTop = min(bx[1], bx[3]); val yBottom = max(bx[1], bx[3])
                    val start = img.start + (x0 * img.length).toLong()
                    val end = img.start + (x1 * img.length).toLong()
                    val high = Spectrogram.rowHz(((1 - yTop) * img.rows).toInt(), img.rows, sr)
                    val low = Spectrogram.rowHz(((1 - yBottom) * img.rows).toInt(), img.rows, sr)
                    val newBox = SpectralBox(start, end, low, high, mode, gain)
                    if (ui.fxTarget != FxTarget.CLIP) vm.setFxTarget(FxTarget.CLIP)
                    val id = existing?.id ?: vm.ensureEffect(EffectType.SPECTRAL)
                    vm.updateEffects { list -> list.map { e -> if (e.id == id) e.copy(data = e.data + newBox.encode()) else e } }
                    box = null
                }, Modifier.weight(1f), enabled = box != null)
            }
            Text(stringResource(R.string.ed_boxes_count, boxes.size), style = MaterialTheme.typography.labelMedium)
        }
        AbApplyBar(ui.hearingOriginal, vm::hearOriginal, onReset = { existing?.let { vm.removeEffect(it.id) } },
            onApply = { vm.applyDraft(EditAction.SPECTRAL); vm.closeTool() }, applyEnabled = ui.hasDraft)
    }
}

/** Dark blue → gold → white heat colours (no purple). */
private fun heat(v: Float): Color {
    val x = v.coerceIn(0f, 1f)
    return when {
        x < 0.5f -> lerp(Color(0xFF0B1425), Color(0xFF254E87), x / 0.5f)
        x < 0.8f -> lerp(Color(0xFF254E87), Color(0xFFD1A04A), (x - 0.5f) / 0.3f)
        else -> lerp(Color(0xFFD1A04A), Color.White, (x - 0.8f) / 0.2f)
    }
}

private fun lerp(a: Color, b: Color, t: Float) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)
