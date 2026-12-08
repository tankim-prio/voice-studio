package io.github.tankimprio.audioproduction.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.tankimprio.audioproduction.domain.settings.TextScale
import io.github.tankimprio.audioproduction.domain.settings.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Everything the UI shell needs at start-up. The language is stored by AppCompat itself. */
data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val textScalePercent: Int = TextScale.DEFAULT_PERCENT,
)

/** Small user preferences stored on the phone with DataStore (never uploaded anywhere). */
class UserPreferencesRepository(private val dataStore: DataStore<Preferences>) {

    private val safeData: Flow<Preferences> = dataStore.data.catch { error ->
        // An unreadable file must not crash the app: fall back to defaults.
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val settings: Flow<AppSettings> = safeData
        .map { prefs ->
            AppSettings(
                theme = ThemeMode.fromStored(prefs[THEME_KEY]),
                textScalePercent = TextScale.fromStored(prefs[TEXT_SCALE_KEY]),
            )
        }
        .distinctUntilChanged()

    suspend fun setTheme(theme: ThemeMode) {
        dataStore.edit { it[THEME_KEY] = theme.name }
    }

    suspend fun setTextScale(percent: Int) {
        dataStore.edit { it[TEXT_SCALE_KEY] = TextScale.coerce(percent) }
    }

    private companion object {
        val THEME_KEY = stringPreferencesKey("theme")
        val TEXT_SCALE_KEY = intPreferencesKey("text_scale_percent")
    }
}
