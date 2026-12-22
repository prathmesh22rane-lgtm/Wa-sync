package com.example.ui.state

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ContactEntity
import com.example.data.ContactGroupEntity
import com.example.data.ContactStatus
import com.example.data.DispatchLogEntity
import com.example.data.MessageTemplateEntity
import com.example.data.PreferencesStore
import com.example.data.TargetApp
import com.example.data.WaveSendDatabase
import com.example.data.WaveSendRepository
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
        dispatchLogDao = db.dispatchLogDao()
    )
    private val preferencesStore = PreferencesStore(application)

    private val selectedTab = MutableStateFlow(AppTab.QUEUE)
    private val searchQuery = MutableStateFlow("")
    private val statusFilter = MutableStateFlow<ContactStatus?>(null)
    private val queueSnapshot = MutableStateFlow(QueueSnapshot())
    private val activeMessageOverride = MutableStateFlow("")

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var countdownJob: Job? = null

    private val dataFlow = combine(
        repository.contacts,
        repository.groups,
        repository.templates,
        repository.dispatchLogs,
        preferencesStore.preferences
    ) { contacts, groups, templates, logs, prefs ->
        DataBundle(contacts, groups, templates, logs, prefs)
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

    val uiState: StateFlow<WaveSendUiState> = combine(dataFlow, controlFlow) { data, ctrl ->
        WaveSendUiState(
            selectedTab = ctrl.tab,
            contacts = data.contacts,
            groups = data.groups,
            templates = data.templates,
            dispatchLogs = data.logs,
            preferences = data.prefs,
            searchQuery = ctrl.query,
            contactStatusFilter = ctrl.filter,
            queue = ctrl.queue,
            activeMessageOverride = ctrl.override
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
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

    fun updatePreferences(
        defaultCountryCode: String = preferencesStore.preferences.value.defaultCountryCode,
        minDelaySeconds: Int = preferencesStore.preferences.value.minDelaySeconds,
        maxDelaySeconds: Int = preferencesStore.preferences.value.maxDelaySeconds,
        targetApp: TargetApp = preferencesStore.preferences.value.targetApp,
        autoAdvanceEnabled: Boolean = preferencesStore.preferences.value.autoAdvanceEnabled
    ) {
        preferencesStore.update {
            it.copy(
                defaultCountryCode = defaultCountryCode.trim(),
                minDelaySeconds = minDelaySeconds,
                maxDelaySeconds = maxDelaySeconds,
                targetApp = targetApp,
                autoAdvanceEnabled = autoAdvanceEnabled
            )
        }
    }

    // ---- Contacts & Groups CRUD ----

    fun saveContact(
        existingId: Long = 0L,
        name: String,
        phone: String,
        groupId: Long?,
        notes: String
    ) {
        viewModelScope.launch {
            val cleanPhone = phone.trim()
            if (name.isBlank() && cleanPhone.isBlank()) {
                emitMessage("Please enter a phone number.")
                return@launch
            }
            val entity = ContactEntity(
                id = existingId,
                name = name.trim().ifBlank { cleanPhone },
                phone = cleanPhone,
                groupId = groupId,
                notes = notes.trim(),
                status = if (existingId == 0L) ContactStatus.PENDING.name
                else uiState.value.contacts.firstOrNull { it.id == existingId }?.status ?: ContactStatus.PENDING.name
            )
            repository.upsertContact(entity)
            emitMessage(if (existingId == 0L) "Contact added." else "Contact updated.")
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
            repository.resetStatusesForScope(uiState.value.preferences.selectedGroupId)
            queueSnapshot.value = QueueSnapshot()
            emitMessage("Statuses reset to Pending.")
        }
    }

    fun deleteAllContacts() {
        viewModelScope.launch {
            stopCountdown()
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
                if (parsed.contacts.isEmpty()) {
                    emitMessage("No valid phone numbers found in ${parsed.fileName}.")
                    return@onSuccess
                }
                val (added, duplicates) = repository.importContacts(
                    parsed = parsed.contacts,
                    targetGroupId = targetGroupId,
                    defaultCountryCode = preferencesStore.preferences.value.defaultCountryCode
                )
                val extras = buildList {
                    if (duplicates > 0) add("$duplicates duplicates")
                    if (parsed.skippedInvalid > 0) add("${parsed.skippedInvalid} invalid")
                }.joinToString(", ")
                val suffix = if (extras.isNotEmpty()) " (skipped $extras)" else ""
                emitMessage("Imported $added contacts from ${parsed.fileName}$suffix.")
            }.onFailure { err ->
                emitMessage(err.message ?: "Failed to read CSV file.")
            }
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
                "Friendly Check-in" to "Hi {first_name}, hope you're having a great week! Just checking in with a quick update for {group}. Let me know if you have any questions.",
                "Appointment Reminder" to "Hello {name}, this is a quick reminder about your upcoming appointment. Please reply here if you need to reschedule.",
                "Event Invitation" to "Hi {first_name}! You're invited to our upcoming session. Reply YES if you'd like the calendar link and details."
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
            emitMessage("Added 3 starter templates.")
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

    fun startQueue() {
        val state = uiState.value
        val messageBody = state.effectiveMessageBody.trim()
        if (messageBody.isEmpty()) {
            emitMessage("Choose a template or write a quick message first.")
            return
        }
        val pending = state.scopedContacts.filter { it.contactStatus == ContactStatus.PENDING }
        if (pending.isEmpty()) {
            emitMessage("No pending contacts in this group. Reset queue or import more.")
            return
        }

        stopCountdown()
        queueSnapshot.value = QueueSnapshot(
            phase = QueuePhase.READY_TO_SEND,
            activeContactId = pending.first().id,
            queueOrderIds = pending.map { it.id },
            processedCount = 0,
            sessionStartedAt = System.currentTimeMillis(),
            sessionGroupName = state.selectedGroup?.name ?: "All Contacts",
            sessionTemplateTitle = if (state.activeMessageOverride.isNotBlank()) "Quick Message"
            else state.selectedTemplate?.title ?: "Custom Message"
        )
    }

    fun launchSingleContact(context: Context, contact: ContactEntity) {
        val state = uiState.value
        val template = state.effectiveMessageBody.trim()
        val rendered = if (template.isNotEmpty()) {
            WhatsAppLauncher.renderTemplate(template, contact, state.groupNameFor(contact.groupId))
        } else ""

        when (val outcome = WhatsAppLauncher.launchChat(context, contact.phone, rendered, state.preferences.targetApp)) {
            is LaunchOutcome.Opened -> {
                viewModelScope.launch {
                    if (contact.contactStatus == ContactStatus.PENDING) {
                        repository.updateContactStatus(contact.id, ContactStatus.OPENED)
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
        val messageBody = state.effectiveMessageBody.trim()
        if (messageBody.isEmpty()) {
            emitMessage("Enter a message before opening chat.")
            return
        }

        stopCountdown()
        val rendered = WhatsAppLauncher.renderTemplate(
            messageBody,
            contact,
            state.groupNameFor(contact.groupId)
        )

        when (val outcome = WhatsAppLauncher.launchChat(context, contact.phone, rendered, state.preferences.targetApp)) {
            is LaunchOutcome.Opened -> {
                viewModelScope.launch {
                    repository.updateContactStatus(contact.id, ContactStatus.OPENED)
                }
                queueSnapshot.update { snap ->
                    val ensureIds = if (snap.queueOrderIds.isEmpty()) {
                        state.scopedContacts.filter { it.contactStatus == ContactStatus.PENDING }.map { it.id }
                    } else snap.queueOrderIds
                    snap.copy(
                        activeContactId = contact.id,
                        queueOrderIds = ensureIds,
                        sessionStartedAt = if (snap.sessionStartedAt == 0L) System.currentTimeMillis() else snap.sessionStartedAt,
                        sessionGroupName = snap.sessionGroupName.ifBlank { state.selectedGroup?.name ?: "All Contacts" },
                        sessionTemplateTitle = snap.sessionTemplateTitle.ifBlank {
                            if (state.activeMessageOverride.isNotBlank()) "Quick Message"
                            else state.selectedTemplate?.title ?: "Custom Message"
                        },
                        sessionOpenedCount = snap.sessionOpenedCount + 1
                    )
                }
                emitMessage("Opened ${contact.name} in ${outcome.appLabel}. Tap Send in WhatsApp.")

                if (state.preferences.autoAdvanceEnabled) {
                    startNextCountdown()
                } else {
                    queueSnapshot.update { it.copy(phase = QueuePhase.READY_TO_SEND) }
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

    fun markActiveAndAdvance(status: ContactStatus) {
        val snap = queueSnapshot.value
        val active = uiState.value.activeContact ?: return
        stopCountdown()
        viewModelScope.launch {
            repository.updateContactStatus(active.id, status)
        }
        queueSnapshot.update {
            when (status) {
                ContactStatus.SENT -> it.copy(sessionSentCount = it.sessionSentCount + 1, processedCount = it.processedCount + 1)
                ContactStatus.SKIPPED -> it.copy(sessionSkippedCount = it.sessionSkippedCount + 1, processedCount = it.processedCount + 1)
                ContactStatus.FAILED -> it.copy(sessionFailedCount = it.sessionFailedCount + 1, processedCount = it.processedCount + 1)
                else -> it.copy(processedCount = it.processedCount + 1)
            }
        }
        advanceToNextInQueue(fromSkip = status == ContactStatus.SKIPPED)
    }

    fun pauseQueue() {
        stopCountdown()
        queueSnapshot.update { it.copy(phase = QueuePhase.PAUSED) }
    }

    fun resumeQueue() {
        val snap = queueSnapshot.value
        if (snap.phase != QueuePhase.PAUSED) return
        if (snap.remainingSeconds > 0) {
            runCountdownLoop(snap.remainingSeconds, snap.totalDelaySeconds)
        } else {
            queueSnapshot.update { it.copy(phase = QueuePhase.READY_TO_SEND) }
        }
    }

    fun stopQueue() {
        stopCountdown()
        val snap = queueSnapshot.value
        if (snap.sessionStartedAt > 0L && (snap.sessionSentCount + snap.sessionOpenedCount + snap.sessionSkippedCount + snap.sessionFailedCount) > 0) {
            persistSessionLog(snap)
        }
        queueSnapshot.value = QueueSnapshot()
        emitMessage("Queue session stopped.")
    }

    fun jumpToContact(contact: ContactEntity) {
        stopCountdown()
        queueSnapshot.update { snap ->
            snap.copy(
                phase = QueuePhase.READY_TO_SEND,
                activeContactId = contact.id,
                remainingSeconds = 0,
                totalDelaySeconds = 0
            )
        }
    }

    private fun startNextCountdown() {
        val prefs = preferencesStore.preferences.value
        val delaySec = if (prefs.maxDelaySeconds > prefs.minDelaySeconds) {
            Random.nextInt(prefs.minDelaySeconds, prefs.maxDelaySeconds + 1)
        } else {
            prefs.minDelaySeconds
        }

        val currentId = queueSnapshot.value.activeContactId
        val nextId = findNextPendingId(afterId = currentId)
        if (nextId == null) {
            completeQueueSession()
            return
        }

        queueSnapshot.update {
            it.copy(processedCount = it.processedCount + 1)
        }
        runCountdownLoop(delaySec, delaySec)
    }

    private fun runCountdownLoop(startSeconds: Int, totalSeconds: Int) {
        stopCountdown()
        countdownJob = viewModelScope.launch {
            for (sec in startSeconds downTo 1) {
                queueSnapshot.update {
                    it.copy(
                        phase = QueuePhase.COUNTDOWN,
                        remainingSeconds = sec,
                        totalDelaySeconds = totalSeconds.coerceAtLeast(1)
                    )
                }
                delay(1000L)
            }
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
            }
        }
    }

    private fun advanceToNextInQueue(fromSkip: Boolean) {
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
            emitMessage("Skipped contact. Ready for next recipient.")
        }
    }

    private fun findNextPendingId(afterId: Long?): Long? {
        val snap = queueSnapshot.value
        val scopedPending = uiState.value.scopedContacts
            .filter { it.contactStatus == ContactStatus.PENDING && it.id != afterId }
        if (scopedPending.isEmpty()) return null

        if (snap.queueOrderIds.isNotEmpty() && afterId != null) {
            val currentIdx = snap.queueOrderIds.indexOf(afterId)
            val pendingSet = scopedPending.map { it.id }.toSet()
            if (currentIdx >= 0) {
                for (i in (currentIdx + 1) until snap.queueOrderIds.size) {
                    val candidate = snap.queueOrderIds[i]
                    if (candidate in pendingSet) return candidate
                }
            }
        }
        return scopedPending.first().id
    }

    private fun completeQueueSession() {
        stopCountdown()
        val snap = queueSnapshot.value
        if (snap.sessionStartedAt > 0L) {
            persistSessionLog(snap)
        }
        queueSnapshot.value = snap.copy(
            phase = QueuePhase.COMPLETED,
            remainingSeconds = 0,
            totalDelaySeconds = 0
        )
        emitMessage("Queue complete! Summary saved to History.")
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
    }

    private fun emitMessage(message: String) {
        _events.tryEmit(message)
    }

    override fun onCleared() {
        stopCountdown()
        super.onCleared()
    }

    private data class DataBundle(
        val contacts: List<ContactEntity>,
        val groups: List<ContactGroupEntity>,
        val templates: List<MessageTemplateEntity>,
        val logs: List<DispatchLogEntity>,
        val prefs: com.example.data.AppPreferences
    )

    private data class ControlBundle(
        val tab: AppTab,
        val query: String,
        val filter: ContactStatus?,
        val queue: QueueSnapshot,
        val override: String
    )
}
