package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ContactGroupEntity
import com.example.ui.theme.MonoFontFamily
import com.example.util.DeviceContactItem
import com.example.util.ImportedContactRow
import com.example.util.PhoneContactsLoader
import com.example.util.PhoneFormatter
import com.example.util.SmartTextExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartPasteImportSheet(
    groups: List<ContactGroupEntity>,
    defaultGroupId: Long?,
    onImport: (rows: List<ImportedContactRow>, targetGroupId: Long?, newGroupName: String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var rawText by remember { mutableStateOf("") }
    var selectedGroupId by remember(defaultGroupId) { mutableStateOf(defaultGroupId) }
    var newGroupName by remember { mutableStateOf("") }

    val extracted = remember(rawText) { SmartTextExtractor.extract(rawText) }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Smart Paste List",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Paste copied group member text, names, or phone numbers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_close))
                }
            }

            OutlinedButton(
                onClick = {
                    val clip = clipboard.getText()?.text.orEmpty()
                    if (clip.isNotBlank()) {
                        rawText = if (rawText.isBlank()) clip else "$rawText\n$clip"
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Paste from Clipboard")
            }

            OutlinedTextField(
                value = rawText,
                onValueChange = { rawText = it },
                placeholder = {
                    Text("Example:\nRahul Patil - +91 98765 43210\nSneha Kulkarni, 9822334455\n+91 97654 32109")
                },
                minLines = 4,
                maxLines = 8,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("smart_paste_input")
            )

            // Live Extraction Preview
            Surface(
                color = if (extracted.isNotEmpty()) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (extracted.isEmpty()) "No valid phone numbers detected yet."
                        else "Detected ${extracted.size} unique contact(s)",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (extracted.isNotEmpty()) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (extracted.isNotEmpty()) {
                        val previewText = extracted.take(4).joinToString("\n") { row ->
                            val label = row.name.ifBlank { "No name" }
                            "• $label  —  ${PhoneFormatter.formatDisplay(row.phone)}"
                        }
                        val more = if (extracted.size > 4) "\n...and ${extracted.size - 4} more" else ""
                        Text(
                            text = previewText + more,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                        )
                    }
                }
            }

            GroupTargetSelector(
                groups = groups,
                selectedGroupId = selectedGroupId,
                newGroupName = newGroupName,
                onSelectGroup = {
                    selectedGroupId = it
                    if (it != null) newGroupName = ""
                },
                onNewGroupNameChange = {
                    newGroupName = it
                    if (it.isNotBlank()) selectedGroupId = null
                }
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
                        onImport(extracted, selectedGroupId, newGroupName)
                        onDismiss()
                    },
                    enabled = extracted.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("smart_paste_import_button")
                ) {
                    Text("Import (${extracted.size})")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneContactsPickerSheet(
    groups: List<ContactGroupEntity>,
    defaultGroupId: Long?,
    onImport: (rows: List<ImportedContactRow>, targetGroupId: Long?, newGroupName: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isLoading by remember { mutableStateOf(true) }
    var contacts by remember { mutableStateOf<List<DeviceContactItem>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedGroupId by remember(defaultGroupId) { mutableStateOf(defaultGroupId) }
    var newGroupName by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        contacts = withContext(Dispatchers.IO) {
            PhoneContactsLoader.loadDeviceContacts(context)
        }
        isLoading = false
    }

    val filtered = remember(contacts, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) contacts
        else contacts.filter {
            it.name.lowercase().contains(q) || it.phone.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Phone Contacts",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Select saved contacts (e.g. group members) to add safely.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_close))
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search saved contacts...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${selectedKeys.size} selected of ${contacts.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row {
                    TextButton(
                        onClick = { selectedKeys = selectedKeys + filtered.map { it.key } },
                        enabled = filtered.isNotEmpty()
                    ) { Text("Select All") }
                    TextButton(
                        onClick = { selectedKeys = emptySet() },
                        enabled = selectedKeys.isNotEmpty()
                    ) { Text("Clear") }
                }
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No matching contacts found on this phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.key }) { item ->
                        val checked = item.key in selectedKeys
                        Surface(
                            color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedKeys = if (checked) selectedKeys - item.key else selectedKeys + item.key
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        selectedKeys = if (it) selectedKeys + item.key else selectedKeys - item.key
                                    }
                                )
                                ContactMonogram(name = item.name, size = 34.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = PhoneFormatter.formatDisplay(item.phone),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            GroupTargetSelector(
                groups = groups,
                selectedGroupId = selectedGroupId,
                newGroupName = newGroupName,
                onSelectGroup = {
                    selectedGroupId = it
                    if (it != null) newGroupName = ""
                },
                onNewGroupNameChange = {
                    newGroupName = it
                    if (it.isNotBlank()) selectedGroupId = null
                }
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
                        val rows = contacts
                            .filter { it.key in selectedKeys }
                            .map { ImportedContactRow(name = it.name, phone = it.phone) }
                        onImport(rows, selectedGroupId, newGroupName)
                        onDismiss()
                    },
                    enabled = selectedKeys.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("phone_contacts_import_button")
                ) {
                    Text("Import (${selectedKeys.size})")
                }
            }
        }
    }
}

@Composable
private fun GroupTargetSelector(
    groups: List<ContactGroupEntity>,
    selectedGroupId: Long?,
    newGroupName: String,
    onSelectGroup: (Long?) -> Unit,
    onNewGroupNameChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Save into group",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (groups.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedGroupId == null && newGroupName.isBlank(),
                    onClick = { onSelectGroup(null) },
                    label = { Text(stringResource(R.string.label_ungrouped)) }
                )
                groups.forEach { group ->
                    FilterChip(
                        selected = selectedGroupId == group.id && newGroupName.isBlank(),
                        onClick = { onSelectGroup(group.id) },
                        label = { Text(group.name) }
                    )
                }
            }
        }
        OutlinedTextField(
            value = newGroupName,
            onValueChange = onNewGroupNameChange,
            label = { Text("Or create new group (optional)") },
            placeholder = { Text("e.g. Society Group, Customers") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
