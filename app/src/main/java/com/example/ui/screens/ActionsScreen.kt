package com.example.ui.screens

import android.Manifest
import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ActionHistoryItem
import com.example.data.model.ActiveTimer
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.ScheduledReminder
import com.example.data.model.UserNote
import com.example.data.model.UserProfile
import com.example.data.model.UserTask
import com.example.domain.action.ActionExecutor
import com.example.domain.action.ActionRegistry
import com.example.domain.proactive.DailySummary
import com.example.domain.proactive.ProactiveManager
import com.example.ui.theme.LocalYuzinColors
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ActionsTab(val label: String) {
    QUICK_TOOLS("Quick Tools"),
    REMINDERS("Reminders"),
    PROACTIVE("Companion"),
    TASKS("To-Do List"),
    NOTES("Notes"),
    HISTORY("Activity Log"),
    COMMANDS("Voice Commands")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionsScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalYuzinColors.current
    val history by viewModel.actionHistory.collectAsState()
    val notes by viewModel.allNotes.collectAsState()
    val tasks by viewModel.allTasks.collectAsState()
    val reminders by viewModel.allReminders.collectAsState()
    val activeTimers by viewModel.activeTimers.collectAsState()
    val profile by viewModel.userProfile.collectAsState()
    val followUps by viewModel.allFollowUps.collectAsState()
    val requestedActionsTab by viewModel.requestedActionsTab.collectAsState()
    val pendingAction by viewModel.pendingAction.collectAsState()
    val latestFeedback by viewModel.latestActionFeedback.collectAsState()
    val dailySummary by viewModel.dailySummaryPreview.collectAsState()

    var selectedTab by remember { mutableStateOf(ActionsTab.QUICK_TOOLS) }
    LaunchedEffect(requestedActionsTab) {
        if (requestedActionsTab == "PROACTIVE") {
            selectedTab = ActionsTab.PROACTIVE
            viewModel.consumeRequestedActionsTab()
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

    // Live 1-second ticker only while active timers exist
    var tickerNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activeTimers.isNotEmpty()) {
        while (activeTimers.isNotEmpty()) {
            tickerNow = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.recordNotificationPermissionStatus(denied = !isGranted)
    }

    Scaffold(
        modifier = Modifier.testTag("actions_screen"),
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
                title = {
                    Column {
                        Text(
                            text = "Phone Actions & Tools",
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "Timers, reminders, notes, tasks & device tools",
                            color = colors.textMuted,
                            fontSize = 11.sp
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize().testTag("actions_back_button")) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Chat",
                            tint = colors.textPrimary
                        )
                    }
                },
                actions = {
                    when (selectedTab) {
                        ActionsTab.REMINDERS -> {
                            IconButton(
                                onClick = { showAddReminderDialog = true },
                                modifier = Modifier.testTag("add_reminder_button")
                            ) {
                                Icon(Icons.Default.AddAlarm, contentDescription = "New Reminder", tint = colors.primary)
                            }
                        }
                        ActionsTab.NOTES -> {
                            IconButton(
                                onClick = { showAddNoteDialog = true },
                                modifier = Modifier.testTag("add_note_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "New Note", tint = colors.primary)
                            }
                        }
                        ActionsTab.TASKS -> {
                            IconButton(
                                onClick = { showAddTaskDialog = true },
                                modifier = Modifier.testTag("add_task_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "New Task", tint = colors.primary)
                            }
                        }
                        ActionsTab.HISTORY -> {
                            if (history.isNotEmpty()) {
                                IconButton(
                                    onClick = { viewModel.clearActionHistory() },
                                    modifier = Modifier.testTag("clear_history_button")
                                ) {
                                    Icon(
                                        Icons.Default.DeleteSweep,
                                        contentDescription = "Clear History",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                        else -> {}
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            // Action Status Banner (latest executed tool result)
            AnimatedVisibility(visible = latestFeedback != null) {
                latestFeedback?.let { feedback ->
                    val accent = if (feedback.isSuccess) colors.secondary else MaterialTheme.colorScheme.error
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .testTag("action_feedback_banner"),
                        colors = CardDefaults.cardColors(containerColor = colors.surface),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (feedback.isSuccess) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = feedback.message,
                                color = colors.textPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.clearActionFeedback() },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Dismiss status",
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Notification Permission Banner
            if (!ProactiveManager.hasNotificationPermission(context) && !profile.notificationPermissionDenied) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enable Notifications",
                                color = colors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Needed for timer alerts, reminder alarms, and summaries.",
                                color = colors.textMuted,
                                fontSize = 11.sp
                            )
                        }
                        Button(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Allow", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Exact Alarm Permission Notice (Android 12+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !ProactiveManager.canScheduleExactAlarms(context)) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.AlarmOn,
                            contentDescription = null,
                            tint = colors.tertiary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Exact Alarms Restricted",
                                color = colors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Timers & reminders fall back to approximate alarms unless enabled in Settings.",
                                color = colors.textMuted,
                                fontSize = 11.sp
                            )
                        }
                        TextButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                try {
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Open Settings > Apps > Yuzin > Alarms & reminders", Toast.LENGTH_LONG).show()
                                }
                            }
                        ) {
                            Text("Settings", color = colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Pending Action Confirmation Card
            AnimatedVisibility(visible = pendingAction != null) {
                pendingAction?.let { pending ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        colors = CardDefaults.cardColors(containerColor = colors.surface),
                        border = BorderStroke(1.dp, colors.tertiary)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = colors.tertiary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Confirmation Required",
                                    color = colors.tertiary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = pending.confirmationMessage ?: pending.summary,
                                color = colors.textPrimary,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { viewModel.cancelPendingAction() }) {
                                    Text("Cancel", color = colors.textMuted)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = { viewModel.confirmPendingAction() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                ) {
                                    Text("Confirm & Run", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Tab Navigation Row
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(ActionsTab.entries.toTypedArray()) { tab ->
                    val isSelected = selectedTab == tab
                    val openFollowUpCount = followUps.count { it.status in setOf("SUGGESTED", "APPROVED", "SNOOZED") }
                    val badgeCount = when (tab) {
                        ActionsTab.QUICK_TOOLS -> activeTimers.count { it.endTimeEpochMillis > tickerNow }
                        ActionsTab.REMINDERS -> reminders.count { !it.isCompleted && it.status != "CANCELLED" }
                        ActionsTab.PROACTIVE -> openFollowUpCount
                        ActionsTab.TASKS -> tasks.count { !it.isCompleted }
                        ActionsTab.NOTES -> notes.size
                        ActionsTab.HISTORY -> history.size
                        ActionsTab.COMMANDS -> ActionRegistry.getDefinitions().size
                    }
                    val labelText = when (tab) {
                        ActionsTab.PROACTIVE -> if (openFollowUpCount > 0) "${tab.label} ($openFollowUpCount)" else tab.label
                        ActionsTab.QUICK_TOOLS -> if (badgeCount > 0) "${tab.label} ($badgeCount active)" else tab.label
                        else -> "${tab.label} ($badgeCount)"
                    }

                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedTab = tab },
                        modifier = Modifier.testTag("actions_tab_${tab.name.lowercase()}"),
                        label = {
                            Text(
                                text = labelText,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                            selectedLabelColor = colors.primary,
                            containerColor = colors.surface,
                            labelColor = colors.textSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            borderColor = if (isSelected) colors.primary else colors.outline,
                            enabled = true,
                            selected = isSelected
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (selectedTab) {
                ActionsTab.QUICK_TOOLS -> QuickToolsDashboardView(
                    context = context,
                    viewModel = viewModel,
                    activeTimers = activeTimers.filter { it.endTimeEpochMillis > tickerNow },
                    nowMillis = tickerNow,
                    onOpenCustomTimerDialog = { showCustomTimerDialog = true },
                    onOpenReminderDialog = { showAddReminderDialog = true },
                    onOpenNoteDialog = { showAddNoteDialog = true },
                    onOpenTaskDialog = { showAddTaskDialog = true },
                    onOpenSearchDialog = { showSearchDialog = true },
                    onOpenShareDialog = { showShareDialog = true }
                )
                ActionsTab.REMINDERS -> RemindersListView(
                    reminders = reminders,
                    onToggleComplete = { id -> viewModel.markReminderCompleted(id) },
                    onSnooze = { id -> viewModel.snoozeReminder(id, 15) },
                    onEdit = { reminderToEdit = it },
                    onDeleteRequest = { reminderPendingDelete = it },
                    onAddReminder = { showAddReminderDialog = true }
                )
                ActionsTab.PROACTIVE -> ProactiveSettingsView(
                    profile = profile,
                    followUps = followUps,
                    viewModel = viewModel,
                    dailySummary = dailySummary
                )
                ActionsTab.TASKS -> TasksListView(
                    tasks = tasks,
                    onToggle = { id, done -> viewModel.toggleTask(id, done) },
                    onDeleteRequest = { taskPendingDelete = it },
                    onUpdateDeadline = { task, newDue -> viewModel.updateTaskDeadline(task.id, newDue) },
                    onAddTask = { showAddTaskDialog = true }
                )
                ActionsTab.NOTES -> NotesListView(
                    notes = notes,
                    searchQuery = notesSearchQuery,
                    onSearchQueryChange = { notesSearchQuery = it },
                    onEdit = { noteToEdit = it },
                    onDeleteRequest = { notePendingDelete = it },
                    onAddNote = { showAddNoteDialog = true }
                )
                ActionsTab.HISTORY -> ActionHistoryView(history = history)
                ActionsTab.COMMANDS -> CommandsGuideView()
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
                    putExtra(SearchManager.QUERY, query)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(intent)
                    viewModel.recordAction("SEARCH_WEB", "Searched web for \"$query\"")
                } catch (_: Exception) {
                    val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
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

@Composable
private fun RemindersListView(
    reminders: List<ScheduledReminder>,
    onToggleComplete: (Long) -> Unit,
    onSnooze: (Long) -> Unit,
    onEdit: (ScheduledReminder) -> Unit,
    onDeleteRequest: (ScheduledReminder) -> Unit,
    onAddReminder: () -> Unit
) {
    val colors = LocalYuzinColors.current
    if (reminders.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Icon(Icons.Default.Alarm, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("No scheduled reminders", color = colors.textSecondary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Say \"Remind me to call Mom at 7 PM\" or tap + to create one.",
                    color = colors.textMuted,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onAddReminder,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Default.AddAlarm, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Reminder")
                }
            }
        }
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 20.dp)
        ) {
            items(reminders, key = { it.id }) { reminder ->
                ReminderCard(
                    reminder = reminder,
                    onToggleComplete = { onToggleComplete(reminder.id) },
                    onSnooze = { onSnooze(reminder.id) },
                    onEdit = { onEdit(reminder) },
                    onDelete = { onDeleteRequest(reminder) }
                )
            }
        }
    }
}

@Composable
private fun ReminderCard(
    reminder: ScheduledReminder,
    onToggleComplete: () -> Unit,
    onSnooze: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val targetTime = reminder.snoozeUntilEpochMillis ?: reminder.dueTimeEpochMillis
    val dateStr = remember(targetTime) {
        SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(targetTime))
    }

    Card(
        modifier = Modifier.fillMaxWidth().testTag("reminder_card_${reminder.id}"),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, colors.outline)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = reminder.isCompleted,
                    onCheckedChange = { onToggleComplete() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = colors.primary,
                        checkmarkColor = MaterialTheme.colorScheme.onPrimary
                    )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = reminder.title,
                        color = if (reminder.isCompleted) colors.textMuted else colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = if (reminder.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.AccessTime,
                            contentDescription = null,
                            tint = if (reminder.isSnoozed) colors.tertiary else colors.primary,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = dateStr,
                            color = if (reminder.isSnoozed) colors.tertiary else colors.primary,
                            fontSize = 11.sp
                        )
                        if (reminder.recurrenceRule != "NONE") {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(colors.primary.copy(alpha = 0.14f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(reminder.recurrenceRule.lowercase(), color = colors.primary, fontSize = 9.sp)
                            }
                        }
                        if (reminder.snoozeCount > 0 && !reminder.isCompleted) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(colors.tertiary.copy(alpha = 0.15f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text("Snoozed (${reminder.snoozeCount}x)", color = colors.tertiary, fontSize = 9.sp)
                            }
                        }
                    }
                    if (!reminder.contactPhoneNumber.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.secondary.copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                Icons.Default.Call,
                                contentDescription = "Linked contact",
                                tint = colors.secondary,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${reminder.contactDisplayName?.ifBlank { null } ?: "Contact"} • ${reminder.contactPhoneNumber}",
                                color = colors.secondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!reminder.isCompleted) {
                        IconButton(onClick = onEdit, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Reminder", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onSnooze, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(Icons.Default.Snooze, contentDescription = "Snooze 15m", tint = colors.tertiary, modifier = Modifier.size(18.dp))
                        }
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Reminder", tint = colors.textMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProactiveSettingsView(
    profile: UserProfile,
    followUps: List<ProactiveFollowUp>,
    viewModel: YuzinViewModel,
    dailySummary: DailySummary?
) {
    val context = LocalContext.current
    val colors = LocalYuzinColors.current
    val hasCalendarPerm = ProactiveManager.hasCalendarPermission(context)

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.setCalendarAccessForBriefingEnabled(granted)
        if (!granted) {
            Toast.makeText(
                context,
                "Calendar permission denied. Briefings will not include calendar events.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().testTag("companion_lazy_list"),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        // 1. Master Proactive Companion & Immediate Pause Controls
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Proactive Companion", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Detect conversational plans and offer opt-in follow-ups, check-ins, and briefings.",
                                color = colors.textMuted,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = profile.proactiveEnabled,
                            onCheckedChange = { viewModel.setProactiveEnabled(it) },
                            modifier = Modifier.testTag("switch_proactive_companion")
                        )
                    }

                    HorizontalDivider(color = colors.outline.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Pause All Proactive Activity", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("Immediately halt check-ins, briefings, and proactive notifications.", color = colors.textMuted, fontSize = 11.sp)
                        }
                        Switch(
                            checked = profile.globalNotificationsPaused,
                            onCheckedChange = { viewModel.setGlobalNotificationsPaused(it) },
                            modifier = Modifier.testTag("switch_pause_proactive")
                        )
                    }

                    if (profile.globalNotificationsPaused) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.tertiary.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Proactive activity is paused. No background check-ins or briefings will fire.",
                                color = colors.tertiary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // 2. Manageable Contextual Follow-Ups View
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Contextual Follow-ups (${followUps.size})",
                                color = colors.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Only confirmed items become active check-ins.",
                                color = colors.textMuted,
                                fontSize = 11.sp
                            )
                        }
                        if (followUps.isNotEmpty()) {
                            TextButton(
                                onClick = { viewModel.clearAllFollowUps() },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("clear_all_followups_btn")
                            ) {
                                Text("Clear All", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                            }
                        }
                    }

                    if (followUps.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.background)
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.AutoMirrored.Filled.EventNote, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(28.dp))
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("No contextual follow-ups yet", color = colors.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "When Proactive Companion is ON, Yuzin will ask before saving plans or commitments you share.",
                                color = colors.textMuted,
                                fontSize = 11.sp
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            followUps.forEach { item ->
                                ProactiveFollowUpCard(
                                    item = item,
                                    onApprove = { viewModel.approveFollowUp(item.id) },
                                    onComplete = { viewModel.completeFollowUp(item.id) },
                                    onPostpone = { viewModel.postponeFollowUp(item.id) },
                                    onConvertReminder = {
                                        val now = System.currentTimeMillis()
                                        val due = item.suggestedTimeEpochMillis?.takeIf { it > now + 60_000L }
                                            ?: (now + 3L * 3600_000L)
                                        viewModel.convertFollowUpToReminder(item, due)
                                    },
                                    onConvertTask = { viewModel.convertFollowUpToTask(item) },
                                    onDismiss = { viewModel.dismissFollowUp(item.id) },
                                    onDelete = { viewModel.deleteFollowUp(item.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Intelligent Check-ins
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Intelligent Check-ins", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("Light, permission-based follow-ups on approved commitments", color = colors.textMuted, fontSize = 11.sp)
                        }
                        Switch(
                            checked = profile.checkInsEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setCheckInsEnabled(enabled)
                            },
                            modifier = Modifier.testTag("switch_checkins_enabled")
                        )
                    }

                    if (profile.checkInsEnabled) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Check-in Frequency:", color = colors.textSecondary, fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("MINIMAL" to "Minimal", "LOW" to "Low", "BALANCED" to "Balanced").forEach { (key, label) ->
                                FilterChip(
                                    selected = profile.checkInFrequency.equals(key, ignoreCase = true) ||
                                        (key == "LOW" && profile.checkInFrequency.equals("ONCE_DAILY", ignoreCase = true)),
                                    onClick = { viewModel.setCheckInFrequency(key) },
                                    label = { Text(label, fontSize = 11.sp) },
                                    modifier = Modifier.testTag("freq_chip_${key.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { viewModel.triggerCheckInNow() },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Preview Next Check-in In Chat", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 4. Daily Briefing Configuration & Preview
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Daily Briefing", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("Concise summary of reminders, tasks, follow-ups & plans", color = colors.textMuted, fontSize = 11.sp)
                        }
                        Switch(
                            checked = profile.dailySummaryEnabled,
                            onCheckedChange = { viewModel.setDailySummaryEnabled(it) },
                            modifier = Modifier.testTag("switch_daily_briefing")
                        )
                    }

                    if (profile.dailySummaryEnabled) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Briefing Cadence:", color = colors.textSecondary, fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("MORNING" to "Morning", "EVENING" to "Evening", "BOTH" to "Both").forEach { (key, label) ->
                                FilterChip(
                                    selected = profile.dailySummaryPreference.equals(key, ignoreCase = true),
                                    onClick = {
                                        viewModel.setDailySummaryPreferences(
                                            profile.morningSummaryHour,
                                            profile.morningSummaryMinute,
                                            key,
                                            profile.eveningSummaryHour,
                                            profile.eveningSummaryMinute
                                        )
                                    },
                                    label = { Text(label, fontSize = 11.sp) }
                                )
                            }
                        }

                        if (profile.dailySummaryPreference != "EVENING") {
                            Spacer(modifier = Modifier.height(8.dp))
                            HourStepperRow(
                                label = "Morning time",
                                hour = profile.morningSummaryHour,
                                minute = profile.morningSummaryMinute,
                                onAdjustHour = { delta ->
                                    val nextH = (profile.morningSummaryHour + delta + 24) % 24
                                    viewModel.setDailySummaryPreferences(
                                        nextH,
                                        profile.morningSummaryMinute,
                                        profile.dailySummaryPreference,
                                        profile.eveningSummaryHour,
                                        profile.eveningSummaryMinute
                                    )
                                }
                            )
                        }

                        if (profile.dailySummaryPreference != "MORNING") {
                            Spacer(modifier = Modifier.height(6.dp))
                            HourStepperRow(
                                label = "Evening time",
                                hour = profile.eveningSummaryHour,
                                minute = profile.eveningSummaryMinute,
                                onAdjustHour = { delta ->
                                    val nextH = (profile.eveningSummaryHour + delta + 24) % 24
                                    viewModel.setDailySummaryPreferences(
                                        profile.morningSummaryHour,
                                        profile.morningSummaryMinute,
                                        profile.dailySummaryPreference,
                                        nextH,
                                        profile.eveningSummaryMinute
                                    )
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("Include Device Calendar Events", color = colors.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    if (!hasCalendarPerm) "Optional • Requests local READ_CALENDAR permission when enabled"
                                    else "Calendar permission granted locally",
                                    color = colors.textMuted,
                                    fontSize = 10.sp
                                )
                            }
                            Switch(
                                checked = profile.calendarAccessForBriefingEnabled && hasCalendarPerm,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        if (ProactiveManager.hasCalendarPermission(context)) {
                                            viewModel.setCalendarAccessForBriefingEnabled(true)
                                        } else {
                                            calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                                        }
                                    } else {
                                        viewModel.setCalendarAccessForBriefingEnabled(false)
                                    }
                                },
                                modifier = Modifier.testTag("switch_briefing_calendar")
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { viewModel.loadDailySummaryPreview() },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("preview_briefing_btn")
                            ) {
                                Icon(Icons.Default.Summarize, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Preview Briefing", fontSize = 11.sp)
                            }
                            Button(
                                onClick = { viewModel.sendDailyBriefingToChat() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("send_briefing_chat_btn")
                            ) {
                                Text("Send to Chat", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        if (dailySummary != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Card(
                                colors = CardDefaults.cardColors(containerColor = colors.background),
                                modifier = Modifier.fillMaxWidth().testTag("daily_briefing_preview_card")
                            ) {
                                Text(
                                    text = dailySummary.summaryBody,
                                    color = colors.textPrimary,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Quiet Hours & Granular Notification Toggles
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Notification Categories", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Reminder notifications", color = colors.textSecondary, fontSize = 12.sp)
                        Switch(
                            checked = profile.reminderNotificationsEnabled,
                            onCheckedChange = { viewModel.setGranularNotificationControls(remindersEnabled = it) },
                            modifier = Modifier.testTag("switch_notif_reminders")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Spoken reminder announcements", color = colors.textSecondary, fontSize = 12.sp)
                        Switch(
                            checked = profile.spokenRemindersEnabled,
                            onCheckedChange = { viewModel.setSpokenRemindersEnabled(it) },
                            modifier = Modifier.testTag("reminders_spoken_toggle")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Follow-up & check-in alerts", color = colors.textSecondary, fontSize = 12.sp)
                        Switch(
                            checked = profile.followUpNotificationsEnabled,
                            onCheckedChange = { viewModel.setGranularNotificationControls(followUpsEnabled = it) },
                            modifier = Modifier.testTag("switch_notif_followups")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Daily briefing notifications", color = colors.textSecondary, fontSize = 12.sp)
                        Switch(
                            checked = profile.briefingNotificationsEnabled,
                            onCheckedChange = { viewModel.setGranularNotificationControls(briefingsEnabled = it) },
                            modifier = Modifier.testTag("switch_notif_briefings")
                        )
                    }

                    HorizontalDivider(color = colors.outline.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Quiet Hours", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${formatClockHour(profile.quietHoursStartHour, profile.quietHoursStartMinute)} – ${formatClockHour(profile.quietHoursEndHour, profile.quietHoursEndMinute)} • Respects Android DND",
                                color = colors.textMuted,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = profile.quietHoursEnabled,
                            onCheckedChange = {
                                viewModel.setQuietHours(
                                    it,
                                    profile.quietHoursStartHour,
                                    profile.quietHoursStartMinute,
                                    profile.quietHoursEndHour,
                                    profile.quietHoursEndMinute,
                                    profile.allowUrgentDuringQuietHours
                                )
                            },
                            modifier = Modifier.testTag("switch_quiet_hours")
                        )
                    }

                    if (profile.quietHoursEnabled) {
                        HourStepperRow(
                            label = "Quiet starts",
                            hour = profile.quietHoursStartHour,
                            minute = profile.quietHoursStartMinute,
                            onAdjustHour = { delta ->
                                val nextH = (profile.quietHoursStartHour + delta + 24) % 24
                                viewModel.setQuietHours(
                                    true,
                                    nextH,
                                    profile.quietHoursStartMinute,
                                    profile.quietHoursEndHour,
                                    profile.quietHoursEndMinute,
                                    profile.allowUrgentDuringQuietHours
                                )
                            }
                        )
                        HourStepperRow(
                            label = "Quiet ends",
                            hour = profile.quietHoursEndHour,
                            minute = profile.quietHoursEndMinute,
                            onAdjustHour = { delta ->
                                val nextH = (profile.quietHoursEndHour + delta + 24) % 24
                                viewModel.setQuietHours(
                                    true,
                                    profile.quietHoursStartHour,
                                    profile.quietHoursStartMinute,
                                    nextH,
                                    profile.quietHoursEndMinute,
                                    profile.allowUrgentDuringQuietHours
                                )
                            }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Allow urgent reminders during quiet hours", color = colors.textSecondary, fontSize = 11.sp)
                            Checkbox(
                                checked = profile.allowUrgentDuringQuietHours,
                                onCheckedChange = {
                                    viewModel.setQuietHours(
                                        profile.quietHoursEnabled,
                                        profile.quietHoursStartHour,
                                        profile.quietHoursStartMinute,
                                        profile.quietHoursEndHour,
                                        profile.quietHoursEndMinute,
                                        it
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProactiveFollowUpCard(
    item: ProactiveFollowUp,
    onApprove: () -> Unit,
    onComplete: () -> Unit,
    onPostpone: () -> Unit,
    onConvertReminder: () -> Unit,
    onConvertTask: () -> Unit,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val (statusLabel, statusTint) = when (item.status) {
        "SUGGESTED" -> "Awaiting approval" to colors.tertiary
        "APPROVED" -> "Active" to colors.primary
        "SNOOZED" -> "Postponed" to colors.tertiary
        "COMPLETED" -> "Completed" to colors.secondary
        "CONVERTED_REMINDER" -> "Reminder" to colors.secondary
        "CONVERTED_TASK" -> "Task" to colors.secondary
        "DISMISSED" -> "Dismissed" to colors.textMuted
        else -> item.status to colors.textMuted
    }
    val displayTime = item.snoozeUntilEpochMillis ?: item.suggestedTimeEpochMillis

    Card(
        modifier = Modifier.fillMaxWidth().testTag("followup_card_${item.id}"),
        colors = CardDefaults.cardColors(containerColor = colors.background),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, colors.outline)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.title,
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(statusTint.copy(alpha = 0.15f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(text = statusLabel, color = statusTint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (item.contextSnippet.isNotBlank()) {
                Text(
                    text = item.contextSnippet,
                    color = colors.textMuted,
                    fontSize = 11.sp,
                    maxLines = 2
                )
            }

            if (displayTime != null) {
                val timeStr = remember(displayTime) {
                    SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(displayTime))
                }
                Text(text = "Target: $timeStr", color = colors.primary, fontSize = 11.sp)
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.status == "SUGGESTED") {
                    item {
                        FilledTonalButton(
                            onClick = onApprove,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("followup_approve_${item.id}")
                        ) {
                            Text("Approve", fontSize = 11.sp)
                        }
                    }
                }
                if (item.status in setOf("APPROVED", "SNOOZED")) {
                    item {
                        FilledTonalButton(
                            onClick = onComplete,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("followup_complete_${item.id}")
                        ) {
                            Text("Complete", fontSize = 11.sp)
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = onPostpone,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("followup_postpone_${item.id}")
                        ) {
                            Text("Postpone 2h", fontSize = 11.sp)
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = onConvertReminder,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("followup_to_reminder_${item.id}")
                        ) {
                            Text("Reminder", fontSize = 11.sp)
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = onConvertTask,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("followup_to_task_${item.id}")
                        ) {
                            Text("Task", fontSize = 11.sp)
                        }
                    }
                }
                if (item.status in setOf("SUGGESTED", "APPROVED", "SNOOZED")) {
                    item {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("followup_dismiss_${item.id}")
                        ) {
                            Text("Dismiss", fontSize = 11.sp, color = colors.textMuted)
                        }
                    }
                }
                item {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(48.dp).testTag("followup_delete_${item.id}")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Follow-up", tint = colors.textMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HourStepperRow(
    label: String,
    hour: Int,
    minute: Int,
    onAdjustHour: (Int) -> Unit
) {
    val colors = LocalYuzinColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "$label: ${formatClockHour(hour, minute)}",
            color = colors.textSecondary,
            fontSize = 12.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = { onAdjustHour(-1) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("-1h", fontSize = 11.sp)
            }
            OutlinedButton(
                onClick = { onAdjustHour(1) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("+1h", fontSize = 11.sp)
            }
        }
    }
}

private fun formatClockHour(hour24: Int, minute: Int): String {
    val h12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    val amPm = if (hour24 < 12) "AM" else "PM"
    return String.format(Locale.getDefault(), "%d:%02d %s", h12, minute, amPm)
}

@Composable
private fun ActionHistoryView(history: List<ActionHistoryItem>) {
    val colors = LocalYuzinColors.current
    if (history.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.History, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("No action history recorded yet", color = colors.textSecondary, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Timers, reminders, notes, and tasks will log here.", color = colors.textMuted, fontSize = 12.sp)
            }
        }
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 20.dp)
        ) {
            items(history, key = { it.id }) { item ->
                ActionHistoryCard(item)
            }
        }
    }
}

@Composable
private fun ActionHistoryCard(item: ActionHistoryItem) {
    val colors = LocalYuzinColors.current
    val dateStr = remember(item.timestamp) {
        SimpleDateFormat("h:mm a, MMM d", Locale.getDefault()).format(Date(item.timestamp))
    }

    val (badgeColor, statusText) = when (item.status) {
        "COMPLETED" -> colors.secondary to "Completed"
        "PENDING_CONFIRMATION" -> colors.tertiary to "Pending"
        "CANCELLED" -> colors.textMuted to "Cancelled"
        else -> MaterialTheme.colorScheme.error to "Failed"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, colors.outline)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.primary.copy(alpha = 0.15f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = item.actionType.replace("_", " "),
                            color = colors.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = dateStr, color = colors.textMuted, fontSize = 11.sp)
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeColor.copy(alpha = 0.15f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(text = statusText, color = badgeColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(text = item.summary, color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)

            if (item.resultMessage.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.resultMessage,
                    color = if (item.status == "FAILED") MaterialTheme.colorScheme.error else colors.textSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun NotesListView(
    notes: List<UserNote>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onEdit: (UserNote) -> Unit,
    onDeleteRequest: (UserNote) -> Unit,
    onAddNote: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val filtered = remember(notes, searchQuery) {
        if (searchQuery.isBlank()) notes
        else notes.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.content.contains(searchQuery, ignoreCase = true)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (notes.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Search notes…", color = colors.textMuted, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = colors.textMuted) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search", tint = colors.textMuted)
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .testTag("notes_search_input")
            )
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Icon(Icons.AutoMirrored.Filled.StickyNote2, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (notes.isEmpty()) "No notes saved yet" else "No notes match \"$searchQuery\"",
                        color = colors.textSecondary,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (notes.isEmpty()) {
                        Button(
                            onClick = onAddNote,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create Note")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(filtered, key = { it.id }) { note ->
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag("note_card_${note.id}"),
                        colors = CardDefaults.cardColors(containerColor = colors.surface),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colors.outline)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = note.title,
                                    color = colors.primary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Row {
                                    IconButton(onClick = { onEdit(note) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit Note", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onDeleteRequest(note) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete Note", tint = colors.textMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = note.content, color = colors.textPrimary, fontSize = 13.sp, lineHeight = 18.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TasksListView(
    tasks: List<UserTask>,
    onToggle: (Long, Boolean) -> Unit,
    onDeleteRequest: (UserTask) -> Unit,
    onUpdateDeadline: (UserTask, Long?) -> Unit,
    onAddTask: () -> Unit
) {
    val colors = LocalYuzinColors.current
    if (tasks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Icon(Icons.Default.Checklist, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("No tasks in your to-do list", color = colors.textSecondary, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Say \"Add submit report to my task list\" or tap + below.", color = colors.textMuted, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onAddTask,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Task")
                }
            }
        }
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 20.dp)
        ) {
            items(tasks, key = { it.id }) { task ->
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("task_card_${task.id}"),
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.outline)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = task.isCompleted,
                            onCheckedChange = { onToggle(task.id, it) },
                            colors = CheckboxDefaults.colors(
                                checkedColor = colors.primary,
                                checkmarkColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = task.title,
                                color = if (task.isCompleted) colors.textMuted else colors.textPrimary,
                                fontSize = 13.sp,
                                textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                            )
                            task.dueTimeEpochMillis?.let { due ->
                                val dueStr = SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(due))
                                Text(
                                    text = "Due: $dueStr",
                                    color = colors.primary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        if (!task.isCompleted) {
                            IconButton(
                                onClick = {
                                    val nextDeadline = if (task.dueTimeEpochMillis == null) {
                                        System.currentTimeMillis() + 86_400_000L
                                    } else {
                                        null
                                    }
                                    onUpdateDeadline(task, nextDeadline)
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    Icons.Default.Event,
                                    contentDescription = if (task.dueTimeEpochMillis == null) "Set tomorrow deadline" else "Clear deadline",
                                    tint = if (task.dueTimeEpochMillis != null) colors.primary else colors.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        IconButton(onClick = { onDeleteRequest(task) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Task", tint = colors.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandsGuideView() {
    val colors = LocalYuzinColors.current
    val commands = ActionRegistry.getDefinitions()

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp)
    ) {
        items(commands) { def ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, colors.outline)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = def.type.displayName,
                            color = colors.primary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (def.requiresConfirmationByDefault) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(colors.tertiary.copy(alpha = 0.15f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text("Asks Confirmation", color = colors.tertiary, fontSize = 9.sp)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = def.description, color = colors.textSecondary, fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Examples (English, Hindi & Hinglish):", color = colors.textMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    def.examples.forEach { eg ->
                        Text("• \"$eg\"", color = colors.textPrimary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun QuickToolsDashboardView(
    context: android.content.Context,
    viewModel: YuzinViewModel,
    activeTimers: List<ActiveTimer> = emptyList(),
    nowMillis: Long = System.currentTimeMillis(),
    onOpenCustomTimerDialog: () -> Unit = {},
    onOpenReminderDialog: () -> Unit,
    onOpenNoteDialog: () -> Unit,
    onOpenTaskDialog: () -> Unit,
    onOpenSearchDialog: () -> Unit,
    onOpenShareDialog: () -> Unit
) {
    val colors = LocalYuzinColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Section 1: Persistent Countdown Timers (with live countdown + cancel)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                border = BorderStroke(0.5.dp, colors.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Timer, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Countdown Timers", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        TextButton(onClick = onOpenCustomTimerDialog, modifier = Modifier.testTag("custom_timer_button")) {
                            Text("Custom", color = colors.primary, fontSize = 12.sp)
                        }
                    }
                    Text("Persisted across app restarts with completion notifications.", color = colors.textMuted, fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(10.dp))

                    if (activeTimers.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                            activeTimers.forEach { timer ->
                                val remainingMs = (timer.endTimeEpochMillis - nowMillis).coerceAtLeast(0L)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.primary.copy(alpha = 0.1f))
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                        .testTag("active_timer_${timer.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(timer.label, color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "${ActionExecutor.formatDuration(remainingMs)} remaining",
                                            color = colors.primary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    TextButton(
                                        onClick = { viewModel.cancelTimer(timer.id) },
                                        modifier = Modifier.testTag("cancel_timer_button_${timer.id}")
                                    ) {
                                        Text("Cancel", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(5 to "5 min", 10 to "10 min", 15 to "15 min", 30 to "30 min").forEach { (mins, label) ->
                            OutlinedButton(
                                onClick = { viewModel.startTimer(mins * 60, "$label Timer") },
                                modifier = Modifier.weight(1f).testTag("quick_timer_${mins}m"),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)
                            ) {
                                Text(label, fontSize = 10.sp, color = colors.primary)
                            }
                        }
                    }
                }
            }
        }

        // Section 2: Instant Clock Alarms
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                border = BorderStroke(0.5.dp, colors.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Alarm, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Instant System Alarms", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text("Schedules an alarm in your device Clock app.", color = colors.textMuted, fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            Triple(7, 0, "7:00 AM"),
                            Triple(14, 0, "2:00 PM"),
                            Triple(22, 0, "10:00 PM")
                        ).forEach { (h, m, label) ->
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                                        putExtra(AlarmClock.EXTRA_HOUR, h)
                                        putExtra(AlarmClock.EXTRA_MINUTES, m)
                                        putExtra(AlarmClock.EXTRA_MESSAGE, "$label Alarm - Yuzin")
                                        putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    try {
                                        context.startActivity(intent)
                                        viewModel.recordAction("SET_ALARM", "Set alarm for $label")
                                        Toast.makeText(context, "Alarm set for $label", Toast.LENGTH_SHORT).show()
                                    } catch (_: Exception) {
                                        viewModel.recordAction("SET_ALARM", "Set alarm for $label", "FAILED", "Clock app unavailable")
                                        Toast.makeText(context, "Clock app not available", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text(label, fontSize = 11.sp, color = colors.primary)
                            }
                        }
                    }
                }
            }
        }

        // Section 3: Web, Search & Calendar
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                border = BorderStroke(0.5.dp, colors.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Language, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Search & Calendar", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onOpenSearchDialog,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Web Search", fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    data = Uri.parse("content://com.android.calendar/time/${System.currentTimeMillis()}")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                try {
                                    context.startActivity(intent)
                                    viewModel.recordAction("VIEW_CALENDAR", "Opened Android Calendar")
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Calendar app not found", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.surfaceElevated,
                                contentColor = colors.primary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Calendar", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Section 4: Device App Launchers
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                border = BorderStroke(0.5.dp, colors.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Apps, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("System Shortcuts", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        listOf(
                            Triple("Camera", Icons.Default.CameraAlt) {
                                val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                try { context.startActivity(intent); viewModel.recordAction("OPEN_APP", "Opened Camera") }
                                catch (_: Exception) { Toast.makeText(context, "Camera not accessible", Toast.LENGTH_SHORT).show() }
                            },
                            Triple("Clock", Icons.Default.AccessTime) {
                                val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                try { context.startActivity(intent); viewModel.recordAction("OPEN_APP", "Opened Clock") }
                                catch (_: Exception) { Toast.makeText(context, "Clock app not accessible", Toast.LENGTH_SHORT).show() }
                            },
                            Triple("Settings", Icons.Default.Settings) {
                                val intent = Intent(Settings.ACTION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                try { context.startActivity(intent); viewModel.recordAction("OPEN_APP", "Opened Settings") }
                                catch (_: Exception) { Toast.makeText(context, "Settings not accessible", Toast.LENGTH_SHORT).show() }
                            },
                            Triple("Share", Icons.Default.Share) {
                                onOpenShareDialog()
                            }
                        ).forEach { (label, icon, action) ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { action() }
                                    .padding(6.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = colors.primary.copy(alpha = 0.15f),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(icon, contentDescription = label, tint = colors.primary, modifier = Modifier.size(20.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(label, color = colors.textSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // Section 5: Productivity Quick Add
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                border = BorderStroke(0.5.dp, colors.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Bolt, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Instant Create", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenReminderDialog,
                            modifier = Modifier.weight(1f).testTag("quick_add_reminder"),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("+ Reminder", fontSize = 10.sp, color = colors.primary)
                        }
                        OutlinedButton(
                            onClick = onOpenNoteDialog,
                            modifier = Modifier.weight(1f).testTag("quick_add_note"),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("+ Note", fontSize = 10.sp, color = colors.primary)
                        }
                        OutlinedButton(
                            onClick = onOpenTaskDialog,
                            modifier = Modifier.weight(1f).testTag("quick_add_task"),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("+ Task", fontSize = 10.sp, color = colors.primary)
                        }
                    }
                }
            }
        }
    }
}
