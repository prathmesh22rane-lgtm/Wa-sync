package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GroupWork
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppPreferences
import com.example.data.ContactEntity
import com.example.data.ContactGroupEntity
import com.example.data.MessageTemplateEntity
import com.example.data.RepeatType
import com.example.data.ScheduledCampaignEntity
import com.example.data.TargetApp
import com.example.ui.theme.MonoFontFamily
import com.example.util.AntiSpamPolicy
import com.example.util.PhoneFormatter
import com.example.util.WhatsAppLauncher
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactEditorSheet(
    editing: ContactEntity?,
    groups: List<ContactGroupEntity>,
    defaultGroupId: Long?,
    onSave: (id: Long, name: String, phone: String, groupId: Long?, notes: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var phone by remember(editing) { mutableStateOf(editing?.phone.orEmpty()) }
    var notes by remember(editing) { mutableStateOf(editing?.notes.orEmpty()) }
    var selectedGroupId by remember(editing, defaultGroupId) {
        mutableStateOf(editing?.groupId ?: defaultGroupId)
    }
    var phoneError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editing == null) "Add Contact" else "Edit Contact",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close)
                    )
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Full name") },
                placeholder = { Text("e.g. Maya Patel") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("contact_name_input")
            )

            OutlinedTextField(
                value = phone,
                onValueChange = {
                    phone = it
                    phoneError = null
                },
                label = { Text("Phone number") },
                placeholder = { Text("+1 555 234 5678") },
                isError = phoneError != null,
                supportingText = phoneError?.let { msg -> { Text(msg) } },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = MonoFontFamily),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("contact_phone_input")
            )

            if (groups.isNotEmpty()) {
                Text(
                    text = "Assign to group",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedGroupId == null,
                        onClick = { selectedGroupId = null },
                        label = { Text(stringResource(R.string.label_ungrouped)) }
                    )
                    groups.forEach { group ->
                        FilterChip(
                            selected = selectedGroupId == group.id,
                            onClick = { selectedGroupId = group.id },
                            label = { Text(group.name) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes (optional)") },
                placeholder = { Text("Context, order ID, follow-up date...") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        if (!PhoneFormatter.isValid(phone)) {
                            phoneError = "Enter a valid phone number (7–15 digits)."
                            return@Button
                        }
                        onSave(editing?.id ?: 0L, name, phone, selectedGroupId, notes)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("contact_save_button")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupManagerSheet(
    groups: List<ContactGroupEntity>,
    contacts: List<ContactEntity>,
    onCreateGroup: (String) -> Unit,
    onRenameGroup: (ContactGroupEntity, String) -> Unit,
    onDeleteGroup: (ContactGroupEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newGroupName by remember { mutableStateOf("") }
    var renamingGroup by remember { mutableStateOf<ContactGroupEntity?>(null) }
    var renameText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Manage Groups",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_close))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = newGroupName,
                    onValueChange = { newGroupName = it },
                    label = { Text("New group name") },
                    placeholder = { Text("e.g. Clients, Event RSVPs") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("new_group_input")
                )
                Button(
                    onClick = {
                        if (newGroupName.isNotBlank()) {
                            onCreateGroup(newGroupName)
                            newGroupName = ""
                        }
                    },
                    enabled = newGroupName.isNotBlank(),
                    modifier = Modifier.testTag("create_group_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (groups.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GroupWork,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "No groups yet. Create one above to organize imported CSV lists.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                groups.forEach { group ->
                    val count = contacts.count { it.groupId == group.id }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = group.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (count == 1) "1 contact" else "$count contacts",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    renamingGroup = group
                                    renameText = group.name
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = stringResource(R.string.cd_edit)
                                )
                            }
                            IconButton(onClick = { onDeleteGroup(group) }) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = stringResource(R.string.cd_delete),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (renamingGroup != null) {
        val target = renamingGroup!!
        AlertDialog(
            onDismissRequest = { renamingGroup = null },
            title = { Text("Rename Group") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Group name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (renameText.isNotBlank()) {
                            onRenameGroup(target, renameText)
                        }
                        renamingGroup = null
                    }
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { renamingGroup = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TemplateEditorSheet(
    editing: MessageTemplateEntity?,
    onSave: (id: Long, title: String, content: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember(editing) { mutableStateOf(editing?.title.orEmpty()) }
    var content by remember(editing) { mutableStateOf(editing?.content.orEmpty()) }

    val previewContact = remember {
        ContactEntity(name = "Alex Rivera", phone = "+15551234567")
    }
    val livePreview = remember(content) {
        if (content.isBlank()) "Your personalized message preview appears here."
        else WhatsAppLauncher.renderTemplate(content, previewContact, "VIP List")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editing == null) "New Template" else "Edit Template",
                    style = MaterialTheme.typography.headlineMedium
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_close))
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Template title") },
                placeholder = { Text("e.g. Monthly Check-In") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("template_title_input")
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Tap a tag to insert",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    (WhatsAppLauncher.templateTokens + "{Namaskar|Hello|Hi}").forEach { token ->
                        AssistChip(
                            onClick = {
                                val spacer = if (content.isEmpty() || content.endsWith(" ") || content.endsWith("\n")) "" else " "
                                content = "$content$spacer$token"
                            },
                            label = {
                                Text(
                                    text = token,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text("Message body") },
                placeholder = { Text("Hi {first_name}, ...") },
                minLines = 4,
                maxLines = 8,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("template_body_input")
            )

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "LIVE PREVIEW  •  Alex Rivera (VIP List)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = livePreview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        onSave(editing?.id ?: 0L, title, content)
                        onDismiss()
                    },
                    enabled = title.isNotBlank() && content.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("template_save_button")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    preferences: AppPreferences,
    onSavePreferences: (
        countryCode: String,
        minDelay: Int,
        maxDelay: Int,
        targetApp: TargetApp,
        autoAdvance: Boolean,
        autoMarkSentOnReturn: Boolean,
        dailySendLimit: Int,
        batchSizeBeforeCooldown: Int,
        batchCooldownMinutes: Int,
        safeHoursEnabled: Boolean,
        safeHourStart: Int,
        safeHourEnd: Int,
        keepScreenAwake: Boolean,
        nativeScheduleModeEnabled: Boolean,
        nativeScheduleHour: Int,
        nativeScheduleMinute: Int,
        nativeScheduleDelaySeconds: Int
    ) -> Unit,
    onResetAllStatuses: () -> Unit,
    onDeleteAllContacts: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var countryCode by remember(preferences) { mutableStateOf(preferences.defaultCountryCode) }
    var delayRange by remember(preferences) {
        mutableStateOf(preferences.minDelaySeconds.toFloat()..preferences.maxDelaySeconds.toFloat())
    }
    var targetApp by remember(preferences) { mutableStateOf(preferences.targetApp) }
    var autoAdvance by remember(preferences) { mutableStateOf(preferences.autoAdvanceEnabled) }
    var autoMarkReturn by remember(preferences) { mutableStateOf(preferences.autoMarkSentOnReturn) }
    var keepScreenAwake by remember(preferences) { mutableStateOf(preferences.keepScreenAwake) }
    var nativeScheduleMode by remember(preferences) { mutableStateOf(preferences.nativeScheduleModeEnabled) }
    var nativeScheduleHour by remember(preferences) { mutableStateOf(preferences.nativeScheduleHour) }
    var nativeScheduleMinute by remember(preferences) { mutableStateOf(preferences.nativeScheduleMinute) }
    var nativeScheduleDelay by remember(preferences) { mutableStateOf(preferences.nativeScheduleDelaySeconds.toFloat()) }
    var dailyLimit by remember(preferences) { mutableStateOf(preferences.dailySendLimit.toFloat()) }
    var batchSize by remember(preferences) { mutableStateOf(preferences.batchSizeBeforeCooldown.toFloat()) }
    var cooldownMins by remember(preferences) { mutableStateOf(preferences.batchCooldownMinutes.toFloat()) }
    var safeHoursEnabled by remember(preferences) { mutableStateOf(preferences.safeHoursEnabled) }
    var safeHourRange by remember(preferences) {
        mutableStateOf(preferences.safeHourStart.toFloat()..preferences.safeHourEnd.toFloat())
    }
    var confirmClearContacts by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Automate & Safety",
                    style = MaterialTheme.typography.headlineMedium
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_close))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.label_target_app),
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TargetApp.entries.forEach { app ->
                        FilterChip(
                            selected = targetApp == app,
                            onClick = { targetApp = app },
                            label = { Text(app.label) }
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.label_delay_range),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "${delayRange.start.toInt()}s – ${delayRange.endInclusive.toInt()}s",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                RangeSlider(
                    value = delayRange,
                    onValueChange = { delayRange = it },
                    valueRange = 5f..120f
                )
                Text(
                    text = "Randomized wait between each message to avoid bot-like patterns.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider()
            Text(
                text = "Anti-Spam Safety Shield",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )

            // Daily Limit Slider
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Daily send limit", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${dailyLimit.toInt()} / day",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = dailyLimit,
                    onValueChange = { dailyLimit = it },
                    valueRange = 10f..200f
                )
            }

            // Batch Size & Cooldown Break
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Break after every", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${batchSize.toInt()} msgs",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = batchSize,
                    onValueChange = { batchSize = it },
                    valueRange = 5f..50f
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Cooldown break length", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${cooldownMins.toInt()} min",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = cooldownMins,
                    onValueChange = { cooldownMins = it },
                    valueRange = 1f..20f
                )
            }

            // Safe Hours Window
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Safe sending hours", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = "${AntiSpamPolicy.formatHour(safeHourRange.start.toInt())} – ${AntiSpamPolicy.formatHour(safeHourRange.endInclusive.toInt())}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = safeHoursEnabled,
                        onCheckedChange = { safeHoursEnabled = it }
                    )
                }
                if (safeHoursEnabled) {
                    RangeSlider(
                        value = safeHourRange,
                        onValueChange = { safeHourRange = it },
                        valueRange = 6f..23f
                    )
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_auto_mark_return),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "When you return from WhatsApp after tapping Send, mark Sent and start pacing next contact automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = autoMarkReturn,
                    onCheckedChange = { autoMarkReturn = it }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_auto_advance),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "Run randomized countdown automatically between recipients.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = autoAdvance,
                    onCheckedChange = { autoAdvance = it }
                )
            }

            HorizontalDivider()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Night Schedule (WhatsApp Native)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Prep tonight's daily-limit batch using WhatsApp's built-in scheduled send. Phone stays awake until done, then sleeps.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = nativeScheduleMode,
                        onCheckedChange = { nativeScheduleMode = it }
                    )
                }
                if (nativeScheduleMode) {
                    val timePickerContext = LocalContext.current
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Target send time", style = MaterialTheme.typography.labelLarge)
                        OutlinedButton(
                            onClick = {
                                TimePickerDialog(
                                    timePickerContext,
                                    { _, hourOfDay, minute ->
                                        nativeScheduleHour = hourOfDay
                                        nativeScheduleMinute = minute
                                    },
                                    nativeScheduleHour,
                                    nativeScheduleMinute,
                                    false
                                ).show()
                            }
                        ) {
                            Text(
                                text = AntiSpamPolicy.formatTime(nativeScheduleHour, nativeScheduleMinute),
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily)
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Gap between contacts", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "${nativeScheduleDelay.toInt()}s",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = nativeScheduleDelay,
                            onValueChange = { nativeScheduleDelay = it },
                            valueRange = 2f..20f
                        )
                        Text(
                            text = "In WhatsApp, long-press Send → pick ${AntiSpamPolicy.formatTime(nativeScheduleHour, nativeScheduleMinute)} → press Back.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Keep screen awake during Queue",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "Prevents phone sleep while pacing so Android can auto-open the next WhatsApp chat smoothly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = keepScreenAwake,
                    onCheckedChange = { keepScreenAwake = it }
                )
            }

            val settingsContext = LocalContext.current
            val settingsLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            val powerManager = remember(settingsContext) {
                settingsContext.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
            }
            var isIgnoringBatteryOpt by remember(settingsContext) {
                mutableStateOf(powerManager?.isIgnoringBatteryOptimizations(settingsContext.packageName) ?: true)
            }
            var hasNotifPerm by remember(settingsContext) {
                mutableStateOf(com.example.scheduler.NotificationHelper.hasNotificationPermission(settingsContext))
            }
            androidx.compose.runtime.DisposableEffect(settingsLifecycleOwner, settingsContext) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        isIgnoringBatteryOpt = powerManager?.isIgnoringBatteryOptimizations(settingsContext.packageName) ?: true
                        hasNotifPerm = com.example.scheduler.NotificationHelper.hasNotificationPermission(settingsContext)
                    }
                }
                settingsLifecycleOwner.lifecycle.addObserver(observer)
                onDispose { settingsLifecycleOwner.lifecycle.removeObserver(observer) }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Background battery access",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = if (isIgnoringBatteryOpt) {
                                    "Unrestricted — timer stays alive when screen turns off."
                                } else {
                                    "Restricted — OEM battery saver may stop your timer."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!isIgnoringBatteryOpt) {
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = {
                                    val direct = android.content.Intent(
                                        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        android.net.Uri.parse("package:${settingsContext.packageName}")
                                    )
                                    val fallback = android.content.Intent(
                                        android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
                                    )
                                    runCatching { settingsContext.startActivity(direct) }
                                        .onFailure { runCatching { settingsContext.startActivity(fallback) } }
                                }
                            ) {
                                Text("Allow")
                            }
                        }
                    }
                    if (!hasNotifPerm) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Notifications disabled",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "Enable so WaveSend can show live countdown & Next Ready alerts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = {
                                    val intent = android.content.Intent(
                                        android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
                                    ).putExtra(
                                        android.provider.Settings.EXTRA_APP_PACKAGE,
                                        settingsContext.packageName
                                    )
                                    runCatching { settingsContext.startActivity(intent) }
                                }
                            ) {
                                Text("Enable")
                            }
                        }
                    }
                    Text(
                        text = "Tip: Android blocks opening WhatsApp on a locked screen. For free semi-auto sending, set Phone Settings → Display → Screen timeout to 5–10 min.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = countryCode,
                onValueChange = { countryCode = it.filter { ch -> ch.isDigit() || ch == '+' }.take(5) },
                label = { Text(stringResource(R.string.label_country_code)) },
                placeholder = { Text("e.g. +91") },
                supportingText = { Text("Auto-applied during Excel/CSV import for 10-digit numbers.") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = MonoFontFamily),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth()
            )

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(R.string.msg_whatsapp_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onResetAllStatuses()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Reset Statuses")
                }
                OutlinedButton(
                    onClick = { confirmClearContacts = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Clear Contacts")
                }
            }

            Button(
                onClick = {
                    onSavePreferences(
                        countryCode,
                        delayRange.start.toInt(),
                        delayRange.endInclusive.toInt(),
                        targetApp,
                        autoAdvance,
                        autoMarkReturn,
                        dailyLimit.toInt(),
                        batchSize.toInt(),
                        cooldownMins.toInt(),
                        safeHoursEnabled,
                        safeHourRange.start.toInt(),
                        safeHourRange.endInclusive.toInt(),
                        keepScreenAwake,
                        nativeScheduleMode,
                        nativeScheduleHour,
                        nativeScheduleMinute,
                        nativeScheduleDelay.toInt()
                    )
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_save_button")
            ) {
                Text("Save Settings")
            }
        }
    }

    if (confirmClearContacts) {
        AlertDialog(
            onDismissRequest = { confirmClearContacts = false },
            title = { Text("Clear all contacts?") },
            text = { Text("This removes every imported contact from this device. Your templates, schedules, and dispatch history stay intact.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearContacts = false
                        onDeleteAllContacts()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearContacts = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleEditorSheet(
    editing: ScheduledCampaignEntity?,
    groups: List<ContactGroupEntity>,
    templates: List<MessageTemplateEntity>,
    defaultGroupId: Long?,
    defaultTemplateId: Long?,
    onSave: (
        id: Long,
        title: String,
        groupId: Long?,
        templateId: Long?,
        customMessage: String,
        scheduledAtMillis: Long,
        repeatType: RepeatType
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember(editing) { mutableStateOf(editing?.title.orEmpty()) }
    var selectedGroupId by remember(editing, defaultGroupId) { mutableStateOf(editing?.groupId ?: defaultGroupId) }
    var selectedTemplateId by remember(editing, defaultTemplateId) { mutableStateOf(editing?.templateId ?: defaultTemplateId) }
    var customMessage by remember(editing) { mutableStateOf(editing?.customMessage.orEmpty()) }
    var repeatType by remember(editing) { mutableStateOf(editing?.campaignRepeat ?: RepeatType.ONCE) }
    var scheduledMillis by remember(editing) {
        mutableStateOf(
            editing?.scheduledAtMillis ?: (System.currentTimeMillis() + 30 * 60 * 1000L)
        )
    }

    val formatter = remember { SimpleDateFormat("EEE, dd MMM yyyy • hh:mm a", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editing == null) "Schedule Campaign" else "Edit Schedule",
                    style = MaterialTheme.typography.headlineMedium
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_close))
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Campaign name") },
                placeholder = { Text("e.g. Morning Follow-up") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("schedule_title_input")
            )

            // Date & Time Picker Row
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = formatter.format(Date(scheduledMillis)),
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cal = Calendar.getInstance().apply { timeInMillis = scheduledMillis }
                                DatePickerDialog(
                                    context,
                                    { _, year, month, dayOfMonth ->
                                        cal.set(Calendar.YEAR, year)
                                        cal.set(Calendar.MONTH, month)
                                        cal.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                                        scheduledMillis = cal.timeInMillis
                                    },
                                    cal.get(Calendar.YEAR),
                                    cal.get(Calendar.MONTH),
                                    cal.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Pick Date")
                        }
                        OutlinedButton(
                            onClick = {
                                val cal = Calendar.getInstance().apply { timeInMillis = scheduledMillis }
                                TimePickerDialog(
                                    context,
                                    { _, hourOfDay, minute ->
                                        cal.set(Calendar.HOUR_OF_DAY, hourOfDay)
                                        cal.set(Calendar.MINUTE, minute)
                                        cal.set(Calendar.SECOND, 0)
                                        scheduledMillis = cal.timeInMillis
                                    },
                                    cal.get(Calendar.HOUR_OF_DAY),
                                    cal.get(Calendar.MINUTE),
                                    false
                                ).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Pick Time")
                        }
                    }
                }
            }

            // Repeat Chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Repeat", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RepeatType.entries.forEach { option ->
                        FilterChip(
                            selected = repeatType == option,
                            onClick = { repeatType = option },
                            label = { Text(option.label) }
                        )
                    }
                }
            }

            // Group Chips
            if (groups.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Audience group", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedGroupId == null,
                            onClick = { selectedGroupId = null },
                            label = { Text("All Contacts") }
                        )
                        groups.forEach { g ->
                            FilterChip(
                                selected = selectedGroupId == g.id,
                                onClick = { selectedGroupId = g.id },
                                label = { Text(g.name) }
                            )
                        }
                    }
                }
            }

            // Template Chips
            if (templates.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Message template", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        templates.forEach { tpl ->
                            FilterChip(
                                selected = selectedTemplateId == tpl.id,
                                onClick = { selectedTemplateId = tpl.id },
                                label = { Text(tpl.title) }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = customMessage,
                onValueChange = { customMessage = it },
                label = { Text("Custom override message (optional)") },
                placeholder = { Text("{Namaskar|Hello} {first_name}, ...") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        onSave(
                            editing?.id ?: 0L,
                            title,
                            selectedGroupId,
                            selectedTemplateId,
                            customMessage,
                            scheduledMillis,
                            repeatType
                        )
                        onDismiss()
                    },
                    enabled = title.isNotBlank() && (selectedTemplateId != null || customMessage.isNotBlank()),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("schedule_save_button")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}

@Composable
fun CsvFormatGuideDialog(
    onShareSample: () -> Unit = {},
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Contact Import Guide") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Import contacts directly on your phone using:\n• Excel (.xlsx), CSV, TXT, or vCard (.vcf)\n• Paste List (copied group member numbers/text)\n• Phone Contacts (multi-select saved contacts)",
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Name,Phone,City,Notes\nRahul Patil,+919876543210,Pune,VIP\nSneha Kulkarni,9822334455,Mumbai,Follow up",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Text(
                    text = "Headers (English or Marathi like नाव, नंबर) are auto-detected, extra columns become {city} tags, 10-digit numbers get +91, and duplicates are skipped.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onShareSample) {
                Text("Share Sample")
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Got it") }
        }
    )
}
