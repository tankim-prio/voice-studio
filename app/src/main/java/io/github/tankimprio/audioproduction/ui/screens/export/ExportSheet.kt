package io.github.tankimprio.audioproduction.ui.screens.export

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.ExportOptions
import io.github.tankimprio.audioproduction.audio.Exporter
import io.github.tankimprio.audioproduction.audio.SceneAudio
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.data.SceneTimeline
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.FormSheet
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.SingleChoiceChips
import io.github.tankimprio.audioproduction.ui.components.WorkProgress
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme

/** What is being exported. */
sealed interface ExportTarget {
    /** One scene: the complete mix or one file per character. */
    data class Scene(val timeline: SceneTimeline, val baseName: String) : ExportTarget

    /** A whole project: its completed scenes in order. */
    data class Project(val projectId: String, val baseName: String, val completedScenes: Int, val totalScenes: Int) : ExportTarget
}

private enum class SceneScope { COMPLETE, TRACKS }

/**
 * Export sheet (blueprint Part 15). WAV only in this version: 48 kHz / 24-bit by default, 44.1 kHz and
 * 16-bit (with dither) on request, mono or stereo. Nothing is re-encoded or resampled unless chosen.
 */
@Composable
fun ExportSheet(target: ExportTarget, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val exporter = container.exporter
    val status by exporter.status.collectAsStateWithLifecycle()

    val suggestStereo = target is ExportTarget.Scene && SceneAudio.needsStereo(target.timeline)
    var rate by rememberSaveable { mutableStateOf(StudioAudio.SAMPLE_RATE) }
    var bits by rememberSaveable { mutableStateOf(24) }
    var stereo by rememberSaveable { mutableStateOf(suggestStereo) }
    var scope by rememberSaveable { mutableStateOf(SceneScope.COMPLETE) }
    var sceneGap by rememberSaveable { mutableLongStateOf(1_000L) }
    val options = ExportOptions(rate, bits, stereo)

    LaunchedEffect(Unit) { exporter.clear() }

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        when (target) {
            is ExportTarget.Scene -> exporter.exportScene(target.timeline, uri, options)
            is ExportTarget.Project -> exporter.exportProject(target.projectId, uri, options, sceneGap)
        }
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null && target is ExportTarget.Scene) exporter.exportTracks(target.timeline, uri, target.baseName, options)
    }

    FormSheet(title = stringResource(R.string.export_title), onDismiss = onDismiss) {
        val working = status is Exporter.Status.Working
        when (target) {
            is ExportTarget.Scene -> SingleChoiceChips(
                label = stringResource(R.string.export_what),
                options = SceneScope.entries,
                selected = scope,
                optionLabel = {
                    stringResource(if (it == SceneScope.COMPLETE) R.string.export_complete_scene else R.string.export_tracks)
                },
                onSelect = { scope = it },
            )
            is ExportTarget.Project -> {
                Text(
                    stringResource(R.string.export_project_scenes, target.completedScenes, target.totalScenes),
                    style = MaterialTheme.typography.bodyMedium,
                )
                SingleChoiceChips(
                    label = stringResource(R.string.export_scene_gap),
                    options = listOf(0L, 500L, 1_000L, 2_000L),
                    selected = sceneGap,
                    optionLabel = { stringResource(R.string.seconds_value, it / 1000.0) },
                    onSelect = { sceneGap = it },
                )
            }
        }
        if (target is ExportTarget.Scene && scope == SceneScope.TRACKS) {
            Text(
                stringResource(R.string.export_tracks_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SingleChoiceChips(
            label = stringResource(R.string.export_sample_rate),
            options = listOf(48_000, 44_100),
            selected = rate,
            optionLabel = { stringResource(if (it == 48_000) R.string.export_48k else R.string.export_44k) },
            onSelect = { rate = it },
        )
        SingleChoiceChips(
            label = stringResource(R.string.export_bit_depth),
            options = listOf(24, 16),
            selected = bits,
            optionLabel = { stringResource(if (it == 24) R.string.export_24bit else R.string.export_16bit) },
            onSelect = { bits = it },
        )
        SingleChoiceChips(
            label = stringResource(R.string.export_channels),
            options = listOf(false, true),
            selected = stereo,
            optionLabel = { stringResource(if (it) R.string.export_stereo else R.string.export_mono) },
            onSelect = { stereo = it },
        )
        Text(
            stringResource(if (suggestStereo) R.string.export_stereo_note_panned else R.string.export_stereo_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.export_formats_later),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        when (val s = status) {
            is Exporter.Status.Working -> {
                WorkProgress(stringResource(R.string.export_working), s.fraction)
                QuietButton(stringResource(R.string.action_cancel), { exporter.cancel() }, Modifier.fillMaxWidth())
            }
            is Exporter.Status.Done -> StatusLine(true, pluralStringResource(R.plurals.export_done, s.files, s.files))
            Exporter.Status.Failed -> StatusLine(false, stringResource(R.string.export_failed))
            Exporter.Status.NothingToExport -> StatusLine(false, stringResource(R.string.export_nothing))
            null -> Unit
        }

        val canExport = target !is ExportTarget.Project || target.completedScenes > 0
        ActionButton(
            text = stringResource(R.string.export_action),
            enabled = !working && canExport,
            onClick = {
                exporter.clear()
                when {
                    target is ExportTarget.Scene && scope == SceneScope.TRACKS -> folderLauncher.launch(null)
                    target is ExportTarget.Scene -> fileLauncher.launch(Exporter.fileName(target.baseName))
                    target is ExportTarget.Project -> fileLauncher.launch(Exporter.fileName(target.baseName))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun StatusLine(good: Boolean, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Icon(
            if (good) StudioIcons.Check else StudioIcons.Warning,
            contentDescription = null,
            tint = if (good) StudioTheme.colors.successText else StudioTheme.colors.dangerText,
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
