package com.example.ui.screens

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
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ActionHistoryItem
import com.example.data.model.UserNote
import com.example.data.model.UserTask
import com.example.domain.action.ActionRegistry
import com.example.domain.action.ActionStatus
import com.example.ui.theme.*
import com.example.ui.viewmodel.YuzinViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ActionsTab(val label: String) {
    HISTORY("Activity Log"),
    NOTES("Notes"),
    TASKS("To-Do List"),
    COMMANDS("Voice Commands")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionsScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit
) {
    val history by viewModel.actionHistory.collectAsState()
    val notes by viewModel.allNotes.collectAsState()
    val tasks by viewModel.allTasks.collectAsState()
    val pendingAction by viewModel.pendingAction.collectAsState()

    var selectedTab by remember { mutableStateOf(ActionsTab.HISTORY) }
    var showAddNoteDialog by remember { mutableStateOf(false) }
    var showAddTaskDialog by remember { mutableStateOf(false) }
    var noteToEdit by remember { mutableStateOf<UserNote?>(null) }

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
                            text = "Native Android intents & local tools",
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
                        ActionsTab.HISTORY -> history.size
                        ActionsTab.NOTES -> notes.size
                        ActionsTab.TASKS -> tasks.count { !it.isCompleted }
                        ActionsTab.COMMANDS -> 10
                    }

                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedTab = tab },
                        label = {
                            Text(
                                text = "${tab.label} ($badgeCount)",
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
                ActionsTab.HISTORY -> ActionHistoryView(history = history)
                ActionsTab.NOTES -> NotesListView(
                    notes = notes,
                    onEdit = { noteToEdit = it },
                    onDelete = { viewModel.deleteNote(it.id) }
                )
                ActionsTab.TASKS -> TasksListView(
                    tasks = tasks,
                    onToggle = { id, done -> viewModel.toggleTask(id, done) },
                    onDelete = { viewModel.deleteTask(it) }
                )
                ActionsTab.COMMANDS -> CommandsGuideView()
            }
        }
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
                Icon(Icons.Default.StickyNote2, contentDescription = null, tint = YuzinTextMuted, modifier = Modifier.size(48.dp))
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
