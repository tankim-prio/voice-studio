package io.github.tankimprio.audioproduction.ui.screens.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.SceneAudio
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.data.SceneTimeline
import io.github.tankimprio.audioproduction.domain.audio.TimeText
import io.github.tankimprio.audioproduction.domain.project.WorkStatus
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.WorkProgress
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.rememberLoaded
import io.github.tankimprio.audioproduction.ui.screens.record.RoomToneCard
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/*
 * Finishing a scene, one screen per step (owner's decision 2026-12-12):
 * 1 Timeline → 2 Background noise → 3 Arrangement → 4 Export → finished scene.
 */

internal const val STEP_COUNT = 4

/** One step: the step line on top, the content scrolling under it and Continue fixed at the bottom. */
@Composable
internal fun StepFrame(
    step: Int,
    name: String,
    continueEnabled: Boolean,
    onContinue: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StepLine(step, name)
            content()
        }
        if (onContinue != null) {
            ActionButton(
                text = stringResource(R.string.action_continue),
                onClick = onContinue,
                enabled = continueEnabled,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

/** "Step 2 of 4 · Background noise" with four short bars; the words carry the meaning, not the colour. */
@Composable
private fun StepLine(step: Int, name: String) {
    val text = stringResource(R.string.step_line, step, STEP_COUNT, name)
    Column(Modifier.clearAndSetSemantics { contentDescription = text; heading() }) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
            repeat(STEP_COUNT) { i ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (i < step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }
    }
}

/** Loads the scene's timeline; leaves the screen when the scene was deleted. */
@Composable
private fun SceneStep(sceneId: String, onGone: () -> Unit, content: @Composable (SceneTimeline) -> Unit) {
    val container = LocalAppContainer.current
    val loaded = rememberLoaded(sceneId) { container.takes.timeline(sceneId) } ?: return
    val timeline = loaded.value
    if (timeline == null) {
        LaunchedEffect(Unit) { onGone() }
        return
    }
    content(timeline)
}

/** Step 2: what was in the room (from the room tone) and how much of it is removed. */
@Composable
fun NoiseStepScreen(sceneId: String, onRoomTone: () -> Unit, onContinue: () -> Unit, onGone: () -> Unit) {
    val container = LocalAppContainer.current
    val player = container.player
    val playerState by player.state.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { onDispose { player.stop() } }

    SceneStep(sceneId, onGone) { timeline ->
        val scene = timeline.scene
        val roomKey = "roomtone:${scene.id}"
        StepFrame(
            step = 2,
            name = stringResource(R.string.step_noise),
            continueEnabled = true,
            onContinue = {
                player.stop()
                onContinue()
            },
        ) {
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
        }
    }
}

/** Step 3: the gap between dialogues and silence trimming. */
@Composable
fun ArrangementStepScreen(sceneId: String, onContinue: () -> Unit, onGone: () -> Unit) {
    val container = LocalAppContainer.current
    var customGap by remember { mutableStateOf(false) }

    SceneStep(sceneId, onGone) { timeline ->
        val scene = timeline.scene
        StepFrame(
            step = 3,
            name = stringResource(R.string.step_arrangement),
            continueEnabled = true,
            onContinue = onContinue,
        ) {
            ArrangementCard(
                timeline = timeline,
                onGap = { ms -> container.appScope.launch { container.takes.setGap(scene.id, ms) } },
                onCustomGap = { customGap = true },
                onTrim = { on -> container.appScope.launch { container.takes.setTrimSilence(scene.id, on) } },
            )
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
}

/**
 * Step 4: one button removes the noise, sets the volume, joins the takes (this confirms the scene) and
 * opens the finished scene to listen to and save.
 */
@Composable
fun ExportStepScreen(sceneId: String, onResult: () -> Unit, onGone: () -> Unit) {
    val container = LocalAppContainer.current
    val player = container.player
    var renderProgress by remember { mutableStateOf<Float?>(null) }
    var renderFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { player.stop() } }

    SceneStep(sceneId, onGone) { timeline ->
        val scene = timeline.scene
        StepFrame(step = 4, name = stringResource(R.string.step_export), continueEnabled = false, onContinue = null) {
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
                    Text(
                        stringResource(R.string.export_scene_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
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
                            onClick = onResult,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                }
            }
        }
    }
}
