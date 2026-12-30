package io.github.tankimprio.audioproduction.data

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.preferences.preferencesDataStore
import io.github.tankimprio.audioproduction.data.db.StudioDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import io.github.tankimprio.audioproduction.audio.AudioImporter
import io.github.tankimprio.audioproduction.audio.AudioPlayer
import io.github.tankimprio.audioproduction.audio.EditAudio
import io.github.tankimprio.audioproduction.audio.EditExporter
import io.github.tankimprio.audioproduction.audio.EditImporter
import io.github.tankimprio.audioproduction.audio.Exporter
import io.github.tankimprio.audioproduction.audio.RecorderEngine
import io.github.tankimprio.audioproduction.audio.RecordingService
import io.github.tankimprio.audioproduction.audio.RecordingSession
import io.github.tankimprio.audioproduction.audio.SceneCleaner
import io.github.tankimprio.audioproduction.audio.TakeLevels

private val Context.userPreferencesDataStore by preferencesDataStore(name = "user_preferences")

/** Creates and holds the app's shared objects (manual dependency injection). Everything is lazy. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /**
     * Lives as long as the app. Saves and deletes run here so leaving a screen never cancels a
     * half-finished write. It runs on the main thread so results can update the UI and navigate;
     * Room's suspend functions move the database work off the main thread by themselves.
     */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val userPreferences: UserPreferencesRepository by lazy {
        UserPreferencesRepository(appContext.userPreferencesDataStore)
    }

    val languageController: AppLanguageController by lazy { AppLanguageController() }

    val database: StudioDatabase by lazy { StudioDatabase.create(appContext) }

    val files: StudioFiles by lazy { StudioFiles(appContext) }

    val projects: ProjectRepository by lazy { ProjectRepository(database, files) }

    val roomTones: RoomToneRepository by lazy { RoomToneRepository(database, files) }

    val takes: TakeRepository by lazy { TakeRepository(database, files, projects, roomTones) }

    /** Removes room noise from a scene's takes with its room tone (cached cleaned copies). */
    val cleaner: SceneCleaner by lazy { SceneCleaner(files) }

    /** One recorder and one player for the whole app: only one recording or playback at a time. */
    val recorder: RecorderEngine by lazy { RecorderEngine(appContext, files) }
    val player: AudioPlayer by lazy { AudioPlayer(appContext) }
    val importer: AudioImporter by lazy { AudioImporter(appContext) }
    val images: ImageStore by lazy { ImageStore(appContext, files) }

    /** The take being recorded or imported; outlives screens so a take is always saved. */
    val session: RecordingSession by lazy { RecordingSession(appScope, recorder, importer, takes) }

    /** WAV export to files the user picks; one export at a time. */
    val exporter: Exporter by lazy { Exporter(appContext, appScope, projects, takes, cleaner) }

    /** Edit Studio: saved edits, imports, rendered clips and exports. */
    val edits: EditStore by lazy { EditStore(appContext) }
    val editImporter: EditImporter by lazy { EditImporter(appContext) }
    val editAudio: EditAudio by lazy { EditAudio(edits) }
    val editExporter: EditExporter by lazy { EditExporter(appContext, appScope, edits, editAudio) }

    /** Backup of all projects and edits to one file, and restore from it. */
    val backup: BackupManager by lazy { BackupManager(appContext, appScope) { database } }

    /** The notification permission (for the recording notification) is asked at most once per app run. */
    var notificationsAsked = false

    /** How many interrupted takes were recovered at start-up (shown once on Home). */
    val recoveredTakes = MutableStateFlow(0)

    /**
     * Recovers takes interrupted by a crash and removes leftover files, and keeps the recorder and playback
     * in step with the recording settings. Runs once, in the background.
     */
    fun startHousekeeping() {
        appScope.launch(Dispatchers.IO) {
            val count = runCatching { takes.recoverAndClean() }.getOrDefault(0)
            if (count > 0) recoveredTakes.value = count
        }
        // A take keeps recording in the background inside a visible foreground service (owner's request).
        // If Android does not allow it, the take is saved when the app is left, as before.
        appScope.launch {
            session.state.map { it.phase == RecordingSession.Phase.RECORDING }.distinctUntilChanged().collect { recording ->
                if (recording) {
                    if (!RecordingService.start(appContext)) session.stopForBackground()
                } else if (RecordingService.active) {
                    RecordingService.stop(appContext)
                }
            }
        }
        // The microphone mode and automatic volume follow the settings for as long as the app runs.
        appScope.launch {
            userPreferences.recording.collect { settings ->
                recorder.micMode = settings.micMode
                TakeLevels.enabled = settings.autoLevel
            }
        }
    }
}

/** Gives screens access to the container without passing it through every function. */
val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
