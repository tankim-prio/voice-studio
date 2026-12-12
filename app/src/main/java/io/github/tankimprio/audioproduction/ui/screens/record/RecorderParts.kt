package io.github.tankimprio.audioproduction.ui.screens.record

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import io.github.tankimprio.audioproduction.domain.audio.TakeFinding
import io.github.tankimprio.audioproduction.domain.audio.TimeText
import io.github.tankimprio.audioproduction.domain.project.DialogueMode
import io.github.tankimprio.audioproduction.domain.project.NameRules
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.LiveWaveform
import io.github.tankimprio.audioproduction.ui.components.PhotoAvatar
import io.github.tankimprio.audioproduction.ui.components.Pill
import io.github.tankimprio.audioproduction.ui.components.RecordButton
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.TimerText
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.label
import io.github.tankimprio.audioproduction.ui.sceneLabel
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme

/*
 * The parts of the Recording Studio screen, top to bottom. Each one is compact so the whole screen fits
 * without scrolling (owner's decision): scene line, speaker and script, recorder, controls, navigation.
 */

/** "Scene 02 · School", "Recorded 1 of 2 · Speaker 2 / 2" and a thin progress bar. */
@Composable
internal fun SceneLine(timeline: SceneTimeline, index: Int, onOpenTimeline: (() -> Unit)?) {
    val fraction = timeline.recordedTakes.toFloat() / timeline.requiredTakes.coerceAtLeast(1)
    StudioCard(Modifier.fillMaxWidth(), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    sceneLabel(timeline.scene.position, timeline.scene.title),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.record_progress, timeline.recordedTakes, timeline.requiredTakes) + " · " +
                        stringResource(R.string.record_position, index + 1, timeline.slots.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onOpenTimeline != null) {
                TextButton(onClick = onOpenTimeline) {
                    Text(stringResource(R.string.record_timeline_link))
                    Icon(StudioIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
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
            PhotoAvatar(slot.character.photo, NameRules.initials(slot.character.name), size = 44)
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
            Pill(
                stringResource(if (slot.selected != null) R.string.slot_recorded else R.string.slot_missing),
                emphasized = slot.selected != null,
            )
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
 * Status, room-tone chip, timer, live waveform and the live input meter. The meter works before recording
 * starts (the microphone is monitored), so the level can be set up first.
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
    onRoomTone: () -> Unit,
    onMicOptions: () -> Unit,
) {
    StudioCard(Modifier.fillMaxWidth(), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                status,
                style = MaterialTheme.typography.labelLarge,
                color = if (recording && !live.paused) StudioTheme.colors.dangerText else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (recording) {
                Pill(stringResource(R.string.take_label, takeNumber(nextTake)), emphasized = true)
            } else {
                RoomToneChip(roomTone, onClick = onRoomTone, enabled = idle)
            }
            IconButton(onClick = onMicOptions, enabled = idle) {
                Icon(StudioIcons.Settings, contentDescription = stringResource(R.string.cd_microphone_options))
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (countdown > 0) {
                Text(
                    countdown.toString(),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = StudioTheme.colors.record,
                )
            } else {
                TimerText(TimeText.of(if (recording) live.elapsedSamples else 0))
            }
        }
        // While only listening the waveform is faded: it shows the microphone hears, not that it records.
        val waveColor = when {
            live.clipping -> StudioTheme.colors.dangerText
            recording -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
        }
        LiveWaveform(points = if (live.active) live.waveform else emptyList(), color = waveColor, height = 48.dp)
        InputMeter(
            label = stringResource(R.string.meter_input_live),
            peakDb = live.peakDb,
            clipping = live.clipping,
            listening = live.active,
            modifier = Modifier.padding(top = 4.dp),
        )
        when {
            recording && live.clipping -> Text(
                stringResource(R.string.record_clipping_now),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = StudioTheme.colors.dangerText,
                modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Assertive },
            )
            setup != null -> Text(
                stringResource(R.string.record_setup, sourceLabel(setup.source), setup.description.substringAfter(" · ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Pause · Record · Mic test, each with its name under it. */
@Composable
internal fun RecorderControls(
    recording: Boolean,
    paused: Boolean,
    countdown: Int,
    busy: Boolean,
    onPause: () -> Unit,
    onRecord: () -> Unit,
    onMicTest: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Top,
    ) {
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
                size = 76.dp,
            )
        }
        LabeledControl(stringResource(R.string.record_mic_test_short)) {
            FilledTonalIconButton(onClick = onMicTest, enabled = !busy && countdown == 0, modifier = Modifier.size(52.dp)) {
                Icon(StudioIcons.Headphones, contentDescription = stringResource(R.string.record_mic_test))
            }
        }
    }
}

@Composable
private fun LabeledControl(label: String, control: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.heightIn(min = 76.dp)) {
        Box(Modifier.heightIn(min = 76.dp), contentAlignment = Alignment.Center) { control() }
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** ‹ Previous · Takes (n) · Next › */
@Composable
internal fun SlotNavigation(
    takes: Int,
    canGoBack: Boolean,
    canGoOn: Boolean,
    onPrevious: () -> Unit,
    onTakes: () -> Unit,
    onNext: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NavButton(stringResource(R.string.record_previous), onPrevious, canGoBack, Modifier.weight(1f), leading = StudioIcons.ChevronLeft)
        NavButton(stringResource(R.string.takes_title_count, takes), onTakes, true, Modifier.weight(1f), leading = StudioIcons.History)
        NavButton(stringResource(R.string.record_next), onNext, canGoOn, Modifier.weight(1f), trailing = StudioIcons.ChevronRight)
    }
}

/** A narrow outlined button (three fit in a row on a small phone). */
@Composable
private fun NavButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier,
    leading: ImageVector? = null,
    trailing: ImageVector? = null,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 6.dp),
    ) {
        leading?.let { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) }
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        trailing?.let { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) }
    }
}

/** What happened to the last take, in one compact card, with the next step as a button. */
@Composable
internal fun OutcomeStrip(outcome: RecordingSession.Outcome, onNext: (() -> Unit)?, onTimeline: (() -> Unit)?) {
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
                    when {
                        onNext != null -> ActionButton(stringResource(R.string.record_next_missing), onNext)
                        onTimeline != null -> ActionButton(stringResource(R.string.record_timeline_link), onTimeline)
                    }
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
