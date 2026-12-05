package io.github.bags156.studylens

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.bags156.studylens.ai.GemmaEngine

/**
 * Keeps the app's process (and so the loaded Gemma model) alive while you study and for [IDLE_MS] after
 * you leave. Without it, Android tends to reclaim a process holding a 4 GB model as soon as it goes to the
 * background, and coming back means loading Gemma all over again.
 *
 * It runs only while Gemma is loaded and "Keep Gemma loaded" is on. Its notification has a Stop button that
 * unloads Gemma.
 */
class KeepWarm : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val idleStop = Runnable { unloadAndStop() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            STOP -> {
                unloadAndStop()
                return START_NOT_STICKY
            }
            else -> {
                runCatching {
                    ServiceCompat.startForeground(
                        this,
                        ID,
                        notification(intent?.action == LEFT),
                        if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
                    )
                }.onFailure {
                    stopSelf()
                    return START_NOT_STICKY
                }
                handler.removeCallbacks(idleStop)
                if (intent?.action == LEFT) handler.postDelayed(idleStop, IDLE_MS)
            }
        }
        return START_NOT_STICKY
    }

    private fun unloadAndStop() {
        handler.removeCallbacks(idleStop)
        // If Gemma is in the middle of an answer, leave it loaded; the process just loses its priority.
        GemmaEngine.closeIfIdle()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(left: Boolean): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Gemma loaded", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while Study Lens keeps Gemma loaded so answers start right away."
                setShowBadge(false)
            },
        )
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, KeepWarm::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Gemma 4 is loaded")
            .setContentText(if (left) "Stays ready for ${IDLE_MS / 60_000} minutes so answers start right away." else "Ready to answer.")
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(idleStop)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val ID = 7
        private const val CHANNEL = "gemma"
        private const val STOP = "stop"
        private const val LEFT = "left"
        private const val SHOWN = "shown"
        const val IDLE_MS = 20 * 60_000L

        /** The app is on screen: hold the process while Gemma is loaded. */
        fun shown(context: Context) {
            if (!Prefs.keepWarm || !GemmaEngine.loaded) return
            runCatching { ContextCompat.startForegroundService(context, Intent(context, KeepWarm::class.java).setAction(SHOWN)) }
        }

        /** The app went to the background: keep holding for [IDLE_MS], then unload. */
        fun left(context: Context) {
            if (!Prefs.keepWarm || !GemmaEngine.loaded) return
            runCatching { context.startService(Intent(context, KeepWarm::class.java).setAction(LEFT)) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, KeepWarm::class.java)) }
        }
    }
}
