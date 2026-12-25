package dev.pyforge.ide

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

/**
 * Optional Foreground Service keeping Python local servers (Flask/FastAPI/HTTP)
 * and long-running scripts alive with a persistent Stop action notification.
 */
class PyForgeForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as PyForgeApp
        when (intent?.action) {
            ACTION_STOP -> {
                app.pythonEngine.interrupt()
                app.terminalSession.sendInterrupt()
                app.setForegroundServiceFlag(false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                ensureChannel()
                val label = intent.getStringExtra(EXTRA_LABEL) ?: "Python 3.13 runtime active"
                val notification = buildNotification(label)
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                app.setForegroundServiceFlag(true)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        (application as? PyForgeApp)?.setForegroundServiceFlag(false)
        super.onDestroy()
    }

    private fun buildNotification(label: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, PyForgeForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("PyForge Background Runtime")
            .setContentText(label)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "PyForge Runtime Service",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "pyforge_fg_service"
        private const val NOTIFICATION_ID = 4101
        const val ACTION_START = "dev.pyforge.ide.action.START_FG"
        const val ACTION_STOP = "dev.pyforge.ide.action.STOP_FG"
        const val EXTRA_LABEL = "extra_label"

        fun start(context: Context, label: String = "Background execution enabled") {
            val intent = Intent(context, PyForgeForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LABEL, label)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, PyForgeForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
