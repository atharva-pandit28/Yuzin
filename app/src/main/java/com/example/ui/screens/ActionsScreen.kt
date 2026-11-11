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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.example.data.model.ScheduledReminder
import com.example.data.model.UserNote
import com.example.data.model.UserProfile
import com.example.data.model.UserTask
import com.example.domain.action.ActionRegistry
import com.example.domain.proactive.DailySummary
import com.example.domain.proactive.ProactiveManager
import com.example.ui.theme.*
import com.example.ui.viewmodel.YuzinViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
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
    val history by viewModel.actionHistory.collectAsState()
    val notes by viewModel.allNotes.collectAsState()
    val tasks by viewModel.allTasks.collectAsState()
    val reminders by viewModel.allReminders.collectAsState()
    val profile by viewModel.userProfile.collectAsState()
    val pendingAction by viewModel.pendingAction.collectAsState()
    val dailySummary by viewModel.dailySummaryPreview.collectAsState()

    var selectedTab by remember { mutableStateOf(ActionsTab.QUICK_TOOLS) }
    var showAddNoteDialog by remember { mutableStateOf(false) }
    var showAddTaskDialog by remember { mutableStateOf(false) }
    var showAddReminderDialog by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var noteToEdit by remember { mutableStateOf<UserNote?>(null) }
    var reminderToEdit by remember { mutableStateOf<ScheduledReminder?>(null) }

    // Notification Permission Launcher for Android 13+
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.recordNotificationPermissionStatus(denied = !isGranted)
    }

    Scaffold(
        containerColor = YuzinVoid,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = YuzinVoid),
                title = {
                    Column {
                        Text(
                            text = "Phone Actions & Tools",
                            color = YuzinTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "Native Android intents & proactive companion",
                            color = YuzinTextMuted,
                            fontSize = 11.sp
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = YuzinTextPrimary
                        )
                    }
                },
                actions = {
                    when (selectedTab) {
                        ActionsTab.REMINDERS -> {
                            IconButton(onClick = { showAddReminderDialog = true }) {
                                Icon(Icons.Default.AddAlarm, contentDescription = "New Reminder", tint = YuzinCyanPrimary)
                            }
                        }
                        ActionsTab.NOTES -> {
                            IconButton(onClick = { showAddNoteDialog = true }) {
                                Icon(Icons.Default.Add, contentDescription = "New Note", tint = YuzinCyanPrimary)
                            }
                        }
                        ActionsTab.TASKS -> {
                            IconButton(onClick = { showAddTaskDialog = true }) {
                                Icon(Icons.Default.Add, contentDescription = "New Task", tint = YuzinCyanPrimary)
                            }
                        }
                        ActionsTab.HISTORY -> {
                            if (history.isNotEmpty()) {
                                IconButton(onClick = { viewModel.clearActionHistory() }) {
                                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear History", tint = YuzinError)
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
            // Notification Permission Banner
            if (!ProactiveManager.hasNotificationPermission(context) && !profile.notificationPermissionDenied) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, YuzinCyanPrimary.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = YuzinCyanPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enable Notifications",
                                color = YuzinTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Receive reminder alarms and daily summaries right on time.",
                                color = YuzinTextMuted,
                                fontSize = 11.sp
                            )
                        }
                        Button(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = YuzinCyanPrimary, contentColor = Color(0xFF001F29)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("Allow", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Pending Action Confirmation Card
            AnimatedVisibility(visible = pendingAction != null) {
                pendingAction?.let { pending ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFBBF24))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Confirmation Required",
                                    color = Color(0xFFFBBF24),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = pending.confirmationMessage ?: pending.summary,
                                color = YuzinTextPrimary,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = { viewModel.cancelPendingAction() }
                                ) {
                                    Text("Cancel", color = YuzinTextMuted)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = { viewModel.confirmPendingAction() },
                                    colors = ButtonDefaults.buttonColors(containerColor = YuzinCyanPrimary, contentColor = Color(0xFF001F29))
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
                    val badgeCount = when (tab) {
                        ActionsTab.QUICK_TOOLS -> 8
                        ActionsTab.REMINDERS -> reminders.count { !it.isCompleted }
                        ActionsTab.PROACTIVE -> if (profile.proactiveEnabled) 1 else 0
                        ActionsTab.TASKS -> tasks.count { !it.isCompleted }
                        ActionsTab.NOTES -> notes.size
                        ActionsTab.HISTORY -> history.size
                        ActionsTab.COMMANDS -> 12
                    }

                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedTab = tab },
                        label = {
                            Text(
                                text = if (tab == ActionsTab.PROACTIVE) tab.label else "${tab.label} ($badgeCount)",
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = YuzinCyanPrimary.copy(alpha = 0.2f),
                            selectedLabelColor = YuzinCyanPrimary,
                            containerColor = YuzinSurface,
                            labelColor = YuzinTextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            borderColor = if (isSelected) YuzinCyanPrimary else YuzinSurfaceBorder,
                            enabled = true,
                            selected = isSelected
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Main Content by Tab
            when (selectedTab) {
                ActionsTab.QUICK_TOOLS -> QuickToolsDashboardView(
                    context = context,
                    viewModel = viewModel,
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
                    onDelete = { id -> viewModel.deleteReminder(id) },
                    onAddReminder = { showAddReminderDialog = true }
                )
                ActionsTab.PROACTIVE -> ProactiveSettingsView(
                    profile = profile,
                    viewModel = viewModel,
                    dailySummary = dailySummary
                )
                ActionsTab.TASKS -> TasksListView(
                    tasks = tasks,
                    onToggle = { id, done -> viewModel.toggleTask(id, done) },
                    onDelete = { viewModel.deleteTask(it) }
                )
                ActionsTab.NOTES -> NotesListView(
                    notes = notes,
                    onEdit = { noteToEdit = it },
                    onDelete = { viewModel.deleteNote(it.id) }
                )
                ActionsTab.HISTORY -> ActionHistoryView(history = history)
                ActionsTab.COMMANDS -> CommandsGuideView()
            }
        }
    }

    // Search Web Dialog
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
                    viewModel.recordAction("WEB_SEARCH", "Searched web for \"$query\"")
                } catch (_: Exception) {
                    val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try {
                        context.startActivity(browserIntent)
                        viewModel.recordAction("WEB_SEARCH", "Opened browser search for \"$query\"")
                    } catch (_: Exception) {
                        Toast.makeText(context, "No web browser found", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    // Share Text Dialog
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

    // Add Note Dialog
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

    // Edit Note Dialog
    if (noteToEdit != null) {
        val curr = noteToEdit!!
        NoteEditDialog(
            initialTitle = curr.title,
            initialContent = curr.content,
            titleText = "Edit Note",
            onDismiss = { noteToEdit = null },
            onConfirm = { t, c ->
                viewModel.updateNote(curr.copy(title = t, content = c))
                noteToEdit = null
            }
        )
    }

    // Add Task Dialog
    if (showAddTaskDialog) {
        TaskAddDialog(
            onDismiss = { showAddTaskDialog = false },
            onConfirm = {
                viewModel.addTask(it)
                showAddTaskDialog = false
            }
        )
    }

    // Add Reminder Dialog
    if (showAddReminderDialog) {
        ReminderAddDialog(
            onDismiss = { showAddReminderDialog = false },
            onConfirm = { title, dueMillis ->
                viewModel.createReminder(title, dueMillis)
                showAddReminderDialog = false
            }
        )
    }
}

@Composable
private fun RemindersListView(
    reminders: List<ScheduledReminder>,
    onToggleComplete: (Long) -> Unit,
    onSnooze: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onAddReminder: () -> Unit
) {
    if (reminders.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Alarm, contentDescription = null, tint = YuzinTextMuted, modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("No scheduled reminders", color = YuzinTextSecondary, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Say \"Remind me to call Rahul tomorrow at 10\" or tap + to add one.", color = YuzinTextMuted, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onAddReminder,
                    colors = ButtonDefaults.buttonColors(containerColor = YuzinCyanPrimary, contentColor = Color(0xFF001F29))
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
                    onDelete = { onDelete(reminder.id) }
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
    onDelete: () -> Unit
) {
    val targetTime = reminder.snoozeUntilEpochMillis ?: reminder.dueTimeEpochMillis
    val dateStr = remember(targetTime) {
        SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(targetTime))
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = YuzinSurface),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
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
                        checkedColor = YuzinCyanPrimary,
                        checkmarkColor = Color(0xFF001F29)
                    )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = reminder.title,
                        color = if (reminder.isCompleted) YuzinTextMuted else YuzinTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = if (reminder.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.AccessTime,
                            contentDescription = null,
                            tint = if (reminder.isSnoozed) Color(0xFFFBBF24) else YuzinCyanPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = dateStr,
                            color = if (reminder.isSnoozed) Color(0xFFFBBF24) else YuzinCyanPrimary,
                            fontSize = 11.sp
                        )
                        if (reminder.snoozeCount > 0 && !reminder.isCompleted) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFFFBBF24).copy(alpha = 0.15f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text("Snoozed (${reminder.snoozeCount}x)", color = Color(0xFFFBBF24), fontSize = 9.sp)
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!reminder.isCompleted) {
                        IconButton(onClick = onSnooze, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.Snooze, contentDescription = "Snooze 15m", tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp))
                        }
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = YuzinTextMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProactiveSettingsView(
    profile: UserProfile,
    viewModel: YuzinViewModel,
    dailySummary: DailySummary?
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Global Pause / Resume Switch
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Pause Proactive Notifications", color = YuzinTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("Temporarily halt check-ins and automated alerts", color = YuzinTextMuted, fontSize = 11.sp)
                    }
                    Switch(
                        checked = profile.globalNotificationsPaused,
                        onCheckedChange = { viewModel.setGlobalNotificationsPaused(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFFFBBF24),
                            checkedTrackColor = Color(0xFFFBBF24).copy(alpha = 0.3f)
                        )
                    )
                }
            }
        }

        // Proactive Check-Ins (Opt-in)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Proactive Task & Project Check-ins", color = YuzinTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("Permission-based follow-ups on your active tasks (Never fake concern)", color = YuzinTextMuted, fontSize = 11.sp)
                        }
                        Switch(
                            checked = profile.checkInsEnabled,
                            onCheckedChange = {
                                viewModel.setCheckInsEnabled(it)
                                if (it && !profile.proactiveEnabled) viewModel.setProactiveEnabled(true)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = YuzinCyanPrimary,
                                checkedTrackColor = YuzinCyanPrimary.copy(alpha = 0.3f)
                            )
                        )
                    }

                    if (profile.checkInsEnabled) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Check-in Frequency:", color = YuzinTextSecondary, fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("ONCE_DAILY" to "Daily", "TWICE_DAILY" to "Twice Daily", "EVERY_6_HOURS" to "Every 6h").forEach { (key, label) ->
                                val selected = profile.checkInFrequency == key
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.setCheckInFrequency(key) },
                                    label = { Text(label, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = YuzinCyanPrimary.copy(alpha = 0.2f),
                                        selectedLabelColor = YuzinCyanPrimary
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { viewModel.triggerCheckInNow() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Grounded Check-in In Chat", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Daily Summaries
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Daily Overview & Summaries", color = YuzinTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("Overview of reminders, to-dos & calendar events", color = YuzinTextMuted, fontSize = 11.sp)
                        }
                        Switch(
                            checked = profile.dailySummaryEnabled,
                            onCheckedChange = {
                                viewModel.setDailySummaryEnabled(it)
                                if (it && !profile.proactiveEnabled) viewModel.setProactiveEnabled(true)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = YuzinCyanPrimary,
                                checkedTrackColor = YuzinCyanPrimary.copy(alpha = 0.3f)
                            )
                        )
                    }

                    if (profile.dailySummaryEnabled) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Summary Delivery Time:", color = YuzinTextSecondary, fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("MORNING" to "Morning (8:00 AM)", "EVENING" to "Evening (8:00 PM)", "BOTH" to "Both").forEach { (key, label) ->
                                val selected = profile.dailySummaryPreference == key
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.setDailySummaryPreferences(profile.morningSummaryHour, profile.morningSummaryMinute, key) },
                                    label = { Text(label, fontSize = 10.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = YuzinCyanPrimary.copy(alpha = 0.2f),
                                        selectedLabelColor = YuzinCyanPrimary
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { viewModel.loadDailySummaryPreview() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Summarize, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Preview Today's Summary", fontSize = 11.sp)
                        }

                        if (dailySummary != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Card(
                                colors = CardDefaults.cardColors(containerColor = YuzinVoid),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = dailySummary.summaryBody,
                                    color = YuzinTextPrimary,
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

        // Quiet Hours Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Quiet Hours (Do Not Disturb)", color = YuzinTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("10:00 PM – 7:00 AM • No proactive notifications", color = YuzinTextMuted, fontSize = 11.sp)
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
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = YuzinCyanPrimary,
                                checkedTrackColor = YuzinCyanPrimary.copy(alpha = 0.3f)
                            )
                        )
                    }

                    if (profile.quietHoursEnabled) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Allow urgent reminders during quiet hours", color = YuzinTextSecondary, fontSize = 11.sp)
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
                                },
                                colors = CheckboxDefaults.colors(checkedColor = YuzinCyanPrimary)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReminderAddDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, dueMillis: Long) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var selectedOffsetMinutes by remember { mutableStateOf(60) } // Default 1 hour

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YuzinSurface,
        title = { Text("Schedule New Reminder", color = YuzinTextPrimary) },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("What should Yuzin remind you of?", color = YuzinTextMuted) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = YuzinCyanPrimary,
                        unfocusedBorderColor = YuzinSurfaceBorder,
                        focusedTextColor = YuzinTextPrimary,
                        unfocusedTextColor = YuzinTextPrimary
                    ),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text("Schedule For:", color = YuzinTextSecondary, fontSize = 11.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = selectedOffsetMinutes == 15,
                            onClick = { selectedOffsetMinutes = 15 },
                            label = { Text("In 15 mins", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = selectedOffsetMinutes == 60,
                            onClick = { selectedOffsetMinutes = 60 },
                            label = { Text("In 1 hour", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = selectedOffsetMinutes == 180,
                            onClick = { selectedOffsetMinutes = 180 },
                            label = { Text("In 3 hours", fontSize = 11.sp) }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = selectedOffsetMinutes == 720,
                            onClick = { selectedOffsetMinutes = 720 },
                            label = { Text("Tomorrow Morning", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = selectedOffsetMinutes == 1440,
                            onClick = { selectedOffsetMinutes = 1440 },
                            label = { Text("Tomorrow (24h)", fontSize = 11.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        val due = System.currentTimeMillis() + (selectedOffsetMinutes * 60 * 1000L)
                        onConfirm(title.trim(), due)
                    }
                },
                enabled = title.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = YuzinCyanPrimary, contentColor = Color(0xFF001F29))
            ) {
                Text("Save Reminder")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = YuzinTextPrimary)
            }
        }
    )
}

@Composable
private fun ActionHistoryView(history: List<ActionHistoryItem>) {
    if (history.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.History, contentDescription = null, tint = YuzinTextMuted, modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("No action history recorded yet", color = YuzinTextSecondary, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Commands like timers, alarms, and notes will appear here.", color = YuzinTextMuted, fontSize = 12.sp)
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
    val dateStr = remember(item.timestamp) {
        SimpleDateFormat("h:mm a, MMM d", Locale.getDefault()).format(Date(item.timestamp))
    }

    val (badgeColor, statusText) = when (item.status) {
        "COMPLETED" -> Color(0xFF4ADE80) to "Completed"
        "PENDING_CONFIRMATION" -> Color(0xFFFBBF24) to "Pending"
        "CANCELLED" -> YuzinTextMuted to "Cancelled"
        else -> YuzinError to "Failed"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = YuzinSurface),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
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
                            .background(YuzinCyanPrimary.copy(alpha = 0.15f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = item.actionType.replace("_", " "),
                            color = YuzinCyanPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = dateStr,
                        color = YuzinTextMuted,
                        fontSize = 11.sp
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeColor.copy(alpha = 0.15f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = statusText,
                        color = badgeColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = item.summary,
                color = YuzinTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )

            if (item.resultMessage.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.resultMessage,
                    color = if (item.status == "FAILED") YuzinError else YuzinTextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun NotesListView(
    notes: List<UserNote>,
    onEdit: (UserNote) -> Unit,
    onDelete: (UserNote) -> Unit
) {
    if (notes.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.AutoMirrored.Filled.StickyNote2, contentDescription = null, tint = YuzinTextMuted, modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("No notes saved yet", color = YuzinTextSecondary, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Say \"Save this idea in my notes\" or tap + to create one.", color = YuzinTextMuted, fontSize = 12.sp)
            }
        }
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 20.dp)
        ) {
            items(notes, key = { it.id }) { note ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = note.title,
                                color = YuzinCyanPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row {
                                IconButton(onClick = { onEdit(note) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit", tint = YuzinTextSecondary, modifier = Modifier.size(15.dp))
                                }
                                IconButton(onClick = { onDelete(note) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = YuzinTextSecondary, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = note.content,
                            color = YuzinTextPrimary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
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
    onDelete: (Long) -> Unit
) {
    if (tasks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Checklist, contentDescription = null, tint = YuzinTextMuted, modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("No tasks in your to-do list", color = YuzinTextSecondary, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Say \"Add finish project to my task list\" to add one.", color = YuzinTextMuted, fontSize = 12.sp)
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
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = task.isCompleted,
                            onCheckedChange = { onToggle(task.id, it) },
                            colors = CheckboxDefaults.colors(
                                checkedColor = YuzinCyanPrimary,
                                checkmarkColor = Color(0xFF001F29)
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = task.title,
                            color = if (task.isCompleted) YuzinTextMuted else YuzinTextPrimary,
                            fontSize = 13.sp,
                            textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onDelete(task.id) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Delete", tint = YuzinTextMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandsGuideView() {
    val commands = ActionRegistry.getDefinitions()

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp)
    ) {
        items(commands) { def ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = def.type.displayName,
                            color = YuzinCyanPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (def.requiresConfirmationByDefault) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFFFBBF24).copy(alpha = 0.15f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text("Asks Confirmation", color = Color(0xFFFBBF24), fontSize = 9.sp)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = def.description, color = YuzinTextSecondary, fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Examples (English, Hindi & Hinglish):", color = YuzinTextMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    def.examples.forEach { eg ->
                        Text("• \"$eg\"", color = YuzinTextPrimary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteEditDialog(
    initialTitle: String,
    initialContent: String,
    titleText: String,
    onDismiss: () -> Unit,
    onConfirm: (title: String, content: String) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var content by remember { mutableStateOf(initialContent) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YuzinSurface,
        title = { Text(titleText, color = YuzinTextPrimary) },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("Note Title (optional)", color = YuzinTextMuted) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = YuzinCyanPrimary,
                        unfocusedBorderColor = YuzinSurfaceBorder,
                        focusedTextColor = YuzinTextPrimary,
                        unfocusedTextColor = YuzinTextPrimary
                    ),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    placeholder = { Text("Write your note here…", color = YuzinTextMuted) },
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = YuzinCyanPrimary,
                        unfocusedBorderColor = YuzinSurfaceBorder,
                        focusedTextColor = YuzinTextPrimary,
                        unfocusedTextColor = YuzinTextPrimary
                    )
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (content.isNotBlank()) onConfirm(title.trim(), content.trim())
                },
                enabled = content.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = YuzinCyanPrimary, contentColor = Color(0xFF001F29))
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = YuzinTextPrimary)
            }
        }
    )
}

@Composable
private fun TaskAddDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var title by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YuzinSurface,
        title = { Text("New To-Do Task", color = YuzinTextPrimary) },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text("What needs to be done?", color = YuzinTextMuted) },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = YuzinCyanPrimary,
                    unfocusedBorderColor = YuzinSurfaceBorder,
                    focusedTextColor = YuzinTextPrimary,
                    unfocusedTextColor = YuzinTextPrimary
                ),
                singleLine = true
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) onConfirm(title.trim())
                },
                enabled = title.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = YuzinCyanPrimary, contentColor = Color(0xFF001F29))
            ) {
                Text("Add Task")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = YuzinTextPrimary)
            }
        }
    )
}

