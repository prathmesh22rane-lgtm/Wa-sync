package com.example.ui.state

import com.example.data.AppPreferences
import com.example.data.CampaignStatus
import com.example.data.ContactEntity
import com.example.data.ContactGroupEntity
import com.example.data.ContactStatus
import com.example.data.DispatchLogEntity
import com.example.data.MessageTemplateEntity
import com.example.data.ScheduledCampaignEntity
import com.example.util.AntiSpamPolicy
import com.example.util.SafetyStatus

enum class AppTab(val label: String) {
    QUEUE("Queue"),
    CONTACTS("Contacts"),
    SCHEDULES("Schedules"),
    TEMPLATES("Templates"),
    HISTORY("History")
}

enum class QueuePhase {
    IDLE,
    READY_TO_SEND,
    COUNTDOWN,
    COOLDOWN,
    PAUSED,
    COMPLETED
}

data class QueueSnapshot(
    val phase: QueuePhase = QueuePhase.IDLE,
    val activeContactId: Long? = null,
    val remainingSeconds: Int = 0,
    val totalDelaySeconds: Int = 0,
    val queueOrderIds: List<Long> = emptyList(),
    val processedCount: Int = 0,
    val sessionDispatchedSinceBreak: Int = 0,
    val awaitingReturnFromWhatsApp: Boolean = false,
    val lastLaunchAt: Long = 0L,
    val sessionStartedAt: Long = 0L,
    val sessionSentCount: Int = 0,
    val sessionOpenedCount: Int = 0,
    val sessionSkippedCount: Int = 0,
    val sessionFailedCount: Int = 0,
    val sessionGroupName: String = "",
    val sessionTemplateTitle: String = "",
    val activeCampaignId: Long? = null
)

data class WaveSendUiState(
    val selectedTab: AppTab = AppTab.QUEUE,
    val contacts: List<ContactEntity> = emptyList(),
    val groups: List<ContactGroupEntity> = emptyList(),
    val templates: List<MessageTemplateEntity> = emptyList(),
    val scheduledCampaigns: List<ScheduledCampaignEntity> = emptyList(),
    val dispatchLogs: List<DispatchLogEntity> = emptyList(),
    val preferences: AppPreferences = AppPreferences(),
    val searchQuery: String = "",
    val contactStatusFilter: ContactStatus? = null,
    val queue: QueueSnapshot = QueueSnapshot(),
    val activeMessageOverride: String = ""
) {
    val selectedGroup: ContactGroupEntity?
        get() = groups.firstOrNull { it.id == preferences.selectedGroupId }

    val selectedTemplate: MessageTemplateEntity?
        get() = templates.firstOrNull { it.id == preferences.selectedTemplateId }

    val scopedContacts: List<ContactEntity>
        get() = if (preferences.selectedGroupId == null) {
            contacts
        } else {
            contacts.filter { it.groupId == preferences.selectedGroupId }
        }

    val effectiveMessageBody: String
        get() = activeMessageOverride.ifBlank { selectedTemplate?.content.orEmpty() }

    val activeContact: ContactEntity?
        get() = contacts.firstOrNull {
            it.id == queue.activeContactId && it.contactStatus != ContactStatus.OPTED_OUT
        } ?: scopedContacts.firstOrNull { it.contactStatus == ContactStatus.PENDING }

    val filteredContacts: List<ContactEntity>
        get() {
            val q = searchQuery.trim().lowercase()
            return scopedContacts.filter { contact ->
                val matchesStatus = contactStatusFilter == null || contact.contactStatus == contactStatusFilter
                val matchesQuery = q.isEmpty() ||
                    contact.name.lowercase().contains(q) ||
                    contact.phone.lowercase().contains(q) ||
                    contact.notes.lowercase().contains(q) ||
                    contact.extraFields.lowercase().contains(q)
                matchesStatus && matchesQuery
            }
        }

    val totalInScope: Int get() = scopedContacts.count { it.contactStatus != ContactStatus.OPTED_OUT }
    val pendingInScope: Int get() = scopedContacts.count { it.contactStatus == ContactStatus.PENDING }
    val openedInScope: Int get() = scopedContacts.count { it.contactStatus == ContactStatus.OPENED }
    val sentInScope: Int get() = scopedContacts.count { it.contactStatus == ContactStatus.SENT }
    val skippedInScope: Int get() = scopedContacts.count { it.contactStatus == ContactStatus.SKIPPED }
    val failedInScope: Int get() = scopedContacts.count { it.contactStatus == ContactStatus.FAILED }
    val optedOutInScope: Int get() = scopedContacts.count { it.contactStatus == ContactStatus.OPTED_OUT }

    val dueSchedulesCount: Int
        get() = scheduledCampaigns.count { it.campaignStatus == CampaignStatus.DUE }

    val safetyStatus: SafetyStatus
        get() = AntiSpamPolicy.evaluate(
            sentToday = preferences.todaySentCount,
            dailyLimit = preferences.dailySendLimit,
            safeHoursEnabled = preferences.safeHoursEnabled,
            safeHourStart = preferences.safeHourStart,
            safeHourEnd = preferences.safeHourEnd,
            batchSize = preferences.batchSizeBeforeCooldown,
            sessionDispatchedSinceBreak = queue.sessionDispatchedSinceBreak
        )

    fun groupNameFor(groupId: Long?): String? =
        if (groupId == null) null else groups.firstOrNull { it.id == groupId }?.name

    fun templateTitleFor(templateId: Long?): String? =
        if (templateId == null) null else templates.firstOrNull { it.id == templateId }?.title
}
