package io.github.tankimprio.audioproduction.ui.screens.timeline

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.ExportFormat
import io.github.tankimprio.audioproduction.audio.Exporter
import io.github.tankimprio.audioproduction.audio.FileChoice
import io.github.tankimprio.audioproduction.audio.SceneAudio
import io.github.tankimprio.audioproduction.audio.TakeLevels
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.domain.audio.TimeText
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.PlayButton
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.StudioChip
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.WorkProgress
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.rememberLoaded
import io.github.tankimprio.audioproduction.ui.sceneLabel
import io.github.tankimprio.audioproduction.ui.screens.export.ExportSheet
import io.github.tankimprio.audioproduction.ui.screens.export.ExportTarget
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme

/**
 * The finished scene (owner's request): what was done to it, a player for the processed scene, and
 * downloads in WAV, FLAC, MP3, M4A (AAC) or Opus. Opened by Export on the timeline, which has just made
 * the scene file with the room noise removed, the automatic volume and every take joined.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SceneResultScreen(sceneId: String, onBackToTimeline: () -> Unit, onDone: (projectId: String) -> Unit, onGone: () -> Unit) {
    val container = LocalAppContainer.current
    val player = container.player
    val exporter = container.exporter
    val context = LocalContext.current
    val loaded = rememberLoaded(sceneId) { container.takes.timeline(sceneId) }
    val playerState by player.state.collectAsStateWithLifecycle()
    val status by exporter.status.collectAsStateWithLifecycle()

    val formats = remember { FORMATS.filter { it.available } }
    var format by rememberSaveable { mutableStateOf(ExportFormat.WAV) }
    var bits by rememberSaveable { mutableStateOf(24) }
    var bitrate by rememberSaveable { mutableStateOf(192) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }
    var savedFormat by remember { mutableStateOf(ExportFormat.WAV) }
    var moreOptions by remember { mutableStateOf(false) }

    DisposableEffect(Unit) { onDispose { player.stop() } }
    LaunchedEffect(Unit) { exporter.clear() }

    if (loaded == null) return
    val timeline = loaded.value
    if (timeline == null) {
        LaunchedEffect(Unit) { onGone() }
        return
    }
    val scene = timeline.scene
    val label = sceneLabel(scene.position, scene.title)
    val baseName = "${timeline.projectName} - $label"
    val render = scene.render?.takeIf { scene.confirmed && it.isFile }
    val key = "result:${scene.id}"
    val loadedHere = playerState.key == key

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mime)) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        savedUri = uri
        savedFormat = format
        exporter.exportSceneAs(timeline, uri, FileChoice(format, bits, bitrate), label)
    }

    // One screen without scrolling on a normal phone (owner's decision): the scene and its player, the file
    // choices, Save, and Done fixed at the bottom. The column only scrolls when the text is very large.
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // --- The scene: what was done, and a player ---
            StudioCard(Modifier.fillMaxWidth()) {
                Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                val tone = timeline.roomTone
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
                    DoneMark(tone.cleans, stringResource(if (tone.cleans) R.string.result_short_noise else R.string.result_short_noise_off))
                    DoneMark(TakeLevels.enabled, stringResource(if (TakeLevels.enabled) R.string.result_short_level else R.string.result_short_level_off))
                    DoneMark(true, stringResource(R.string.result_short_takes, timeline.recordedTakes))
                }
                if (render == null) {
                    Text(
                        stringResource(R.string.result_missing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioTheme.colors.dangerText,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    QuietButton(stringResource(R.string.result_back_to_timeline), onBackToTimeline, Modifier.fillMaxWidth().padding(top = 8.dp))
                } else {
                    val total = if (loadedHere) playerState.totalSamples else scene.renderSamples
                    val position = if (loadedHere) playerState.positionSamples else 0L
                    val playing = loadedHere && playerState.playing
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(top = 10.dp),
                    ) {
                        PlayButton(
                            playing = playing,
                            onClick = { player.toggle(key) { SceneAudio.openFile(render) ?: error("Missing scene file") } },
                            contentDescription = stringResource(if (playing) R.string.cd_pause_scene else R.string.cd_play_scene),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${TimeText.of(position)} / ${TimeText.of(total)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = FontFamily.Monospace,
                            )
                            LinearProgressIndicator(
                                progress = { (position.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                    }
                }
            }

            // --- Save: format, quality, then the file picker ---
            StudioCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChipRow(formats, format, { formatName(it) }) {
                        format = it
                        bitrate = defaultBitrate(it)
                    }
                    if (format.lossy) {
                        ChipRow(bitrates(format), bitrate, { stringResource(R.string.result_bitrate, it) }) { bitrate = it }
                    } else {
                        ChipRow(listOf(24, 16), bits, { stringResource(if (it == 24) R.string.export_24bit else R.string.export_16bit) }) { bits = it }
                    }
                    when (val s = status) {
                        is Exporter.Status.Working -> {
                            WorkProgress(stringResource(R.string.export_working), s.fraction)
                            QuietButton(stringResource(R.string.action_cancel), { exporter.cancel() }, Modifier.fillMaxWidth())
                        }
                        is Exporter.Status.Done -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            Icon(StudioIcons.Check, contentDescription = null, tint = StudioTheme.colors.successText)
                            Text(stringResource(R.string.result_saved, formatName(savedFormat)), style = MaterialTheme.typography.bodyMedium)
                        }
                        Exporter.Status.Failed -> Text(
                            stringResource(R.string.export_failed),
                            color = StudioTheme.colors.dangerText,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        else -> Unit
                    }
                    // Once the file is saved, Save gives way to Done at the bottom (owner's decision).
                    if (status !is Exporter.Status.Done) ActionButton(
                        text = stringResource(R.string.result_save),
                        enabled = timeline.isComplete && render != null && status !is Exporter.Status.Working,
                        onClick = {
                            player.pause()
                            exporter.clear()
                            saveLauncher.launch(Exporter.fileName(baseName, format))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (status !is Exporter.Status.Done) QuietButton(
                            text = stringResource(R.string.result_more_options),
                            onClick = {
                                savedUri = null
                                moreOptions = true
                            },
                            enabled = status !is Exporter.Status.Working,
                            modifier = Modifier.weight(1f),
                        )
                        val shareUri = savedUri
                        if (status is Exporter.Status.Done && shareUri != null) {
                            val chooserTitle = stringResource(R.string.result_share)
                            QuietButton(
                                text = chooserTitle,
                                icon = StudioIcons.Export,
                                onClick = {
                                    val send = Intent(Intent.ACTION_SEND)
                                        .setType(savedFormat.mime)
                                        .putExtra(Intent.EXTRA_STREAM, shareUri)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    runCatching { context.startActivity(Intent.createChooser(send, chooserTitle)) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
        // Done appears only after the scene is saved, and leads back to the project's scene list (owner's decision).
        if (status is Exporter.Status.Done) {
            ActionButton(
                text = stringResource(R.string.action_done),
                onClick = {
                    player.stop()
                    onDone(scene.projectId)
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }

    if (moreOptions) {
        ExportSheet(ExportTarget.Scene(timeline, baseName), onDismiss = { moreOptions = false })
    }
}

/** Lossless first, then the small lossy files. */
private val FORMATS = listOf(ExportFormat.WAV, ExportFormat.MP3, ExportFormat.FLAC, ExportFormat.M4A, ExportFormat.OPUS)

