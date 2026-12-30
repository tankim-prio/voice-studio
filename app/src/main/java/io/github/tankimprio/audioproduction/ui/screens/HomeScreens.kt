package io.github.tankimprio.audioproduction.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.ui.res.pluralStringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.domain.project.ProjectListRules
import io.github.tankimprio.audioproduction.domain.project.ProjectSort
import io.github.tankimprio.audioproduction.ui.components.PlannedNotice
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.SectionTitle
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.rememberLoaded
import io.github.tankimprio.audioproduction.ui.screens.project.ProjectRow

/** Home Dashboard (blueprint Part 05): the two studios and recent projects. */
@Composable
fun HomeScreen(onOpenProjectStudio: () -> Unit, onOpenEditStudio: () -> Unit, onOpenProject: (String) -> Unit) {
    val container = LocalAppContainer.current
    val repository = container.projects
    val recovered by container.recoveredTakes.collectAsStateWithLifecycle()
    val projects = rememberLoaded(Unit) { repository.projectSummaries }?.value
    val recent = remember(projects) {
        projects?.let { ProjectListRules.filterAndSort(it, "", ProjectSort.LAST_EDITED) { item -> item.listItem }.take(3) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Takes interrupted by a crash or power loss were saved up to their last second (blueprint Part 17).
        if (recovered > 0) {
            StudioCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.recovered_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    pluralStringResource(R.plurals.recovered_body, recovered, recovered),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
                )
                QuietButton(stringResource(R.string.action_ok), { container.recoveredTakes.value = 0 }, Modifier.fillMaxWidth())
            }
        }
        // Both pills always the same height, even when one name wraps.
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StudioEntryCard(
                icon = StudioIcons.FolderPlus,
                title = stringResource(R.string.home_project_studio),
                onClick = onOpenProjectStudio,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StudioEntryCard(
                icon = StudioIcons.Waveform,
                title = stringResource(R.string.home_edit_studio),
                onClick = onOpenEditStudio,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }

        SectionTitle(stringResource(R.string.home_recent_projects))
        when {
            recent == null -> Unit
            recent.isEmpty() -> PlannedNotice(
                title = stringResource(R.string.home_no_projects_title),
                body = stringResource(R.string.home_no_projects_body),
            )
            else -> {
                recent.forEach { project -> ProjectRow(project = project, onOpen = { onOpenProject(project.id) }) }
                QuietButton(
                    text = stringResource(R.string.home_all_projects),
                    icon = StudioIcons.Folder,
                    onClick = onOpenProjectStudio,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** One of the two equal main buttons on Home (owner's choice: yellow pills): accent colour, icon and name only. */
@Composable
private fun StudioEntryCard(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StudioTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.action,
        contentColor = colors.onAction,
        modifier = modifier.heightIn(min = 56.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
