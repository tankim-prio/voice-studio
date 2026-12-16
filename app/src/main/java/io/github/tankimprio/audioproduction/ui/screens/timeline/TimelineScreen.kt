package io.github.tankimprio.audioproduction.ui.screens.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import io.github.tankimprio.audioproduction.domain.audio.ClipTrim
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
import androidx.compose.ui.graphics.luminance
import io.github.tankimprio.audioproduction.ui.theme.CharacterColors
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
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlinx.coroutines.launch
import java.io.File

/** Pixels (dp) per second at each zoom step. */
private val ZOOM_DP_PER_SECOND = listOf(24f, 48f, 96f, 192f, 384f)
private val LANE_HEIGHT = 60.dp
private val HANDLE_WIDTH = 14.dp
private val RULER_HEIGHT = 28.dp
private val LABEL_WIDTH = 84.dp

/**
 * Automatic Timeline (blueprint Part 10), step 1 of the finishing steps: the chosen takes arranged one after
 * another (or together for simultaneous dialogues) on one lane per character. Preview, adjust or trim a clip,
 * then Continue to the background noise, the arrangement and the export, one screen each (owner's decision).
 */
@Composable
fun TimelineScreen(
    sceneId: String,
    onRecord: (dialogueId: String?, characterId: String?) -> Unit,
    onContinue: () -> Unit,
    onGone: () -> Unit,
) {
    val container = LocalAppContainer.current
    val player = container.player
    val loaded = rememberLoaded(sceneId) { container.takes.timeline(sceneId) }
    val playerState by player.state.collectAsStateWithLifecycle()
    var zoom by rememberSaveable { mutableIntStateOf(1) }
    var cursor by remember { mutableStateOf(0L) }
    var clipSheet by rememberSaveable { mutableStateOf<String?>(null) }
    // Trimming one clip (owner's request): which clip, and its trim while the handles are dragged.
    var trimClip by rememberSaveable { mutableStateOf<String?>(null) }
    var trimDraft by remember { mutableStateOf<ClipTrim?>(null) }
    val haptics = LocalHapticFeedback.current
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

    StepFrame(
        step = 1,
        name = stringResource(R.string.title_timeline),
        continueEnabled = timeline.isComplete && total > 0,
        onContinue = {
            player.stop()
            trimClip = null
            trimDraft = null
            onContinue()
        },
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
                val trimSlot = timeline.slots.firstOrNull { it.clipId == trimClip && it.selected != null }
                TimelineView(
                    timeline = timeline,
                    dpPerSecond = ZOOM_DP_PER_SECOND[zoom],
                    position = position,
                    following = isLoaded && playerState.playing,
                    trimClipId = trimSlot?.clipId,
                    trimDraft = trimDraft,
                    onSeek = ::seek,
                    onClip = { if (it.clipId != trimClip) clipSheet = it.clipId },
                    onLongPress = { slot ->
                        // Hold a clip: the phone vibrates and the clip shows its trim handles.
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        player.stop()
                        trimClip = slot.clipId
                        trimDraft = null
                    },
                    onTrimDrag = { trimDraft = it },
                    onTrimDone = { slot, trim ->
                        val take = slot.selected
                        if (take != null) container.appScope.launch { container.takes.setTrim(scene.id, take, trim) }
                    },
                )
                if (trimSlot != null) {
                    val take = trimSlot.selected!!
                    val shown = trimDraft ?: ProjectRepositoryLengths.shownTrim(take, scene.trimSilence)
                    TrimBar(
                        name = trimSlot.character.name,
                        kept = shown.keptLength(take.lengthSamples),
                        full = take.lengthSamples,
                        onWhole = {
                            trimDraft = null
                            container.appScope.launch { container.takes.setTrim(scene.id, take, ClipTrim()) }
                        },
                        onDone = {
                            trimClip = null
                            trimDraft = null
                        },
                    )
                } else {
                    Text(
                        stringResource(R.string.timeline_tap_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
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
        PhotoAvatar(slot.character.photo, NameRules.initials(slot.character.name), size = 36, colorIndex = slot.character.order)
        Column(Modifier.weight(1f)) {
            Text(slot.character.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(number, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(StudioIcons.Mic, contentDescription = null, tint = StudioTheme.colors.record)
    }
}

/** Lane colours (muted, no neon). Names are always written on the clips, so colour is never the only cue. */
@Composable
private fun laneColor(index: Int): Color =
    // At night each character's lane takes its own colour (as in its initials circle); by day the darker set stays readable.
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) CharacterColors[Math.floorMod(index, CharacterColors.size)] else when (index % 4) {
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
    trimClipId: String?,
    trimDraft: ClipTrim?,
    onSeek: (Long) -> Unit,
    onClip: (SpeakerSlot) -> Unit,
    onLongPress: (SpeakerSlot) -> Unit,
    onTrimDrag: (ClipTrim) -> Unit,
    onTrimDone: (SpeakerSlot, ClipTrim) -> Unit,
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
                    Box(Modifier.width(4.dp).height(32.dp).background(laneColor(character.order), RoundedCornerShape(2.dp)))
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
                            fun toDp(samples: Long) = with(density) { (samples / samplesPerPx).toDp() }
                            if (slot.clipId == trimClipId) {
                                // While trimming, the clip follows the handles; the parts left out stay visible
                                // (faded) so they can be brought back. The clips after it move on release.
                                val base = ProjectRepositoryLengths.shownTrim(take, timeline.scene.trimSilence)
                                val trim = trimDraft ?: base
                                val start = placed.start + (trim.start - base.start)
                                TrimmedClip(
                                    slot = slot,
                                    file = take.file,
                                    trim = trim,
                                    takeLength = take.lengthSamples,
                                    ghostStartDp = toDp(start - trim.start),
                                    ghostWidthDp = toDp(take.lengthSamples),
                                    startDp = toDp(start),
                                    widthDp = toDp(trim.keptLength(take.lengthSamples)),
                                    samplesPerPx = samplesPerPx,
                                    color = laneColor(character.order),
                                    onDrag = onTrimDrag,
                                    onDone = { onTrimDone(slot, it) },
                                )
                            } else {
                                ClipBox(
                                    slot = slot,
                                    file = take.file,
                                    firstSample = ProjectRepositoryLengths.firstSample(take, timeline.scene.trimSilence),
                                    length = placed.length,
                                    startDp = toDp(placed.start),
                                    widthDp = toDp(placed.length),
                                    color = laneColor(character.order),
                                    onTap = { onClip(slot) },
                                    onLongPress = { onLongPress(slot) },
                                )
                            }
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
    onTap: () -> Unit,
    onLongPress: () -> Unit,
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
    val trimLabel = stringResource(R.string.trim_action)
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onLongPress)
    Box(
        Modifier
            .offset(x = startDp)
            .padding(vertical = 6.dp)
            .width(widthDp.coerceAtLeast(6.dp))
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.5.dp, color, RoundedCornerShape(8.dp))
            // Tap: take, volume and pan. Hold: trim (the scroll of the timeline still works).
            .pointerInput(Unit) { detectTapGestures(onTap = { tap() }, onLongPress = { hold() }) }
            .semantics {
                contentDescription = description
                role = Role.Button
                onClick(label = null) {
                    onTap()
                    true
                }
                onLongClick(label = trimLabel) {
                    onLongPress()
                    true
                }
            },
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

/**
 * A clip being trimmed: the whole take faded behind it, the part that is kept in full colour with a thick
 * border, and a handle at each end. Dragging a handle moves that end; letting go saves the trim.
 */
@Composable
private fun TrimmedClip(
    slot: SpeakerSlot,
    file: File,
    trim: ClipTrim,
    takeLength: Long,
    ghostStartDp: Dp,
    ghostWidthDp: Dp,
    startDp: Dp,
    widthDp: Dp,
    samplesPerPx: Float,
    color: Color,
    onDrag: (ClipTrim) -> Unit,
    onDone: (ClipTrim) -> Unit,
) {
    val kept = trim.keptLength(takeLength)
    val peaks by produceState<FloatArray?>(null, file, trim.start, kept) {
        val all = Waveforms.peaks(file)
        value = all?.let {
            val from = (trim.start / Waveforms.SAMPLES_PER_PEAK).toInt().coerceIn(0, it.size)
            val to = ((trim.start + kept) / Waveforms.SAMPLES_PER_PEAK).toInt().coerceIn(from, it.size)
            it.copyOfRange(from, to)
        }
    }
    // The handles read the newest trim while a drag goes on.
    val current by rememberUpdatedState(trim)
    val drag by rememberUpdatedState(onDrag)
    val done by rememberUpdatedState(onDone)
    val spp by rememberUpdatedState(samplesPerPx)
    // A drag is measured from where it began, so no movement is lost between screen updates.
    var from by remember { mutableStateOf(trim) }
    val accent = StudioTheme.colors.warningText
    // Faded: the whole take, so the cut parts can be seen and brought back.
    Box(
        Modifier
            .offset(x = ghostStartDp)
            .padding(vertical = 6.dp)
            .width(ghostWidthDp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.06f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(8.dp)),
    )
    val description = stringResource(R.string.cd_trim_clip, slot.character.name, TimeText.of(kept), TimeText.of(takeLength))
    Box(
        Modifier
            .offset(x = startDp)
            .padding(vertical = 6.dp)
            .width(widthDp.coerceAtLeast(HANDLE_WIDTH * 2))
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.22f))
            .border(2.5.dp, accent, RoundedCornerShape(8.dp))
            .semantics { contentDescription = description },
    ) {
        StaticWaveform(peaks, color, Modifier.fillMaxSize().padding(horizontal = HANDLE_WIDTH, vertical = 4.dp))
        TrimHandle(
            alignment = Alignment.CenterStart,
            color = accent,
            label = stringResource(R.string.cd_trim_start),
            onStart = { from = current },
            onDrag = { dx -> drag(ClipTrim.coerce(from.start + (dx * spp).toLong(), from.end, takeLength)) },
            onDone = { done(current) },
        )
        TrimHandle(
            alignment = Alignment.CenterEnd,
            color = accent,
            label = stringResource(R.string.cd_trim_end),
            onStart = { from = current },
            onDrag = { dx -> drag(ClipTrim.coerce(from.start, from.end - (dx * spp).toLong(), takeLength)) },
            onDone = { done(current) },
        )
    }
}

/** One end of a clip being trimmed: a bar with a grip, dragged sideways. [onDrag] gets the distance since the start. */
@Composable
private fun BoxScope.TrimHandle(
    alignment: Alignment,
    color: Color,
    label: String,
    onStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDone: () -> Unit,
) {
    var total by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier
            .align(alignment)
            .width(HANDLE_WIDTH)
            .fillMaxHeight()
            .background(color)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        total = 0f
                        onStart()
                    },
                    onDragEnd = onDone,
                    onDragCancel = onDone,
                ) { change, dx ->
                    change.consume()
                    total += dx
                    onDrag(total)
                }
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(3.dp).height(18.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(2.dp)))
    }
}

/** Under the timeline while a clip is trimmed: its length, "Whole clip" and "Done". */
@Composable
private fun TrimBar(name: String, kept: Long, full: Long, onWhole: () -> Unit, onDone: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(
            stringResource(R.string.trim_status, name, TimeText.of(kept), TimeText.of(full)),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Text(
            stringResource(R.string.trim_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(stringResource(R.string.trim_whole), onWhole, Modifier.weight(1f), icon = StudioIcons.Reset)
            ActionButton(stringResource(R.string.action_done), onDone, Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArrangementCard(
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
internal fun CustomGapSheet(initial: Long, onApply: (Long) -> Unit, onDismiss: () -> Unit) {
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
