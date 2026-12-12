package io.github.tankimprio.audioproduction.ui.screens.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.SceneAudio
import io.github.tankimprio.audioproduction.audio.Waveforms
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.data.ProjectRepositoryLengths
import io.github.tankimprio.audioproduction.data.SceneTimeline
import io.github.tankimprio.audioproduction.data.SpeakerSlot
import io.github.tankimprio.audioproduction.domain.audio.GapRules
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.domain.audio.TimeText
import io.github.tankimprio.audioproduction.domain.project.NameRules
import io.github.tankimprio.audioproduction.domain.project.WorkStatus
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.FormSheet
import io.github.tankimprio.audioproduction.ui.components.PhotoAvatar
import io.github.tankimprio.audioproduction.ui.components.PlayButton
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.SectionHeader
import io.github.tankimprio.audioproduction.ui.components.StaticWaveform
import io.github.tankimprio.audioproduction.ui.components.StatusLabel
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.StudioChip
import io.github.tankimprio.audioproduction.ui.components.ValueSlider
import io.github.tankimprio.audioproduction.ui.components.WorkProgress
import io.github.tankimprio.audioproduction.ui.dialogueNumber
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.rememberLoaded
import io.github.tankimprio.audioproduction.ui.sceneLabel
import io.github.tankimprio.audioproduction.ui.screens.record.RoomToneCard
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.io.File

/** Pixels (dp) per second at each zoom step. */
private val ZOOM_DP_PER_SECOND = listOf(24f, 48f, 96f, 192f, 384f)
private val LANE_HEIGHT = 60.dp
private val RULER_HEIGHT = 28.dp
private val LABEL_WIDTH = 84.dp

/**
 * Automatic Timeline (blueprint Part 10): the chosen takes arranged one after another (or together for
 * simultaneous dialogues) on one lane per character. Preview, see the room's noise, adjust a clip, then
 * Export: the scene is processed (and confirmed) and the finished scene opens to listen to and save.
 */