private fun formatName(format: ExportFormat): String = when (format) {
    ExportFormat.WAV -> "WAV"
    ExportFormat.FLAC -> "FLAC"
    ExportFormat.MP3 -> "MP3"
    ExportFormat.M4A -> "M4A (AAC)"
    ExportFormat.OPUS -> "Opus"
}

private fun bitrates(format: ExportFormat): List<Int> = when (format) {
    ExportFormat.OPUS -> listOf(64, 96, 128)
    ExportFormat.M4A -> listOf(128, 192, 256)
    else -> listOf(128, 192, 320)
}

private fun defaultBitrate(format: ExportFormat): Int = when (format) {
    ExportFormat.OPUS -> 96
    else -> 192
}

/** "✓ Noise removed" in green, or the same words muted with ✕ when that step is off. */
@Composable
private fun DoneMark(done: Boolean, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(
            if (done) StudioIcons.Check else StudioIcons.Close,
            contentDescription = null,
            tint = if (done) StudioTheme.colors.successText else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One row of choice chips that slides sideways when it does not fit, so it never adds height. */
@Composable
private fun <T> ChipRow(options: List<T>, selected: T, optionLabel: @Composable (T) -> String, onSelect: (T) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    ) {
        options.forEach { option -> StudioChip(optionLabel(option), option == selected, { onSelect(option) }) }
    }
}
