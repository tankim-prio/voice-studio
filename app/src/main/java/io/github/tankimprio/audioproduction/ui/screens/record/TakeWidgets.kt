package io.github.tankimprio.audioproduction.ui.screens.record

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.Interruption
import io.github.tankimprio.audioproduction.audio.Waveforms
import io.github.tankimprio.audioproduction.data.Take
import io.github.tankimprio.audioproduction.data.TakeSource
import io.github.tankimprio.audioproduction.domain.audio.TakeFinding
import io.github.tankimprio.audioproduction.domain.audio.TimeText
import io.github.tankimprio.audioproduction.ui.components.MenuAction
import io.github.tankimprio.audioproduction.ui.components.OverflowMenu
import io.github.tankimprio.audioproduction.ui.components.Pill
import io.github.tankimprio.audioproduction.ui.components.PlayButton
import io.github.tankimprio.audioproduction.ui.components.StaticWaveform
import io.github.tankimprio.audioproduction.ui.components.dbText
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import java.util.Locale

/** "02" style take number. */
fun takeNumber(number: Int): String = String.format(Locale.ROOT, "%02d", number)

/** Plain-language advice for each measured finding (blueprint Part 28). */
@Composable
fun findingText(finding: TakeFinding): String = stringResource(
    when (finding) {
        TakeFinding.GOOD_LEVEL -> R.string.finding_good
        TakeFinding.VERY_SHORT -> R.string.finding_short
        TakeFinding.CLIPPED -> R.string.finding_clipped
        TakeFinding.VERY_LOUD -> R.string.finding_loud
        TakeFinding.TOO_QUIET -> R.string.finding_quiet
        TakeFinding.SOME_NOISE -> R.string.finding_some_noise
        TakeFinding.NOISY -> R.string.finding_noisy
    },
)

@Composable
fun findingColor(finding: TakeFinding): Color = when (finding) {
    TakeFinding.GOOD_LEVEL -> StudioTheme.colors.successText
    TakeFinding.CLIPPED, TakeFinding.NOISY -> StudioTheme.colors.dangerText
    else -> StudioTheme.colors.warningText
}

@Composable
fun interruptionText(interruption: Interruption): String = stringResource(
    when (interruption) {
        Interruption.FOCUS_LOST -> R.string.interrupt_focus
        Interruption.HEADSET_UNPLUGGED -> R.string.interrupt_headset
        Interruption.LOW_STORAGE -> R.string.interrupt_storage
        Interruption.WRITE_FAILED -> R.string.interrupt_write
        Interruption.BACKGROUND -> R.string.interrupt_background
    },
)

/** Findings as small lines with a status word in front (never colour alone). */
@Composable
fun FindingLines(findings: List<TakeFinding>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        findings.forEach { finding ->
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    if (finding == TakeFinding.GOOD_LEVEL) StudioIcons.Check else StudioIcons.Warning,
                    contentDescription = null,
                    tint = findingColor(finding),
                    modifier = Modifier.size(18.dp).padding(top = 2.dp),
                )
                Text(findingText(finding), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** One take in a list: number, waveform, facts, play, choose and delete. */
@Composable
fun TakeRow(
    take: Take,
    playing: Boolean,
    progress: Float?,
    onPlay: () -> Unit,
    onChoose: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val peaks by produceState<FloatArray?>(null, take.file) { value = Waveforms.peaks(take.file) }
    val label = stringResource(R.string.take_label, takeNumber(take.number))
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlayButton(
                playing = playing,
                onClick = onPlay,
                contentDescription = stringResource(if (playing) R.string.cd_pause_item else R.string.cd_play_item, label),
            )
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(label, style = MaterialTheme.typography.titleSmall)
                    if (take.selected) Pill(stringResource(R.string.take_chosen), emphasized = true)
                    if (take.source != TakeSource.RECORDED) {
                        Pill(stringResource(if (take.source == TakeSource.IMPORTED) R.string.take_imported else R.string.take_recovered))
                    }
                }
                Text(
                    stringResource(R.string.take_facts, TimeText.of(take.lengthSamples), dbText(take.peakDb)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OverflowMenu(
                actions = buildList {
                    add(MenuAction(stringResource(R.string.action_delete), StudioIcons.Trash, destructive = true, onClick = onDelete))
                },
                contentDescription = stringResource(R.string.cd_more_for, label),
            )
        }
        StaticWaveform(
            peaks = peaks,
            color = if (take.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            progress = progress,
            modifier = Modifier.fillMaxWidth().height(36.dp),
        )
        if (!take.selected) {
            TextButton(onClick = onChoose, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(StudioIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.take_use_this), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}
