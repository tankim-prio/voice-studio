package io.github.tankimprio.audioproduction.ui.screens.timeline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.SceneAudio
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.data.SceneTimeline
import io.github.tankimprio.audioproduction.data.SpeakerSlot
import io.github.tankimprio.audioproduction.domain.audio.OffsetRules
import io.github.tankimprio.audioproduction.domain.audio.TimeText
import io.github.tankimprio.audioproduction.domain.audio.VoiceProfile
import io.github.tankimprio.audioproduction.domain.project.DialogueMode
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.ChoiceRow
import io.github.tankimprio.audioproduction.ui.components.FormSheet
import io.github.tankimprio.audioproduction.ui.components.PlayButton
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.ValueSlider
import io.github.tankimprio.audioproduction.ui.components.signedDb
import io.github.tankimprio.audioproduction.ui.dialogueNumber
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.screens.record.takeNumber
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One clip's bottom sheet (blueprint Part 10 + Part 16 rule: slider, value, preview, reset, apply):
 * which take to use, its volume and pan, and (in simultaneous dialogues) a small start offset.
 */
@Composable
fun ClipSheet(timeline: SceneTimeline, slot: SpeakerSlot, onRecord: () -> Unit, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val player = container.player
    val playerState by player.state.collectAsStateWithLifecycle()
    val dialogue = timeline.dialogues.first { it.id == slot.dialogueId }
    val simultaneous = dialogue.mode == DialogueMode.SIMULTANEOUS

    var volume by remember { mutableDoubleStateOf(slot.volumeDb) }
    var pan by remember { mutableDoubleStateOf(slot.pan) }
    var offset by remember { mutableDoubleStateOf(slot.offsetMs.toDouble()) }
    var chosen by remember { mutableStateOf(slot.selected?.id) }
    val voice: VoiceProfile = timeline.voiceOf(slot.character.id)

    FormSheet(
        title = stringResource(R.string.clip_title, slot.character.name, dialogueNumber(dialogue.position)),
        onDismiss = {
            player.stop()
            onDismiss()
        },
    ) {
        Text(stringResource(R.string.clip_take), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        slot.takes.sortedByDescending { it.number }.forEach { take ->
            val key = "clip:${take.id}"
            val playing = playerState.key == key && playerState.playing
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChoiceRow(
                    label = stringResource(R.string.clip_take_row, takeNumber(take.number), TimeText.of(take.lengthSamples)),
                    selected = chosen == take.id,
                    onSelect = { chosen = take.id },
                    modifier = Modifier.weight(1f),
                )
                PlayButton(
                    playing = playing,
                    onClick = { player.toggle(key) { SceneAudio.openTake(take, voice) ?: error("Missing take file") } },
                    contentDescription = stringResource(
                        if (playing) R.string.cd_pause_item else R.string.cd_play_item,
                        stringResource(R.string.take_label, takeNumber(take.number)),
                    ),
                )
            }
        }
        if (!voice.isNeutral) {
            Text(
                stringResource(R.string.clip_voice_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        ValueSlider(
            label = stringResource(R.string.clip_volume),
            value = volume,
            range = -24.0..12.0,
            step = 0.5,
            valueText = signedDb(volume),
            onChange = { volume = it },
        )
        ValueSlider(
            label = stringResource(R.string.clip_pan),
            value = pan,
            range = -1.0..1.0,
            step = 0.05,
            valueText = panText(pan),
            onChange = { pan = it },
        )
        Text(
            stringResource(R.string.clip_pan_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (simultaneous) {
            ValueSlider(
                label = stringResource(R.string.clip_offset),
                value = offset,
                range = 0.0..OffsetRules.MAX_MS.toDouble(),
                step = 10.0,
                valueText = String.format(Locale.ROOT, "%.2f s", offset / 1000),
                onChange = { offset = it },
            )
            Text(
                stringResource(R.string.clip_offset_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(
                text = stringResource(R.string.action_reset),
                icon = StudioIcons.Reset,
                onClick = {
                    volume = 0.0
                    pan = 0.0
                    offset = 0.0
                },
                modifier = Modifier.weight(1f),
            )
            QuietButton(
                text = stringResource(R.string.clip_rerecord),
                icon = StudioIcons.Mic,
                onClick = {
                    player.stop()
                    onRecord()
                },
                modifier = Modifier.weight(1f),
            )
        }
        ActionButton(
            text = stringResource(R.string.action_apply),
            onClick = {
                player.stop()
                val sceneId = timeline.scene.id
                val take = slot.takes.firstOrNull { it.id == chosen }
                container.appScope.launch {
                    if (take != null && !take.selected) container.takes.selectTake(sceneId, take)
                    val changed = volume != slot.volumeDb || pan != slot.pan || offset.toLong() != slot.offsetMs
                    if (changed) container.takes.updateClip(sceneId, slot.dialogueId, slot.character.id, volume, pan, offset.toLong())
                }
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** "Centre", "L 40", "R 25". */
@Composable
private fun panText(pan: Double): String {
    val amount = (abs(pan) * 100).roundToInt()
    return when {
        amount == 0 -> stringResource(R.string.pan_centre)
        pan < 0 -> stringResource(R.string.pan_left, amount)
        else -> stringResource(R.string.pan_right, amount)
    }
}
