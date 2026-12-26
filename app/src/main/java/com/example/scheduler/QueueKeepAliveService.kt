package com.example.scheduler

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Keeps the process and wall-clock pacing countdown alive while a user-initiated
 * WhatsApp queue is active, even if the user switches to WhatsApp or the screen
 * briefly turns off. Respects Android background launch restrictions by notifying
 * when the next recipient is ready instead of attempting unauthorized UI clicks.
 */
class QueueKeepAliveService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_OR_UPDATE, null -> {
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "WaveSend Queue Active"
                val text = intent?.getStringExtra(EXTRA_TEXT) ?: "Keeping your pacing timer active."
                val holdWakeLock = intent?.getBooleanExtra(EXTRA_HOLD_WAKE_LOCK, false) ?: false

                NotificationHelper.ensureChannel(this)
                val notification = buildNotification(title, text)

                val promoted = runCatching {
                    val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    } else {
                        0
                    }
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                    true
                }.getOrDefault(false)

                if (!promoted) {
                    releaseWakeLock()
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (holdWakeLock) {
                    acquireWakeLock()
                } else {
                    releaseWakeLock()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        val current = wakeLock
        if (current != null && current.isHeld) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wavesend:queue_pacing").apply {
            setReferenceCounted(false)
        }
        // Bounded to 20 minutes to prevent accidental battery drain if a cooldown hangs
        runCatching { lock.acquire(20 * 60 * 1000L) }
        wakeLock = lock
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        runCatching {
            if (lock.isHeld) lock.release()
        }
        wakeLock = null
    }

    private fun buildNotification(title: String, text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NotificationHelper.QUEUE_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openPending)
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 900_002
        const val ACTION_START_OR_UPDATE = "com.example.wavesend.ACTION_KEEP_ALIVE_UPDATE"
        const val ACTION_STOP = "com.example.wavesend.ACTION_KEEP_ALIVE_STOP"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_TEXT = "extra_text"
        private const val EXTRA_HOLD_WAKE_LOCK = "extra_hold_wake_lock"

        fun startOrUpdate(
            context: Context,
            title: String,
            text: String,
            holdWakeLock: Boolean
        ) {
            val intent = Intent(context, QueueKeepAliveService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_TEXT, text)
                putExtra(EXTRA_HOLD_WAKE_LOCK, holdWakeLock)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, QueueKeepAliveService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching {
                context.stopService(intent)
            }
        }
    }
}
