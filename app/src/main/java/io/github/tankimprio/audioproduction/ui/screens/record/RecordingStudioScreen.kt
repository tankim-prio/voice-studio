package io.github.tankimprio.audioproduction.ui.screens.record

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.AudioImporter
import io.github.tankimprio.audioproduction.audio.InputDevice
import io.github.tankimprio.audioproduction.audio.RecordingSession
import io.github.tankimprio.audioproduction.audio.SceneAudio
import io.github.tankimprio.audioproduction.audio.StartResult
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.data.RecordingSettings
import io.github.tankimprio.audioproduction.data.SceneTimeline
import io.github.tankimprio.audioproduction.data.SpeakerSlot
import io.github.tankimprio.audioproduction.data.Take
import io.github.tankimprio.audioproduction.domain.audio.TimeText
import io.github.tankimprio.audioproduction.domain.project.DialogueMode
import io.github.tankimprio.audioproduction.domain.project.NameRules
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.ChoiceRow
import io.github.tankimprio.audioproduction.ui.components.ConfirmDeleteDialog
import io.github.tankimprio.audioproduction.ui.components.FormSheet
import io.github.tankimprio.audioproduction.ui.components.LevelMeter
import io.github.tankimprio.audioproduction.ui.components.LiveWaveform
import io.github.tankimprio.audioproduction.ui.components.PhotoAvatar
import io.github.tankimprio.audioproduction.ui.components.Pill
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.RecordButton
import io.github.tankimprio.audioproduction.ui.components.SectionHeader
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.TimerText
import io.github.tankimprio.audioproduction.ui.components.WorkProgress
import io.github.tankimprio.audioproduction.ui.components.dbText
import io.github.tankimprio.audioproduction.ui.dialogueNumber
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.label
import io.github.tankimprio.audioproduction.ui.rememberLoaded
import io.github.tankimprio.audioproduction.ui.sceneLabel
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Recording Studio (blueprint Part 09): one speaker of one dialogue at a time, with the script, a live
 * waveform and level meter, takes that are never overwritten, and Previous / Next through the scene.
 */
