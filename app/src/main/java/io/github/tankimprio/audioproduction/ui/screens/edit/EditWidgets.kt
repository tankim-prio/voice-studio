package io.github.tankimprio.audioproduction.ui.screens.edit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.domain.dsp.ParamSpec
import io.github.tankimprio.audioproduction.domain.dsp.ParamUnit
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.SegmentedChoice
import io.github.tankimprio.audioproduction.ui.components.StudioChip
import io.github.tankimprio.audioproduction.ui.components.ValueSlider
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import java.util.Locale
import kotlin.math.abs

/**
 * One tool's panel under the timeline (the timeline stays visible above): title, close (×) and apply (✓),
 * then the tool's controls. Panels are short on purpose; only on very small screens do they scroll.
 */
@Composable
fun ToolPanel(
    title: String,
    subtitle: String?,
    onClose: () -> Unit,
    onApply: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 8.dp)) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 36.dp, height = 4.dp)
                    .background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)),
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                IconButton(onClick = onClose) { Icon(StudioIcons.Close, contentDescription = stringResource(R.string.ed_close_tool)) }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                    if (subtitle != null) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (onApply != null) {
                    FilledIconButton(
                        onClick = onApply,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = StudioTheme.colors.action, contentColor = StudioTheme.colors.onAction),
                        modifier = Modifier.size(48.dp),
                    ) { Icon(StudioIcons.Check, contentDescription = stringResource(R.string.ed_apply)) }
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = content,
            )
        }
    }
}

/** A horizontally scrolling row of chips (sub-tools). */
@Composable
fun <T> ChipRow(options: List<T>, selected: T?, label: @Composable (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { StudioChip(label(it), it == selected, { onSelect(it) }) }
    }
}

/** A toolbar button: icon above a short label, 64 dp wide (CapCut-style bottom toolbar). */
@Composable
fun ToolButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false, enabled: Boolean = true) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(70.dp)
            .heightIn(min = 64.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        val tint = when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            danger -> StudioTheme.colors.dangerText
            else -> MaterialTheme.colorScheme.onSurface
        }
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A square tile in a panel grid (actions like "Split at playhead"). */
@Composable
fun ToolTile(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false, danger: Boolean = false, enabled: Boolean = true) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 72.dp)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant, shape)
            .then(if (selected) Modifier.border(2.dp, StudioTheme.colors.accent, shape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(6.dp),
    ) {
        val tint = when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            danger -> StudioTheme.colors.dangerText
            else -> MaterialTheme.colorScheme.onSurface
        }
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Rows of tiles, [columns] per row (no lazy grid: panels are short). */
@Composable
fun TileGrid(columns: Int, items: List<@Composable (Modifier) -> Unit>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { it(Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A label with a switch (48 dp row). */
@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A/B compare, Reset and Apply: the bottom of every panel that changes sound. */
@Composable
fun AbApplyBar(hearingOriginal: Boolean, onHear: (Boolean) -> Unit, onReset: () -> Unit, onApply: () -> Unit, applyEnabled: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SegmentedChoice(
            options = listOf(stringResource(R.string.ed_ab_before), stringResource(R.string.ed_ab_after)),
            selected = if (hearingOriginal) 0 else 1,
            onSelect = { onHear(it == 0) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(stringResource(R.string.ed_reset), onReset, Modifier.weight(1f), icon = StudioIcons.Reset)
            io.github.tankimprio.audioproduction.ui.components.ActionButton(stringResource(R.string.ed_apply), onApply, Modifier.weight(1f), enabled = applyEnabled)
        }
    }
}

/** Slider for one effect parameter, with its unit. Choice and on/off parameters get chips or a switch. */
@Composable
fun ParamControl(spec: ParamSpec, value: Double, onChange: (Double) -> Unit) {
    val label = stringResource(paramLabel(spec.key))
    when (spec.unit) {
        ParamUnit.TOGGLE -> SwitchRow(label, value >= 0.5, { onChange(if (it) 1.0 else 0.0) })
        ParamUnit.CHOICE -> {
            Text(label, style = MaterialTheme.typography.labelLarge)
            ChipRow(
                options = spec.choices.indices.toList(),
                selected = value.toInt(),
                label = { i -> if (spec.literal) spec.choices[i] else stringResource(choiceLabel(spec.choices[i])) },
                onSelect = { onChange(it.toDouble()) },
            )
        }
        else -> ValueSlider(
            label = label,
            value = value,
            range = spec.min..spec.max,
            step = spec.step,
            valueText = formatParam(spec.unit, value),
            onChange = onChange,
        )
    }
}

fun formatParam(unit: ParamUnit, v: Double): String = when (unit) {
    ParamUnit.DB -> if (abs(v) < 0.05) "0 dB" else String.format(Locale.ROOT, "%+.1f dB", v).replace('-', '−')
    ParamUnit.HZ -> if (v >= 1000) String.format(Locale.ROOT, "%.1f kHz", v / 1000) else String.format(Locale.ROOT, "%.0f Hz", v)
    ParamUnit.MS -> if (v >= 1000) String.format(Locale.ROOT, "%.2f s", v / 1000) else String.format(Locale.ROOT, "%.0f ms", v)
    ParamUnit.PERCENT -> String.format(Locale.ROOT, "%.0f %%", v)
    ParamUnit.RATIO -> String.format(Locale.ROOT, "%.1f : 1", v)
    ParamUnit.LUFS -> String.format(Locale.ROOT, "%.1f LUFS", v).replace('-', '−')
    ParamUnit.COUNT -> String.format(Locale.ROOT, "%.0f", v)
    else -> String.format(Locale.ROOT, "%.1f", v)
}

/** "1:05.3" (minutes:seconds.tenths), or "1:02:05.3" past an hour. */
fun formatTime(frames: Long, sampleRate: Int = 48_000, decimals: Int = 1): String {
    val totalMs = frames * 1000 / sampleRate
    val h = totalMs / 3_600_000
    val m = totalMs / 60_000 % 60
    val s = totalMs / 1000 % 60
    val frac = when (decimals) {
        0 -> ""
        1 -> "." + (totalMs % 1000 / 100)
        2 -> "." + String.format(Locale.ROOT, "%02d", totalMs % 1000 / 10)
        else -> "." + String.format(Locale.ROOT, "%03d", totalMs % 1000)
    }
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) + frac else String.format(Locale.ROOT, "%d:%02d", m, s) + frac
}

/** Parses "1:05.250", "65.25" or "1:02:05" into frames; null when it is not a time. */
fun parseTime(text: String, sampleRate: Int = 48_000): Long? {
    val parts = text.trim().replace(',', '.').split(':')
    if (parts.isEmpty() || parts.size > 3) return null
    var seconds = 0.0
    for (p in parts) {
        val v = p.toDoubleOrNull() ?: return null
        if (v < 0) return null
        seconds = seconds * 60 + v
    }
    return Math.round(seconds * sampleRate)
}

/** The colour of track [index] (waveforms and clip frames). */
fun trackColor(index: Int, night: Boolean): Color {
    val night6 = listOf(0xFF8DB2EC, 0xFF5CC79A, 0xFFD1A04A, 0xFFF2828D, 0xFF9FD3E8, 0xFFC9B68F)
    val day6 = listOf(0xFF254E87, 0xFF1F7A54, 0xFF8A5F12, 0xFFB42A37, 0xFF1D6E8A, 0xFF5A4A2E)
    return Color((if (night) night6 else day6)[index % 6])
}
