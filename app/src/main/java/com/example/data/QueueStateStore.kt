package com.example.data

import android.content.Context
import com.example.ui.state.QueuePhase
import com.example.ui.state.QueueSnapshot

/**
 * Persists the active queue session across process death caused by OEM battery savers
 * or long screen-off intervals so reopening WaveSend restores progress seamlessly.
 */
class QueueStateStore(context: Context) {
    private val prefs = context.getSharedPreferences("wavesend_queue_state", Context.MODE_PRIVATE)

    fun save(snapshot: QueueSnapshot, countdownTargetMillis: Long = 0L) {
        if (snapshot.phase == QueuePhase.IDLE || snapshot.phase == QueuePhase.COMPLETED) {
            clear()
            return
        }
        prefs.edit()
            .putString(KEY_PHASE, snapshot.phase.name)
            .putLong(KEY_ACTIVE_ID, snapshot.activeContactId ?: -1L)
            .putInt(KEY_REMAINING_SEC, snapshot.remainingSeconds)
            .putInt(KEY_TOTAL_DELAY_SEC, snapshot.totalDelaySeconds)
            .putLong(KEY_TARGET_MILLIS, countdownTargetMillis)
            .putString(KEY_ORDER_IDS, snapshot.queueOrderIds.joinToString(","))
            .putInt(KEY_PROCESSED, snapshot.processedCount)
            .putInt(KEY_SINCE_BREAK, snapshot.sessionDispatchedSinceBreak)
            .putBoolean(KEY_AWAITING_RETURN, snapshot.awaitingReturnFromWhatsApp)
            .putLong(KEY_LAST_LAUNCH_AT, snapshot.lastLaunchAt)
            .putLong(KEY_SESSION_STARTED, snapshot.sessionStartedAt)
            .putInt(KEY_SENT_COUNT, snapshot.sessionSentCount)
            .putInt(KEY_OPENED_COUNT, snapshot.sessionOpenedCount)
            .putInt(KEY_SKIPPED_COUNT, snapshot.sessionSkippedCount)
            .putInt(KEY_FAILED_COUNT, snapshot.sessionFailedCount)
            .putString(KEY_GROUP_NAME, snapshot.sessionGroupName)
            .putString(KEY_TEMPLATE_TITLE, snapshot.sessionTemplateTitle)
            .putLong(KEY_CAMPAIGN_ID, snapshot.activeCampaignId ?: -1L)
            .apply()
    }

    fun load(): RestoredQueueState? {
        val phaseName = prefs.getString(KEY_PHASE, null) ?: return null
        val phase = QueuePhase.entries.firstOrNull { it.name == phaseName } ?: return null
        if (phase == QueuePhase.IDLE || phase == QueuePhase.COMPLETED) return null

        val orderRaw = prefs.getString(KEY_ORDER_IDS, "").orEmpty()
        val orderIds = orderRaw.split(",").mapNotNull { it.trim().toLongOrNull() }
        val activeId = prefs.getLong(KEY_ACTIVE_ID, -1L).takeIf { it > 0L }
        val campaignId = prefs.getLong(KEY_CAMPAIGN_ID, -1L).takeIf { it > 0L }

        return RestoredQueueState(
            snapshot = QueueSnapshot(
                phase = phase,
                activeContactId = activeId,
                remainingSeconds = prefs.getInt(KEY_REMAINING_SEC, 0).coerceAtLeast(0),
                totalDelaySeconds = prefs.getInt(KEY_TOTAL_DELAY_SEC, 0).coerceAtLeast(0),
                queueOrderIds = orderIds,
                processedCount = prefs.getInt(KEY_PROCESSED, 0).coerceAtLeast(0),
                sessionDispatchedSinceBreak = prefs.getInt(KEY_SINCE_BREAK, 0).coerceAtLeast(0),
                awaitingReturnFromWhatsApp = prefs.getBoolean(KEY_AWAITING_RETURN, false),
                lastLaunchAt = prefs.getLong(KEY_LAST_LAUNCH_AT, 0L),
                sessionStartedAt = prefs.getLong(KEY_SESSION_STARTED, 0L),
                sessionSentCount = prefs.getInt(KEY_SENT_COUNT, 0).coerceAtLeast(0),
                sessionOpenedCount = prefs.getInt(KEY_OPENED_COUNT, 0).coerceAtLeast(0),
                sessionSkippedCount = prefs.getInt(KEY_SKIPPED_COUNT, 0).coerceAtLeast(0),
                sessionFailedCount = prefs.getInt(KEY_FAILED_COUNT, 0).coerceAtLeast(0),
                sessionGroupName = prefs.getString(KEY_GROUP_NAME, "").orEmpty(),
                sessionTemplateTitle = prefs.getString(KEY_TEMPLATE_TITLE, "").orEmpty(),
                activeCampaignId = campaignId
            ),
            countdownTargetMillis = prefs.getLong(KEY_TARGET_MILLIS, 0L)
        )
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    data class RestoredQueueState(
        val snapshot: QueueSnapshot,
        val countdownTargetMillis: Long
    )

    companion object {
        private const val KEY_PHASE = "phase"
        private const val KEY_ACTIVE_ID = "active_contact_id"
        private const val KEY_REMAINING_SEC = "remaining_seconds"
        private const val KEY_TOTAL_DELAY_SEC = "total_delay_seconds"
        private const val KEY_TARGET_MILLIS = "countdown_target_millis"
        private const val KEY_ORDER_IDS = "queue_order_ids"
        private const val KEY_PROCESSED = "processed_count"
        private const val KEY_SINCE_BREAK = "since_break"
        private const val KEY_AWAITING_RETURN = "awaiting_return"
        private const val KEY_LAST_LAUNCH_AT = "last_launch_at"
        private const val KEY_SESSION_STARTED = "session_started_at"
        private const val KEY_SENT_COUNT = "session_sent_count"
        private const val KEY_OPENED_COUNT = "session_opened_count"
        private const val KEY_SKIPPED_COUNT = "session_skipped_count"
        private const val KEY_FAILED_COUNT = "session_failed_count"
        private const val KEY_GROUP_NAME = "session_group_name"
        private const val KEY_TEMPLATE_TITLE = "session_template_title"
        private const val KEY_CAMPAIGN_ID = "active_campaign_id"
    }
}
