package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ContactEntity
import com.example.data.ContactStatus
import com.example.data.MessageTemplateEntity
import com.example.ui.components.ContactMonogram
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MetricPill
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.state.QueuePhase
import com.example.ui.state.WaveSendUiState
import com.example.ui.theme.MonoFontFamily
import com.example.util.AntiSpamPolicy
import com.example.util.PhoneFormatter
import com.example.util.WhatsAppLauncher

@Composable
fun QueueScreen(
    state: WaveSendUiState,
    onSelectGroup: (Long?) -> Unit,
    onSelectTemplate: (MessageTemplateEntity) -> Unit,
    onQuickMessageChange: (String) -> Unit,
    onStartQueue: () -> Unit,
    onOpenActive: () -> Unit,
    onMarkActiveSent: () -> Unit,
    onSkipActive: () -> Unit,
    onMarkActiveFailed: () -> Unit,
    onPauseQueue: () -> Unit,
    onResumeQueue: () -> Unit,
    onStopQueue: () -> Unit,
    onJumpToContact: (ContactEntity) -> Unit,
    onResetQueue: () -> Unit,
    onImportCsv: () -> Unit,
    onGoToTemplates: () -> Unit,
    onSkipCooldown: () -> Unit = {},
    onToggleNativeScheduleMode: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val total = state.totalInScope
    val completed = state.sentInScope + state.openedInScope + state.skippedInScope + state.failedInScope
    val progress = if (total > 0) (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = spring(stiffness = 280f),
        label = "queueProgress"
    )

    val upcoming = state.scopedContacts.filter { it.contactStatus == ContactStatus.PENDING }
    val safety = state.safetyStatus
    val prefs = state.preferences
    val scheduleTimeLabel = AntiSpamPolicy.formatTime(prefs.nativeScheduleHour, prefs.nativeScheduleMinute)
    val tonightBatchSize = AntiSpamPolicy.computeBatchLimit(
        pendingCount = upcoming.size,
        dailyLimit = prefs.dailySendLimit,
        sentToday = prefs.todaySentCount
    )

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                QueueHeroCard(
                    state = state,
                    animatedProgress = animatedProgress,
                    completed = completed,
                    total = total,
                    onStartQueue = onStartQueue,
                    onPauseQueue = onPauseQueue,
                    onResumeQueue = onResumeQueue,
                    onStopQueue = onStopQueue,
                    onResetQueue = onResetQueue
                )
            }

            // Send Mode Switcher (Instant Send vs Night Schedule via WhatsApp native scheduler)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !prefs.nativeScheduleModeEnabled,
                        onClick = { onToggleNativeScheduleMode(false) },
                        label = { Text("Send Now") },
                        modifier = Modifier.testTag("mode_instant_chip")
                    )
                    FilterChip(
                        selected = prefs.nativeScheduleModeEnabled,
                        onClick = { onToggleNativeScheduleMode(true) },
                        label = { Text("Schedule $scheduleTimeLabel") },
                        modifier = Modifier.testTag("mode_night_schedule_chip")
                    )
                }
            }

            // Metrics strip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricPill(
                        label = stringResource(R.string.label_pending),
                        value = state.pendingInScope.toString(),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    MetricPill(
                        label = stringResource(R.string.label_opened),
                        value = state.openedInScope.toString(),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    MetricPill(
                        label = stringResource(R.string.label_sent),
                        value = state.sentInScope.toString(),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    MetricPill(
                        label = stringResource(R.string.label_skipped),
                        value = (state.skippedInScope + state.failedInScope).toString(),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Anti-Spam Safety / Night Batch Strip
            item {
                val warningActive = safety.isDailyLimitReached || (!prefs.nativeScheduleModeEnabled && !safety.isWithinSafeHours)
                Surface(
                    color = if (warningActive) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = if (warningActive) MaterialTheme.colorScheme.onTertiaryContainer
                            else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (prefs.nativeScheduleModeEnabled) {
                                if (safety.isDailyLimitReached) {
                                    "Night Batch done today (${safety.sentToday}/${safety.dailyLimit}). Screen can sleep — next batch tomorrow!"
                                } else {
                                    "Night Batch: $tonightBatchSize ready for $scheduleTimeLabel (${safety.sentToday}/${safety.dailyLimit} today) • Phone stays awake until done, then sleeps."
                                }
                            } else {
                                buildString {
                                    append("Safe Shield: Today ${safety.sentToday}/${safety.dailyLimit}")
                                    append(" • Break in ${safety.messagesUntilCooldown} msgs")
                                    if (safety.isDailyLimitReached) {
                                        append(" (Daily limit reached)")
                                    } else if (!safety.isWithinSafeHours) {
                                        append(" (Outside ${AntiSpamPolicy.formatHour(safety.safeHourStart)}–${AntiSpamPolicy.formatHour(safety.safeHourEnd)})")
                                    }
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (warningActive) MaterialTheme.colorScheme.onTertiaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Audience Group Selector
            if (state.groups.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(title = "Audience")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = state.preferences.selectedGroupId == null,
                                onClick = { onSelectGroup(null) },
                                label = {
                                    Text("All (${state.contacts.size})")
                                }
                            )
                            state.groups.forEach { group ->
                                val count = state.contacts.count { it.groupId == group.id }
                                FilterChip(
                                    selected = state.preferences.selectedGroupId == group.id,
                                    onClick = { onSelectGroup(group.id) },
                                    label = { Text("${group.name} ($count)") }
                                )
                            }
                        }
                    }
                }
            }

            // Empty state if no contacts imported yet
            if (state.contacts.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = stringResource(R.string.empty_queue_title),
                        body = stringResource(R.string.empty_queue_body),
                        illustrationRes = R.drawable.img_empty_contacts,
                        illustrationContentDescription = stringResource(R.string.cd_empty_contacts_art),
                        primaryActionLabel = stringResource(R.string.action_import_csv),
                        onPrimaryAction = onImportCsv,
                        secondaryActionLabel = "Templates",
                        onSecondaryAction = onGoToTemplates
                    )
                }
            } else {
                // Message Template Picker + Quick Edit
                item {
                    MessageComposerCard(
                        templates = state.templates,
                        selectedTemplate = state.selectedTemplate,
                        messageText = state.effectiveMessageBody,
                        onSelectTemplate = onSelectTemplate,
                        onMessageChange = onQuickMessageChange,
                        onManageTemplates = onGoToTemplates
                    )
                }

                // Active Recipient Spotlight
                val active = state.activeContact
                if (active != null && state.queue.phase != QueuePhase.COMPLETED) {
                    item {
                        ActiveRecipientCard(
                            contact = active,
                            groupName = state.groupNameFor(active.groupId),
                            messageBody = state.effectiveMessageBody,
                            phase = state.queue.phase,
                            remainingSeconds = state.queue.remainingSeconds,
                            totalDelaySeconds = state.queue.totalDelaySeconds,
                            nativeScheduleMode = prefs.nativeScheduleModeEnabled,
                            nativeScheduleTimeLabel = scheduleTimeLabel,
                            onOpenChat = onOpenActive,
                            onMarkSent = onMarkActiveSent,
                            onSkip = onSkipActive,
                            onMarkFailed = onMarkActiveFailed,
                            onSkipCooldown = onSkipCooldown
                        )
                    }
                } else if (state.queue.phase == QueuePhase.COMPLETED) {
                    item {
                        CompletedBannerCard(
                            sent = state.queue.sessionSentCount,
                            opened = state.queue.sessionOpenedCount,
                            skipped = state.queue.sessionSkippedCount,
                            failed = state.queue.sessionFailedCount,
                            onReset = onResetQueue
                        )
                    }
                }

                // Upcoming Queue List
                if (upcoming.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "Up Next",
                            subtitle = "${upcoming.size} pending in queue",
                            trailing = {
                                TextButton(onClick = onResetQueue) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Reset")
                                }
                            }
                        )
                    }
                    items(upcoming, key = { it.id }) { contact ->
                        val isCurrent = contact.id == state.activeContact?.id
                        QueueRecipientRow(
                            contact = contact,
                            groupName = state.groupNameFor(contact.groupId),
                            isCurrent = isCurrent,
                            onClick = { onJumpToContact(contact) }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun QueueHeroCard(
    state: WaveSendUiState,
    animatedProgress: Float,
    completed: Int,
    total: Int,
    onStartQueue: () -> Unit,
    onPauseQueue: () -> Unit,
    onResumeQueue: () -> Unit,
    onStopQueue: () -> Unit,
    onResetQueue: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_queue_hero),
                contentDescription = stringResource(R.string.cd_queue_hero_art),
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color(0xD9063324),
                                Color(0xB3094E38),
                                Color(0x880B6E4F)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = (state.selectedGroup?.name ?: "ALL CONTACTS").uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB5F5D8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val headline = when (state.queue.phase) {
                            QueuePhase.IDLE -> "Ready to dispatch"
                            QueuePhase.READY_TO_SEND -> "Recipient queued"
                            QueuePhase.COUNTDOWN -> "Pacing next send"
                            QueuePhase.COOLDOWN -> "Anti-spam break"
                            QueuePhase.PAUSED -> "Queue paused"
                            QueuePhase.COMPLETED -> "Session complete"
                        }
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Timer,
                                contentDescription = null,
                                tint = Color(0xFFCFF3E2),
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (state.preferences.nativeScheduleModeEnabled) {
                                    val t = AntiSpamPolicy.formatTime(
                                        state.preferences.nativeScheduleHour,
                                        state.preferences.nativeScheduleMinute
                                    )
                                    "Night Batch $t • ${state.preferences.nativeScheduleDelaySeconds}s gap • Wake until done"
                                } else {
                                    "Delay ${state.preferences.minDelaySeconds}–${state.preferences.maxDelaySeconds}s • ${state.preferences.targetApp.label}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFE3FBF0)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(74.dp)) {
                        CircularProgressIndicator(
                            progress = { 1f },
                            color = Color.White.copy(alpha = 0.22f),
                            strokeWidth = 6.dp,
                            trackColor = Color.Transparent,
                            modifier = Modifier.fillMaxSize()
                        )
                        CircularProgressIndicator(
                            progress = { animatedProgress },
                            color = Color(0xFF9BF0C7),
                            strokeWidth = 6.dp,
                            strokeCap = StrokeCap.Round,
                            trackColor = Color.Transparent,
                            modifier = Modifier.fillMaxSize()
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "$completed/$total",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color.White
                            )
                            Text(
                                text = "done",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFCFF3E2)
                            )
                        }
                    }
                }

                // Primary hero control row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (state.queue.phase) {
                        QueuePhase.IDLE, QueuePhase.COMPLETED -> {
                            Button(
                                onClick = if (state.pendingInScope == 0 && state.totalInScope > 0) onResetQueue else onStartQueue,
                                enabled = state.totalInScope > 0,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFFFFFFF),
                                    contentColor = Color(0xFF074E38)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("start_queue_button")
                            ) {
                                Icon(
                                    imageVector = if (state.pendingInScope == 0 && state.totalInScope > 0)
                                        Icons.Outlined.Refresh else Icons.Outlined.PlayArrow,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        state.pendingInScope == 0 && state.totalInScope > 0 ->
                                            stringResource(R.string.action_reset_all)
                                        state.preferences.nativeScheduleModeEnabled -> {
                                            val t = AntiSpamPolicy.formatTime(
                                                state.preferences.nativeScheduleHour,
                                                state.preferences.nativeScheduleMinute
                                            )
                                            "Start $t Batch"
                                        }
                                        else -> stringResource(R.string.action_start_queue)
                                    }
                                )
                            }
                        }
                        QueuePhase.PAUSED -> {
                            Button(
                                onClick = onResumeQueue,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color(0xFF074E38)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("resume_queue_button")
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_resume))
                            }
                            OutlinedButton(
                                onClick = onStopQueue,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                            ) {
                                Icon(Icons.Outlined.Stop, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.action_stop))
                            }
                        }
                        QueuePhase.READY_TO_SEND, QueuePhase.COUNTDOWN, QueuePhase.COOLDOWN -> {
                            Button(
                                onClick = onPauseQueue,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color(0xFF074E38)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pause_queue_button")
                            ) {
                                Icon(Icons.Outlined.Pause, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_pause))
                            }
                            OutlinedButton(
                                onClick = onStopQueue,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                            ) {
                                Icon(Icons.Outlined.Stop, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.action_stop))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageComposerCard(
    templates: List<MessageTemplateEntity>,
    selectedTemplate: MessageTemplateEntity?,
    messageText: String,
    onSelectTemplate: (MessageTemplateEntity) -> Unit,
    onMessageChange: (String) -> Unit,
    onManageTemplates: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionHeader(
                title = "Message",
                subtitle = selectedTemplate?.title ?: "Custom quick text",
                trailing = {
                    TextButton(onClick = onManageTemplates) {
                        Icon(
                            imageVector = Icons.Outlined.Description,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Library")
                    }
                }
            )

            if (templates.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    templates.forEach { tpl ->
                        FilterChip(
                            selected = selectedTemplate?.id == tpl.id,
                            onClick = { onSelectTemplate(tpl) },
                            label = { Text(tpl.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = messageText,
                onValueChange = onMessageChange,
                placeholder = { Text("Hi {first_name}, reaching out with a quick update...") },
                supportingText = { Text("Supports {name}, {first_name}, {phone}, {group}, Excel columns, & {Namaskar|Hi|Hello}") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("queue_message_input")
            )
        }
    }
}

@Composable
private fun ActiveRecipientCard(
    contact: ContactEntity,
    groupName: String?,
    messageBody: String,
    phase: QueuePhase,
    remainingSeconds: Int,
    totalDelaySeconds: Int,
    nativeScheduleMode: Boolean = false,
    nativeScheduleTimeLabel: String = "10:00 AM",
    onOpenChat: () -> Unit,
    onMarkSent: () -> Unit,
    onSkip: () -> Unit,
    onMarkFailed: () -> Unit,
    onSkipCooldown: () -> Unit = {}
) {
    val rendered = if (messageBody.isBlank()) {
        "Add a message above to preview what will be sent."
    } else {
        WhatsAppLauncher.renderTemplate(messageBody, contact, groupName)
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ContactMonogram(name = contact.name, size = 48.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (nativeScheduleMode) "SCHEDULE FOR $nativeScheduleTimeLabel" else "ACTIVE RECIPIENT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = contact.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = PhoneFormatter.formatDisplay(contact.phone),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusBadge(status = contact.contactStatus)
            }

            if (nativeScheduleMode) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "In WhatsApp: long-press Send → pick $nativeScheduleTimeLabel → press Back. Phone sleeps once tonight's batch completes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Countdown / Anti-spam cooldown banner
            val isCooldown = phase == QueuePhase.COOLDOWN && remainingSeconds > 0
            val isCountingPhase = (phase == QueuePhase.COUNTDOWN || isCooldown) && remainingSeconds > 0
            AnimatedContent(
                targetState = isCountingPhase,
                label = "countdownBanner"
            ) { isCounting ->
                if (isCounting) {
                    val ratio = if (totalDelaySeconds > 0) remainingSeconds.toFloat() / totalDelaySeconds else 0f
                    val timeLabel = if (remainingSeconds >= 60) {
                        val m = remainingSeconds / 60
                        val s = remainingSeconds % 60
                        "${m}m ${s}s"
                    } else "${remainingSeconds}s"
                    Surface(
                        color = if (isCooldown) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
                                CircularProgressIndicator(
                                    progress = { ratio },
                                    color = if (isCooldown) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f),
                                    strokeWidth = 3.5.dp,
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Text(
                                    text = if (remainingSeconds >= 60) "${remainingSeconds / 60}m" else "${remainingSeconds}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isCooldown) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isCooldown) "Anti-spam cooldown: $timeLabel"
                                    else "Next recipient in $timeLabel",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isCooldown) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = if (isCooldown) "Short rest keeps your WhatsApp account safe."
                                    else "Tap Mark Sent to confirm now, or wait to auto-advance.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = (if (isCooldown) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.onPrimaryContainer).copy(alpha = 0.8f)
                                )
                            }
                            if (isCooldown) {
                                TextButton(onClick = onSkipCooldown) {
                                    Text("Continue")
                                }
                            }
                        }
                    }
                }
            }

            // Rendered message bubble preview
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = rendered,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(14.dp)
                )
            }

            Button(
                onClick = onOpenChat,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("open_whatsapp_button")
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.action_open_whatsapp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onMarkSent,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mark_sent_button")
                ) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_mark_sent))
                }
                OutlinedButton(
                    onClick = onSkip,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("skip_contact_button")
                ) {
                    Icon(Icons.Outlined.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("No WA / Next", maxLines = 1)
                }
                IconButton(
                    onClick = onMarkFailed,
                    modifier = Modifier.testTag("mark_failed_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = stringResource(R.string.action_mark_failed),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun CompletedBannerCard(
    sent: Int,
    opened: Int,
    skipped: Int,
    failed: Int,
    onReset: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = "All recipients processed",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = "$sent sent  •  $opened opened  •  $skipped skipped  •  $failed failed",
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
            )
            OutlinedButton(onClick = onReset) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_reset_all))
            }
        }
    }
}

@Composable
private fun QueueRecipientRow(
    contact: ContactEntity,
    groupName: String?,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (isCurrent) 1.5.dp else 1.dp,
            color = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ContactMonogram(name = contact.name, size = 40.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = contact.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(PhoneFormatter.formatDisplay(contact.phone))
                        if (!groupName.isNullOrBlank()) {
                            append(" • ")
                            append(groupName)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StatusBadge(status = contact.contactStatus)
        }
    }
}
