package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.scheduler.CampaignScheduler
import com.example.scheduler.NotificationHelper
import com.example.ui.WaveSendApp
import com.example.ui.theme.WaveSendTheme

class MainActivity : ComponentActivity() {
    private var pendingCampaignId by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationHelper.ensureChannel(this)
        handleIntent(intent)
        setContent {
            WaveSendTheme {
                WaveSendApp(
                    pendingCampaignId = pendingCampaignId,
                    onConsumePendingCampaign = { pendingCampaignId = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val campaignId = intent?.getLongExtra(CampaignScheduler.EXTRA_CAMPAIGN_ID, -1L) ?: -1L
        if (campaignId > 0L) {
            pendingCampaignId = campaignId
            intent?.removeExtra(CampaignScheduler.EXTRA_CAMPAIGN_ID)
        }
    }
}