@Composable
fun QuickToolsDashboardView(
    context: android.content.Context,
    viewModel: YuzinViewModel,
    onOpenReminderDialog: () -> Unit,
    onOpenNoteDialog: () -> Unit,
    onOpenTaskDialog: () -> Unit,
    onOpenSearchDialog: () -> Unit,
    onOpenShareDialog: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Section 1: Instant Countdown Timers
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                border = androidx.compose.foundation.BorderStroke(0.5.dp, YuzinSurfaceBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Timer, contentDescription = null, tint = YuzinCyanPrimary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("System Countdown Timers", color = YuzinTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text("Starts a native countdown timer in your Android Clock app.", color = YuzinTextMuted, fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(5 to "5 min", 10 to "10 min", 15 to "15 min", 30 to "30 min").forEach { (mins, label) ->
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                                        putExtra(AlarmClock.EXTRA_LENGTH, mins * 60)
                                        putExtra(AlarmClock.EXTRA_MESSAGE, "$mins min Timer - Yuzin")
                                        putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    try {
                                        context.startActivity(intent)
                                        viewModel.recordAction("SET_TIMER", "Started $label countdown timer")
                                        Toast.makeText(context, "Started $label timer", Toast.LENGTH_SHORT).show()
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "Clock app not available", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)
                            ) {
                                Text(label, fontSize = 10.sp, color = YuzinCyanPrimary)
                            }
                        }
                    }
                }
            }
        }

        // Section 2: Instant Clock Alarms
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                border = androidx.compose.foundation.BorderStroke(0.5.dp, YuzinSurfaceBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Alarm, contentDescription = null, tint = YuzinCyanPrimary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Instant System Alarms", color = YuzinTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text("Schedules an exact native alarm in Android Clock.", color = YuzinTextMuted, fontSize = 11.sp)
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
                                        Toast.makeText(context, "Clock app not available", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text(label, fontSize = 11.sp, color = YuzinCyanPrimary)
                            }
                        }
                    }
                }
            }
        }

        // Section 3: Web, Search & Calendar
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                border = androidx.compose.foundation.BorderStroke(0.5.dp, YuzinSurfaceBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Language, contentDescription = null, tint = YuzinCyanPrimary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Search & Calendar", color = YuzinTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onOpenSearchDialog,
                            colors = ButtonDefaults.buttonColors(containerColor = YuzinCyanPrimary, contentColor = Color(0xFF001F29)),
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
                            colors = ButtonDefaults.buttonColors(containerColor = YuzinSurfaceElevated, contentColor = YuzinCyanPrimary),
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
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                border = androidx.compose.foundation.BorderStroke(0.5.dp, YuzinSurfaceBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Apps, contentDescription = null, tint = YuzinCyanPrimary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("System Shortcuts", color = YuzinTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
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
                                    color = YuzinCyanPrimary.copy(alpha = 0.15f),
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(icon, contentDescription = label, tint = YuzinCyanPrimary, modifier = Modifier.size(19.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(label, color = YuzinTextSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // Section 5: Productivity Quick Add
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                border = androidx.compose.foundation.BorderStroke(0.5.dp, YuzinSurfaceBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Bolt, contentDescription = null, tint = YuzinCyanPrimary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Instant Create", color = YuzinTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenReminderDialog,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("+ Reminder", fontSize = 10.sp, color = YuzinCyanPrimary)
                        }
                        OutlinedButton(
                            onClick = onOpenNoteDialog,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("+ Note", fontSize = 10.sp, color = YuzinCyanPrimary)
                        }
                        OutlinedButton(
                            onClick = onOpenTaskDialog,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("+ Task", fontSize = 10.sp, color = YuzinCyanPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchWebDialog(
    onDismiss: () -> Unit,
    onSearch: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YuzinSurface,
        title = { Text("Search the Web", color = YuzinTextPrimary) },
        text = {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Enter search query…", color = YuzinTextMuted) },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = YuzinCyanPrimary,
                    unfocusedBorderColor = YuzinSurfaceBorder,
                    focusedTextColor = YuzinTextPrimary,
                    unfocusedTextColor = YuzinTextPrimary
                ),
                singleLine = true
            )
        },
        confirmButton = {
            Button(
                onClick = { if (query.isNotBlank()) onSearch(query.trim()) },
                enabled = query.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = YuzinCyanPrimary, contentColor = Color(0xFF001F29))
            ) {
                Text("Search")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = YuzinTextPrimary) }
        }
    )
}

@Composable
private fun ShareTextDialog(
    onDismiss: () -> Unit,
    onShare: (String) -> Unit
) {
    var textToShare by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YuzinSurface,
        title = { Text("Share Text via Apps", color = YuzinTextPrimary) },
        text = {
            OutlinedTextField(
                value = textToShare,
                onValueChange = { textToShare = it },
                placeholder = { Text("Message or note to share…", color = YuzinTextMuted) },
                modifier = Modifier.fillMaxWidth().height(100.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = YuzinCyanPrimary,
                    unfocusedBorderColor = YuzinSurfaceBorder,
                    focusedTextColor = YuzinTextPrimary,
                    unfocusedTextColor = YuzinTextPrimary
                )
            )
        },
        confirmButton = {
            Button(
                onClick = { if (textToShare.isNotBlank()) onShare(textToShare.trim()) },
                enabled = textToShare.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = YuzinCyanPrimary, contentColor = Color(0xFF001F29))
            ) {
                Text("Share")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = YuzinTextPrimary) }
        }
    )
}
