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
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.AppLanguageController
import io.github.tankimprio.audioproduction.data.AppSettings
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.domain.settings.ThemeMode
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.screens.edit.EditStudioHome
import io.github.tankimprio.audioproduction.ui.screens.edit.EditorScreen
import io.github.tankimprio.audioproduction.ui.screens.HomeScreen
import io.github.tankimprio.audioproduction.ui.screens.SettingsScreen
import io.github.tankimprio.audioproduction.ui.screens.project.CharactersScreen
import io.github.tankimprio.audioproduction.ui.screens.project.ProjectDashboardScreen
import io.github.tankimprio.audioproduction.ui.screens.project.ProjectsScreen
import io.github.tankimprio.audioproduction.ui.screens.project.SceneScreen
import io.github.tankimprio.audioproduction.ui.screens.project.ScenesScreen
import io.github.tankimprio.audioproduction.ui.screens.project.VoiceProfileScreen
import io.github.tankimprio.audioproduction.ui.screens.record.RecordingStudioScreen
import io.github.tankimprio.audioproduction.ui.screens.record.RoomToneScreen
import io.github.tankimprio.audioproduction.ui.screens.timeline.ArrangementStepScreen
import io.github.tankimprio.audioproduction.ui.screens.timeline.ExportStepScreen
import io.github.tankimprio.audioproduction.ui.screens.timeline.NoiseStepScreen
import io.github.tankimprio.audioproduction.ui.screens.timeline.SceneResultScreen
import io.github.tankimprio.audioproduction.ui.screens.timeline.TimelineScreen
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val PROJECTS = "projects"
    const val EDIT_STUDIO = "edit_studio"
    const val SETTINGS = "settings"

    const val PROJECT_ID = "projectId"
    const val SCENE_ID = "sceneId"
    const val PROJECT = "project/{projectId}"
    const val CHARACTERS = "project/{projectId}/characters"
    const val SCENES = "project/{projectId}/scenes"
    const val SCENE = "scene/{sceneId}"
    const val DIALOGUE_ID = "dialogue"
    const val CHARACTER_ID = "characterId"
    const val SPEAKER = "speaker"
    const val RECORD = "scene/{sceneId}/record?dialogue={dialogue}&speaker={speaker}"
    const val TIMELINE = "scene/{sceneId}/timeline"
    const val RESULT = "scene/{sceneId}/result"
    const val STEP_NOISE = "scene/{sceneId}/noise"
    const val STEP_ARRANGEMENT = "scene/{sceneId}/arrangement"
    const val STEP_EXPORT = "scene/{sceneId}/export"
    const val NEXT = "next"
    const val ROOM_TONE = "scene/{sceneId}/room-tone?dialogue={dialogue}&speaker={speaker}&next={next}"

    /** Where the room-tone screen goes when it is done. */
    const val NEXT_RECORD = "record"
    const val NEXT_BACK = "back"
    const val VOICE = "project/{projectId}/voice/{characterId}"
    const val EDIT_ID = "editId"
    const val EDIT_TOOL = "tool"
    const val EDITOR = "edit/{editId}?tool={tool}"

    fun project(id: String) = "project/$id"
    fun characters(projectId: String) = "project/$projectId/characters"
    fun scenes(projectId: String) = "project/$projectId/scenes"
    fun scene(id: String) = "scene/$id"
    fun record(sceneId: String, dialogueId: String?, characterId: String?) = buildString {
        append("scene/$sceneId/record")
        val params = listOfNotNull(dialogueId?.let { "dialogue=$it" }, characterId?.let { "speaker=$it" })
        if (params.isNotEmpty()) append("?" + params.joinToString("&"))
    }
    fun timeline(sceneId: String) = "scene/$sceneId/timeline"
    fun result(sceneId: String) = "scene/$sceneId/result"
    fun noiseStep(sceneId: String) = "scene/$sceneId/noise"
    fun arrangementStep(sceneId: String) = "scene/$sceneId/arrangement"
    fun exportStep(sceneId: String) = "scene/$sceneId/export"
    fun roomTone(sceneId: String, next: String, dialogueId: String? = null, characterId: String? = null) = buildString {
        append("scene/$sceneId/room-tone?next=$next")
        dialogueId?.let { append("&dialogue=$it") }
        characterId?.let { append("&speaker=$it") }
    }
    fun voice(projectId: String, characterId: String) = "project/$projectId/voice/$characterId"
    fun editor(editId: String, tool: String?) = "edit/$editId" + (tool?.let { "?tool=$it" } ?: "")

    /** Screens inside Project Studio belong to the Projects tab. */
    fun tabOf(route: String): String = when {
        route.startsWith("project/") || route.startsWith("scene/") -> PROJECTS
        route.startsWith("edit/") -> EDIT_STUDIO
        else -> route
    }

    @StringRes
    fun titleOf(route: String): Int = when (route) {
        PROJECT -> R.string.title_project
        CHARACTERS -> R.string.characters_title
        SCENES -> R.string.scenes_title
        SCENE -> R.string.title_scene
        RECORD -> R.string.title_recording
        TIMELINE -> R.string.title_timeline
        RESULT -> R.string.title_scene_result
        STEP_NOISE -> R.string.step_noise
        STEP_ARRANGEMENT -> R.string.step_arrangement
        STEP_EXPORT -> R.string.step_export
        ROOM_TONE -> R.string.title_room_tone
        VOICE -> R.string.title_voice
        else -> Tabs.firstOrNull { it.route == route }?.label ?: R.string.app_name
    }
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
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()

    // Recording a scene starts with its room tone, once (the user may skip it).
    fun openRecorder(sceneId: String, dialogueId: String?, characterId: String?) {
        scope.launch {
            val route = if (container.roomTones.get(sceneId).needsCapture) {
                Routes.roomTone(sceneId, Routes.NEXT_RECORD, dialogueId, characterId)
            } else {
                Routes.record(sceneId, dialogueId, characterId)
            }
            navController.navigate(route)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            // The editor is one full screen with its own top bar and toolbar.
            if (currentRoute != Routes.EDITOR) StudioTopBar(
                route = currentRoute,
                night = night,
                onToggleTheme = onToggleTheme,
                onBack = { navController.navigateUp() },
            )
        },
        bottomBar = {
            if (currentRoute != Routes.EDITOR) StudioBottomBar(Routes.tabOf(currentRoute)) { tab ->
                // Tapping the tab you are in goes back to its first screen (e.g. the project list).
                val alreadyThere = Routes.tabOf(currentRoute) == tab && navController.popBackStack(tab, inclusive = false)
                if (!alreadyThere) navController.openTab(tab)
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenProjectStudio = { navController.openTab(Routes.PROJECTS) },
                    onOpenEditStudio = { navController.openTab(Routes.EDIT_STUDIO) },
                    onOpenProject = { id ->
                        // Open it inside the Projects tab so Back leads to the project list.
                        navController.openTab(Routes.PROJECTS)
                        navController.popBackStack(Routes.PROJECTS, inclusive = false)
                        navController.navigate(Routes.project(id))
                    },
                )
            }
            composable(Routes.PROJECTS) {
                ProjectsScreen(onOpenProject = { id -> navController.navigate(Routes.project(id)) })
            }
            composable(Routes.PROJECT, arguments = listOf(navArgument(Routes.PROJECT_ID) { type = NavType.StringType })) { entry ->
                val projectId = entry.requireArg(Routes.PROJECT_ID)
                ProjectDashboardScreen(
                    projectId = projectId,
                    onOpenCharacters = { navController.navigate(Routes.characters(projectId)) },
                    onOpenScenes = { navController.navigate(Routes.scenes(projectId)) },
                    onOpenProject = { id -> navController.navigate(Routes.project(id)) },
                    onGone = { navController.leave(entry) },
                )
            }
            composable(Routes.CHARACTERS, arguments = listOf(navArgument(Routes.PROJECT_ID) { type = NavType.StringType })) { entry ->
                val projectId = entry.requireArg(Routes.PROJECT_ID)
                CharactersScreen(
                    projectId = projectId,
                    onOpenVoice = { characterId -> navController.navigate(Routes.voice(projectId, characterId)) },
                )
            }
            composable(
                Routes.VOICE,
                arguments = listOf(
                    navArgument(Routes.PROJECT_ID) { type = NavType.StringType },
                    navArgument(Routes.CHARACTER_ID) { type = NavType.StringType },
                ),
            ) { entry ->
                VoiceProfileScreen(
                    projectId = entry.requireArg(Routes.PROJECT_ID),
                    characterId = entry.requireArg(Routes.CHARACTER_ID),
                    onGone = { navController.leave(entry) },
                )
            }
            composable(Routes.SCENES, arguments = listOf(navArgument(Routes.PROJECT_ID) { type = NavType.StringType })) { entry ->
                ScenesScreen(
                    projectId = entry.requireArg(Routes.PROJECT_ID),
                    onOpenScene = { id -> navController.navigate(Routes.scene(id)) },
                )
            }
            composable(Routes.SCENE, arguments = listOf(navArgument(Routes.SCENE_ID) { type = NavType.StringType })) { entry ->
                val sceneId = entry.requireArg(Routes.SCENE_ID)
                SceneScreen(
                    sceneId = sceneId,
                    onOpenCharacters = { projectId -> navController.navigate(Routes.characters(projectId)) },
                    onRecord = { dialogueId, characterId -> openRecorder(sceneId, dialogueId, characterId) },
                    onOpenTimeline = { navController.navigate(Routes.timeline(sceneId)) },
                    onOpenScene = { id ->
                        navController.navigate(Routes.scene(id)) { popUpTo(Routes.SCENE) { inclusive = true } }
                    },
                    onGone = { navController.leave(entry) },
                )
            }
            composable(
                Routes.RECORD,
                arguments = listOf(
                    navArgument(Routes.SCENE_ID) { type = NavType.StringType },
                    navArgument(Routes.DIALOGUE_ID) { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument(Routes.SPEAKER) { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) { entry ->
                val sceneId = entry.requireArg(Routes.SCENE_ID)
                RecordingStudioScreen(
                    sceneId = sceneId,
                    startDialogueId = entry.arguments?.getString(Routes.DIALOGUE_ID),
                    startCharacterId = entry.arguments?.getString(Routes.SPEAKER),
                    onRoomTone = { navController.navigate(Routes.roomTone(sceneId, Routes.NEXT_BACK)) },
                    onOpenTimeline = {
                        // Came from the timeline: go back to it. Otherwise the timeline replaces the recorder.
                        if (navController.previousBackStackEntry?.destination?.route == Routes.TIMELINE) {
                            navController.popBackStack()
                        } else {
                            navController.navigate(Routes.timeline(sceneId)) { popUpTo(Routes.RECORD) { inclusive = true } }
                        }
                    },
                    onGone = { navController.leave(entry) },
                )
            }
            composable(Routes.TIMELINE, arguments = listOf(navArgument(Routes.SCENE_ID) { type = NavType.StringType })) { entry ->
                val sceneId = entry.requireArg(Routes.SCENE_ID)
                TimelineScreen(
                    sceneId = sceneId,
                    onRecord = { dialogueId, characterId -> openRecorder(sceneId, dialogueId, characterId) },
                    onContinue = { navController.navigate(Routes.noiseStep(sceneId)) { launchSingleTop = true } },
                    onGone = { navController.leave(entry) },
                )
            }
            // Finishing a scene, one screen per step: timeline → noise → arrangement → export → result.
            composable(Routes.STEP_NOISE, arguments = listOf(navArgument(Routes.SCENE_ID) { type = NavType.StringType })) { entry ->
                val sceneId = entry.requireArg(Routes.SCENE_ID)
                NoiseStepScreen(
                    sceneId = sceneId,
                    onRoomTone = { navController.navigate(Routes.roomTone(sceneId, Routes.NEXT_BACK)) },
                    onContinue = { navController.navigate(Routes.arrangementStep(sceneId)) { launchSingleTop = true } },
                    onGone = { navController.leave(entry) },
                )
            }
            composable(Routes.STEP_ARRANGEMENT, arguments = listOf(navArgument(Routes.SCENE_ID) { type = NavType.StringType })) { entry ->
                val sceneId = entry.requireArg(Routes.SCENE_ID)
                ArrangementStepScreen(
                    sceneId = sceneId,
                    onContinue = { navController.navigate(Routes.exportStep(sceneId)) { launchSingleTop = true } },
                    onGone = { navController.leave(entry) },
                )
            }
            composable(Routes.STEP_EXPORT, arguments = listOf(navArgument(Routes.SCENE_ID) { type = NavType.StringType })) { entry ->
                val sceneId = entry.requireArg(Routes.SCENE_ID)
                ExportStepScreen(
                    sceneId = sceneId,
                    onResult = { navController.navigate(Routes.result(sceneId)) { launchSingleTop = true } },
                    onGone = { navController.leave(entry) },
                )
            }
            composable(Routes.RESULT, arguments = listOf(navArgument(Routes.SCENE_ID) { type = NavType.StringType })) { entry ->
                val sceneId = entry.requireArg(Routes.SCENE_ID)
                SceneResultScreen(
                    sceneId = sceneId,
                    onBackToTimeline = { navController.popBackStack() },
                    onDone = { navController.finishAtScene(sceneId) },
                    onGone = { navController.leave(entry) },
                )
            }
            composable(
                Routes.ROOM_TONE,
                arguments = listOf(
                    navArgument(Routes.SCENE_ID) { type = NavType.StringType },
                    navArgument(Routes.DIALOGUE_ID) { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument(Routes.SPEAKER) { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument(Routes.NEXT) { type = NavType.StringType; defaultValue = Routes.NEXT_BACK },
                ),
            ) { entry ->
                val sceneId = entry.requireArg(Routes.SCENE_ID)
                RoomToneScreen(
                    sceneId = sceneId,
                    onContinue = {
                        if (entry.arguments?.getString(Routes.NEXT) == Routes.NEXT_RECORD) {
                            val record = Routes.record(sceneId, entry.arguments?.getString(Routes.DIALOGUE_ID), entry.arguments?.getString(Routes.SPEAKER))
                            navController.navigate(record) { popUpTo(Routes.ROOM_TONE) { inclusive = true } }
                        } else {
                            navController.leave(entry)
                        }
                    },
                    onGone = { navController.leave(entry) },
                )
            }
            composable(Routes.EDIT_STUDIO) {
                EditStudioHome(onOpen = { id, tool -> navController.navigate(Routes.editor(id, tool)) })
            }
            composable(
                Routes.EDITOR,
                arguments = listOf(
                    navArgument(Routes.EDIT_ID) { type = NavType.StringType },
                    navArgument(Routes.EDIT_TOOL) { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) { entry ->
                EditorScreen(
                    editId = entry.requireArg(Routes.EDIT_ID),
                    startTool = entry.arguments?.getString(Routes.EDIT_TOOL),
                    night = night,
                    onToggleTheme = onToggleTheme,
                    onBack = { navController.leave(entry) },
                )
            }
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

private fun NavBackStackEntry.requireArg(name: String): String =
    requireNotNull(arguments?.getString(name)) { "Missing navigation argument $name" }

/**
 * Done on the finished scene: back to that scene's screen, closing the finishing steps. When the scene's
 * screen is not on the back stack, it replaces the steps.
 */
private fun NavHostController.finishAtScene(sceneId: String) {
    if (popBackStack(Routes.SCENE, inclusive = false)) return
    navigate(Routes.scene(sceneId)) {
        popUpTo(Routes.TIMELINE) { inclusive = true }
        launchSingleTop = true
    }
}

/** Leaves a screen whose item was deleted, but only if that screen is still the one on top. */
private fun NavHostController.leave(entry: NavBackStackEntry) {
    if (currentBackStackEntry?.id == entry.id) popBackStack()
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
private fun StudioTopBar(route: String, night: Boolean, onToggleTheme: () -> Unit, onBack: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(start = if (Tabs.any { it.route == route }) 16.dp else 4.dp, end = 8.dp),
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
                    if (Tabs.none { it.route == route }) {
                        IconButton(onClick = onBack) {
                            Icon(
                                StudioIcons.Back,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                    Text(
                        stringResource(Routes.titleOf(route)),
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
private fun StudioBottomBar(currentTab: String, onNavigate: (String) -> Unit) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
            Tabs.forEach { tab ->
                NavigationBarItem(
                    selected = currentTab == tab.route,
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
