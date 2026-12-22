package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.ContactEntity
import com.example.data.MessageTemplateEntity
import com.example.ui.components.ContactEditorSheet
import com.example.ui.components.CsvFormatGuideDialog
import com.example.ui.components.GroupManagerSheet
import com.example.ui.components.SettingsSheet
import com.example.ui.components.TemplateEditorSheet
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.screens.TemplatesScreen
import com.example.ui.state.AppTab
import com.example.ui.state.WaveSendViewModel

private data class NavDestination(
    val tab: AppTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaveSendApp(
    viewModel: WaveSendViewModel = viewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showContactEditor by remember { mutableStateOf(false) }
    var editingContact by remember { mutableStateOf<ContactEntity?>(null) }

    var showGroupManager by remember { mutableStateOf(false) }

    var showTemplateEditor by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<MessageTemplateEntity?>(null) }

    var showSettings by remember { mutableStateOf(false) }
    var showCsvGuide by remember { mutableStateOf(false) }

    // Zero-permission SAF document picker for CSV / TXT files
    val csvPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCsvFromUri(context, uri, state.preferences.selectedGroupId)
        }
    }

    val openCsvPicker: () -> Unit = {
        csvPickerLauncher.launch(
            arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")
        )
    }

    // Collect toast/snackbar events from ViewModel
    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    // Return to Queue tab when pressing system Back from secondary tabs
    BackHandler(enabled = state.selectedTab != AppTab.QUEUE) {
        viewModel.selectTab(AppTab.QUEUE)
    }

    val destinations = remember {
        listOf(
            NavDestination(
                tab = AppTab.QUEUE,
                label = "Queue",
                selectedIcon = Icons.AutoMirrored.Filled.Send,
                unselectedIcon = Icons.AutoMirrored.Outlined.Send
            ),
            NavDestination(
                tab = AppTab.CONTACTS,
                label = "Contacts",
                selectedIcon = Icons.Filled.Contacts,
                unselectedIcon = Icons.Outlined.Contacts
            ),
            NavDestination(
                tab = AppTab.TEMPLATES,
                label = "Templates",
                selectedIcon = Icons.Filled.Description,
                unselectedIcon = Icons.Outlined.Description
            ),
            NavDestination(
                tab = AppTab.HISTORY,
                label = "History",
                selectedIcon = Icons.Filled.History,
                unselectedIcon = Icons.Outlined.History
            )
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Waves,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when (state.selectedTab) {
                                    AppTab.QUEUE -> stringResource(R.string.app_name)
                                    AppTab.CONTACTS -> "Contacts"
                                    AppTab.TEMPLATES -> "Templates"
                                    AppTab.HISTORY -> "History"
                                },
                                style = MaterialTheme.typography.headlineMedium
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showSettings = true },
                            modifier = Modifier.testTag("settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.cd_settings)
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        destinations.forEach { dest ->
                            val selected = state.selectedTab == dest.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    if (dest.tab == AppTab.QUEUE && state.pendingInScope > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge { Text(state.pendingInScope.toString()) }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.label
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    }
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_${dest.tab.name.lowercase()}")
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                when (state.selectedTab) {
                    AppTab.CONTACTS -> {
                        ExtendedFloatingActionButton(
                            onClick = {
                                editingContact = null
                                showContactEditor = true
                            },
                            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                            text = { Text(stringResource(R.string.action_add_contact)) },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.testTag("fab_add_contact")
                        )
                    }
                    AppTab.TEMPLATES -> {
                        ExtendedFloatingActionButton(
                            onClick = {
                                editingTemplate = null
                                showTemplateEditor = true
                            },
                            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                            text = { Text(stringResource(R.string.action_new_template)) },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.testTag("fab_add_template")
                        )
                    }
                    else -> Unit
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        Spacer(modifier = Modifier.weight(0.1f))
                        destinations.forEach { dest ->
                            val selected = state.selectedTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    if (dest.tab == AppTab.QUEUE && state.pendingInScope > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge { Text(state.pendingInScope.toString()) }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.label
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    }
                                },
                                label = { Text(dest.label) }
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    Crossfade(
                        targetState = state.selectedTab,
                        label = "tabTransition"
                    ) { tab ->
                        when (tab) {
                            AppTab.QUEUE -> QueueScreen(
                                state = state,
                                onSelectGroup = viewModel::selectGroupFilter,
                                onSelectTemplate = viewModel::selectTemplate,
                                onQuickMessageChange = viewModel::updateQuickMessage,
                                onStartQueue = viewModel::startQueue,
                                onOpenActive = { viewModel.openActiveContact(context) },
                                onMarkActiveSent = {
                                    viewModel.markActiveAndAdvance(com.example.data.ContactStatus.SENT)
                                },
                                onSkipActive = {
                                    viewModel.markActiveAndAdvance(com.example.data.ContactStatus.SKIPPED)
                                },
                                onMarkActiveFailed = {
                                    viewModel.markActiveAndAdvance(com.example.data.ContactStatus.FAILED)
                                },
                                onPauseQueue = viewModel::pauseQueue,
                                onResumeQueue = viewModel::resumeQueue,
                                onStopQueue = viewModel::stopQueue,
                                onJumpToContact = viewModel::jumpToContact,
                                onResetQueue = viewModel::resetStatusesForCurrentScope,
                                onImportCsv = openCsvPicker,
                                onGoToTemplates = { viewModel.selectTab(AppTab.TEMPLATES) }
                            )

                            AppTab.CONTACTS -> ContactsScreen(
                                state = state,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onSelectGroup = viewModel::selectGroupFilter,
                                onSelectStatusFilter = viewModel::setStatusFilter,
                                onImportCsv = openCsvPicker,
                                onAddContact = {
                                    editingContact = null
                                    showContactEditor = true
                                },
                                onManageGroups = { showGroupManager = true },
                                onShowCsvHelp = { showCsvGuide = true },
                                onEditContact = { contact ->
                                    editingContact = contact
                                    showContactEditor = true
                                },
                                onDeleteContact = viewModel::deleteContact,
                                onLaunchContact = { contact ->
                                    viewModel.launchSingleContact(context, contact)
                                }
                            )

                            AppTab.TEMPLATES -> TemplatesScreen(
                                state = state,
                                onCreateTemplate = {
                                    editingTemplate = null
                                    showTemplateEditor = true
                                },
                                onAddStarters = viewModel::addStarterTemplates,
                                onEditTemplate = { tpl ->
                                    editingTemplate = tpl
                                    showTemplateEditor = true
                                },
                                onDuplicateTemplate = viewModel::duplicateTemplate,
                                onDeleteTemplate = viewModel::deleteTemplate,
                                onUseTemplate = viewModel::useTemplateInQueue
                            )

                            AppTab.HISTORY -> HistoryScreen(
                                state = state,
                                onClearHistory = viewModel::clearHistory
                            )
                        }
                    }
                }
            }
        }
    }

    if (showContactEditor) {
        ContactEditorSheet(
            editing = editingContact,
            groups = state.groups,
            defaultGroupId = state.preferences.selectedGroupId,
            onSave = viewModel::saveContact,
            onDismiss = { showContactEditor = false }
        )
    }

    if (showGroupManager) {
        GroupManagerSheet(
            groups = state.groups,
            contacts = state.contacts,
            onCreateGroup = viewModel::createGroup,
            onRenameGroup = viewModel::renameGroup,
            onDeleteGroup = viewModel::deleteGroup,
            onDismiss = { showGroupManager = false }
        )
    }

    if (showTemplateEditor) {
        TemplateEditorSheet(
            editing = editingTemplate,
            onSave = viewModel::saveTemplate,
            onDismiss = { showTemplateEditor = false }
        )
    }

    if (showSettings) {
        SettingsSheet(
            preferences = state.preferences,
            onSavePreferences = viewModel::updatePreferences,
            onResetAllStatuses = viewModel::resetStatusesForCurrentScope,
            onDeleteAllContacts = viewModel::deleteAllContacts,
            onDismiss = { showSettings = false }
        )
    }

    if (showCsvGuide) {
        CsvFormatGuideDialog(onDismiss = { showCsvGuide = false })
    }
}
