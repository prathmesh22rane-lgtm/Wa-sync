package com.example.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.RepeatType
import com.example.data.ScheduledCampaignEntity
import java.util.Calendar

object CampaignScheduler {
    const val ACTION_CAMPAIGN_ALARM = "com.example.wavesend.ACTION_CAMPAIGN_ALARM"
    const val EXTRA_CAMPAIGN_ID = "extra_campaign_id"

    fun computeNextTriggerMillis(
        scheduledAtMillis: Long,
        repeatType: RepeatType,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        if (repeatType == RepeatType.ONCE) {
            return scheduledAtMillis
        }
        val cal = Calendar.getInstance().apply { timeInMillis = scheduledAtMillis }
        val stepField = if (repeatType == RepeatType.DAILY) Calendar.DAY_OF_YEAR else Calendar.WEEK_OF_YEAR
        while (cal.timeInMillis <= nowMillis + 15_000L) {
            cal.add(stepField, 1)
        }
        return cal.timeInMillis
    }

    fun scheduleCampaign(context: Context, campaign: ScheduledCampaignEntity) {
        if (!campaign.isEnabled || campaign.id <= 0L) {
            cancelCampaign(context, campaign.id)
            return
        }
        val triggerAt = if (campaign.campaignRepeat == RepeatType.ONCE) {
            campaign.scheduledAtMillis
        } else {
            computeNextTriggerMillis(campaign.scheduledAtMillis, campaign.campaignRepeat)
        }
        if (triggerAt <= System.currentTimeMillis() - 60_000L && campaign.campaignRepeat == RepeatType.ONCE) {
            // Already past for a one-time alarm; do not re-arm old alarm.
            return
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildPendingIntent(context, campaign.id)

        runCatching {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else true

            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            }
        }.onFailure {
            runCatching {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
        }
    }

    fun cancelCampaign(context: Context, campaignId: Long) {
        if (campaignId <= 0L) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildPendingIntent(context, campaignId)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun buildPendingIntent(context: Context, campaignId: Long): PendingIntent {
        val intent = Intent(context, CampaignAlarmReceiver::class.java).apply {
            action = ACTION_CAMPAIGN_ALARM
            putExtra(EXTRA_CAMPAIGN_ID, campaignId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(
            context,
            campaignId.toInt(),
            intent,
            flags
        )
    }
}
