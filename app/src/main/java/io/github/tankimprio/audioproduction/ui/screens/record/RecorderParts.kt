package io.github.tankimprio.audioproduction.ui.screens.record

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.AudioImporter
import io.github.tankimprio.audioproduction.audio.RecorderLive
import io.github.tankimprio.audioproduction.audio.RecorderSetup
import io.github.tankimprio.audioproduction.audio.RecordingSession
import io.github.tankimprio.audioproduction.audio.StartResult
import io.github.tankimprio.audioproduction.data.SceneRoomTone
import io.github.tankimprio.audioproduction.data.SceneTimeline
import io.github.tankimprio.audioproduction.data.SpeakerSlot
import io.github.tankimprio.audioproduction.data.Take
import io.github.tankimprio.audioproduction.domain.audio.TakeFinding
import io.github.tankimprio.audioproduction.domain.audio.TimeText
import io.github.tankimprio.audioproduction.domain.project.DialogueMode
import io.github.tankimprio.audioproduction.domain.project.NameRules
import io.github.tankimprio.audioproduction.ui.components.LiveWaveform
import io.github.tankimprio.audioproduction.ui.components.PhotoAvatar
import io.github.tankimprio.audioproduction.ui.components.Pill
import io.github.tankimprio.audioproduction.ui.components.PlayButton
import io.github.tankimprio.audioproduction.ui.components.RecordButton
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.label
import io.github.tankimprio.audioproduction.ui.sceneLabel
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme

/*
 * The parts of the Recording Studio screen, top to bottom. Each one is compact so the whole screen fits
 * without scrolling (owner's decision): scene line, speaker and script, recorder with a listen row, controls.
 */

/**
 * "Scene 02 · School      Speaker 2 / 4" on one line and a thin bar of the recorded share. The scene name
 * gets the room (it was squeezed to "S…" next to longer text); the next step is a button of its own.
 */
