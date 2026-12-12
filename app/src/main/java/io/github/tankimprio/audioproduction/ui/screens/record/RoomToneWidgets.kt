package io.github.tankimprio.audioproduction.ui.screens.record

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.RoomToneState
import io.github.tankimprio.audioproduction.data.SceneRoomTone
import io.github.tankimprio.audioproduction.domain.audio.MicCheck
import io.github.tankimprio.audioproduction.domain.audio.NoiseCleanLevel
import io.github.tankimprio.audioproduction.domain.audio.RoomTone
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.SectionHeader
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.StudioChip
import io.github.tankimprio.audioproduction.ui.components.dbText
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme

/** Quiet / Some noise / Noisy. */
@Composable
fun roomWord(room: MicCheck.Room): String = stringResource(
    when (room) {
        MicCheck.Room.QUIET -> R.string.room_quiet
        MicCheck.Room.SOME_NOISE -> R.string.room_some_noise
        MicCheck.Room.NOISY -> R.string.room_noisy
    },
)

@Composable
fun roomColor(room: MicCheck.Room): Color = when (room) {
    MicCheck.Room.QUIET -> StudioTheme.colors.successText
    MicCheck.Room.SOME_NOISE -> StudioTheme.colors.warningText
    MicCheck.Room.NOISY -> StudioTheme.colors.dangerText
}

@Composable
fun noiseLevelLabel(level: NoiseCleanLevel): String = stringResource(
    when (level) {
        NoiseCleanLevel.OFF -> R.string.noise_level_off
        NoiseCleanLevel.LIGHT -> R.string.noise_level_light
        NoiseCleanLevel.MEDIUM -> R.string.noise_level_medium
        NoiseCleanLevel.STRONG -> R.string.noise_level_strong
    },
)

/**
 * Small chip on the recorder card: "✓ Room tone 20 s" (green). Tapping it records the room tone again.
 * Nothing is shown while the scene has none.
 */
@Composable
fun RoomToneChip(tone: SceneRoomTone, onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    if (tone.state != RoomToneState.RECORDED) return
    val text = stringResource(R.string.room_tone_chip, tone.seconds)
    val color = StudioTheme.colors.successText
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 32.dp),
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = color,
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (tone.state == RoomToneState.RECORDED) {
                Icon(StudioIcons.Check, contentDescription = null, modifier = Modifier.size(14.dp).padding(end = 2.dp))
            }
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/**
 * Timeline card: the scene's room tone and how strongly its noise is removed from every take
 * (Off / Light / Medium / Strong). Off plays the original takes, so the two can be compared.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoomToneCard(
    tone: SceneRoomTone,
    onLevel: (NoiseCleanLevel) -> Unit,
    onRecord: () -> Unit,
    listening: Boolean,
    onListen: () -> Unit,
) {
    StudioCard(Modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.noise_title))
        if (tone.state == RoomToneState.RECORDED) {
            val room = RoomTone.classify(tone.noiseDb)
            LevelLine(
                label = stringResource(R.string.room_tone_recorded, tone.seconds),
                word = roomWord(room),
                color = roomColor(room),
                db = dbText(tone.noiseDb),
                modifier = Modifier.padding(top = 8.dp),
            )
            // What the noise was made of, from the room tone recorded at the start of the scene.
            NoiseSpectrum(tone, Modifier.padding(top = 10.dp))
            Text(
                stringResource(R.string.noise_level_label),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NoiseCleanLevel.entries.forEach { level ->
                    StudioChip(noiseLevelLabel(level), tone.level == level, { onLevel(level) })
                }
            }
            Text(
                stringResource(if (tone.level == NoiseCleanLevel.OFF) R.string.noise_hint_off else R.string.noise_hint_on),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                QuietButton(
                    text = stringResource(if (listening) R.string.room_tone_stop_listening else R.string.room_tone_listen),
                    icon = if (listening) StudioIcons.Pause else StudioIcons.Play,
                    onClick = onListen,
                    modifier = Modifier.weight(1f),
                )
                QuietButton(
                    text = stringResource(R.string.room_tone_record_again),
                    icon = StudioIcons.Mic,
                    onClick = onRecord,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Text(
                stringResource(R.string.noise_none_body, RoomTone.CAPTURE_SECONDS),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            QuietButton(
                text = stringResource(R.string.room_tone_record, RoomTone.CAPTURE_SECONDS),
                icon = StudioIcons.Mic,
                onClick = onRecord,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}
