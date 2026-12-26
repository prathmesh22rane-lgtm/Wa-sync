package com.example.ui.state

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferences
import com.example.data.CampaignStatus
import com.example.data.ContactEntity
import com.example.data.ContactGroupEntity
import com.example.data.ContactStatus
import com.example.data.DispatchLogEntity
import com.example.data.MessageTemplateEntity
import com.example.data.PreferencesStore
import com.example.data.QueueStateStore
import com.example.data.RepeatType
import com.example.data.ScheduledCampaignEntity
import com.example.data.TargetApp
import com.example.data.WaveSendDatabase
import com.example.data.WaveSendRepository
import com.example.scheduler.CampaignScheduler
import com.example.scheduler.NotificationHelper
import com.example.scheduler.QueueKeepAliveService
import com.example.util.AntiSpamPolicy
import com.example.util.CsvContactParser
import com.example.util.LaunchOutcome
import com.example.util.WhatsAppLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

class WaveSendViewModel(application: Application) : AndroidViewModel(application) {
    private val db = WaveSendDatabase.getInstance(application)
    private val repository = WaveSendRepository(
        groupDao = db.groupDao(),
        contactDao = db.contactDao(),
        templateDao = db.templateDao(),
        dispatchLogDao = db.dispatchLogDao(),
        scheduledCampaignDao = db.scheduledCampaignDao()
    )
    private val preferencesStore = PreferencesStore(application)
    private val queueStateStore = QueueStateStore(application)