@Composable
fun RecordingStudioScreen(
    sceneId: String,
    startDialogueId: String?,
    startCharacterId: String?,
    onOpenTimeline: () -> Unit,
    onGone: () -> Unit,
) {
    val container = LocalAppContainer.current
    val session = container.session
    val player = container.player
    val loaded = rememberLoaded(sceneId) { container.takes.timeline(sceneId) }
    val sessionState by session.state.collectAsStateWithLifecycle()
    val live by container.recorder.live.collectAsStateWithLifecycle()
    val playerState by player.state.collectAsStateWithLifecycle()
    val settings by container.userPreferences.recording.collectAsStateWithLifecycle(RecordingSettings())

    var dialogueId by rememberSaveable { mutableStateOf(startDialogueId) }
    var characterId by rememberSaveable { mutableStateOf(startCharacterId) }
    var deviceId by rememberSaveable { mutableStateOf<Int?>(null) }
    var countdown by remember { mutableIntStateOf(0) }
    var showMics by remember { mutableStateOf(false) }
    var showMicTest by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Take?>(null) }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current

    // Recording is not allowed in the background (no notification service in V1): leaving the app ends
    // the take, which is saved. Leaving the screen does the same.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                countdown = 0
                session.stopForBackground()
                player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            session.stop()
            player.stop()
        }
    }

    if (loaded == null) return
    val timeline = loaded.value
    if (timeline == null) {
        LaunchedEffect(Unit) { onGone() }
        return
    }
    val slots = timeline.slots
    if (slots.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            StudioCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.record_nothing_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.record_nothing_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        return
    }

    // The slot being recorded: the requested one, else the first without a take, else the first.
    val index = slots.indexOfFirst { it.dialogueId == dialogueId && it.character.id == characterId }
        .takeIf { it >= 0 }
        ?: slots.indexOfFirst { it.selected == null }.takeIf { it >= 0 }
        ?: 0
    val slot = slots[index]
    val dialogue = timeline.dialogues.first { it.id == slot.dialogueId }
    fun goTo(target: SpeakerSlot) {
        if (sessionState.busy) return
        player.stop()
        session.clearOutcome()
        dialogueId = target.dialogueId
        characterId = target.character.id
    }
    val nextMissing = (1..slots.size).map { slots[(index + it) % slots.size] }.firstOrNull { it.selected == null && it !== slot }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) countdown = if (settings.countdown) 3 else -1
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) session.import(sceneId, slot.dialogueId, slot.character.id, uri)
    }

    // Countdown: 3, 2, 1, then recording starts (−1 = start at once).
    LaunchedEffect(countdown) {
        when {
            countdown > 0 -> {
                delay(1_000)
                countdown -= 1
                if (countdown == 0) countdown = -1
            }
            countdown == -1 -> {
                countdown = 0
                session.start(sceneId, slot.dialogueId, slot.character.id, deviceId)
            }
        }
    }

    val recordingHere = sessionState.isFor(slot.dialogueId, slot.character.id)
    val recording = sessionState.phase == RecordingSession.Phase.RECORDING && recordingHere
    val starting = sessionState.phase == RecordingSession.Phase.STARTING || countdown != 0

    fun onRecordPressed() {
        when {
            recording -> session.stop()
            countdown != 0 -> countdown = 0
            sessionState.busy -> Unit
            !container.recorder.hasPermission() -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            else -> {
                player.stop()
                session.clearOutcome()
                countdown = if (settings.countdown) 3 else -1
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProgressHeader(timeline, index)

        SpeakerCard(slot, dialogue.mode, dialogueNumber(dialogue.position), dialogue.script, dialogue.speakers.filter { it !== slot }.map { it.character.name })

        // --- Recorder ---
        StudioCard(Modifier.fillMaxWidth()) {
            val status = when {
                countdown > 0 -> stringResource(R.string.record_status_countdown)
                sessionState.phase == RecordingSession.Phase.STARTING -> stringResource(R.string.record_status_starting)
                recording && live.paused -> stringResource(R.string.record_status_paused)
                recording -> stringResource(R.string.record_status_recording)
                sessionState.phase == RecordingSession.Phase.SAVING -> stringResource(R.string.record_status_saving)
                else -> stringResource(R.string.record_status_ready)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    status,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (recording && !live.paused) StudioTheme.colors.dangerText else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (recording) {
                    Pill(stringResource(R.string.take_label, takeNumber((slot.takes.maxOfOrNull { it.number } ?: 0) + 1)), emphasized = true)
                }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                if (countdown > 0) {
                    Text(
                        countdown.toString(),
                        style = MaterialTheme.typography.displayLarge,
                        fontWeight = FontWeight.Bold,
                        color = StudioTheme.colors.record,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TimerText(TimeText.of(if (recording) live.elapsedSamples else 0))
                        LiveWaveform(
                            points = if (recording) live.waveform else emptyList(),
                            color = if (live.clipping) StudioTheme.colors.dangerText else MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            LevelMeter(if (recording) live.peakDb else -120.0)
            if (recording) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Readout(stringResource(R.string.record_peak), dbText(live.maxPeakDb), Modifier.weight(1f))
                    Readout(stringResource(R.string.record_room), dbText(live.noiseDb), Modifier.weight(1f))
                }
                if (live.clipping) {
                    Text(
                        stringResource(R.string.record_clipping_now),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = StudioTheme.colors.dangerText,
                        modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }
            } else {
                Text(
                    stringResource(R.string.record_target_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = { if (live.paused) session.resume() else session.pause() },
                    enabled = recording,
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        if (live.paused && recording) StudioIcons.Mic else StudioIcons.Pause,
                        contentDescription = stringResource(if (live.paused) R.string.cd_resume_recording else R.string.cd_pause_recording),
                    )
                }
                RecordButton(
                    recording = recording || countdown > 0,
                    enabled = recording || countdown != 0 || !sessionState.busy,
                    onClick = ::onRecordPressed,
                )
                FilledTonalIconButton(
                    onClick = { showMics = true },
                    enabled = !sessionState.busy && countdown == 0,
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(StudioIcons.Settings, contentDescription = stringResource(R.string.cd_microphone_options))
                }
            }
            sessionState.setup?.takeIf { recording }?.let {
                Text(
                    stringResource(R.string.record_setup, sourceLabel(it.source), it.description.substringAfter(" · ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
            if (starting && countdown == 0) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        }

        if (permissionDenied) PermissionCard(context)

        // --- What happened to the last take ---
        sessionState.outcome?.takeIf { recordingHere }?.let { outcome ->
            OutcomeCard(
                outcome = outcome,
                hasNext = nextMissing != null,
                onNext = { nextMissing?.let(::goTo) },
                onTimeline = onOpenTimeline,
                complete = timeline.isComplete,
            )
        }
        if (sessionState.phase == RecordingSession.Phase.IMPORTING && recordingHere) {
            StudioCard(Modifier.fillMaxWidth()) { WorkProgress(stringResource(R.string.import_working), sessionState.importProgress) }
        }

        // --- Takes ---
        StudioCard(Modifier.fillMaxWidth()) {
            SectionHeader(
                title = stringResource(R.string.takes_title_count, slot.takes.size),
                action = {
                    QuietButton(
                        text = stringResource(R.string.take_import),
                        icon = StudioIcons.Import,
                        enabled = !sessionState.busy,
                        onClick = { importLauncher.launch(arrayOf("audio/*")) },
                    )
                },
            )
            if (slot.takes.isEmpty()) {
                Text(
                    stringResource(R.string.takes_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                Text(
                    stringResource(R.string.takes_keep_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
                slot.takes.sortedByDescending { it.number }.forEachIndexed { i, take ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    val key = "take:${take.id}"
                    val isLoaded = playerState.key == key
                    TakeRow(
                        take = take,
                        playing = isLoaded && playerState.playing,
                        progress = if (isLoaded) playerState.positionSamples.toFloat() / playerState.totalSamples.coerceAtLeast(1) else null,
                        onPlay = {
                            if (!sessionState.busy) player.toggle(key) { SceneAudio.openTake(take) ?: error("Missing take file") }
                        },
                        onChoose = { container.appScope.launch { container.takes.selectTake(sceneId, take) } },
                        onDelete = { deleting = take },
                    )
                }
            }
        }

        // --- Previous / Next ---
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(
                text = stringResource(R.string.record_previous),
                icon = StudioIcons.ChevronLeft,
                enabled = index > 0 && !sessionState.busy,
                onClick = { goTo(slots[index - 1]) },
                modifier = Modifier.weight(1f),
            )
            QuietButton(
                text = stringResource(R.string.record_next),
                icon = StudioIcons.ChevronRight,
                enabled = index < slots.lastIndex && !sessionState.busy,
                onClick = { goTo(slots[index + 1]) },
                modifier = Modifier.weight(1f),
            )
        }
        if (timeline.isComplete) {
            ActionButton(
                text = stringResource(R.string.record_open_timeline),
                onClick = onOpenTimeline,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            QuietButton(
                text = stringResource(R.string.record_mic_test),
                icon = StudioIcons.Headphones,
                enabled = !sessionState.busy,
                onClick = { showMicTest = true },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showMics) {
        MicChooserSheet(
            devices = remember { container.recorder.inputDevices() },
            selected = deviceId,
            onSelect = { deviceId = it },
            onMicTest = {
                showMics = false
                showMicTest = true
            },
            onDismiss = { showMics = false },
        )
    }
    if (showMicTest) {
        MicTestSheet(deviceId = deviceId, onDismiss = { showMicTest = false })
    }
    deleting?.let { take ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.take_delete_title, takeNumber(take.number)),
            message = stringResource(if (take.selected) R.string.take_delete_body_chosen else R.string.take_delete_body),
            onConfirm = {
                deleting = null
                if (playerState.key == "take:${take.id}") player.stop()
                container.appScope.launch { container.takes.deleteTake(sceneId, take) }
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun ProgressHeader(timeline: SceneTimeline, index: Int) {
    val fraction = timeline.recordedTakes.toFloat() / timeline.requiredTakes.coerceAtLeast(1)
    StudioCard(Modifier.fillMaxWidth()) {
        Text(
            sceneLabel(timeline.scene.position, timeline.scene.title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            timeline.projectName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.record_progress, timeline.recordedTakes, timeline.requiredTakes),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.record_position, index + 1, timeline.slots.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            color = if (timeline.isComplete) StudioTheme.colors.successText else MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun SpeakerCard(slot: SpeakerSlot, mode: DialogueMode, number: String, script: String, together: List<String>) {
    StudioCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PhotoAvatar(slot.character.photo, NameRules.initials(slot.character.name), size = 52)
            Column(Modifier.weight(1f)) {
                Text(slot.character.name, style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.dialogue_row_details, number, mode.label()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
                .padding(14.dp),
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

@Composable
private fun Readout(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun OutcomeCard(
    outcome: RecordingSession.Outcome,
    hasNext: Boolean,
    complete: Boolean,
    onNext: () -> Unit,
    onTimeline: () -> Unit,
) {
    StudioCard(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        when (outcome) {
            is RecordingSession.Outcome.Saved -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(StudioIcons.Check, contentDescription = null, tint = StudioTheme.colors.successText)
                    Text(
                        stringResource(R.string.take_saved, takeNumber(outcome.number)),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                outcome.interruption?.let {
                    Text(interruptionText(it), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                }
                FindingLines(outcome.findings, Modifier.padding(top = 8.dp))
                Text(
                    stringResource(R.string.take_listen_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                when {
                    hasNext -> ActionButton(stringResource(R.string.record_next_missing), onNext, Modifier.fillMaxWidth().padding(top = 12.dp))
                    complete -> ActionButton(stringResource(R.string.record_all_done), onTimeline, Modifier.fillMaxWidth().padding(top = 12.dp))
                }
            }
            is RecordingSession.Outcome.TooShort -> {
                Text(stringResource(R.string.take_too_short), style = MaterialTheme.typography.bodyMedium)
                outcome.interruption?.let { Text(interruptionText(it), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp)) }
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

@Composable
private fun PermissionCard(context: Context) {
    val activity = context.findActivity()
    val permanentlyDenied = activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
    StudioCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.mic_permission_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.mic_permission_needed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (permanentlyDenied) {
            QuietButton(
                text = stringResource(R.string.mic_open_settings),
                icon = StudioIcons.Settings,
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

@Composable
fun sourceLabel(source: String): String = stringResource(
    when (source) {
        "unprocessed" -> R.string.source_unprocessed
        "voice_recognition" -> R.string.source_voice_recognition
        else -> R.string.source_mic
    },
)

/** Choose the built-in, wired or USB microphone (Bluetooth is left out: it is low quality for recording). */
@Composable
private fun MicChooserSheet(
    devices: List<InputDevice>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    onMicTest: () -> Unit,
    onDismiss: () -> Unit,
) {
    FormSheet(title = stringResource(R.string.mic_choose_title), onDismiss = onDismiss) {
        ChoiceRow(stringResource(R.string.mic_automatic), selected == null, { onSelect(null) })
        devices.forEach { device ->
            val name = when (device.kind) {
                InputDevice.Kind.BUILT_IN -> stringResource(R.string.mic_built_in)
                InputDevice.Kind.WIRED -> stringResource(R.string.mic_wired)
                InputDevice.Kind.USB -> stringResource(R.string.mic_usb, device.productName)
                InputDevice.Kind.OTHER -> device.productName
            }
            ChoiceRow(name, selected == device.id, { onSelect(device.id) })
        }
        Text(
            stringResource(R.string.mic_choose_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        QuietButton(
            text = stringResource(R.string.record_mic_test),
            icon = StudioIcons.Headphones,
            onClick = onMicTest,
            modifier = Modifier.fillMaxWidth(),
        )
        ActionButton(stringResource(R.string.action_done), onDismiss, Modifier.fillMaxWidth())
    }
}
