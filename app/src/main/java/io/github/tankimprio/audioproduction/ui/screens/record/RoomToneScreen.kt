package io.github.tankimprio.audioproduction.ui.screens.record

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.data.RoomToneState
import io.github.tankimprio.audioproduction.domain.audio.Decibels
import io.github.tankimprio.audioproduction.domain.audio.LevelZone
import io.github.tankimprio.audioproduction.domain.audio.MicCheck
import io.github.tankimprio.audioproduction.domain.audio.RoomTone
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.LevelMeter
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.dbText
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.rememberLoaded
import io.github.tankimprio.audioproduction.ui.sceneLabel
import io.github.tankimprio.audioproduction.ui.screens.record.RoomToneViewModel.Phase
import io.github.tankimprio.audioproduction.ui.screens.record.RoomToneViewModel.Problem
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import java.util.Locale

/**
 * Room tone (asked for once per scene, before its first take): the user stays silent for
 * [RoomTone.CAPTURE_SECONDS] seconds while the room is recorded. The recording is later used to remove the
 * room's steady background noise from every take of the scene. The user can start again or skip.
 *
 * @param onContinue called when the room tone is saved (or skipped): goes on to recording or back.
 */
@Composable
fun RoomToneScreen(sceneId: String, onContinue: () -> Unit, onGone: () -> Unit) {
    val container = LocalAppContainer.current
    val vm: RoomToneViewModel = viewModel(key = "room-tone-$sceneId") { RoomToneViewModel(container, sceneId) }
    val loaded = rememberLoaded(sceneId) { container.takes.timeline(sceneId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    var denied by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) vm.start()
    }
    // Starts by itself when the microphone may be used: the user has just pressed "Start recording".
    LaunchedEffect(Unit) {
        if (state.phase == Phase.WAITING && container.recorder.hasPermission()) vm.start()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) vm.stopForBackground() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (loaded == null) return
    val timeline = loaded.value
    if (timeline == null) {
        LaunchedEffect(Unit) { onGone() }
        return
    }
    val hadRoomTone = timeline.roomTone.state == RoomToneState.RECORDED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StudioCard(Modifier.fillMaxWidth()) {
            Text(
                sceneLabel(timeline.scene.position, timeline.scene.title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.room_tone_intro, RoomTone.CAPTURE_SECONDS),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        StudioCard(Modifier.fillMaxWidth()) {
            val listening = state.phase == Phase.LISTENING
            val elapsed = if (listening) live.elapsedSamples else 0L
            val fraction = when (state.phase) {
                Phase.LISTENING -> (elapsed.toFloat() / RoomToneViewModel.TARGET_SAMPLES).coerceIn(0f, 1f)
                Phase.SAVING, Phase.DONE -> 1f
                else -> 0f
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                ProgressRing(
                    fraction = fraction,
                    color = if (state.phase == Phase.DONE) StudioTheme.colors.successText else StudioTheme.colors.warningText,
                )
                RingCentre(state, elapsed)
            }

            // Room noise: the meter shows the peaks, the line the room's average level and what it means.
            val micOpen = live.active && (state.phase == Phase.GET_READY || listening)
            LevelMeter(if (micOpen) live.peakDb else Decibels.SILENCE_DB, height = 16.dp)
            MeterScale(Modifier.padding(top = 2.dp))
            val result = state.result
            val roomDb = when {
                state.phase == Phase.DONE && result != null -> result.noiseDb
                micOpen -> live.noiseDb
                else -> null
            }
            if (roomDb != null) {
                val room = RoomTone.classify(roomDb)
                LevelLine(stringResource(R.string.record_room), roomWord(room), roomColor(room), dbText(roomDb), Modifier.padding(top = 4.dp))
            } else {
                LevelLine(stringResource(R.string.record_room), stringResource(R.string.meter_off), MaterialTheme.colorScheme.onSurfaceVariant, "", Modifier.padding(top = 4.dp))
            }
            // Someone spoke or something was loud: the room tone should be silence.
            if (listening && LevelZone.of(live.peakDb) >= LevelZone.LOW) {
                Text(
                    stringResource(R.string.room_tone_sound_heard),
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTheme.colors.warningText,
                    modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (state.phase == Phase.DONE && roomDb != null && RoomTone.classify(roomDb) == MicCheck.Room.NOISY) {
                Text(
                    stringResource(R.string.room_tone_noisy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (denied) {
                Text(
                    stringResource(R.string.mic_permission_needed),
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTheme.colors.dangerText,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        // --- Buttons ---
        val skipText = stringResource(if (hadRoomTone) R.string.room_tone_keep_old else R.string.room_tone_skip)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (state.phase) {
                Phase.WAITING -> {
                    QuietButton(skipText, { vm.skip(onContinue) }, Modifier.weight(1f))
                    ActionButton(
                        stringResource(R.string.room_tone_start),
                        {
                            if (container.recorder.hasPermission()) vm.start() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        Modifier.weight(1f),
                    )
                }
                Phase.GET_READY, Phase.LISTENING, Phase.SAVING -> {
                    QuietButton(
                        stringResource(R.string.room_tone_again),
                        vm::start,
                        Modifier.weight(1f),
                        icon = StudioIcons.Reset,
                        enabled = state.phase != Phase.SAVING,
                    )
                    QuietButton(skipText, { vm.skip(onContinue) }, Modifier.weight(1f), enabled = state.phase != Phase.SAVING)
                }
                Phase.DONE -> {
                    QuietButton(stringResource(R.string.room_tone_again), vm::start, Modifier.weight(1f), icon = StudioIcons.Reset)
                    ActionButton(stringResource(R.string.action_continue), onContinue, Modifier.weight(1f))
                }
                Phase.FAILED -> {
                    QuietButton(skipText, { vm.skip(onContinue) }, Modifier.weight(1f))
                    ActionButton(
                        stringResource(R.string.room_tone_again),
                        {
                            if (container.recorder.hasPermission()) vm.start() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        Modifier.weight(1f),
                    )
                }
            }
        }
        Text(
            stringResource(R.string.room_tone_footer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The big number in the ring and the words under it, for each step. */
@Composable
private fun RingCentre(state: RoomToneViewModel.State, elapsed: Long) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        when (state.phase) {
            Phase.WAITING -> {
                BigNumber(RoomTone.CAPTURE_SECONDS)
                Caption(stringResource(R.string.room_tone_seconds))
            }
            Phase.GET_READY -> {
                BigNumber(state.countdown)
                Caption(stringResource(R.string.room_tone_get_ready), StudioTheme.colors.warningText)
            }
            Phase.LISTENING -> {
                val left = RoomTone.CAPTURE_SECONDS - (elapsed / StudioAudio.SAMPLE_RATE).toInt()
                BigNumber(left.coerceIn(0, RoomTone.CAPTURE_SECONDS))
                Caption(stringResource(R.string.room_tone_seconds_left))
                Caption("● " + stringResource(R.string.room_tone_listening), StudioTheme.colors.warningText, bold = true)
            }
            Phase.SAVING -> Caption(stringResource(R.string.room_tone_saving))
            Phase.DONE -> {
                Icon(StudioIcons.Check, contentDescription = null, tint = StudioTheme.colors.successText, modifier = Modifier.size(44.dp))
                Caption(stringResource(R.string.room_tone_saved), StudioTheme.colors.successText, bold = true)
            }
            Phase.FAILED -> {
                Icon(StudioIcons.Warning, contentDescription = null, tint = StudioTheme.colors.dangerText, modifier = Modifier.size(36.dp))
                Caption(problemText(state.problem), StudioTheme.colors.dangerText)
            }
        }
    }
}

@Composable
private fun BigNumber(value: Int) {
    Text(
        String.format(Locale.ROOT, "%02d", value),
        style = MaterialTheme.typography.displayMedium,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Light,
    )
}

@Composable
private fun Caption(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, bold: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        fontWeight = if (bold) FontWeight.SemiBold else null,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun problemText(problem: Problem?): String = stringResource(
    when (problem) {
        Problem.NO_PERMISSION -> R.string.mic_permission_needed
        Problem.NO_SPACE -> R.string.record_no_space
        Problem.MIC_UNAVAILABLE -> R.string.record_mic_busy
        Problem.SAVE_FAILED -> R.string.room_tone_save_failed
        Problem.INTERRUPTED, null -> R.string.room_tone_interrupted
    },
)

/** A circular progress ring (decorative: the numbers inside say the same). */
@Composable
private fun ProgressRing(fraction: Float, color: Color) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(Modifier.size(190.dp)) {
        val stroke = 10.dp.toPx()
        val inset = stroke / 2
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
        if (fraction > 0f) {
            drawArc(color, -90f, 360f * fraction, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}
