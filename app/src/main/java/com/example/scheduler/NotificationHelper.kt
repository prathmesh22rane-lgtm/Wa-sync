package com.example.scheduler

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object NotificationHelper {
    const val CHANNEL_ID = "wavesend_scheduled_campaigns"
    const val QUEUE_CHANNEL_ID = "wavesend_queue_active"
    private const val CHANNEL_NAME = "Scheduled Campaigns"
    private const val CHANNEL_DESC = "Alerts when a scheduled WhatsApp queue is ready to dispatch safely on your phone."
    private const val QUEUE_CHANNEL_NAME = "Active Queue Timer"
    private const val QUEUE_CHANNEL_DESC = "Silent status showing live pacing countdown while a queue runs."

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = CHANNEL_DESC
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }
            if (manager.getNotificationChannel(QUEUE_CHANNEL_ID) == null) {
                val queueChannel = NotificationChannel(
                    QUEUE_CHANNEL_ID,
                    QUEUE_CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = QUEUE_CHANNEL_DESC
                    setShowBadge(false)
                    enableVibration(false)
                }
                manager.createNotificationChannel(queueChannel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun showCampaignDueNotification(
        context: Context,
        campaignId: Long,
        title: String,
        body: String
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(CampaignScheduler.EXTRA_CAMPAIGN_ID, campaignId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            (100_000 + campaignId).toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(
                android.R.drawable.ic_menu_send,
                "Open & Send",
                pendingIntent
            )
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(campaignId.toInt(), notification)
        }
    }

    private const val NEXT_RECIPIENT_NOTIFICATION_ID = 900_001

    fun showNextRecipientNotification(
        context: Context,
        contactName: String,
        remainingCount: Int
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NEXT_RECIPIENT_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = "$contactName is ready to send ($remainingCount left in queue). Tap to open WhatsApp."
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Next WhatsApp Ready")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_menu_send, "Open Next", pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NEXT_RECIPIENT_NOTIFICATION_ID, notification)
        }
    }

    fun cancelNextRecipientNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NEXT_RECIPIENT_NOTIFICATION_ID)
        }
    }
}