    private val selectedTab = MutableStateFlow(AppTab.QUEUE)
    private val searchQuery = MutableStateFlow("")
    private val statusFilter = MutableStateFlow<ContactStatus?>(null)
    private val queueSnapshot = MutableStateFlow(QueueSnapshot())
    private val activeMessageOverride = MutableStateFlow("")

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 12)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _autoOpenTrigger = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    val autoOpenTrigger: SharedFlow<Long> = _autoOpenTrigger.asSharedFlow()

    private var countdownJob: Job? = null
    private var countdownTargetMillis: Long = 0L
    private var isAppInForeground = true
    private var pendingAutoOpenId: Long? = null

    init {
        restoreSavedQueueIfAny()
    }

    private fun restoreSavedQueueIfAny() {
        val restored = queueStateStore.load() ?: return
        val snap = restored.snapshot
        val now = System.currentTimeMillis()
        when (snap.phase) {
            QueuePhase.COUNTDOWN, QueuePhase.COOLDOWN -> {
                val remaining = AntiSpamPolicy.computeRemainingSeconds(restored.countdownTargetMillis, now)
                if (remaining > 0) {
                    queueSnapshot.value = snap.copy(remainingSeconds = remaining)
                    runCountdownLoop(
                        startSeconds = remaining,
                        totalSeconds = snap.totalDelaySeconds.coerceAtLeast(remaining),
                        phase = snap.phase,
                        existingTargetMillis = restored.countdownTargetMillis
                    )
                } else {
                    queueSnapshot.value = snap.copy(
                        phase = QueuePhase.READY_TO_SEND,
                        remainingSeconds = 0,
                        totalDelaySeconds = 0,
                        awaitingReturnFromWhatsApp = false
                    )
                    queueStateStore.save(queueSnapshot.value, 0L)
                }
            }
            QueuePhase.READY_TO_SEND, QueuePhase.PAUSED -> {
                queueSnapshot.value = snap
            }
            else -> Unit
        }
    }

    private fun persistQueueSnapshot(targetMillis: Long = countdownTargetMillis) {
        queueStateStore.save(queueSnapshot.value, targetMillis)
    }

    private fun updateKeepAliveNotification(title: String, text: String, holdWakeLock: Boolean) {
        QueueKeepAliveService.startOrUpdate(
            context = getApplication(),
            title = title,
            text = text,
            holdWakeLock = holdWakeLock
        )
    }

    private fun stopKeepAliveNotification() {
        QueueKeepAliveService.stop(getApplication())
    }

    fun setForeground(inForeground: Boolean) {
        isAppInForeground = inForeground
        if (inForeground) {
            val pending = pendingAutoOpenId
            if (pending != null) {
                pendingAutoOpenId = null
                NotificationHelper.cancelNextRecipientNotification(getApplication())
                _autoOpenTrigger.tryEmit(pending)
            }
        }
    }

    private val dataFlow = combine(
        repository.contacts,
        repository.groups,
        repository.templates,
        repository.scheduledCampaigns,
        repository.dispatchLogs
    ) { contacts, groups, templates, campaigns, logs ->
        DataBundle(contacts, groups, templates, campaigns, logs)
    }

    private val controlFlow = combine(
        selectedTab,
        searchQuery,
        statusFilter,
        queueSnapshot,
        activeMessageOverride
    ) { tab, query, filter, queue, override ->
        ControlBundle(tab, query, filter, queue, override)
    }

    val uiState: StateFlow<WaveSendUiState> = combine(
        dataFlow,
        controlFlow,
        preferencesStore.preferences
    ) { data, ctrl, prefs ->
        WaveSendUiState(
            selectedTab = ctrl.tab,
            contacts = data.contacts,
            groups = data.groups,
            templates = data.templates,
            scheduledCampaigns = data.campaigns,
            dispatchLogs = data.logs,
            preferences = prefs,
            searchQuery = ctrl.query,
            contactStatusFilter = ctrl.filter,
            queue = ctrl.queue,
            activeMessageOverride = ctrl.override
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = WaveSendUiState()
    )

    fun selectTab(tab: AppTab) {
        selectedTab.value = tab
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setStatusFilter(status: ContactStatus?) {
        statusFilter.value = status
    }

    fun selectGroupFilter(groupId: Long?) {
        preferencesStore.update { it.copy(selectedGroupId = groupId) }
        if (queueSnapshot.value.phase == QueuePhase.COMPLETED) {
            queueSnapshot.value = QueueSnapshot()
        }
    }

    fun selectTemplate(template: MessageTemplateEntity) {
        preferencesStore.update { it.copy(selectedTemplateId = template.id) }
        activeMessageOverride.value = ""
    }

    fun useTemplateInQueue(template: MessageTemplateEntity) {
        selectTemplate(template)
        selectedTab.value = AppTab.QUEUE
        emitMessage("Template \"${template.title}\" selected for queue.")
    }

    fun updateQuickMessage(text: String) {
        activeMessageOverride.value = text
    }

    fun toggleNativeScheduleMode(enabled: Boolean) {
        preferencesStore.update { it.copy(nativeScheduleModeEnabled = enabled) }
        val prefs = preferencesStore.preferences.value
        val targetTime = AntiSpamPolicy.formatTime(prefs.nativeScheduleHour, prefs.nativeScheduleMinute)
        emitMessage(
            if (enabled) "Night Schedule ON: Long-press Send → $targetTime in WhatsApp."
            else "Instant Send mode ON."
        )
    }

    fun updatePreferences(
        defaultCountryCode: String = preferencesStore.preferences.value.defaultCountryCode,
        minDelaySeconds: Int = preferencesStore.preferences.value.minDelaySeconds,
        maxDelaySeconds: Int = preferencesStore.preferences.value.maxDelaySeconds,
        targetApp: TargetApp = preferencesStore.preferences.value.targetApp,
        autoAdvanceEnabled: Boolean = preferencesStore.preferences.value.autoAdvanceEnabled,
        autoMarkSentOnReturn: Boolean = preferencesStore.preferences.value.autoMarkSentOnReturn,
        dailySendLimit: Int = preferencesStore.preferences.value.dailySendLimit,
        batchSizeBeforeCooldown: Int = preferencesStore.preferences.value.batchSizeBeforeCooldown,
        batchCooldownMinutes: Int = preferencesStore.preferences.value.batchCooldownMinutes,
        safeHoursEnabled: Boolean = preferencesStore.preferences.value.safeHoursEnabled,
        safeHourStart: Int = preferencesStore.preferences.value.safeHourStart,
        safeHourEnd: Int = preferencesStore.preferences.value.safeHourEnd,
        keepScreenAwake: Boolean = preferencesStore.preferences.value.keepScreenAwake,
        nativeScheduleModeEnabled: Boolean = preferencesStore.preferences.value.nativeScheduleModeEnabled,
        nativeScheduleHour: Int = preferencesStore.preferences.value.nativeScheduleHour,
        nativeScheduleMinute: Int = preferencesStore.preferences.value.nativeScheduleMinute,
        nativeScheduleDelaySeconds: Int = preferencesStore.preferences.value.nativeScheduleDelaySeconds
    ) {
        preferencesStore.update {
            it.copy(
                defaultCountryCode = defaultCountryCode.trim(),
                minDelaySeconds = minDelaySeconds,
                maxDelaySeconds = maxDelaySeconds,
                targetApp = targetApp,
                autoAdvanceEnabled = autoAdvanceEnabled,
                autoMarkSentOnReturn = autoMarkSentOnReturn,
                dailySendLimit = dailySendLimit,
                batchSizeBeforeCooldown = batchSizeBeforeCooldown,
                batchCooldownMinutes = batchCooldownMinutes,
                safeHoursEnabled = safeHoursEnabled,
                safeHourStart = safeHourStart,
                safeHourEnd = safeHourEnd,
                keepScreenAwake = keepScreenAwake,
                nativeScheduleModeEnabled = nativeScheduleModeEnabled,
                nativeScheduleHour = nativeScheduleHour,
                nativeScheduleMinute = nativeScheduleMinute,
                nativeScheduleDelaySeconds = nativeScheduleDelaySeconds
            )
        }
    }

    // ---- Contacts & Groups CRUD ----

    fun saveContact(
        existingId: Long = 0L,
        name: String,
        phone: String,
        groupId: Long?,
        notes: String,
        optedOut: Boolean = false
    ) {
        viewModelScope.launch {
            val cleanPhone = phone.trim()
            if (name.isBlank() && cleanPhone.isBlank()) {
                emitMessage("Please enter a phone number.")
                return@launch
            }
            val existing = uiState.value.contacts.firstOrNull { it.id == existingId }
            val nextStatus = when {
                optedOut -> ContactStatus.OPTED_OUT.name
                existing?.contactStatus == ContactStatus.OPTED_OUT -> ContactStatus.PENDING.name
                existing != null -> existing.status
                else -> ContactStatus.PENDING.name
            }
            val entity = ContactEntity(
                id = existingId,
                name = name.trim().ifBlank { cleanPhone },
                phone = cleanPhone,
                groupId = groupId,
                notes = notes.trim(),
                extraFields = existing?.extraFields.orEmpty(),
                status = nextStatus
            )
            repository.upsertContact(entity)
            emitMessage(if (existingId == 0L) "Contact added." else "Contact updated.")
        }
    }

    fun toggleContactOptOut(contact: ContactEntity) {
        viewModelScope.launch {
            val next = if (contact.contactStatus == ContactStatus.OPTED_OUT) {
                ContactStatus.PENDING
            } else {
                ContactStatus.OPTED_OUT
            }
            repository.updateContactStatus(contact.id, next)
            if (next == ContactStatus.OPTED_OUT && queueSnapshot.value.activeContactId == contact.id) {
                advanceToNextInQueue(fromSkip = false)
            }
            emitMessage(
                if (next == ContactStatus.OPTED_OUT) "${contact.name} added to DND / Opt-out list."
                else "${contact.name} restored to Pending."
            )
        }
    }

    fun deleteContact(contact: ContactEntity) {
        viewModelScope.launch {
            repository.deleteContact(contact)
            if (queueSnapshot.value.activeContactId == contact.id) {
                advanceToNextInQueue(fromSkip = false)
            }
            emitMessage("Removed ${contact.name}.")
        }
    }

    fun updateContactStatus(contact: ContactEntity, status: ContactStatus) {
        viewModelScope.launch {
            repository.updateContactStatus(contact.id, status)
        }
    }

    fun resetStatusesForCurrentScope() {
        viewModelScope.launch {
            stopCountdown()
            stopKeepAliveNotification()
            queueStateStore.clear()
            repository.resetStatusesForScope(uiState.value.preferences.selectedGroupId)
            queueSnapshot.value = QueueSnapshot()
            emitMessage("Statuses reset to Pending (Opted Out contacts stay protected).")
        }
    }

    fun deleteAllContacts() {
        viewModelScope.launch {
            stopCountdown()
            stopKeepAliveNotification()
            queueStateStore.clear()
            repository.deleteAllContacts()
            queueSnapshot.value = QueueSnapshot()
            emitMessage("All contacts cleared.")
        }
    }

    fun createGroup(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.createGroup(clean)
            emitMessage("Group \"$clean\" created.")
        }
    }

    fun renameGroup(group: ContactGroupEntity, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.renameGroup(group, clean)
            emitMessage("Group renamed to \"$clean\".")
        }
    }

    fun deleteGroup(group: ContactGroupEntity) {
        viewModelScope.launch {
            if (preferencesStore.preferences.value.selectedGroupId == group.id) {
                preferencesStore.update { it.copy(selectedGroupId = null) }
            }
            repository.deleteGroup(group)
            emitMessage("Group \"${group.name}\" deleted.")
        }
    }

    fun importCsvFromUri(context: Context, uri: Uri, targetGroupId: Long?) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                CsvContactParser.parseFromUri(context, uri)
            }
            result.onSuccess { parsed ->
                if (parsed.rows.isEmpty()) {
                    emitMessage("No valid phone numbers found in ${parsed.fileName}.")
                    return@onSuccess
                }
                val (added, duplicates) = repository.importContactRows(
                    rows = parsed.rows,
                    targetGroupId = targetGroupId,
                    defaultCountryCode = preferencesStore.preferences.value.defaultCountryCode
                )
                val extras = buildList {
                    if (duplicates > 0) add("$duplicates duplicates")
                    if (parsed.skippedInvalid > 0) add("${parsed.skippedInvalid} invalid")
                }.joinToString(", ")
                val colNote = if (parsed.detectedColumns.isNotEmpty()) {
                    " • Tokens: ${parsed.detectedColumns.joinToString { "{${it.lowercase().replace(Regex("\\s+"), "_")}}" }}"
                } else ""
                val suffix = if (extras.isNotEmpty()) " (skipped $extras)" else ""
                emitMessage("Imported $added contacts from ${parsed.fileName}$suffix$colNote")
            }.onFailure { err ->
                emitMessage(err.message ?: "Failed to read Excel/CSV/VCF file.")
            }
        }
    }

    fun importExtractedRows(
        rows: List<com.example.util.ImportedContactRow>,
        targetGroupId: Long?,
        newGroupName: String,
        sourceLabel: String
    ) {
        if (rows.isEmpty()) {
            emitMessage("No valid phone numbers found to import.")
            return
        }
        viewModelScope.launch {
            val trimmedNewGroup = newGroupName.trim()
            val resolvedGroupId = if (trimmedNewGroup.isNotEmpty()) {
                val createdId = repository.createGroup(trimmedNewGroup)
                preferencesStore.update { it.copy(selectedGroupId = createdId) }
                createdId
            } else {
                targetGroupId
            }
            val (added, duplicates) = repository.importContactRows(
                rows = rows,
                targetGroupId = resolvedGroupId,
                defaultCountryCode = preferencesStore.preferences.value.defaultCountryCode
            )
            val dupNote = if (duplicates > 0) " (skipped $duplicates duplicates)" else ""
            val groupNote = if (trimmedNewGroup.isNotEmpty()) " into \"$trimmedNewGroup\"" else ""
            emitMessage("Added $added contacts from $sourceLabel$groupNote$dupNote.")
        }
    }

    // ---- Templates CRUD ----

    fun saveTemplate(existingId: Long = 0L, title: String, content: String) {
        val cleanTitle = title.trim()
        val cleanContent = content.trim()
        if (cleanTitle.isEmpty() || cleanContent.isEmpty()) {
            emitMessage("Enter both a template title and message body.")
            return
        }
        viewModelScope.launch {
            val existing = uiState.value.templates.firstOrNull { it.id == existingId }
            val savedId = repository.upsertTemplate(
                MessageTemplateEntity(
                    id = existingId,
                    title = cleanTitle,
                    content = cleanContent,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis()
                )
            )
            if (preferencesStore.preferences.value.selectedTemplateId == null) {
                preferencesStore.update { it.copy(selectedTemplateId = savedId) }
            }
            emitMessage(if (existingId == 0L) "Template saved." else "Template updated.")
        }
    }

    fun duplicateTemplate(template: MessageTemplateEntity) {
        viewModelScope.launch {
            repository.upsertTemplate(
                MessageTemplateEntity(
                    title = "${template.title} (Copy)",
                    content = template.content
                )
            )
            emitMessage("Template duplicated.")
        }
    }

    fun deleteTemplate(template: MessageTemplateEntity) {
        viewModelScope.launch {
            if (preferencesStore.preferences.value.selectedTemplateId == template.id) {
                preferencesStore.update { it.copy(selectedTemplateId = null) }
            }
            repository.deleteTemplate(template)
            emitMessage("Template deleted.")
        }
    }

    fun addStarterTemplates() {
        viewModelScope.launch {
            val starters = listOf(
                "Marathi Check-in" to "{नमस्कार|हॅलो|सस्नेह नमस्कार} {first_name}, कसे आहात? तुमच्या {group} संदर्भात एक छोटासा अपडेट पाठवत आहोत. काही माहिती हवी असल्यास नक्की रिप्लाय करा.",
                "Marathi Appointment Reminder" to "{नमस्कार|सस्नेह नमस्कार} {first_name}, तुमच्या येणाऱ्या भेटीची ही आठवण आहे. वेळ बदलायची असल्यास कृपया इथे मेसेज करा. धन्यवाद!",
                "Marathi Offer Update" to "{नमस्कार|हॅलो} {first_name}, {group} साठी आमची नवीन माहिती उपलब्ध आहे. तपशील हवा असल्यास YES रिप्लाय करा. बंद करायचे असल्यास STOP लिहा.",
                "Friendly Check-in (EN)" to "{Hi|Hello|Hey} {first_name}, hope you're having a great week! Quick update for {group}. Reply anytime if you have questions."
            )
            var firstId = 0L
            starters.forEachIndexed { idx, (title, body) ->
                val id = repository.upsertTemplate(
                    MessageTemplateEntity(title = title, content = body)
                )
                if (idx == 0) firstId = id
            }
            if (preferencesStore.preferences.value.selectedTemplateId == null && firstId > 0L) {
                preferencesStore.update { it.copy(selectedTemplateId = firstId) }
            }
            emitMessage("Added 4 spam-safe Marathi & English starter templates.")
        }
    }

    // ---- Scheduled Campaigns CRUD ----

    fun saveCampaign(
        context: Context,
        existingId: Long = 0L,
        title: String,
        groupId: Long?,
        templateId: Long?,
        customMessage: String,
        scheduledAtMillis: Long,
        repeatType: RepeatType
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            emitMessage("Enter a campaign name.")
            return
        }
        if (templateId == null && customMessage.isBlank()) {
            emitMessage("Select a template or enter a message.")
            return
        }
        viewModelScope.launch {
            val effectiveTrigger = if (repeatType == RepeatType.ONCE) {
                scheduledAtMillis
            } else {
                CampaignScheduler.computeNextTriggerMillis(scheduledAtMillis, repeatType)
            }
            val campaign = ScheduledCampaignEntity(
                id = existingId,
                title = cleanTitle,
                groupId = groupId,
                templateId = templateId,
                customMessage = customMessage.trim(),
                scheduledAtMillis = effectiveTrigger,
                repeatType = repeatType.name,
                isEnabled = true,
                status = CampaignStatus.SCHEDULED.name
            )
            val savedId = repository.upsertCampaign(campaign)
            CampaignScheduler.scheduleCampaign(context, campaign.copy(id = savedId))
            emitMessage("Scheduled \"$cleanTitle\" (${repeatType.label}).")
        }
    }

    fun toggleCampaignEnabled(context: Context, campaign: ScheduledCampaignEntity) {
        viewModelScope.launch {
            val nextEnabled = !campaign.isEnabled
            val nextTrigger = if (nextEnabled && campaign.campaignRepeat != RepeatType.ONCE) {
                CampaignScheduler.computeNextTriggerMillis(campaign.scheduledAtMillis, campaign.campaignRepeat)
            } else campaign.scheduledAtMillis
            val updated = campaign.copy(
                isEnabled = nextEnabled,
                scheduledAtMillis = nextTrigger,
                status = if (nextEnabled) CampaignStatus.SCHEDULED.name else CampaignStatus.PAUSED.name
            )
            repository.upsertCampaign(updated)
            if (nextEnabled) {
                CampaignScheduler.scheduleCampaign(context, updated)
                emitMessage("Schedule enabled for \"${campaign.title}\".")
            } else {
                CampaignScheduler.cancelCampaign(context, updated.id)
                emitMessage("Schedule paused.")
            }
        }
    }

    fun deleteCampaign(context: Context, campaign: ScheduledCampaignEntity) {
        viewModelScope.launch {
            CampaignScheduler.cancelCampaign(context, campaign.id)
            repository.deleteCampaign(campaign)
            emitMessage("Schedule \"${campaign.title}\" deleted.")
        }
    }

    fun launchScheduledCampaign(campaignId: Long) {
        viewModelScope.launch {
            val campaign = repository.getCampaignById(campaignId) ?: run {
                emitMessage("Scheduled campaign not found.")
                return@launch
            }
            preferencesStore.update {
                it.copy(
                    selectedGroupId = campaign.groupId,
                    selectedTemplateId = campaign.templateId ?: it.selectedTemplateId
                )
            }
            activeMessageOverride.value = campaign.customMessage
            selectedTab.value = AppTab.QUEUE

            // Small yield so scopedContacts reflects the selected group filter
            delay(100L)
            startQueue(activeCampaignId = campaign.id)
            emitMessage("Loaded scheduled campaign \"${campaign.title}\" — ready to send!")
        }
    }

    // ---- Dispatch History ----

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearDispatchLogs()
            emitMessage("Dispatch history cleared.")
        }
    }

    // ---- Queue Execution Engine ----

    fun startQueue(activeCampaignId: Long? = null) {
        val state = uiState.value
        val messageBody = state.effectiveMessageBody.trim()
        if (messageBody.isEmpty()) {
            emitMessage("Choose a template or write a quick message first.")
            return
        }
        val safety = state.safetyStatus
        if (safety.isDailyLimitReached) {
            emitMessage("Daily safe limit (${safety.dailyLimit}) reached! Raise limit in Settings or continue tomorrow.")
            return
        }
        val pending = state.scopedContacts.filter { it.contactStatus == ContactStatus.PENDING }
        if (pending.isEmpty()) {
            emitMessage("No pending contacts in this group. Reset queue or import Excel/CSV.")
            return
        }

        val prefs = state.preferences
        val batchQueue = if (prefs.nativeScheduleModeEnabled) {
            val batchCount = AntiSpamPolicy.computeBatchLimit(
                pendingCount = pending.size,
                dailyLimit = prefs.dailySendLimit,
                sentToday = prefs.todaySentCount
            )
            pending.take(batchCount)
        } else {
            pending
        }

        if (batchQueue.isEmpty()) {
            emitMessage("Today's batch limit (${prefs.dailySendLimit}) is already done! Next batch unlocks tomorrow.")
            return
        }

        if (!prefs.nativeScheduleModeEnabled && !safety.isWithinSafeHours) {
            emitMessage(
                "Heads up: outside safe hours (${AntiSpamPolicy.formatHour(safety.safeHourStart)}–${AntiSpamPolicy.formatHour(safety.safeHourEnd)})."
            )
        }

        stopCountdown()
        val firstId = batchQueue.first().id
        val templateLabel = if (prefs.nativeScheduleModeEnabled) {
            val targetTime = AntiSpamPolicy.formatTime(prefs.nativeScheduleHour, prefs.nativeScheduleMinute)
            "Night Schedule ($targetTime)"
        } else if (state.activeMessageOverride.isNotBlank()) {
            "Quick Message"
        } else {
            state.selectedTemplate?.title ?: "Custom Message"
        }
        queueSnapshot.value = QueueSnapshot(
            phase = QueuePhase.READY_TO_SEND,
            activeContactId = firstId,
            queueOrderIds = batchQueue.map { it.id },
            processedCount = 0,
            sessionDispatchedSinceBreak = 0,
            awaitingReturnFromWhatsApp = false,
            lastLaunchAt = 0L,
            sessionStartedAt = System.currentTimeMillis(),
            sessionGroupName = state.selectedGroup?.name ?: "All Contacts",
            sessionTemplateTitle = templateLabel,
            activeCampaignId = activeCampaignId
        )
        _autoOpenTrigger.tryEmit(firstId)
    }

    fun openContactById(context: Context, contactId: Long) {
        val state = uiState.value
        val target = state.contacts.firstOrNull { it.id == contactId } ?: return
        if (target.contactStatus == ContactStatus.OPTED_OUT) return
        queueSnapshot.update { it.copy(activeContactId = contactId, phase = QueuePhase.READY_TO_SEND) }
        openActiveContact(context)
    }

    fun launchSingleContact(context: Context, contact: ContactEntity) {
        if (contact.contactStatus == ContactStatus.OPTED_OUT) {
            emitMessage("${contact.name} is on your Opt-out / DND list.")
            return
        }
        val state = uiState.value
        val template = state.effectiveMessageBody.trim()
        val rendered = if (template.isNotEmpty()) {
            WhatsAppLauncher.renderTemplate(template, contact, state.groupNameFor(contact.groupId))
        } else ""

        when (
            val outcome = WhatsAppLauncher.launchChat(
                context = context,
                phone = contact.phone,
                message = rendered,
                preferredApp = state.preferences.targetApp,
                defaultCountryCode = state.preferences.defaultCountryCode
            )
        ) {
            is LaunchOutcome.Opened -> {
                viewModelScope.launch {
                    if (contact.contactStatus == ContactStatus.PENDING) {
                        repository.updateContactStatus(contact.id, ContactStatus.OPENED)
                        preferencesStore.incrementTodaySent(1)
                    }
                }
                emitMessage("Opening chat in ${outcome.appLabel}.")
            }
            is LaunchOutcome.Failed -> {
                viewModelScope.launch {
                    repository.updateContactStatus(contact.id, ContactStatus.FAILED)
                }
                emitMessage(outcome.reason)
            }
        }
    }

    fun openActiveContact(context: Context) {
        val state = uiState.value
        val contact = state.activeContact ?: return
        if (contact.contactStatus == ContactStatus.OPTED_OUT) {
            advanceToNextInQueue(fromSkip = false)
            return
        }
        val messageBody = state.effectiveMessageBody.trim()
        if (messageBody.isEmpty()) {
            emitMessage("Enter a message before opening chat.")
            return
        }
        if (state.safetyStatus.isDailyLimitReached) {
            emitMessage("Daily safe limit (${state.preferences.dailySendLimit}) reached. Pausing to protect your account.")
            pauseQueue()
            return
        }

        stopCountdown()
        pendingAutoOpenId = null
        NotificationHelper.cancelNextRecipientNotification(getApplication())
        val rendered = WhatsAppLauncher.renderTemplate(
            messageBody,
            contact,
            state.groupNameFor(contact.groupId)
        )

        when (
            val outcome = WhatsAppLauncher.launchChat(
                context = context,
                phone = contact.phone,
                message = rendered,
                preferredApp = state.preferences.targetApp,
                defaultCountryCode = state.preferences.defaultCountryCode
            )
        ) {
            is LaunchOutcome.Opened -> {
                viewModelScope.launch {
                    repository.updateContactStatus(contact.id, ContactStatus.OPENED)
                }
                preferencesStore.incrementTodaySent(1)
                val awaitReturn = state.preferences.autoMarkSentOnReturn
                val now = System.currentTimeMillis()
                queueSnapshot.update { snap ->
                    val ensureIds = if (snap.queueOrderIds.isEmpty()) {
                        state.scopedContacts.filter { it.contactStatus == ContactStatus.PENDING }.map { it.id }
                    } else snap.queueOrderIds
                    snap.copy(
                        activeContactId = contact.id,
                        queueOrderIds = ensureIds,
                        sessionStartedAt = if (snap.sessionStartedAt == 0L) now else snap.sessionStartedAt,
                        sessionGroupName = snap.sessionGroupName.ifBlank { state.selectedGroup?.name ?: "All Contacts" },
                        sessionTemplateTitle = snap.sessionTemplateTitle.ifBlank {
                            if (state.activeMessageOverride.isNotBlank()) "Quick Message"
                            else state.selectedTemplate?.title ?: "Custom Message"
                        },
                        sessionOpenedCount = snap.sessionOpenedCount + 1,
                        sessionDispatchedSinceBreak = snap.sessionDispatchedSinceBreak + 1,
                        awaitingReturnFromWhatsApp = awaitReturn,
                        lastLaunchAt = now
                    )
                }
                val isNightSchedule = state.preferences.nativeScheduleModeEnabled
                val targetTimeLabel = AntiSpamPolicy.formatTime(
                    state.preferences.nativeScheduleHour,
                    state.preferences.nativeScheduleMinute
                )
                val remainingCount = if (isNightSchedule) {
                    val activeOrder = queueSnapshot.value.queueOrderIds
                    if (activeOrder.isNotEmpty()) {
                        state.scopedContacts.count {
                            it.contactStatus == ContactStatus.PENDING && it.id in activeOrder
                        }
                    } else {
                        state.scopedContacts.count { it.contactStatus == ContactStatus.PENDING }
                    }
                } else {
                    state.scopedContacts.count { it.contactStatus == ContactStatus.PENDING }
                }
                persistQueueSnapshot(0L)
                updateKeepAliveNotification(
                    title = if (isNightSchedule) "Night Schedule ($targetTimeLabel)" else "WaveSend Queue Active",
                    text = if (isNightSchedule) {
                        "Long-press Send → pick $targetTimeLabel in ${outcome.appLabel} • $remainingCount left"
                    } else {
                        "Waiting in ${outcome.appLabel} for ${contact.name} • $remainingCount left"
                    },
                    holdWakeLock = false
                )
                emitMessage(
                    when {
                        isNightSchedule -> "Long-press Send → pick $targetTimeLabel → press Back!"
                        awaitReturn -> "Tap Send in ${outcome.appLabel}, then press Back to auto-queue next!"
                        else -> "Opened ${contact.name} in ${outcome.appLabel}. Tap Send in WhatsApp."
                    }
                )

                if (!awaitReturn && state.preferences.autoAdvanceEnabled) {
                    startNextCountdownOrCooldown()
                }
            }
            is LaunchOutcome.Failed -> {
                viewModelScope.launch {
                    repository.updateContactStatus(contact.id, ContactStatus.FAILED)
                }
                queueSnapshot.update { it.copy(sessionFailedCount = it.sessionFailedCount + 1) }
                emitMessage(outcome.reason)
                advanceToNextInQueue(fromSkip = false)
            }
        }
    }

    /**
     * Called when the user returns to WaveSend from WhatsApp after opening a chat.
     * Smoothly marks the active recipient as Sent and starts the randomized pacing delay
     * or batch cooldown break so phone-only operation feels effortless.
     */
    fun onAppResumed() {
        val snap = queueSnapshot.value
        if (!snap.awaitingReturnFromWhatsApp) return
        if (System.currentTimeMillis() - snap.lastLaunchAt < 1200L) return
        val prefs = preferencesStore.preferences.value
        if (!prefs.autoMarkSentOnReturn) {
            queueSnapshot.update { it.copy(awaitingReturnFromWhatsApp = false) }
            return
        }
        val activeId = snap.activeContactId ?: return
        viewModelScope.launch {
            repository.updateContactStatus(activeId, ContactStatus.SENT)
        }
        queueSnapshot.update {
            it.copy(
                awaitingReturnFromWhatsApp = false,
                sessionSentCount = it.sessionSentCount + 1,
                processedCount = it.processedCount + 1
            )
        }
        if (prefs.autoAdvanceEnabled) {
            startNextCountdownOrCooldown()
        } else {
            advanceToNextInQueue(fromSkip = false)
        }
    }

    fun markActiveAndAdvance(status: ContactStatus) {
        val active = uiState.value.activeContact ?: return
        val snapBefore = queueSnapshot.value
        stopCountdown()
        pendingAutoOpenId = null
        NotificationHelper.cancelNextRecipientNotification(getApplication())
        viewModelScope.launch {
            repository.updateContactStatus(active.id, status)
        }
        val wasAutoMarkedOrOpened = status in listOf(ContactStatus.SKIPPED, ContactStatus.FAILED) && (
            snapBefore.awaitingReturnFromWhatsApp ||
                active.contactStatus == ContactStatus.OPENED ||
                active.contactStatus == ContactStatus.SENT
            )
        val wasAlreadySent = status in listOf(ContactStatus.SKIPPED, ContactStatus.FAILED) &&
            active.contactStatus == ContactStatus.SENT
        if (wasAutoMarkedOrOpened) {
            preferencesStore.update {
                it.copy(todaySentCount = (it.todaySentCount - 1).coerceAtLeast(0))
            }
        }
        queueSnapshot.update {
            when (status) {
                ContactStatus.SENT -> it.copy(
                    sessionSentCount = it.sessionSentCount + 1,
                    processedCount = it.processedCount + 1,
                    awaitingReturnFromWhatsApp = false
                )
                ContactStatus.SKIPPED -> it.copy(
                    sessionSentCount = if (wasAlreadySent) (it.sessionSentCount - 1).coerceAtLeast(0) else it.sessionSentCount,
                    sessionSkippedCount = it.sessionSkippedCount + 1,
                    sessionDispatchedSinceBreak = if (wasAutoMarkedOrOpened) (it.sessionDispatchedSinceBreak - 1).coerceAtLeast(0) else it.sessionDispatchedSinceBreak,
                    processedCount = if (wasAlreadySent) it.processedCount else it.processedCount + 1,
                    awaitingReturnFromWhatsApp = false
                )
                ContactStatus.FAILED -> it.copy(
                    sessionSentCount = if (wasAlreadySent) (it.sessionSentCount - 1).coerceAtLeast(0) else it.sessionSentCount,
                    sessionFailedCount = it.sessionFailedCount + 1,
                    sessionDispatchedSinceBreak = if (wasAutoMarkedOrOpened) (it.sessionDispatchedSinceBreak - 1).coerceAtLeast(0) else it.sessionDispatchedSinceBreak,
                    processedCount = if (wasAlreadySent) it.processedCount else it.processedCount + 1,
                    awaitingReturnFromWhatsApp = false
                )
                ContactStatus.OPTED_OUT -> it.copy(
                    sessionSkippedCount = it.sessionSkippedCount + 1,
                    processedCount = it.processedCount + 1,
                    awaitingReturnFromWhatsApp = false
                )
                else -> it.copy(
                    processedCount = it.processedCount + 1,
                    awaitingReturnFromWhatsApp = false
                )
            }
        }
        advanceToNextInQueue(
            fromSkip = status == ContactStatus.SKIPPED,
            autoOpenNext = status == ContactStatus.SKIPPED || status == ContactStatus.FAILED
        )
    }

    fun skipCooldownAndContinue() {
        stopCountdown()
        pendingAutoOpenId = null
        NotificationHelper.cancelNextRecipientNotification(getApplication())
        val nextId = findNextPendingId(afterId = queueSnapshot.value.activeContactId)
        if (nextId == null) {
            completeQueueSession()
            return
        }
        queueSnapshot.update {
            it.copy(
                phase = QueuePhase.READY_TO_SEND,
                activeContactId = nextId,
                remainingSeconds = 0,
                totalDelaySeconds = 0,
                sessionDispatchedSinceBreak = 0
            )
        }
    }

    fun pauseQueue() {
        stopCountdown()
        stopKeepAliveNotification()
        pendingAutoOpenId = null
        NotificationHelper.cancelNextRecipientNotification(getApplication())
        queueSnapshot.update { it.copy(phase = QueuePhase.PAUSED, awaitingReturnFromWhatsApp = false) }
        persistQueueSnapshot(0L)
    }

    fun resumeQueue() {
        val snap = queueSnapshot.value
        if (snap.phase != QueuePhase.PAUSED) return
        if (snap.remainingSeconds > 0) {
            runCountdownLoop(
                startSeconds = snap.remainingSeconds,
                totalSeconds = snap.totalDelaySeconds,
                phase = QueuePhase.COUNTDOWN
            )
        } else {
            queueSnapshot.update { it.copy(phase = QueuePhase.READY_TO_SEND) }
            persistQueueSnapshot(0L)
        }
    }

    fun stopQueue() {
        stopCountdown()
        stopKeepAliveNotification()
        queueStateStore.clear()
        pendingAutoOpenId = null
        NotificationHelper.cancelNextRecipientNotification(getApplication())
        val snap = queueSnapshot.value
        if (snap.sessionStartedAt > 0L && (snap.sessionSentCount + snap.sessionOpenedCount + snap.sessionSkippedCount + snap.sessionFailedCount) > 0) {
            persistSessionLog(snap)
        }
        queueSnapshot.value = QueueSnapshot()
        emitMessage("Queue session stopped.")
    }

    fun jumpToContact(contact: ContactEntity) {
        if (contact.contactStatus == ContactStatus.OPTED_OUT) {
            emitMessage("${contact.name} is opted out (DND).")
            return
        }
        stopCountdown()
        queueSnapshot.update { snap ->
            snap.copy(
                phase = QueuePhase.READY_TO_SEND,
                activeContactId = contact.id,
                remainingSeconds = 0,
                totalDelaySeconds = 0,
                awaitingReturnFromWhatsApp = false
            )
        }
        persistQueueSnapshot(0L)
    }

    private fun startNextCountdownOrCooldown() {
        val prefs = preferencesStore.preferences.value
        val snap = queueSnapshot.value
        val nextId = findNextPendingId(afterId = snap.activeContactId)
        if (nextId == null) {
            completeQueueSession()
            return
        }

        if (prefs.todaySentCount >= prefs.dailySendLimit) {
            if (prefs.nativeScheduleModeEnabled) {
                completeQueueSession()
            } else {
                pauseQueue()
                emitMessage("Daily safe limit (${prefs.dailySendLimit}) reached! Queue paused for account safety.")
            }
            return
        }

        if (prefs.nativeScheduleModeEnabled) {
            val fastDelay = prefs.nativeScheduleDelaySeconds.coerceIn(2, 30)
            runCountdownLoop(fastDelay, fastDelay, QueuePhase.COUNTDOWN)
            return
        }

        if (AntiSpamPolicy.shouldTriggerCooldown(snap.sessionDispatchedSinceBreak, prefs.batchSizeBeforeCooldown)) {
            val breakSec = (prefs.batchCooldownMinutes * 60).coerceAtLeast(30)
            queueSnapshot.update { it.copy(sessionDispatchedSinceBreak = 0) }
            emitMessage("Anti-spam break: resting ${prefs.batchCooldownMinutes}m after ${prefs.batchSizeBeforeCooldown} messages.")
            runCountdownLoop(breakSec, breakSec, QueuePhase.COOLDOWN)
            return
        }

        val delaySec = if (prefs.maxDelaySeconds > prefs.minDelaySeconds) {
            Random.nextInt(prefs.minDelaySeconds, prefs.maxDelaySeconds + 1)
        } else {
            prefs.minDelaySeconds
        }
        runCountdownLoop(delaySec, delaySec, QueuePhase.COUNTDOWN)
    }

    private fun runCountdownLoop(
        startSeconds: Int,
        totalSeconds: Int,
        phase: QueuePhase,
        existingTargetMillis: Long? = null
    ) {
        stopCountdown()
        val safeStart = startSeconds.coerceAtLeast(1)
        val safeTotal = totalSeconds.coerceAtLeast(safeStart)
        val targetMillis = existingTargetMillis
            ?: (System.currentTimeMillis() + safeStart * 1000L)
        countdownTargetMillis = targetMillis

        queueSnapshot.update {
            it.copy(
                phase = phase,
                remainingSeconds = safeStart,
                totalDelaySeconds = safeTotal
            )
        }
        persistQueueSnapshot(targetMillis)

        countdownJob = viewModelScope.launch {
            var lastShownSec = -1
            while (true) {
                val now = System.currentTimeMillis()
                val remainingSec = AntiSpamPolicy.computeRemainingSeconds(targetMillis, now)
                if (remainingSec <= 0) break

                if (remainingSec != lastShownSec) {
                    lastShownSec = remainingSec
                    queueSnapshot.update {
                        it.copy(
                            phase = phase,
                            remainingSeconds = remainingSec,
                            totalDelaySeconds = safeTotal
                        )
                    }
                    val remainingPending = uiState.value.scopedContacts
                        .count { it.contactStatus == ContactStatus.PENDING && it.id != queueSnapshot.value.activeContactId }
                    val timeLabel = AntiSpamPolicy.formatDuration(remainingSec)
                    val title = if (phase == QueuePhase.COOLDOWN) "WaveSend Cooldown Break" else "WaveSend Queue Active"
                    updateKeepAliveNotification(
                        title = title,
                        text = "Next WhatsApp in $timeLabel • $remainingPending pending",
                        holdWakeLock = true
                    )
                }

                val remainingMs = (targetMillis - System.currentTimeMillis()).coerceAtLeast(0L)
                delay(minOf(1000L, remainingMs))
            }

            countdownTargetMillis = 0L
            val nextId = findNextPendingId(afterId = queueSnapshot.value.activeContactId)
            if (nextId == null) {
                completeQueueSession()
            } else {
                queueSnapshot.update {
                    it.copy(
                        phase = QueuePhase.READY_TO_SEND,
                        activeContactId = nextId,
                        remainingSeconds = 0,
                        totalDelaySeconds = 0
                    )
                }
                persistQueueSnapshot(0L)
                if (preferencesStore.preferences.value.autoAdvanceEnabled) {
                    if (isAppInForeground) {
                        _autoOpenTrigger.tryEmit(nextId)
                    } else {
                        stopKeepAliveNotification()
                        pendingAutoOpenId = nextId
                        val state = uiState.value
                        val nextContact = state.contacts.firstOrNull { it.id == nextId }
                        val remaining = state.scopedContacts.count { it.contactStatus == ContactStatus.PENDING }
                        NotificationHelper.showNextRecipientNotification(
                            context = getApplication(),
                            contactName = nextContact?.name ?: "Next contact",
                            remainingCount = remaining.coerceAtLeast(1)
                        )
                    }
                } else {
                    stopKeepAliveNotification()
                }
            }
        }
    }

    private fun advanceToNextInQueue(fromSkip: Boolean, autoOpenNext: Boolean = false) {
        val currentId = queueSnapshot.value.activeContactId
        val nextId = findNextPendingId(afterId = currentId)
        if (nextId == null) {
            completeQueueSession()
            return
        }
        queueSnapshot.update {
            it.copy(
                phase = QueuePhase.READY_TO_SEND,
                activeContactId = nextId,
                remainingSeconds = 0,
                totalDelaySeconds = 0
            )
        }
        if (fromSkip) {
            emitMessage("Skipped contact. Opening next recipient...")
        }
        if (autoOpenNext) {
            if (isAppInForeground) {
                _autoOpenTrigger.tryEmit(nextId)
            } else {
                stopKeepAliveNotification()
                pendingAutoOpenId = nextId
                val state = uiState.value
                val nextContact = state.contacts.firstOrNull { it.id == nextId }
                val remaining = state.scopedContacts.count { it.contactStatus == ContactStatus.PENDING }
                NotificationHelper.showNextRecipientNotification(
                    context = getApplication(),
                    contactName = nextContact?.name ?: "Next contact",
                    remainingCount = remaining.coerceAtLeast(1)
                )
            }
        }
    }

    private fun findNextPendingId(afterId: Long?): Long? {
        val snap = queueSnapshot.value
        val scopedPending = uiState.value.scopedContacts
            .filter { it.contactStatus == ContactStatus.PENDING && it.id != afterId }
        if (scopedPending.isEmpty()) return null

        val isNightSchedule = preferencesStore.preferences.value.nativeScheduleModeEnabled
        if (snap.queueOrderIds.isNotEmpty() && afterId != null) {
            val currentIdx = snap.queueOrderIds.indexOf(afterId)
            val pendingSet = scopedPending.map { it.id }.toSet()
            if (currentIdx >= 0) {
                for (i in (currentIdx + 1) until snap.queueOrderIds.size) {
                    val candidate = snap.queueOrderIds[i]
                    if (candidate in pendingSet) return candidate
                }
            }
            if (isNightSchedule) return null
        }
        return scopedPending.first().id
    }

    private fun completeQueueSession() {
        stopCountdown()
        stopKeepAliveNotification()
        queueStateStore.clear()
        pendingAutoOpenId = null
        NotificationHelper.cancelNextRecipientNotification(getApplication())
        val snap = queueSnapshot.value
        if (snap.sessionStartedAt > 0L) {
            persistSessionLog(snap)
        }
        val campaignId = snap.activeCampaignId
        if (campaignId != null) {
            viewModelScope.launch {
                val campaign = repository.getCampaignById(campaignId)
                if (campaign != null && campaign.campaignRepeat == RepeatType.ONCE) {
                    repository.upsertCampaign(campaign.copy(status = CampaignStatus.COMPLETED.name))
                } else if (campaign != null) {
                    repository.upsertCampaign(campaign.copy(status = CampaignStatus.SCHEDULED.name))
                }
            }
        }
        queueSnapshot.value = snap.copy(
            phase = QueuePhase.COMPLETED,
            remainingSeconds = 0,
            totalDelaySeconds = 0,
            awaitingReturnFromWhatsApp = false
        )
        val prefs = preferencesStore.preferences.value
        if (prefs.nativeScheduleModeEnabled) {
            val targetTime = AntiSpamPolicy.formatTime(prefs.nativeScheduleHour, prefs.nativeScheduleMinute)
            emitMessage("Tonight's batch complete (for $targetTime)! Wake mode released — screen will sleep automatically.")
        } else {
            emitMessage("Queue complete! Summary saved to History.")
        }
    }

    private fun persistSessionLog(snap: QueueSnapshot) {
        viewModelScope.launch {
            val total = snap.queueOrderIds.size.coerceAtLeast(
                snap.sessionSentCount + snap.sessionOpenedCount + snap.sessionSkippedCount + snap.sessionFailedCount
            )
            repository.recordDispatchLog(
                DispatchLogEntity(
                    groupName = snap.sessionGroupName.ifBlank { "All Contacts" },
                    templateTitle = snap.sessionTemplateTitle.ifBlank { "Message" },
                    totalCount = total,
                    sentCount = snap.sessionSentCount,
                    openedCount = snap.sessionOpenedCount,
                    skippedCount = snap.sessionSkippedCount,
                    failedCount = snap.sessionFailedCount,
                    startedAt = snap.sessionStartedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    completedAt = System.currentTimeMillis()
                )
            )
        }
    }

    private fun stopCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        countdownTargetMillis = 0L
    }

    private fun emitMessage(message: String) {
        _events.tryEmit(message)
    }

    override fun onCleared() {
        stopCountdown()
        stopKeepAliveNotification()
        super.onCleared()
    }

    private data class DataBundle(
        val contacts: List<ContactEntity>,
        val groups: List<ContactGroupEntity>,
        val templates: List<MessageTemplateEntity>,
        val campaigns: List<ScheduledCampaignEntity>,
        val logs: List<DispatchLogEntity>
    )

    private data class ControlBundle(
        val tab: AppTab,
        val query: String,
        val filter: ContactStatus?,
        val queue: QueueSnapshot,
        val override: String
    )
}
