package io.github.tankimprio.audioproduction.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons

/** One help topic: a short title and a few plain sentences. */
private data class HelpTopic(val title: Int, val body: Int)

private val TOPICS = listOf(
    HelpTopic(R.string.help_start_title, R.string.help_start_body),
    HelpTopic(R.string.help_project_title, R.string.help_project_body),
    HelpTopic(R.string.help_record_title, R.string.help_record_body),
    HelpTopic(R.string.help_room_title, R.string.help_room_body),
    HelpTopic(R.string.help_timeline_title, R.string.help_timeline_body),
    HelpTopic(R.string.help_edit_title, R.string.help_edit_body),
    HelpTopic(R.string.help_mic_title, R.string.help_mic_body),
    HelpTopic(R.string.help_background_title, R.string.help_background_body),
    HelpTopic(R.string.help_backup_title, R.string.help_backup_body),
    HelpTopic(R.string.help_privacy_title, R.string.help_privacy_body),
)

/** Help and guide: short topics a beginner opens one at a time (tap a title to open or close it). */
@Composable
fun HelpScreen() {
    var open by rememberSaveable { mutableIntStateOf(0) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TOPICS.forEachIndexed { index, topic ->
            val expanded = open == index
            val state = stringResource(if (expanded) R.string.help_state_open else R.string.help_state_closed)
            StudioCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        role = Role.Button
                        stateDescription = state
                    },
                onClick = { open = if (expanded) -1 else index },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(topic.title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        if (expanded) StudioIcons.ArrowUp else StudioIcons.ArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (expanded) {
                    Text(
                        stringResource(topic.body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}