@Composable
fun TimelineScreen(
    sceneId: String,
    onRecord: (dialogueId: String?, characterId: String?) -> Unit,
    onRoomTone: () -> Unit,
    onResult: () -> Unit,
    onGone: () -> Unit,
) {
    val container = LocalAppContainer.current
    val player = container.player
    val loaded = rememberLoaded(sceneId) { container.takes.timeline(sceneId) }
    val playerState by player.state.collectAsStateWithLifecycle()
    var zoom by rememberSaveable { mutableIntStateOf(1) }
    var cursor by remember { mutableStateOf(0L) }
    var clipSheet by rememberSaveable { mutableStateOf<String?>(null) }
    var customGap by remember { mutableStateOf(false) }
    var renderProgress by remember { mutableStateOf<Float?>(null) }
    var renderFailed by remember { mutableStateOf(false) }
    // Removing room noise before the first preview (null when not working).
    var cleaning by remember { mutableStateOf<Float?>(null) }
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) { onDispose { player.stop() } }

    if (loaded == null) return
    val timeline = loaded.value
    if (timeline == null) {
        LaunchedEffect(Unit) { onGone() }
        return
    }
    val scene = timeline.scene
    val sceneKey = "scene:${scene.id}"
    val total = timeline.arrangement.totalSamples
    val isLoaded = playerState.key == sceneKey
    val position = if (isLoaded) playerState.positionSamples else cursor

    // Any change to the mix: the loaded preview is out of date.
    LaunchedEffect(timeline) { if (player.state.value.key == sceneKey) player.stop() }

    fun playScene() {
        if (total <= 0) return
        if (isLoaded) {
            if (playerState.playing) player.pause() else player.resume()
        } else if (cleaning == null) {
            val start = if (cursor >= total) 0 else cursor
            // The preview uses the same cleaned takes as Confirm and export.
            if (timeline.roomTone.cleans) cleaning = 0f
            scope.launch {
                val ready = runCatching { container.cleaner.prepare(timeline) { cleaning = it } }.getOrDefault(timeline)
                cleaning = null
                player.play(sceneKey, SceneAudio.openScene(ready, if (SceneAudio.needsStereo(ready)) 2 else 1), start)
            }
        }
    }
    fun seek(samples: Long) {
        val target = samples.coerceIn(0, total)
        cursor = target
        if (isLoaded) player.seek(target)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // --- Header ---
        StudioCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        sceneLabel(scene.position, scene.title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(R.string.timeline_summary, TimeText.of(total), timeline.recordedTakes, timeline.requiredTakes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusLabel(scene.status)
            }
        }

        // --- Missing takes ---
        if (!timeline.isComplete) {
            StudioCard(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.timeline_missing_title, timeline.missing.size),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    stringResource(R.string.timeline_missing_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
                timeline.missing.take(4).forEach { slot ->
                    val dialogue = timeline.dialogues.first { it.id == slot.dialogueId }
                    MissingRow(slot, dialogueNumber(dialogue.position)) { onRecord(slot.dialogueId, slot.character.id) }
                }
                if (timeline.missing.size > 4) {
                    Text(
                        stringResource(R.string.timeline_missing_more, timeline.missing.size - 4),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ActionButton(
                    text = stringResource(R.string.timeline_record_missing),
                    onClick = { timeline.missing.firstOrNull()?.let { onRecord(it.dialogueId, it.character.id) } },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        }

        // --- Timeline view ---
        StudioCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlayButton(
                    playing = isLoaded && playerState.playing,
                    onClick = ::playScene,
                    enabled = total > 0,
                    contentDescription = stringResource(if (isLoaded && playerState.playing) R.string.cd_pause_scene else R.string.cd_play_scene),
                )
                Text(
                    "${TimeText.of(position)} / ${TimeText.of(total)}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { zoom = (zoom - 1).coerceAtLeast(0) }, enabled = zoom > 0) {
                    Icon(StudioIcons.ZoomOut, contentDescription = stringResource(R.string.cd_zoom_out))
                }
                IconButton(onClick = { zoom = (zoom + 1).coerceAtMost(ZOOM_DP_PER_SECOND.lastIndex) }, enabled = zoom < ZOOM_DP_PER_SECOND.lastIndex) {
                    Icon(StudioIcons.ZoomIn, contentDescription = stringResource(R.string.cd_zoom_in))
                }
            }
            cleaning?.let { WorkProgress(stringResource(R.string.noise_cleaning), it, Modifier.padding(vertical = 8.dp)) }
            if (total <= 0) {
                Text(
                    stringResource(R.string.timeline_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                TimelineView(
                    timeline = timeline,
                    dpPerSecond = ZOOM_DP_PER_SECOND[zoom],
                    position = position,
                    following = isLoaded && playerState.playing,
                    onSeek = ::seek,
                    onClip = { clipSheet = it.clipId },
                )
                Text(
                    stringResource(R.string.timeline_tap_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        // --- Background noise (room tone), right under the timeline: what was in the room and how much is removed ---
        val roomKey = "roomtone:${scene.id}"
        RoomToneCard(
            tone = timeline.roomTone,
            onLevel = { level -> container.appScope.launch { container.roomTones.setLevel(scene.id, level) } },
            onRecord = {
                player.stop()
                onRoomTone()
            },
            listening = playerState.key == roomKey && playerState.playing,
            onListen = {
                timeline.roomTone.file?.let { file ->
                    player.toggle(roomKey) { SceneAudio.openFile(file) ?: error("Missing room tone file") }
                }
            },
        )

        // --- Arrangement settings ---
        ArrangementCard(
            timeline = timeline,
            onGap = { ms -> container.appScope.launch { container.takes.setGap(scene.id, ms) } },
            onCustomGap = { customGap = true },
            onTrim = { on -> container.appScope.launch { container.takes.setTrimSilence(scene.id, on) } },
        )

        // --- Export: one button removes the noise, sets the volume, joins the takes (this confirms the
        // scene) and opens the finished scene to listen to and save (owner's decision). ---
        StudioCard(Modifier.fillMaxWidth()) {
            val finished = scene.confirmed && scene.status == WorkStatus.COMPLETED
            if (finished) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(StudioIcons.Check, contentDescription = null, tint = StudioTheme.colors.successText)
                    Text(stringResource(R.string.timeline_completed_title), style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    stringResource(R.string.timeline_completed_body, TimeText.of(scene.renderSamples)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
                )
            } else {
                Text(stringResource(R.string.export_scene_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(if (timeline.isComplete) R.string.export_scene_body else R.string.timeline_confirm_needs_all),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
                )
            }
            val progress = renderProgress
            if (progress != null) {
                WorkProgress(stringResource(R.string.timeline_rendering), progress)
            } else {
                if (renderFailed) {
                    Text(
                        stringResource(R.string.timeline_render_failed),
                        color = StudioTheme.colors.dangerText,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                ActionButton(
                    text = stringResource(R.string.action_export),
                    enabled = timeline.isComplete,
                    onClick = {
                        player.stop()
                        renderFailed = false
                        renderProgress = 0f
                        // The work runs in the app scope (leaving the screen does not stop it); the result
                        // screen opens only while this screen is still shown.
                        val work = container.appScope.async {
                            runCatching {
                                val file = container.files.render(scene.projectId, scene.id, "scene-${System.currentTimeMillis()}.wav")
                                // Room noise is removed first (a share of the bar only when there is any to remove).
                                val share = if (timeline.roomTone.cleans) 0.3f else 0f
                                val cleaned = container.cleaner.prepare(timeline) { renderProgress = it * share }
                                val channels = if (SceneAudio.needsStereo(cleaned)) 2 else 1
                                val result = SceneAudio.openScene(cleaned, channels).use { source ->
                                    SceneAudio.renderToFile(source, file) { renderProgress = share + (1 - share) * it }
                                }
                                container.takes.confirmScene(scene.id, file, result.samples)
                            }.isSuccess
                        }
                        scope.launch {
                            val ok = work.await()
                            renderFailed = !ok
                            renderProgress = null
                            if (ok) onResult()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (finished) {
                    QuietButton(
                        text = stringResource(R.string.timeline_open_result),
                        icon = StudioIcons.Play,
                        onClick = {
                            player.stop()
                            onResult()
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    clipSheet?.let { id ->
        val slot = timeline.slots.firstOrNull { it.clipId == id }
        if (slot == null) {
            LaunchedEffect(id) { clipSheet = null }
        } else {
            ClipSheet(
                timeline = timeline,
                slot = slot,
                onRecord = {
                    clipSheet = null
                    onRecord(slot.dialogueId, slot.character.id)
                },
                onDismiss = { clipSheet = null },
            )
        }
    }
    if (customGap) {
        CustomGapSheet(
            initial = scene.gapMs,
            onApply = { ms ->
                customGap = false
                container.appScope.launch { container.takes.setGap(scene.id, ms) }
            },
            onDismiss = { customGap = false },
        )
    }
}

@Composable
private fun MissingRow(slot: SpeakerSlot, number: String, onRecord: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onRecord)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PhotoAvatar(slot.character.photo, NameRules.initials(slot.character.name), size = 36)
        Column(Modifier.weight(1f)) {
            Text(slot.character.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(number, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(StudioIcons.Mic, contentDescription = null, tint = StudioTheme.colors.record)
    }
}

/** Lane colours (muted, no neon). Names are always written on the clips, so colour is never the only cue. */
@Composable
private fun laneColor(index: Int): Color = when (index % 4) {
    0 -> MaterialTheme.colorScheme.primary
    1 -> StudioTheme.colors.successText
    2 -> StudioTheme.colors.warningText
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun TimelineView(
    timeline: SceneTimeline,
    dpPerSecond: Float,
    position: Long,
    following: Boolean,
    onSeek: (Long) -> Unit,
    onClip: (SpeakerSlot) -> Unit,
) {
    val density = LocalDensity.current
    val total = timeline.arrangement.totalSamples
    val seconds = total.toFloat() / StudioAudio.SAMPLE_RATE
    val contentWidth = (seconds * dpPerSecond + 24).dp
    val scroll = rememberScrollState()
    val samplesPerPx = with(density) { StudioAudio.SAMPLE_RATE / (dpPerSecond.dp.toPx()) }
    val playheadPx = position / samplesPerPx

    // Keep the playhead in view while playing.
    LaunchedEffect(playheadPx.toInt() / 40, following) {
        if (!following) return@LaunchedEffect
        val view = scroll.viewportSize
        if (view > 0 && (playheadPx < scroll.value || playheadPx > scroll.value + view - 48)) {
            scroll.scrollTo((playheadPx - 48).toInt().coerceAtLeast(0))
        }
    }

    val lanes = timeline.lanes
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        // Fixed lane names on the left.
        Column(Modifier.width(LABEL_WIDTH)) {
            Spacer(Modifier.height(RULER_HEIGHT))
            lanes.forEachIndexed { i, character ->
                Row(
                    modifier = Modifier.height(LANE_HEIGHT).fillMaxWidth().padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(4.dp).height(32.dp).background(laneColor(i), RoundedCornerShape(2.dp)))
                    Text(
                        character.name,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
        Box(
            Modifier
                .weight(1f)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .horizontalScroll(scroll),
        ) {
            Column(Modifier.width(contentWidth)) {
                Ruler(seconds, dpPerSecond, samplesPerPx, onSeek)
                lanes.forEachIndexed { laneIndex, character ->
                    Box(Modifier.height(LANE_HEIGHT).fillMaxWidth()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        timeline.slots.filter { it.character.id == character.id }.forEach { slot ->
                            val placed = timeline.arrangement.clip(slot.clipId) ?: return@forEach
                            val take = slot.selected ?: return@forEach
                            ClipBox(
                                slot = slot,
                                file = take.file,
                                firstSample = ProjectRepositoryLengths.firstSample(take, timeline.scene.trimSilence),
                                length = placed.length,
                                startDp = (placed.start / samplesPerPx).let { with(density) { it.toDp() } },
                                widthDp = (placed.length / samplesPerPx).let { with(density) { it.toDp() } },
                                color = laneColor(laneIndex),
                                onClick = { onClip(slot) },
                            )
                        }
                    }
                }
            }
            // Playhead
            val head = MaterialTheme.colorScheme.onSurface
            Canvas(Modifier.width(contentWidth).height(RULER_HEIGHT + LANE_HEIGHT * lanes.size)) {
                drawLine(head, Offset(playheadPx, 0f), Offset(playheadPx, size.height), strokeWidth = 3f)
                drawCircle(head, radius = 6f, center = Offset(playheadPx, 6f))
            }
        }
    }
}

@Composable
private fun Ruler(seconds: Float, dpPerSecond: Float, samplesPerPx: Float, onSeek: (Long) -> Unit) {
    val tick = MaterialTheme.colorScheme.onSurfaceVariant
    val label = MaterialTheme.typography.labelSmall
    // A label every 1, 2, 5 or 10 seconds, depending on zoom.
    val every = when {
        dpPerSecond >= 96 -> 1
        dpPerSecond >= 48 -> 2
        dpPerSecond >= 24 -> 5
        else -> 10
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(RULER_HEIGHT)
            .pointerInput(samplesPerPx) { detectTapGestures { onSeek((it.x * samplesPerPx).toLong()) } },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pxPerSecond = StudioAudio.SAMPLE_RATE / samplesPerPx
            var s = 0
            while (s <= seconds + 1) {
                val x = s * pxPerSecond
                val major = s % every == 0
                drawLine(tick, Offset(x, size.height * if (major) 0.45f else 0.7f), Offset(x, size.height), strokeWidth = 1.5f)
                s++
            }
        }
        var s = 0
        while (s <= seconds) {
            Text(
                "${s}s",
                style = label,
                color = tick,
                modifier = Modifier.offset(x = (s * dpPerSecond + 3).dp),
            )
            s += every
        }
    }
}

@Composable
private fun ClipBox(
    slot: SpeakerSlot,
    file: File,
    firstSample: Long,
    length: Long,
    startDp: Dp,
    widthDp: Dp,
    color: Color,
    onClick: () -> Unit,
) {
    val peaks by produceState<FloatArray?>(null, file, firstSample, length) {
        val all = Waveforms.peaks(file)
        value = all?.let {
            val from = (firstSample / Waveforms.SAMPLES_PER_PEAK).toInt().coerceIn(0, it.size)
            val to = ((firstSample + length) / Waveforms.SAMPLES_PER_PEAK).toInt().coerceIn(from, it.size)
            it.copyOfRange(from, to)
        }
    }
    val description = stringResource(R.string.cd_clip, slot.character.name, TimeText.of(length))
    Box(
        Modifier
            .offset(x = startDp)
            .padding(vertical = 6.dp)
            .width(widthDp.coerceAtLeast(6.dp))
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.5.dp, color, RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        StaticWaveform(peaks, color, Modifier.fillMaxSize().padding(horizontal = 2.dp, vertical = 4.dp))
        if (widthDp > 48.dp) {
            Text(
                slot.character.name,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArrangementCard(
    timeline: SceneTimeline,
    onGap: (Long) -> Unit,
    onCustomGap: () -> Unit,
    onTrim: (Boolean) -> Unit,
) {
    val scene = timeline.scene
    StudioCard(Modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.timeline_arrangement))
        Text(
            stringResource(R.string.timeline_gap_label, GapRules.format(scene.gapMs)),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GapRules.PRESETS_MS.forEach { ms ->
                StudioChip(GapRules.format(ms), scene.gapMs == ms, { onGap(ms) })
            }
            StudioChip(
                stringResource(R.string.timeline_gap_custom),
                scene.gapMs !in GapRules.PRESETS_MS,
                onCustomGap,
            )
        }
        Text(
            stringResource(R.string.timeline_gap_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
        val trimText = stringResource(R.string.timeline_trim)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.weight(1f)) {
                Text(trimText, style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.timeline_trim_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = scene.trimSilence,
                onCheckedChange = onTrim,
                modifier = Modifier.semantics { contentDescription = trimText },
            )
        }
    }
}

@Composable
private fun CustomGapSheet(initial: Long, onApply: (Long) -> Unit, onDismiss: () -> Unit) {
    var ms by remember { mutableFloatStateOf(initial.toFloat()) }
    FormSheet(title = stringResource(R.string.timeline_gap_custom_title), onDismiss = onDismiss) {
        ValueSlider(
            label = stringResource(R.string.timeline_gap_short),
            value = ms.toDouble(),
            range = 0.0..GapRules.MAX_MS.toDouble(),
            step = 50.0,
            valueText = GapRules.format(ms.toLong()),
            onChange = { ms = it.toFloat() },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(stringResource(R.string.action_reset), { ms = 0f }, Modifier.weight(1f), icon = StudioIcons.Reset)
            ActionButton(stringResource(R.string.action_apply), { onApply(ms.toLong()) }, Modifier.weight(1f))
        }
    }
}
