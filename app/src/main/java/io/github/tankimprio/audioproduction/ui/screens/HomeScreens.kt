package io.github.tankimprio.audioproduction.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.ui.components.IconBadge
import io.github.tankimprio.audioproduction.ui.components.PlannedNotice
import io.github.tankimprio.audioproduction.ui.components.SectionTitle
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons

/** Home Dashboard (blueprint Part 05): the two studios and recent projects. */
@Composable
fun HomeScreen(onOpenProjectStudio: () -> Unit, onOpenEditStudio: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StudioEntryCard(
                icon = StudioIcons.FolderPlus,
                title = stringResource(R.string.home_project_studio),
                body = stringResource(R.string.home_project_studio_body),
                onClick = onOpenProjectStudio,
                modifier = Modifier.weight(1f),
            )
            StudioEntryCard(
                icon = StudioIcons.Waveform,
                title = stringResource(R.string.home_edit_studio),
                body = stringResource(R.string.home_edit_studio_body),
                onClick = onOpenEditStudio,
                modifier = Modifier.weight(1f),
            )
        }

        SectionTitle(stringResource(R.string.home_recent_projects))
        PlannedNotice(
            title = stringResource(R.string.home_no_projects_title),
            body = stringResource(R.string.home_no_projects_body),
        )
    }
}

@Composable
private fun StudioEntryCard(
    icon: ImageVector,
    title: String,
    body: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StudioCard(modifier = modifier.heightIn(min = 168.dp), onClick = onClick) {
        IconBadge(icon)
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 14.dp),
        )
        Text(
            body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** My Projects tab. Project management is built in the next step; nothing here pretends to work yet. */
@Composable
fun ProjectsScreen() {
    PlaceholderScreen(
        title = stringResource(R.string.projects_planned_title),
        body = stringResource(R.string.projects_planned_body),
    )
}

/** Edit Studio tab. The editor is built in a later step; nothing here pretends to work yet. */
@Composable
fun EditStudioScreen() {
    PlaceholderScreen(
        title = stringResource(R.string.edit_planned_title),
        body = stringResource(R.string.edit_planned_body),
    )
}

@Composable
private fun PlaceholderScreen(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        PlannedNotice(title = title, body = body, modifier = Modifier.fillMaxWidth())
    }
}
