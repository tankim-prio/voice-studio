package io.github.tankimprio.audioproduction.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import java.util.Locale
import kotlin.math.roundToInt

/**
 * A labelled slider with its value in words and − / + buttons for exact steps (easier than dragging on
 * a phone, and usable with TalkBack). Values snap to [step].
 */
@Composable
fun ValueSlider(
    label: String,
    value: Double,
    range: ClosedFloatingPointRange<Double>,
    step: Double,
    valueText: String,
    onChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    fun snap(v: Double) = ((v / step).roundToInt() * step).coerceIn(range.start, range.endInclusive)
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onChange(snap(value - step)) }, enabled = enabled && value > range.start) {
                Icon(StudioIcons.Minus, contentDescription = stringResource(R.string.cd_decrease, label))
            }
            Slider(
                value = value.toFloat(),
                onValueChange = { onChange(snap(it.toDouble())) },
                valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
                enabled = enabled,
                modifier = Modifier.weight(1f).semantics { stateDescription = valueText },
            )
            IconButton(onClick = { onChange(snap(value + step)) }, enabled = enabled && value < range.endInclusive) {
                Icon(StudioIcons.Plus, contentDescription = stringResource(R.string.cd_increase, label))
            }
        }
    }
}

/** "+3.5 dB", "0 dB", "−2.0 dB". */
fun signedDb(db: Double): String = when {
    db == 0.0 -> "0 dB"
    db > 0 -> String.format(Locale.ROOT, "+%.1f dB", db)
    else -> String.format(Locale.ROOT, "%.1f dB", db).replace('-', '−')
}
