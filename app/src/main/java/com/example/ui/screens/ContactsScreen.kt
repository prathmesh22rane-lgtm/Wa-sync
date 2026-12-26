package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GroupWork
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ContactEntity
import com.example.data.ContactStatus
import com.example.ui.components.ContactMonogram
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusBadge
import com.example.ui.state.WaveSendUiState
import com.example.ui.theme.MonoFontFamily
import com.example.util.ExtraFieldsCodec
import com.example.util.PhoneFormatter

@Composable
fun ContactsScreen(
    state: WaveSendUiState,
    onSearchQueryChange: (String) -> Unit,
    onSelectGroup: (Long?) -> Unit,
    onSelectStatusFilter: (ContactStatus?) -> Unit,
    onImportCsv: () -> Unit,
    onAddContact: () -> Unit,
    onManageGroups: () -> Unit,
    onShowCsvHelp: () -> Unit,
    onEditContact: (ContactEntity) -> Unit,
    onDeleteContact: (ContactEntity) -> Unit,
    onLaunchContact: (ContactEntity) -> Unit,
    onToggleOptOut: (ContactEntity) -> Unit = {},
    onPasteList: () -> Unit = {},
    onPickPhoneContacts: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Action Bar: Import Excel/CSV/VCF + Groups + Help
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onImportCsv,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("import_csv_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.UploadFile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_import_csv))
                        }
                        OutlinedButton(
                            onClick = onManageGroups,
                            modifier = Modifier.testTag("manage_groups_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GroupWork,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_manage_groups))
                        }
                        IconButton(
                            onClick = onShowCsvHelp,
                            modifier = Modifier.testTag("csv_help_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.HelpOutline,
                                contentDescription = stringResource(R.string.cd_help_csv),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onPasteList,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("paste_list_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Paste List", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onPickPhoneContacts,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("phone_contacts_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Contacts,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Phone Contacts", maxLines = 1)
                        }
                    }
                }
            }

            if (state.contacts.isEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    EmptyStateCard(
                        title = stringResource(R.string.empty_contacts_title),
                        body = stringResource(R.string.empty_contacts_body),
                        illustrationRes = R.drawable.img_empty_contacts,
                        illustrationContentDescription = stringResource(R.string.cd_empty_contacts_art),
                        primaryActionLabel = stringResource(R.string.action_import_csv),
                        onPrimaryAction = onImportCsv,
                        secondaryActionLabel = stringResource(R.string.action_add_contact),
                        onSecondaryAction = onAddContact
                    )
                }
            } else {
                // Search field
                item {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text("Search name, phone, or notes...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = if (state.searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.cd_clear_search)
                                    )
                                }
                            }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contacts_search_input")
                    )
                }

                // Group chips
                if (state.groups.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = state.preferences.selectedGroupId == null,
                                onClick = { onSelectGroup(null) },
                                label = { Text("All (${state.contacts.size})") }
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

                // Status chips
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = state.contactStatusFilter == null,
                            onClick = { onSelectStatusFilter(null) },
                            label = { Text("Any Status") }
                        )
                        ContactStatus.entries.forEach { status ->
                            FilterChip(
                                selected = state.contactStatusFilter == status,
                                onClick = {
                                    onSelectStatusFilter(
                                        if (state.contactStatusFilter == status) null else status
                                    )
                                },
                                label = { Text(status.label) }
                            )
                        }
                    }
                }

                val filtered = state.filteredContacts
                if (filtered.isEmpty()) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No contacts match your current search or filter.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { contact ->
                        ContactListCard(
                            contact = contact,
                            groupName = state.groupNameFor(contact.groupId),
                            onLaunch = { onLaunchContact(contact) },
                            onToggleOptOut = { onToggleOptOut(contact) },
                            onEdit = { onEditContact(contact) },
                            onDelete = { onDeleteContact(contact) }
                        )
                    }
                }
            }

            // Bottom clearance for FAB
            item { Spacer(modifier = Modifier.height(80.dp)) }
        }
    }
}

@Composable
private fun ContactListCard(
    contact: ContactEntity,
    groupName: String?,
    onLaunch: () -> Unit,
    onToggleOptOut: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val extraSummary = ExtraFieldsCodec.formatSummary(contact.extraFields)
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(end = 8.dp)
            ) {
                ContactMonogram(name = contact.name, size = 44.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = contact.name,
                        style = MaterialTheme.typography.titleMedium,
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

            if (!groupName.isNullOrBlank() || contact.notes.isNotBlank() || extraSummary.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!groupName.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = groupName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (contact.notes.isNotBlank()) {
                            Text(
                                text = contact.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (extraSummary.isNotBlank()) {
                        Text(
                            text = extraSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.TextButton(onClick = onToggleOptOut) {
                    Text(
                        text = if (contact.contactStatus == ContactStatus.OPTED_OUT) "Restore" else "DND",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = onLaunch,
                    enabled = contact.contactStatus != ContactStatus.OPTED_OUT
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = stringResource(R.string.cd_open_whatsapp),
                        tint = if (contact.contactStatus == ContactStatus.OPTED_OUT) {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        } else MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.cd_edit)
                    )
                }
                IconButton(onClick = onDelete) {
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
