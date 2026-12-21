package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ScheduledReminder
import com.example.data.model.UserNote
import com.example.data.model.UserTask
import com.example.domain.action.ActionRegistry
import com.example.ui.screens.actions.ActionHistoryView
import com.example.ui.screens.actions.ActionsBannersSection
import com.example.ui.screens.actions.ActionsTab
import com.example.ui.screens.actions.ActionsTabStrip
import com.example.ui.screens.actions.ActionsTopBar
import com.example.ui.screens.actions.CommandsGuideView
import com.example.ui.screens.actions.NotesListView
import com.example.ui.screens.actions.ProactiveSettingsView
import com.example.ui.screens.actions.QuickToolsDashboardSection
import com.example.ui.screens.actions.RemindersListView
import com.example.ui.screens.actions.TasksListView
import com.example.ui.screens.actions.TimerControlCallbacks
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.resolveYuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel

@Composable
fun ActionsScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    val history by viewModel.actionHistory.collectAsStateWithLifecycle()
    val notes by viewModel.allNotes.collectAsStateWithLifecycle()
    val tasks by viewModel.allTasks.collectAsStateWithLifecycle()
    val reminders by viewModel.allReminders.collectAsStateWithLifecycle()
    val reminderRecords by viewModel.reminderAnnouncementRecords.collectAsStateWithLifecycle()
    val managedTimers by viewModel.managedTimers.collectAsStateWithLifecycle()
    val runningTimerCount by viewModel.runningTimerCount.collectAsStateWithLifecycle()
    val spokenTimersEnabled by viewModel.spokenTimersEnabled.collectAsStateWithLifecycle()
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val followUps by viewModel.allFollowUps.collectAsStateWithLifecycle()
    val requestedActionsTab by viewModel.requestedActionsTab.collectAsStateWithLifecycle()
    val pendingAction by viewModel.pendingAction.collectAsStateWithLifecycle()
    val latestFeedback by viewModel.latestActionFeedback.collectAsStateWithLifecycle()
    val dailySummary by viewModel.dailySummaryPreview.collectAsStateWithLifecycle()
    val schedulerTelemetry by viewModel.schedulerTelemetry.collectAsStateWithLifecycle()
    val hideSensitiveOnLockScreen by viewModel.hideSensitiveReminderOnLockScreen.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(ActionsTab.QUICK_TOOLS) }
    LaunchedEffect(requestedActionsTab) {
        when (requestedActionsTab) {
            "PROACTIVE" -> {
                selectedTab = ActionsTab.PROACTIVE
                viewModel.consumeRequestedActionsTab()
            }
            "REMINDERS" -> {
                selectedTab = ActionsTab.REMINDERS
                viewModel.consumeRequestedActionsTab()
            }
            "TIMERS" -> {
                selectedTab = ActionsTab.QUICK_TOOLS
                viewModel.consumeRequestedActionsTab()
            }
        }
    }

    var showAddNoteDialog by remember { mutableStateOf(false) }
    var showAddTaskDialog by remember { mutableStateOf(false) }
    var showAddReminderDialog by remember { mutableStateOf(false) }
    var showCustomTimerDialog by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }

    var noteToEdit by remember { mutableStateOf<UserNote?>(null) }
    var reminderToEdit by remember { mutableStateOf<ScheduledReminder?>(null) }
    var reminderPendingDelete by remember { mutableStateOf<ScheduledReminder?>(null) }
    var notePendingDelete by remember { mutableStateOf<UserNote?>(null) }
    var taskPendingDelete by remember { mutableStateOf<UserTask?>(null) }
    var notesSearchQuery by remember { mutableStateOf("") }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.recordNotificationPermissionStatus(denied = !isGranted)
    }

    val timerCallbacks = remember(viewModel) {
        TimerControlCallbacks(
            onStart = { seconds, label -> viewModel.startTimer(seconds, label) },
            onPause = { id -> viewModel.pauseTimer(id) },
            onResume = { id -> viewModel.resumeTimer(id) },
            onReset = { id -> viewModel.resetTimer(id) },
            onCancel = { id -> viewModel.cancelTimer(id) },
            onDismissCompleted = { id -> viewModel.dismissCompletedTimer(id) },
            onToggleSpoken = { enabled -> viewModel.setSpokenTimersEnabled(enabled) }
        )
    }

    Scaffold(
        modifier = Modifier.testTag("actions_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ActionsTopBar(
                selectedTab = selectedTab,
                hasHistory = history.isNotEmpty(),
                onBack = onBack,
                onAddReminder = { showAddReminderDialog = true },
                onAddNote = { showAddNoteDialog = true },
                onAddTask = { showAddTaskDialog = true },
                onClearHistory = { viewModel.clearActionHistory() }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars),
            contentAlignment = Alignment.TopCenter
        ) {
            val windowSize = resolveYuzinWindowSize(maxWidth)
            val horizontalPad = YuzinTheme.spacing.screenHorizontalPadding(windowSize)
            val containerMaxWidth = if (windowSize == com.example.ui.theme.YuzinWindowSize.EXPANDED) 920.dp else 720.dp

            Column(
                modifier = Modifier
                    .widthIn(max = containerMaxWidth)
                    .fillMaxSize()
                    .padding(horizontal = horizontalPad),
                verticalArrangement = Arrangement.Top
            ) {
                ActionsBannersSection(
                    context = context,
                    profile = profile,
                    latestFeedback = latestFeedback,
                    pendingAction = pendingAction,
                    onDismissFeedback = { viewModel.clearActionFeedback() },
                    onRequestNotificationPermission = {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onConfirmPendingAction = { viewModel.confirmPendingAction() },
                    onCancelPendingAction = { viewModel.cancelPendingAction() }
                )

                ActionsTabStrip(
                    selectedTab = selectedTab,
                    runningTimerCount = runningTimerCount,
                    activeRemindersCount = reminders.count { !it.isCompleted && it.status != "CANCELLED" },
                    openFollowUpCount = followUps.count { it.status in setOf("SUGGESTED", "APPROVED", "SNOOZED") },
                    pendingTasksCount = tasks.count { !it.isCompleted },
                    notesCount = notes.size,
                    historyCount = history.size,
                    commandsCount = ActionRegistry.getDefinitions().size,
                    onSelectTab = { selectedTab = it }
                )

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.sm))

                when (selectedTab) {
                    ActionsTab.QUICK_TOOLS -> QuickToolsDashboardSection(
                        context = context,
                        timers = managedTimers,
                        observeTimerDisplayState = { viewModel.observeTimerDisplayState(it) },
                        spokenTimersEnabled = spokenTimersEnabled,
                        timerCallbacks = timerCallbacks,
                        windowSize = windowSize,
                        onRecordAction = { type, summary, status, msg ->
                            viewModel.recordAction(type, summary, status, msg)
                        },
                        onOpenCustomTimerDialog = { showCustomTimerDialog = true },
                        onOpenReminderDialog = { showAddReminderDialog = true },
                        onOpenNoteDialog = { showAddNoteDialog = true },
                        onOpenTaskDialog = { showAddTaskDialog = true },
                        onOpenSearchDialog = { showSearchDialog = true },
                        onOpenShareDialog = { showShareDialog = true }
                    )
                    ActionsTab.REMINDERS -> RemindersListView(
                        reminders = reminders,
                        reminderRecords = reminderRecords,
                        windowSize = windowSize,
                        onToggleComplete = { id -> viewModel.markReminderCompleted(id) },
                        onSnooze = { id -> viewModel.snoozeReminder(id, 15) },
                        onEdit = { reminderToEdit = it },
                        onDeleteRequest = { reminderPendingDelete = it },
                        onAddReminder = { showAddReminderDialog = true },
                        schedulerTelemetry = schedulerTelemetry,
                        hideSensitiveOnLockScreen = hideSensitiveOnLockScreen,
                        onSnoozeDuration = { id, mins -> viewModel.snoozeReminder(id, mins) }
                    )
                    ActionsTab.PROACTIVE -> ProactiveSettingsView(
                        profile = profile,
                        followUps = followUps,
                        spokenTimersEnabled = spokenTimersEnabled,
                        viewModel = viewModel,
                        dailySummary = dailySummary
                    )
                    ActionsTab.TASKS -> TasksListView(
                        tasks = tasks,
                        windowSize = windowSize,
                        onToggle = { id, done -> viewModel.toggleTask(id, done) },
                        onDeleteRequest = { taskPendingDelete = it },
                        onUpdateDeadline = { task, newDue -> viewModel.updateTaskDeadline(task.id, newDue) },
                        onAddTask = { showAddTaskDialog = true }
                    )
                    ActionsTab.NOTES -> NotesListView(
                        notes = notes,
                        searchQuery = notesSearchQuery,
                        windowSize = windowSize,
                        onSearchQueryChange = { notesSearchQuery = it },
                        onEdit = { noteToEdit = it },
                        onDeleteRequest = { notePendingDelete = it },
                        onAddNote = { showAddNoteDialog = true }
                    )
                    ActionsTab.HISTORY -> ActionHistoryView(
                        history = history,
                        windowSize = windowSize
                    )
                    ActionsTab.COMMANDS -> CommandsGuideView(windowSize = windowSize)
                }
            }
        }
    }

    if (showCustomTimerDialog) {
        CustomTimerDialog(
            onDismiss = { showCustomTimerDialog = false },
            onConfirm = { seconds, label ->
                viewModel.startTimer(seconds, label)
                showCustomTimerDialog = false
            }
        )
    }

    if (showSearchDialog) {
        SearchWebDialog(
            onDismiss = { showSearchDialog = false },
            onSearch = { query ->
                showSearchDialog = false
                val intent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                    putExtra(android.app.SearchManager.QUERY, query)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(intent)
                    viewModel.recordAction("SEARCH_WEB", "Searched web for \"$query\"")
                } catch (_: Exception) {
                    val browserIntent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")
                    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    try {
                        context.startActivity(browserIntent)
                        viewModel.recordAction("SEARCH_WEB", "Opened browser search for \"$query\"")
                    } catch (_: Exception) {
                        Toast.makeText(context, "No web browser found", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (showShareDialog) {
        ShareTextDialog(
            onDismiss = { showShareDialog = false },
            onShare = { text ->
                showShareDialog = false
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                    putExtra(Intent.EXTRA_TITLE, "Shared from Yuzin")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val chooser = Intent.createChooser(shareIntent, "Share text via").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(chooser)
                    viewModel.recordAction("SHARE_TEXT", "Shared text externally")
                } catch (_: Exception) {
                    Toast.makeText(context, "No app available to share text", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showAddNoteDialog) {
        NoteEditDialog(
            initialTitle = "",
            initialContent = "",
            titleText = "Create Quick Note",
            onDismiss = { showAddNoteDialog = false },
            onConfirm = { t, c ->
                viewModel.createNote(t, c)
                showAddNoteDialog = false
            }
        )
    }

    noteToEdit?.let { curr ->
        NoteEditDialog(
            initialTitle = curr.title,
            initialContent = curr.content,
            titleText = "Edit Note",
            onDismiss = { noteToEdit = null },
            onConfirm = { t, c ->
                viewModel.updateNote(curr.copy(title = t.ifBlank { curr.title }, content = c))
                noteToEdit = null
            }
        )
    }

    if (showAddTaskDialog) {
        TaskAddDialog(
            onDismiss = { showAddTaskDialog = false },
            onConfirm = { title, due ->
                viewModel.addTask(title, due)
                showAddTaskDialog = false
            }
        )
    }

    if (showAddReminderDialog) {
        ReminderEditorDialog(
            existing = null,
            onDismiss = { showAddReminderDialog = false },
            onConfirm = { title, dueMillis, rule, contactUri, contactName, contactPhone ->
                viewModel.createReminder(
                    title = title,
                    dueTimeEpochMillis = dueMillis,
                    recurrenceRule = rule,
                    contactLookupUri = contactUri,
                    contactDisplayName = contactName,
                    contactPhoneNumber = contactPhone
                )
                showAddReminderDialog = false
            }
        )
    }

    reminderToEdit?.let { existing ->
        ReminderEditorDialog(
            existing = existing,
            onDismiss = { reminderToEdit = null },
            onConfirm = { title, dueMillis, rule, contactUri, contactName, contactPhone ->
                viewModel.updateReminder(
                    existing.copy(
                        title = title,
                        dueTimeEpochMillis = dueMillis,
                        recurrenceRule = rule,
                        isSnoozed = false,
                        snoozeUntilEpochMillis = null,
                        status = "SCHEDULED",
                        contactLookupUri = contactUri,
                        contactDisplayName = contactName,
                        contactPhoneNumber = contactPhone
                    )
                )
                reminderToEdit = null
            }
        )
    }

    reminderPendingDelete?.let { rem ->
        ConfirmDeleteDialog(
            title = "Delete Reminder?",
            message = "Cancel and remove \"${rem.title}\"?",
            onDismiss = { reminderPendingDelete = null },
            onConfirm = {
                viewModel.deleteReminder(rem.id)
                reminderPendingDelete = null
            }
        )
    }

    notePendingDelete?.let { note ->
        ConfirmDeleteDialog(
            title = "Delete Note?",
            message = "Permanently delete note \"${note.title}\"?",
            onDismiss = { notePendingDelete = null },
            onConfirm = {
                viewModel.deleteNote(note.id)
                notePendingDelete = null
            }
        )
    }

    taskPendingDelete?.let { task ->
        ConfirmDeleteDialog(
            title = "Delete Task?",
            message = "Permanently delete task \"${task.title}\"?",
            onDismiss = { taskPendingDelete = null },
            onConfirm = {
                viewModel.deleteTask(task.id)
                taskPendingDelete = null
            }
        )
    }
}
