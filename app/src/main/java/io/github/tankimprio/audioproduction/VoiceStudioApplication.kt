package io.github.tankimprio.audioproduction

import android.app.Application
import io.github.tankimprio.audioproduction.data.AppContainer
import io.github.tankimprio.audioproduction.data.BackupManager

/** Application entry point. Owns the manual dependency container. Start-up work (take recovery, cleanup) runs in the background. */
class VoiceStudioApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // A restored backup is swapped in first, before anything opens the database.
        BackupManager.applyPendingRestore(this)
        container = AppContainer(this)
        container.startHousekeeping()
    }
}
