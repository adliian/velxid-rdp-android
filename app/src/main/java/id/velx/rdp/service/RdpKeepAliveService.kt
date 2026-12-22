package id.velx.rdp.service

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
import id.velx.rdp.R
import id.velx.rdp.RdpSessionActivity

/**
 * Lightweight Foreground Service keeping the RDP TCP/UDP socket alive when the user
 * switches to other apps, with an automatic 2-hour background idle disconnect safeguard.
 */
class RdpKeepAliveService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val backgroundTimeoutRunnable = Runnable {
        RdpSessionManager.disconnectAndClear(applicationContext)
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_ENTER_BACKGROUND -> {
                handler.removeCallbacks(backgroundTimeoutRunnable)
                handler.postDelayed(backgroundTimeoutRunnable, BACKGROUND_TIMEOUT_MS)
                return START_STICKY
            }

            ACTION_ENTER_FOREGROUND -> {
                handler.removeCallbacks(backgroundTimeoutRunnable)
                return START_STICKY
            }

            ACTION_STOP -> {
                handler.removeCallbacks(backgroundTimeoutRunnable)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                handler.removeCallbacks(backgroundTimeoutRunnable)
                val endpoint = intent?.getStringExtra(EXTRA_ENDPOINT) ?: RdpSessionManager.endpointLabel()
                startForegroundSafely(buildNotification(endpoint))
                return START_STICKY
            }
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15 foreground service time-limit safeguard
        RdpSessionManager.disconnectAndClear(applicationContext)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(backgroundTimeoutRunnable)
        super.onDestroy()
    }

    private fun startForegroundSafely(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Throwable) {
            // Do not crash if OEM background restrictions block foreground promotion
        }
    }

    private fun buildNotification(endpoint: String): Notification {
        ensureNotificationChannel()

        val resumeIntent = Intent(this, RdpSessionActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            resumeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("VELXID RDP")
            .setContentText(if (endpoint.isNotBlank()) "Sesi aktif • $endpoint" else "Sesi RDP aktif")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "VELXID RDP Session",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Menjaga koneksi RDP tetap aktif saat berpindah aplikasi"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "velxid_rdp_session_channel"
        private const val NOTIFICATION_ID = 4401
        private const val BACKGROUND_TIMEOUT_MS = 2L * 60L * 60L * 1000L // 2 hours

        private const val ACTION_START = "id.velx.rdp.action.START_KEEPALIVE"
        private const val ACTION_STOP = "id.velx.rdp.action.STOP_KEEPALIVE"
        private const val ACTION_ENTER_BACKGROUND = "id.velx.rdp.action.ENTER_BACKGROUND"
        private const val ACTION_ENTER_FOREGROUND = "id.velx.rdp.action.ENTER_FOREGROUND"
        private const val EXTRA_ENDPOINT = "extra_endpoint"

        fun start(context: Context, endpoint: String) {
            val intent = Intent(context, RdpKeepAliveService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ENDPOINT, endpoint)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) {
            }
        }

        fun notifyBackground(context: Context) {
            if (!RdpSessionManager.isSessionAlive()) return
            val intent = Intent(context, RdpKeepAliveService::class.java).apply {
                action = ACTION_ENTER_BACKGROUND
            }
            runCatching { context.startService(intent) }
        }

        fun notifyForeground(context: Context) {
            if (!RdpSessionManager.isSessionAlive()) return
            val intent = Intent(context, RdpKeepAliveService::class.java).apply {
                action = ACTION_ENTER_FOREGROUND
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, RdpKeepAliveService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
