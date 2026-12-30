package io.github.tankimprio.audioproduction.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.theme.StatusDone
import io.github.tankimprio.audioproduction.ui.theme.StatusProblem
import io.github.tankimprio.audioproduction.ui.theme.StatusWorking
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme

/** The three status meanings used on every screen (owner decision): yellow, green, red. Never colour alone. */
enum class StatusKind { WORKING, DONE, PROBLEM }

fun statusBackground(kind: StatusKind): Color = when (kind) {
    StatusKind.WORKING -> StatusWorking
    StatusKind.DONE -> StatusDone
    StatusKind.PROBLEM -> StatusProblem
}

fun statusContent(kind: StatusKind): Color = if (kind == StatusKind.WORKING) Color(0xFF111418) else Color.White

/**
 * A status message: yellow while work is running (with progress when known), green when done, red for a
 * problem. Each always carries words and an icon too. Tapping runs [onClick] (e.g. cancel, or dismiss).
 */
@Composable
fun StatusBanner(
    kind: StatusKind,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    progress: Float? = null,
    onClick: (() -> Unit)? = null,
) {
    val content = statusContent(kind)
    Surface(
        color = statusBackground(kind),
        contentColor = content,
        shape = MaterialTheme.shapes.large,
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .then(if (onClick != null) Modifier.clip(MaterialTheme.shapes.large).clickable(onClick = onClick) else Modifier),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when (kind) {
                    StatusKind.WORKING -> StudioIcons.History
                    StatusKind.DONE -> StudioIcons.Check
                    StatusKind.PROBLEM -> StudioIcons.Warning
                },
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (body != null) Text(body, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (kind == StatusKind.WORKING) {
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            color = content,
                            trackColor = content.copy(alpha = 0.2f),
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        )
                    } else {
                        LinearProgressIndicator(
                            color = content,
                            trackColor = content.copy(alpha = 0.2f),
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Segmented control: one row of equal options, the chosen one filled and ticked (text size, theme…). */
@Composable
fun SegmentedChoice(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
        color = Color.Transparent,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row {
            options.forEachIndexed { index, label ->
                val on = index == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .background(if (on) StudioTheme.colors.action else Color.Transparent)
                        .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(index) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        if (on) Icon(StudioIcons.Check, null, tint = StudioTheme.colors.onAction, modifier = Modifier.size(16.dp).padding(end = 2.dp))
                        Text(
                            label,
                            color = if (on) StudioTheme.colors.onAction else MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }
    }
}
