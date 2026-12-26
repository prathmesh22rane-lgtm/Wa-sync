package com.example.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.WaveSendDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = WaveSendDatabase.getInstance(context)
                val enabled = db.scheduledCampaignDao().getAllEnabled()
                enabled.forEach { campaign ->
                    CampaignScheduler.scheduleCampaign(context, campaign)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