@Composable
internal fun SceneLine(timeline: SceneTimeline, index: Int, onTimeline: (() -> Unit)? = null) {
    val fraction = timeline.recordedTakes.toFloat() / timeline.requiredTakes.coerceAtLeast(1)
    val progressText = stringResource(R.string.record_progress, timeline.recordedTakes, timeline.requiredTakes)
    StudioCard(Modifier.fillMaxWidth(), padding = 10.dp) {
        // One line: the scene on the left, the progress (or the way to the timeline when done) on the right.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                sceneLabel(timeline.scene.position, timeline.scene.title),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Text(
                stringResource(R.string.record_position, index + 1, timeline.slots.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            // Every speaker is recorded: the way to the timeline sits in this corner (owner's decision).
            if (onTimeline != null) {
                Text(
                    stringResource(R.string.record_timeline),
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioTheme.colors.onAction,
                    maxLines = 1,
                    modifier = Modifier
                        .background(StudioTheme.colors.action, RoundedCornerShape(50))
                        .clickable(role = Role.Button, onClick = onTimeline)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .semantics { contentDescription = progressText },
            color = if (timeline.isComplete) StudioTheme.colors.successText else MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * The speaker, the dialogue and the script. With [scriptFills] the script takes the space that is left and
 * scrolls inside itself when it is long.
 */
@Composable
internal fun SpeakerCard(
    slot: SpeakerSlot,
    mode: DialogueMode,
    number: String,
    script: String,
    together: List<String>,
    modifier: Modifier = Modifier,
    scriptFills: Boolean,
) {
    StudioCard(modifier.fillMaxWidth(), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PhotoAvatar(slot.character.photo, NameRules.initials(slot.character.name), size = 44, colorIndex = slot.character.order)
            Column(Modifier.weight(1f)) {
                Text(slot.character.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.dialogue_row_details, number, mode.label()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SlotStatusChip(recorded = slot.selected != null)
        }
        if (together.isNotEmpty()) {
            Text(
                stringResource(R.string.record_together_with, together.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .then(if (scriptFills) Modifier.weight(1f) else Modifier.heightIn(max = 180.dp))
                .heightIn(min = 48.dp)
                .padding(top = 8.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            if (script.isBlank()) {
                Text(
                    stringResource(R.string.record_no_script),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(script, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** What the recorder is doing, in words. */
@Composable
internal fun recorderStatus(countdown: Int, session: RecordingSession.State, recording: Boolean, paused: Boolean): String =
    stringResource(
        when {
            countdown > 0 -> R.string.record_status_countdown
            session.phase == RecordingSession.Phase.STARTING -> R.string.record_status_starting
            recording && paused -> R.string.record_status_paused
            recording -> R.string.record_status_recording
            session.phase == RecordingSession.Phase.SAVING -> R.string.record_status_saving
            else -> R.string.record_status_ready
        },
    )

/**
 * Status with the timer, room-tone chip, live waveform, live input meter and, when not recording, the listen
 * row. The waveform and meter run only while recording.
 */
@Composable
internal fun RecorderCard(
    live: RecorderLive,
    status: String,
    recording: Boolean,
    countdown: Int,
    nextTake: Int,
    setup: RecorderSetup?,
    roomTone: SceneRoomTone,
    idle: Boolean,
    saved: Boolean,
    playback: TakePlayback,
    onRoomTone: () -> Unit,
    onMicOptions: () -> Unit,
) {
    StudioCard(Modifier.fillMaxWidth(), padding = 12.dp) {
        // Status and timer on the left, room tone and microphone options on the right (one row saves height).
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    status,
                    style = MaterialTheme.typography.labelLarge,
                    color = when {
                        recording && !live.paused -> StudioTheme.colors.dangerText
                        saved -> StudioTheme.colors.successText
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (countdown > 0) {
                    Text(
                        countdown.toString(),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = StudioTheme.colors.record,
                    )
                } else {
                    Text(
                        TimeText.of(if (recording) live.elapsedSamples else 0),
                        style = MaterialTheme.typography.headlineMedium,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (recording) {
                Pill(stringResource(R.string.take_label, takeNumber(nextTake)), emphasized = true)
            } else {
                RoomToneChip(roomTone, onClick = onRoomTone, enabled = idle)
            }
            IconButton(onClick = onMicOptions, enabled = idle) {
                Icon(StudioIcons.Settings, contentDescription = stringResource(R.string.cd_microphone_options))
            }
        }
        // While only listening the waveform is faded: it shows the microphone hears, not that it records.
        val waveColor = when {
            live.clipping -> StudioTheme.colors.dangerText
            recording -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
        }
        LiveWaveform(points = if (live.active) live.waveform else emptyList(), color = waveColor, height = 36.dp)
        InputMeter(
            label = stringResource(R.string.meter_input_live),
            peakDb = live.peakDb,
            clipping = live.clipping,
            listening = live.active,
            modifier = Modifier.padding(top = 4.dp),
        )
        // While recording: a clipping warning or how the phone records. Otherwise: the listen row.
        when {
            recording && live.clipping -> Text(
                stringResource(R.string.record_clipping_now),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = StudioTheme.colors.dangerText,
                modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Assertive },
            )
            recording && setup != null -> Text(
                stringResource(R.string.record_setup, sourceLabel(setup.source), setup.description.substringAfter(" · ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            else -> PlaybackRow(playback, enabled = idle, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** What the listen row shows: the chosen take of this speaker (null when there is none yet). */
internal data class TakePlayback(
    val take: Take?,
    val playing: Boolean,
    val positionSamples: Long,
    val takeCount: Int,
    val onPlay: () -> Unit,
    val onTakes: () -> Unit,
)

/**
 * "▶ Take 02  0:01.4 / 0:04.2" with a progress bar, to hear what was just recorded, and the round-arrow
 * button (with the number of takes) that opens every take of this speaker for a retake choice.
 */
@Composable
private fun PlaybackRow(playback: TakePlayback, enabled: Boolean, modifier: Modifier = Modifier) {
    val take = playback.take
    Row(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), MaterialTheme.shapes.medium)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val label = take?.let { stringResource(R.string.take_label, takeNumber(it.number)) }
        PlayButton(
            playing = playback.playing,
            onClick = playback.onPlay,
            enabled = enabled && take != null,
            contentDescription = stringResource(
                if (playback.playing) R.string.cd_pause_take else R.string.cd_play_take,
                label ?: "",
            ),
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label ?: stringResource(R.string.take_none_yet),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (take != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (take != null) {
                    Text(
                        "${TimeText.of(playback.positionSamples)} / ${TimeText.of(take.lengthSamples)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                    )
                }
            }
            LinearProgressIndicator(
                progress = { if (take == null) 0f else (playback.positionSamples.toFloat() / take.lengthSamples.coerceAtLeast(1)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
        TakesButton(count = playback.takeCount, onClick = playback.onTakes, enabled = enabled)
    }
}

/** Round-arrow button with a small count badge: opens the list of takes (retake / choose / delete). */
@Composable
private fun TakesButton(count: Int, onClick: () -> Unit, enabled: Boolean) {
    val description = stringResource(R.string.cd_takes_list, count)
    Box(contentAlignment = Alignment.TopEnd) {
        OutlinedIconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(48.dp).semantics { contentDescription = description },
        ) {
            Icon(StudioIcons.Reset, contentDescription = null)
        }
        Box(
            Modifier
                .size(18.dp)
                .background(if (count > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                count.coerceAtMost(99).toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
                maxLines = 1,
            )
        }
    }
}

/** "✓ Recorded" in green or "● Not recorded" in yellow: the word always says it, not only the colour. */
@Composable
private fun SlotStatusChip(recorded: Boolean) {
    val color = if (recorded) StudioTheme.colors.successText else StudioTheme.colors.warningText
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.16f), contentColor = color) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (recorded) Icon(StudioIcons.Check, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(
                (if (recorded) "" else "● ") + stringResource(if (recorded) R.string.slot_recorded else R.string.slot_missing),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.padding(start = if (recorded) 4.dp else 0.dp),
            )
        }
    }
}

/** ‹ Previous speaker · Pause · Record · Mic test · Next speaker ›, the three middle ones named underneath. */
@Composable
internal fun RecorderControls(
    recording: Boolean,
    paused: Boolean,
    countdown: Int,
    busy: Boolean,
    canGoBack: Boolean,
    canGoOn: Boolean,
    /** On the last speaker of a fully recorded scene the › arrow opens the timeline. */
    nextIsTimeline: Boolean,
    onPrevious: () -> Unit,
    onPause: () -> Unit,
    onRecord: () -> Unit,
    onMicTest: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        LabeledControl("") {
            OutlinedIconButton(onClick = onPrevious, enabled = canGoBack, modifier = Modifier.size(48.dp)) {
                Icon(StudioIcons.ChevronLeft, contentDescription = stringResource(R.string.cd_previous_speaker))
            }
        }
        LabeledControl(stringResource(if (paused && recording) R.string.record_resume else R.string.record_pause)) {
            FilledTonalIconButton(onClick = onPause, enabled = recording, modifier = Modifier.size(52.dp)) {
                Icon(
                    if (paused && recording) StudioIcons.Mic else StudioIcons.Pause,
                    contentDescription = stringResource(if (paused) R.string.cd_resume_recording else R.string.cd_pause_recording),
                )
            }
        }
        LabeledControl(
            stringResource(
                when {
                    recording -> R.string.record_stop
                    countdown != 0 -> R.string.action_cancel
                    else -> R.string.record_record
                },
            ),
        ) {
            RecordButton(
                recording = recording || countdown > 0,
                enabled = recording || countdown != 0 || !busy,
                onClick = onRecord,
                size = 68.dp,
            )
        }
        LabeledControl(stringResource(R.string.record_mic_test_short)) {
            FilledTonalIconButton(onClick = onMicTest, enabled = !busy && countdown == 0, modifier = Modifier.size(52.dp)) {
                Icon(StudioIcons.Headphones, contentDescription = stringResource(R.string.record_mic_test))
            }
        }
        LabeledControl("") {
            val nextDescription = stringResource(if (nextIsTimeline) R.string.cd_open_timeline else R.string.cd_next_speaker)
            if (canGoOn) {
                // Ready to move on: a solid, bright button (white at night, black by day) so it is clearly the next tap.
                FilledIconButton(
                    onClick = onNext,
                    modifier = Modifier.size(52.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.onBackground,
                        contentColor = MaterialTheme.colorScheme.background,
                    ),
                ) {
                    Icon(StudioIcons.ChevronRight, contentDescription = nextDescription)
                }
            } else {
                OutlinedIconButton(onClick = onNext, enabled = false, modifier = Modifier.size(48.dp)) {
                    Icon(StudioIcons.ChevronRight, contentDescription = nextDescription)
                }
            }
        }
    }
}

@Composable
private fun LabeledControl(label: String, control: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.heightIn(min = 68.dp), contentAlignment = Alignment.Center) { control() }
        if (label.isNotEmpty()) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/**
 * What happened to the last take, in one compact card. A good take needs no card (the status line says
 * "Take 02 saved"); this shows problems: an interruption, findings such as clipping, or an error.
 */
@Composable
internal fun OutcomeStrip(outcome: RecordingSession.Outcome) {
    StudioCard(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, padding = 12.dp) {
        when (outcome) {
            is RecordingSession.Outcome.Saved -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(StudioIcons.Check, contentDescription = null, tint = StudioTheme.colors.successText)
                    Text(
                        stringResource(R.string.take_saved, takeNumber(outcome.number)),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                }
                outcome.interruption?.let {
                    Text(interruptionText(it), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
                // Only problems are listed here; a good take needs no extra lines.
                val problems = outcome.findings.filter { it != TakeFinding.GOOD_LEVEL }
                if (problems.isNotEmpty()) FindingLines(problems, Modifier.padding(top = 6.dp))
            }
            is RecordingSession.Outcome.TooShort -> {
                Text(stringResource(R.string.take_too_short), style = MaterialTheme.typography.bodyMedium)
                outcome.interruption?.let {
                    Text(interruptionText(it), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
            RecordingSession.Outcome.SaveFailed ->
                Text(stringResource(R.string.take_save_failed), style = MaterialTheme.typography.bodyMedium, color = StudioTheme.colors.dangerText)
            is RecordingSession.Outcome.StartFailed -> Text(
                stringResource(
                    when (outcome.reason) {
                        StartResult.Reason.NO_PERMISSION -> R.string.mic_permission_needed
                        StartResult.Reason.NO_SPACE -> R.string.record_no_space
                        StartResult.Reason.MIC_UNAVAILABLE -> R.string.record_mic_busy
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = StudioTheme.colors.dangerText,
            )
            is RecordingSession.Outcome.ImportFailed -> Text(
                stringResource(
                    when (outcome.reason) {
                        AudioImporter.Reason.UNSUPPORTED -> R.string.import_unsupported
                        AudioImporter.Reason.TOO_LONG -> R.string.import_too_long
                        AudioImporter.Reason.EMPTY -> R.string.import_empty
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = StudioTheme.colors.dangerText,
            )
        }
    }
}
