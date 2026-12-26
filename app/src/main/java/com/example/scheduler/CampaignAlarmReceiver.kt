package com.example.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.CampaignStatus
import com.example.data.RepeatType
import com.example.data.WaveSendDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CampaignAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val campaignId = intent.getLongExtra(CampaignScheduler.EXTRA_CAMPAIGN_ID, -1L)
        if (campaignId <= 0L) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = WaveSendDatabase.getInstance(context)
                val dao = db.scheduledCampaignDao()
                val campaign = dao.getById(campaignId) ?: return@launch
                if (!campaign.isEnabled) return@launch

                val now = System.currentTimeMillis()
                NotificationHelper.showCampaignDueNotification(
                    context = context,
                    campaignId = campaign.id,
                    title = "Ready to send: ${campaign.title}",
                    body = "Tap 'Open & Send' to start your spam-safe WhatsApp queue on this phone."
                )

                if (campaign.campaignRepeat == RepeatType.ONCE) {
                    dao.update(
                        campaign.copy(
                            status = CampaignStatus.DUE.name,
                            isEnabled = false,
                            lastTriggeredAt = now
                        )
                    )
                } else {
                    val nextTrigger = CampaignScheduler.computeNextTriggerMillis(
                        scheduledAtMillis = campaign.scheduledAtMillis,
                        repeatType = campaign.campaignRepeat,
                        nowMillis = now
                    )
                    val updated = campaign.copy(
                        status = CampaignStatus.DUE.name,
                        scheduledAtMillis = nextTrigger,
                        lastTriggeredAt = now
                    )
                    dao.update(updated)
                    CampaignScheduler.scheduleCampaign(context, updated)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
