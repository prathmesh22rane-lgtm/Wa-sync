package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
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
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Schedule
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.ContactEntity
import com.example.data.MessageTemplateEntity
import com.example.data.ScheduledCampaignEntity
import com.example.scheduler.NotificationHelper
import com.example.ui.components.ContactEditorSheet
import com.example.ui.components.CsvFormatGuideDialog
import com.example.ui.components.GroupManagerSheet
import com.example.ui.components.PhoneContactsPickerSheet
import com.example.ui.components.ScheduleEditorSheet
import com.example.ui.components.SettingsSheet
import com.example.ui.components.SmartPasteImportSheet
import com.example.ui.components.TemplateEditorSheet
import kotlinx.coroutines.launch
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.screens.SchedulesScreen
import com.example.ui.screens.TemplatesScreen
import com.example.ui.state.AppTab
import com.example.ui.state.WaveSendViewModel
import com.example.util.WhatsAppLauncher

private data class NavDestination(
    val tab: AppTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaveSendApp(
    viewModel: WaveSendViewModel = viewModel(),
    pendingCampaignId: Long? = null,
    onConsumePendingCampaign: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showContactEditor by remember { mutableStateOf(false) }
    var editingContact by remember { mutableStateOf<ContactEntity?>(null) }

    var showGroupManager by remember { mutableStateOf(false) }

    var showTemplateEditor by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<MessageTemplateEntity?>(null) }

    var showScheduleEditor by remember { mutableStateOf(false) }
    var editingSchedule by remember { mutableStateOf<ScheduledCampaignEntity?>(null) }

    var showSettings by remember { mutableStateOf(false) }
    var showCsvGuide by remember { mutableStateOf(false) }
    var showSmartPaste by remember { mutableStateOf(false) }
    var showPhoneContactsPicker by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    // Automatically advance queue when returning from WhatsApp and avoid background BAL drops
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.setForeground(true)
                    viewModel.onAppResumed()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.setForeground(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Keep screen awake during active queue so Android does not block next auto-open
    val keepScreenOn = state.preferences.keepScreenAwake && state.queue.phase in listOf(
        com.example.ui.state.QueuePhase.READY_TO_SEND,
        com.example.ui.state.QueuePhase.COUNTDOWN,
        com.example.ui.state.QueuePhase.COOLDOWN
    )
    DisposableEffect(context, keepScreenOn) {
        val window = (context as? android.app.Activity)?.window
        if (keepScreenOn) {
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Handle notification tap for due scheduled campaign
    LaunchedEffect(pendingCampaignId) {
        if (pendingCampaignId != null && pendingCampaignId > 0L) {
            viewModel.launchScheduledCampaign(pendingCampaignId)
            onConsumePendingCampaign()
        }
    }

    // Permission launcher for Android 13+ scheduled campaign alerts
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    // Permission launcher for optional Phone Contacts multi-select picker
    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showPhoneContactsPicker = true
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Contacts permission is needed to pick saved contacts.")
            }
        }
    }

    val openPhoneContactsPicker: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            showPhoneContactsPicker = true
        } else {
            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    // Zero-permission SAF document picker for Excel (.xlsx) / CSV / TXT / vCard (.vcf) files
    val excelCsvPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCsvFromUri(context, uri, state.preferences.selectedGroupId)
        }
    }

    val openImportPicker: () -> Unit = {
        excelCsvPickerLauncher.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel",
                "text/csv",
                "text/comma-separated-values",
                "text/tab-separated-values",
                "text/vcard",
                "text/x-vcard",
                "text/plain",
                "*/*"
            )
        )
    }

    // Collect toast/snackbar events from ViewModel
    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    // Automatically open WhatsApp chat on Start Queue & after each pacing countdown
    LaunchedEffect(Unit) {
        viewModel.autoOpenTrigger.collect { contactId ->
            viewModel.openContactById(context, contactId)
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
                tab = AppTab.SCHEDULES,
                label = "Schedules",
                selectedIcon = Icons.Filled.Schedule,
                unselectedIcon = Icons.Outlined.Schedule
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
                                    AppTab.SCHEDULES -> "Schedules"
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
                            val badgeCount = when (dest.tab) {
                                AppTab.QUEUE -> state.pendingInScope
                                AppTab.SCHEDULES -> state.dueSchedulesCount
                                else -> 0
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    if (badgeCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge { Text(badgeCount.toString()) }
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
                                label = { Text(dest.label, maxLines = 1) },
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
                    AppTab.SCHEDULES -> {
                        ExtendedFloatingActionButton(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !NotificationHelper.hasNotificationPermission(context)
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                editingSchedule = null
                                showScheduleEditor = true
                            },
                            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                            text = { Text(stringResource(R.string.action_new_schedule)) },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.testTag("fab_add_schedule")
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
                            val badgeCount = when (dest.tab) {
                                AppTab.QUEUE -> state.pendingInScope
                                AppTab.SCHEDULES -> state.dueSchedulesCount
                                else -> 0
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    if (badgeCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge { Text(badgeCount.toString()) }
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
                                onStartQueue = { viewModel.startQueue() },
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
                                onImportCsv = openImportPicker,
                                onGoToTemplates = { viewModel.selectTab(AppTab.TEMPLATES) },
                                onSkipCooldown = viewModel::skipCooldownAndContinue,
                                onToggleNativeScheduleMode = viewModel::toggleNativeScheduleMode
                            )

                            AppTab.CONTACTS -> ContactsScreen(
                                state = state,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onSelectGroup = viewModel::selectGroupFilter,
                                onSelectStatusFilter = viewModel::setStatusFilter,
                                onImportCsv = openImportPicker,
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
                                },
                                onToggleOptOut = viewModel::toggleContactOptOut,
                                onPasteList = { showSmartPaste = true },
                                onPickPhoneContacts = openPhoneContactsPicker
                            )

                            AppTab.SCHEDULES -> SchedulesScreen(
                                state = state,
                                onCreateSchedule = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        !NotificationHelper.hasNotificationPermission(context)
                                    ) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    editingSchedule = null
                                    showScheduleEditor = true
                                },
                                onEditSchedule = { campaign ->
                                    editingSchedule = campaign
                                    showScheduleEditor = true
                                },
                                onToggleSchedule = { campaign ->
                                    viewModel.toggleCampaignEnabled(context, campaign)
                                },
                                onDeleteSchedule = { campaign ->
                                    viewModel.deleteCampaign(context, campaign)
                                },
                                onSendNow = { campaign ->
                                    viewModel.launchScheduledCampaign(campaign.id)
                                },
                                onOpenSettings = { showSettings = true }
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

    if (showScheduleEditor) {
        ScheduleEditorSheet(
            editing = editingSchedule,
            groups = state.groups,
            templates = state.templates,
            defaultGroupId = state.preferences.selectedGroupId,
            defaultTemplateId = state.preferences.selectedTemplateId,
            onSave = { id, title, groupId, templateId, customMessage, scheduledAtMillis, repeatType ->
                viewModel.saveCampaign(
                    context = context,
                    existingId = id,
                    title = title,
                    groupId = groupId,
                    templateId = templateId,
                    customMessage = customMessage,
                    scheduledAtMillis = scheduledAtMillis,
                    repeatType = repeatType
                )
            },
            onDismiss = { showScheduleEditor = false }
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
        CsvFormatGuideDialog(
            onShareSample = { WhatsAppLauncher.shareSampleCsv(context) },
            onDismiss = { showCsvGuide = false }
        )
    }

    if (showSmartPaste) {
        SmartPasteImportSheet(
            groups = state.groups,
            defaultGroupId = state.preferences.selectedGroupId,
            onImport = { rows, targetGroupId, newGroupName ->
                viewModel.importExtractedRows(
                    rows = rows,
                    targetGroupId = targetGroupId,
                    newGroupName = newGroupName,
                    sourceLabel = "Paste List"
                )
            },
            onDismiss = { showSmartPaste = false }
        )
    }

    if (showPhoneContactsPicker) {
        PhoneContactsPickerSheet(
            groups = state.groups,
            defaultGroupId = state.preferences.selectedGroupId,
            onImport = { rows, targetGroupId, newGroupName ->
                viewModel.importExtractedRows(
                    rows = rows,
                    targetGroupId = targetGroupId,
                    newGroupName = newGroupName,
                    sourceLabel = "Phone Contacts"
                )
            },
            onDismiss = { showPhoneContactsPicker = false }
        )
    }
}
