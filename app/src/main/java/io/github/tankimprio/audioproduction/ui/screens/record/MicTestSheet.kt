package io.github.tankimprio.audioproduction.ui.screens.record

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.SceneAudio
import io.github.tankimprio.audioproduction.audio.StartResult
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.domain.audio.MicCheck
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.FormSheet
import io.github.tankimprio.audioproduction.ui.components.LevelMeter
import io.github.tankimprio.audioproduction.ui.components.LiveWaveform
import io.github.tankimprio.audioproduction.ui.components.PlayButton
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.dbText
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Microphone and room test (blueprint Part 28): 3 seconds of quiet to measure the room, then 5 seconds of
 * normal speech to check the level. The test recording can be played back; it is not kept.
 */
@Composable
fun MicTestSheet(deviceId: Int?, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val recorder = container.recorder
    val player = container.player
    val live by recorder.live.collectAsStateWithLifecycle()
    val playerState by player.state.collectAsStateWithLifecycle()
    val scope = container.appScope
    val testFile = remember { container.files.tempFile("mic-test.wav") }

    // 0 = not started, 1 = quiet part, 2 = speaking part, 3 = result, -1 = could not start
    var stage by remember { mutableIntStateOf(0) }
    var stageProgress by remember { mutableFloatStateOf(0f) }
    var result by remember { mutableStateOf<MicCheck.Result?>(null) }
    var run by remember { mutableIntStateOf(0) }
    var noPermission by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        noPermission = !granted
        if (granted) run += 1
    }

    LaunchedEffect(run) {
        if (run == 0) return@LaunchedEffect
        player.stop()
        result = null
        if (recorder.isRecording || container.session.state.value.busy) {
            stage = -1
            return@LaunchedEffect
        }
        // Starting cannot be cancelled half-way; if the sheet closes during the test, finally stops the recorder.
        val started = withContext(NonCancellable) { recorder.start(testFile, deviceId) }
        if (started !is StartResult.Started) {
            stage = -1
            return@LaunchedEffect
        }
        var finished = false
        try {
            stage = 1
            for (i in 1..30) {
                delay(100)
                stageProgress = i / 30f
            }
            // Quietest part of the last ~3 seconds = the room's noise floor.
            val noise = recorder.live.value.noiseDb
            stage = 2
            for (i in 1..50) {
                delay(100)
                stageProgress = i / 50f
            }
            val recording = withContext(NonCancellable) { recorder.stop() }
            finished = true
            if (recording == null) {
                stage = -1
            } else {
                result = MicCheck.evaluate(noise, recording.report.peakDb, recording.report.clippedSamples > 0)
                stage = 3
            }
        } finally {
            if (!finished) withContext(NonCancellable) { recorder.stop() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            player.stop()
            scope.launch(Dispatchers.IO) { testFile.delete() }
        }
    }

    FormSheet(title = stringResource(R.string.mic_test_title), onDismiss = onDismiss) {
        when (stage) {
            0 -> Text(stringResource(R.string.mic_test_intro), style = MaterialTheme.typography.bodyMedium)
            1, 2 -> {
                Text(
                    stringResource(if (stage == 1) R.string.mic_test_stay_quiet else R.string.mic_test_speak),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                LinearProgressIndicator(progress = { stageProgress }, modifier = Modifier.fillMaxWidth())
                LiveWaveform(live.waveform, MaterialTheme.colorScheme.primary)
                LevelMeter(live.peakDb)
            }
            -1 -> Text(stringResource(R.string.mic_test_failed), style = MaterialTheme.typography.bodyMedium, color = StudioTheme.colors.dangerText)
            3 -> result?.let { MicResult(it) }
        }
        if (noPermission) {
            Text(stringResource(R.string.mic_permission_needed), style = MaterialTheme.typography.bodyMedium, color = StudioTheme.colors.dangerText)
        }

        if (stage == 3) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val key = "mic-test"
                val playing = playerState.key == key && playerState.playing
                PlayButton(
                    playing = playing,
                    onClick = {
                        if (playerState.key == key) {
                            if (playing) player.pause() else player.resume()
                        } else {
                            SceneAudio.openFile(testFile)?.let { src -> player.play(key, src) }
                        }
                    },
                    contentDescription = stringResource(if (playing) R.string.cd_pause_item else R.string.cd_play_item, stringResource(R.string.mic_test_recording)),
                )
                Text(stringResource(R.string.mic_test_listen), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (stage == 0 || stage == 3 || stage == -1) {
            ActionButton(
                text = stringResource(if (stage == 0) R.string.mic_test_start else R.string.mic_test_again),
                onClick = {
                    if (recorder.hasPermission()) run += 1 else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier = Modifier.fillMaxWidth(),
            )
            QuietButton(stringResource(R.string.action_done), onDismiss, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun MicResult(result: MicCheck.Result) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ResultLine(
            good = result.room == MicCheck.Room.QUIET,
            title = stringResource(R.string.mic_test_room, dbText(result.noiseFloorDb)),
            body = stringResource(
                when (result.room) {
                    MicCheck.Room.QUIET -> R.string.mic_room_quiet
                    MicCheck.Room.SOME_NOISE -> R.string.mic_room_some_noise
                    MicCheck.Room.NOISY -> R.string.mic_room_noisy
                },
            ),
        )
        ResultLine(
            good = result.level == MicCheck.Level.GOOD,
            title = stringResource(R.string.mic_test_level, dbText(result.speechPeakDb)),
            body = stringResource(
                when (result.level) {
                    MicCheck.Level.GOOD -> R.string.mic_level_good
                    MicCheck.Level.TOO_QUIET -> R.string.mic_level_quiet
                    MicCheck.Level.TOO_LOUD -> R.string.mic_level_loud
                },
            ),
        )
        Text(
            stringResource(R.string.mic_test_honest),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ResultLine(good: Boolean, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icon(
            if (good) StudioIcons.Check else StudioIcons.Warning,
            contentDescription = null,
            tint = if (good) StudioTheme.colors.successText else StudioTheme.colors.warningText,
            modifier = Modifier.size(22.dp).padding(top = 2.dp),
        )
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
