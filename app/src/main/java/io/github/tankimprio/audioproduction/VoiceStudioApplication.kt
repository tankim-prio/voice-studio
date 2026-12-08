package io.github.tankimprio.audioproduction

import android.app.Application
import io.github.tankimprio.audioproduction.data.AppContainer

/** Application entry point. Owns the manual dependency container. Nothing heavy runs at start-up. */
class VoiceStudioApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
