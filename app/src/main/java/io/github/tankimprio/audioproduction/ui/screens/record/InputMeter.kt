package io.github.tankimprio.audioproduction.ui.screens.record

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.domain.audio.Decibels
import io.github.tankimprio.audioproduction.domain.audio.LevelZone
import io.github.tankimprio.audioproduction.ui.components.LevelMeter
import io.github.tankimprio.audioproduction.ui.components.dbText
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlinx.coroutines.launch

/**
 * Keeps the microphone open for the live meter while [active] and the screen is visible, so the level can
 * be checked before pressing Record. Nothing is recorded or saved. The microphone is closed when the screen
 * goes to the background or is left, and a real recording replaces the monitor by itself.
 */
@Composable
fun InputMonitorEffect(active: Boolean, deviceId: Int?) {
    val container = LocalAppContainer.current
    val recorder = container.recorder
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Plain collectAsState: the state must keep updating while the screen is in the background.
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val run = active && lifecycleState.isAtLeast(Lifecycle.State.STARTED) && recorder.hasPermission()
    LaunchedEffect(run, deviceId) {
        recorder.stopMonitor()
        if (run) recorder.startMonitor(deviceId)
    }
    DisposableEffect(recorder) {
        onDispose { container.appScope.launch { recorder.stopMonitor() } }
    }
}

/** The level meter with its dB scale below and a live "● Good −14.2 dB" line (word and colour together). */
@Composable
fun InputMeter(
    label: String,
    peakDb: Double,
    clipping: Boolean,
    listening: Boolean,
    modifier: Modifier = Modifier,
    meterHeight: Dp = 16.dp,
) {
    Column(modifier.fillMaxWidth()) {
        LevelMeter(if (listening) peakDb else Decibels.SILENCE_DB, height = meterHeight)
        MeterScale(Modifier.padding(top = 2.dp))
        LevelLine(
            label = label,
            word = if (listening) meterWord(clipping, peakDb) else stringResource(R.string.meter_off),
            color = if (listening) meterColor(clipping, peakDb) else MaterialTheme.colorScheme.onSurfaceVariant,
            db = if (listening) dbText(peakDb) else "",
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** A label on the left and a coloured word plus a dB value on the right, read as one sentence by TalkBack. */
@Composable
fun LevelLine(label: String, word: String, color: Color, db: String, modifier: Modifier = Modifier) {
    val spoken = listOf(label, word, db).filter { it.isNotEmpty() }.joinToString(", ")
    Row(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        Text("● $word", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
        if (db.isNotEmpty()) {
            Text(
                db,
                style = MaterialTheme.typography.labelLarge,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(start = 8.dp),
                maxLines = 1,
            )
        }
    }
}

/**
 * dB marks under the meter, at the same positions as the meter's scale (−60 … 0 dBFS). −6 is not labelled:
 * it sits too close to 0 dB on a phone; the target band on the meter shows it.
 */
@Composable
fun MeterScale(modifier: Modifier = Modifier) {
    val marks = listOf(-60.0, -40.0, -24.0, -12.0, 0.0)
    val style = MaterialTheme.typography.labelSmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    BoxWithConstraints(modifier.fillMaxWidth().clearAndSetSemantics { }) {
        val width = maxWidth
        marks.forEach { db ->
            val text = if (db == 0.0) "0 dB" else db.toInt().toString().replace('-', '−')
            Box(
                Modifier
                    .offset(x = width * Decibels.meterFraction(db))
                    // Centre each mark on its position, but keep the first and last inside the card.
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val x = when (db) {
                            -60.0 -> 0
                            0.0 -> -placeable.width
                            else -> -placeable.width / 2
                        }
                        layout(placeable.width, placeable.height) { placeable.place(x, 0) }
                    },
            ) {
                Text(text, style = style, color = color, maxLines = 1)
            }
        }
    }
}

/** A short word for the input level: Good, Loud, Clipping… */
@Composable
fun meterWord(clipping: Boolean, peakDb: Double): String = stringResource(
    when (if (clipping) LevelZone.CLIPPING else LevelZone.of(peakDb)) {
        LevelZone.SILENT -> R.string.meter_silent
        LevelZone.TOO_QUIET -> R.string.meter_too_quiet
        LevelZone.LOW -> R.string.meter_low
        LevelZone.GOOD -> R.string.meter_good
        LevelZone.LOUD -> R.string.meter_loud
        LevelZone.CLIPPING -> R.string.meter_clipping
    },
)

/** Green = good, yellow = loud or low, red = clipping (always shown together with the word). */
@Composable
fun meterColor(clipping: Boolean, peakDb: Double): Color = when (if (clipping) LevelZone.CLIPPING else LevelZone.of(peakDb)) {
    LevelZone.GOOD -> StudioTheme.colors.successText
    LevelZone.LOUD, LevelZone.LOW, LevelZone.TOO_QUIET -> StudioTheme.colors.warningText
    LevelZone.CLIPPING -> StudioTheme.colors.dangerText
    LevelZone.SILENT -> MaterialTheme.colorScheme.onSurfaceVariant
}
