package io.github.tankimprio.audioproduction.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.VoiceStudioApplication

/**
 * Keeps a take recording while the app is in the background (screen off, another app opened). Android allows the
 * microphone in the background only inside a visible "microphone" foreground service, so the user always sees an
 * ongoing notification with Stop while VoiceNest records. It runs only during a take and never records by itself:
 * the take is still recorded by [RecordingSession]; this service only keeps it allowed and visible.
 */
class RecordingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = (application as VoiceStudioApplication).container.session
        if (intent?.action == ACTION_STOP) {
            session.stop()
            return START_NOT_STICKY
        }
        val started = runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0,
            )
        }.isSuccess
        if (!started) {
            // Not allowed now: the take falls back to the old rule and is saved when the app is left.
            active = false
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** The app was swiped away from recent apps: the take is stopped and saved. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        (application as VoiceStudioApplication).container.session.stop()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        active = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.recording_channel), NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                },
            )
        }
        val open = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        val openIntent = open?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.recording_notification_title))
            .setContentText(getString(R.string.recording_notification_body))
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.recording_notification_stop), stopIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "recording"
        private const val NOTIFICATION_ID = 41
        private const val ACTION_STOP = "io.github.tankimprio.audioproduction.STOP_RECORDING"

        /** True while the service keeps the take allowed in the background. */
        @Volatile
        var active: Boolean = false
            private set

        /** Called when a take starts (the app is in front). Returns false when Android does not allow it. */
        fun start(context: Context): Boolean = runCatching {
            ContextCompat.startForegroundService(context, Intent(context, RecordingService::class.java))
            active = true
        }.isSuccess

        fun stop(context: Context) {
            active = false
            context.stopService(Intent(context, RecordingService::class.java))
        }
    }
}
