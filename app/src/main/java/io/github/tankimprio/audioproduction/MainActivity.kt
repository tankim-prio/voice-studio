package io.github.tankimprio.audioproduction

import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import io.github.tankimprio.audioproduction.ui.components.SplashIntro
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.data.AppSettings
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.domain.settings.TextScale
import io.github.tankimprio.audioproduction.ui.VoiceStudioApp
import io.github.tankimprio.audioproduction.ui.theme.VoiceStudioTheme
import io.github.tankimprio.audioproduction.ui.theme.isNight
import kotlinx.coroutines.launch

/**
 * Single activity. AppCompatActivity is used so the in-app language switch
 * (AndroidX per-app locales) works on Android 8 and newer.
 */
class MainActivity : AppCompatActivity() {

    @Volatile
    private var settingsLoaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Keep the splash only until saved settings are read (no artificial delay, no theme flicker).
        splash.setKeepOnScreenCondition { !settingsLoaded }

        val container = (application as VoiceStudioApplication).container

        setContent {
            val settings: AppSettings? by container.userPreferences.settings
                .collectAsStateWithLifecycle(initialValue = null)
            val current = settings ?: return@setContent
            settingsLoaded = true

            val night = current.theme.isNight()
            val scope = rememberCoroutineScope()

            DisposableEffect(night) {
                val transparent = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(transparent, transparent) { night },
                    navigationBarStyle = SystemBarStyle.auto(transparent, transparent) { night },
                )
                onDispose {}
            }

            // App text size multiplies the phone's own font size, so both settings are respected.
            val baseDensity = LocalDensity.current
            val density = Density(baseDensity.density, baseDensity.fontScale * TextScale.factor(current.textScalePercent))

            CompositionLocalProvider(LocalDensity provides density, LocalAppContainer provides container) {
                VoiceStudioTheme(night = night) {
                    // The 2 s logo animation, once per app start (kept across rotation and language change).
                    var intro by rememberSaveable { mutableStateOf(true) }
                    Box {
                        VoiceStudioApp(
                            settings = current,
                            night = night,
                            languageController = container.languageController,
                            onToggleTheme = {
                                scope.launch { container.userPreferences.setTheme(current.theme.toggled(night)) }
                            },
                            onSetTheme = { theme -> scope.launch { container.userPreferences.setTheme(theme) } },
                            onSetTextScale = { percent -> scope.launch { container.userPreferences.setTextScale(percent) } },
                        )
                        if (intro) SplashIntro { intro = false }
                    }
                }
            }
        }
    }
}
