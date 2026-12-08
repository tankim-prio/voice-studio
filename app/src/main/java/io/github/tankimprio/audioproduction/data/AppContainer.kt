package io.github.tankimprio.audioproduction.data

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.preferences.preferencesDataStore
import io.github.tankimprio.audioproduction.data.db.StudioDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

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

    val projects: ProjectRepository by lazy { ProjectRepository(database) }
}

/** Gives screens access to the container without passing it through every function. */
val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
