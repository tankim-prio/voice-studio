package io.github.tankimprio.audioproduction.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.tankimprio.audioproduction.domain.audio.GapRules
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

/**
 * Recording defaults. Countdown: an optional 3-second count before recording starts (Part 28).
 * Default gap and silence trimming are used for new scenes; each scene can change its own.
 */
data class RecordingSettings(
    val countdown: Boolean = true,
    val defaultGapMs: Long = GapRules.DEFAULT_MS,
    val trimSilence: Boolean = false,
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

    /** Recording and timeline defaults (blueprint Part 16 "Additional settings"). */
    val recording: Flow<RecordingSettings> = safeData
        .map { prefs ->
            RecordingSettings(
                countdown = prefs[COUNTDOWN_KEY] ?: true,
                defaultGapMs = GapRules.clamp(prefs[GAP_KEY] ?: GapRules.DEFAULT_MS),
                trimSilence = prefs[TRIM_KEY] ?: false,
            )
        }
        .distinctUntilChanged()

    suspend fun setCountdown(on: Boolean) {
        dataStore.edit { it[COUNTDOWN_KEY] = on }
    }

    suspend fun setDefaultGap(ms: Long) {
        dataStore.edit { it[GAP_KEY] = GapRules.clamp(ms) }
    }

    suspend fun setTrimSilence(on: Boolean) {
        dataStore.edit { it[TRIM_KEY] = on }
    }

    suspend fun setTheme(theme: ThemeMode) {
        dataStore.edit { it[THEME_KEY] = theme.name }
    }

    suspend fun setTextScale(percent: Int) {
        dataStore.edit { it[TEXT_SCALE_KEY] = TextScale.coerce(percent) }
    }

    private companion object {
        val THEME_KEY = stringPreferencesKey("theme")
        val TEXT_SCALE_KEY = intPreferencesKey("text_scale_percent")
        val COUNTDOWN_KEY = booleanPreferencesKey("recording_countdown")
        val GAP_KEY = longPreferencesKey("default_gap_ms")
        val TRIM_KEY = booleanPreferencesKey("trim_silence_default")
    }
}
