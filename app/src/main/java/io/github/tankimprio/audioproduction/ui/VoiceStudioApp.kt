package io.github.tankimprio.audioproduction.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.AppLanguageController
import io.github.tankimprio.audioproduction.data.AppSettings
import io.github.tankimprio.audioproduction.domain.settings.ThemeMode
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.screens.EditStudioScreen
import io.github.tankimprio.audioproduction.ui.screens.HomeScreen
import io.github.tankimprio.audioproduction.ui.screens.ProjectsScreen
import io.github.tankimprio.audioproduction.ui.screens.SettingsScreen
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme

object Routes {
    const val HOME = "home"
    const val PROJECTS = "projects"
    const val EDIT_STUDIO = "edit_studio"
    const val SETTINGS = "settings"
}

private data class Tab(val route: String, @StringRes val label: Int, val icon: ImageVector)

/** The four permanent bottom tabs (blueprint Part 05 and Part 41). */
private val Tabs = listOf(
    Tab(Routes.HOME, R.string.nav_home, StudioIcons.Home),
    Tab(Routes.PROJECTS, R.string.nav_projects, StudioIcons.Folder),
    Tab(Routes.EDIT_STUDIO, R.string.nav_edit_studio, StudioIcons.Waveform),
    Tab(Routes.SETTINGS, R.string.nav_settings, StudioIcons.Settings),
)

@Composable
fun VoiceStudioApp(
    settings: AppSettings,
    night: Boolean,
    languageController: AppLanguageController,
    onToggleTheme: () -> Unit,
    onSetTheme: (ThemeMode) -> Unit,
    onSetTextScale: (Int) -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { StudioTopBar(route = currentRoute, night = night, onToggleTheme = onToggleTheme) },
        bottomBar = { StudioBottomBar(currentRoute) { navController.openTab(it) } },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenProjectStudio = { navController.openTab(Routes.PROJECTS) },
                    onOpenEditStudio = { navController.openTab(Routes.EDIT_STUDIO) },
                )
            }
            composable(Routes.PROJECTS) { ProjectsScreen() }
            composable(Routes.EDIT_STUDIO) { EditStudioScreen() }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    settings = settings,
                    night = night,
                    languageController = languageController,
                    onSetTheme = onSetTheme,
                    onSetTextScale = onSetTextScale,
                )
            }
        }
    }
}

/** Switches tabs without piling screens on the back stack; each tab keeps its own state. */
private fun NavHostController.openTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Brand mark: blue rounded square with the waveform. */
@Composable
private fun BrandMark() {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(StudioTheme.colors.action),
        contentAlignment = Alignment.Center,
    ) {
        Icon(StudioIcons.Waveform, contentDescription = null, tint = StudioTheme.colors.onAction, modifier = Modifier.size(22.dp))
    }
}

/** Top bar on every screen: title and the global sun/moon theme toggle (blueprint Part 03). */
@Composable
private fun StudioTopBar(route: String, night: Boolean, onToggleTheme: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (route == Routes.HOME) {
                    BrandMark()
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    val title = Tabs.firstOrNull { it.route == route }?.label ?: R.string.app_name
                    Text(
                        stringResource(title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() },
                    )
                }
                IconButton(onClick = onToggleTheme) {
                    Icon(
                        if (night) StudioIcons.Sun else StudioIcons.Moon,
                        contentDescription = stringResource(if (night) R.string.cd_switch_to_day else R.string.cd_switch_to_night),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioBottomBar(currentRoute: String, onNavigate: (String) -> Unit) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
            Tabs.forEach { tab ->
                NavigationBarItem(
                    selected = currentRoute == tab.route,
                    onClick = { onNavigate(tab.route) },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(stringResource(tab.label), maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}
