package com.example.ui.screens.actions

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.model.ActionHistoryItem
import com.example.data.model.UserNote
import com.example.data.model.UserTask
import com.example.domain.action.ActionDefinition
import com.example.domain.action.ActionRegistry
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinPrimaryButton
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.YuzinWindowSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TasksListView(
    tasks: List<UserTask>,
    windowSize: YuzinWindowSize,
    onToggle: (Long, Boolean) -> Unit,
    onDeleteRequest: (UserTask) -> Unit,
    onUpdateDeadline: (UserTask, Long?) -> Unit,
    onAddTask: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (tasks.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(YuzinTheme.spacing.lg)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Checklist,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(YuzinTheme.spacing.xs))
                Text(
                    text = "No tasks in your to-do list",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(YuzinTheme.spacing.xxs))
                Text(
                    text = "Say \"Add submit report to my task list\" or tap + above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
                YuzinPrimaryButton(onClick = onAddTask) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Task")
                }
            }
        }
    } else {
        val useTwoColumns = windowSize != YuzinWindowSize.COMPACT
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs),
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = YuzinTheme.spacing.lg)
        ) {
            if (useTwoColumns) {
                items(tasks.chunked(2), key = { it.first().id }) { pair ->
                    TwoColumnAdaptiveRow(left = pair[0], right = pair.getOrNull(1)) { task ->
                        TaskItemCard(
                            task = task,
                            onToggle = { onToggle(task.id, it) },
                            onDeleteRequest = { onDeleteRequest(task) },
                            onUpdateDeadline = { onUpdateDeadline(task, it) }
                        )
                    }
                }
            } else {
                items(tasks, key = { it.id }) { task ->
                    TaskItemCard(
                        task = task,
                        onToggle = { onToggle(task.id, it) },
                        onDeleteRequest = { onDeleteRequest(task) },
                        onUpdateDeadline = { onUpdateDeadline(task, it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskItemCard(
    task: UserTask,
    onToggle: (Boolean) -> Unit,
    onDeleteRequest: () -> Unit,
    onUpdateDeadline: (Long?) -> Unit
) {
    YuzinSurfaceCard(
        modifier = Modifier.testTag("task_card_${task.id}"),
        contentPadding = YuzinTheme.spacing.compactCardPadding
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = task.isCompleted,
                onCheckedChange = onToggle,
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary,
                    checkmarkColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.minimumInteractiveComponentSize()
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (task.isCompleted) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                )
                task.dueTimeEpochMillis?.let { due ->
                    val dueStr = remember(due) {
                        SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(due))
                    }
                    Text(
                        text = "Due: $dueStr",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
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
                        onUpdateDeadline(nextDeadline)
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Event,
                        contentDescription = if (task.dueTimeEpochMillis == null) "Set tomorrow deadline" else "Clear deadline",
                        tint = if (task.dueTimeEpochMillis != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            IconButton(
                onClick = onDeleteRequest,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "Delete Task",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun NotesListView(
    notes: List<UserNote>,
    searchQuery: String,
    windowSize: YuzinWindowSize,
    onSearchQueryChange: (String) -> Unit,
    onEdit: (UserNote) -> Unit,
    onDeleteRequest: (UserNote) -> Unit,
    onAddNote: () -> Unit,
    modifier: Modifier = Modifier
) {
    val filtered = remember(notes, searchQuery) {
        if (searchQuery.isBlank()) notes
        else notes.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.content.contains(searchQuery, ignoreCase = true)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (notes.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Search notes…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = YuzinTheme.spacing.sm)
                    .testTag("notes_search_input")
            )
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(YuzinTheme.spacing.lg)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.StickyNote2,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(YuzinTheme.spacing.xs))
                    Text(
                        text = if (notes.isEmpty()) "No notes saved yet" else "No notes match \"$searchQuery\"",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(YuzinTheme.spacing.sm))
                    if (notes.isEmpty()) {
                        YuzinPrimaryButton(onClick = onAddNote) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create Note")
                        }
                    }
                }
            }
        } else {
            val useTwoColumns = windowSize != YuzinWindowSize.COMPACT
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = YuzinTheme.spacing.lg)
            ) {
                if (useTwoColumns) {
                    items(filtered.chunked(2), key = { it.first().id }) { pair ->
                        TwoColumnAdaptiveRow(left = pair[0], right = pair.getOrNull(1)) { note ->
                            NoteItemCard(
                                note = note,
                                onEdit = { onEdit(note) },
                                onDeleteRequest = { onDeleteRequest(note) }
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { note ->
                        NoteItemCard(
                            note = note,
                            onEdit = { onEdit(note) },
                            onDeleteRequest = { onDeleteRequest(note) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteItemCard(
    note: UserNote,
    onEdit: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    YuzinSurfaceCard(
        modifier = Modifier.testTag("note_card_${note.id}"),
        contentPadding = YuzinTheme.spacing.compactCardPadding
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = note.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            Row {
                IconButton(onClick = onEdit, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit Note",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDeleteRequest, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete Note",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Text(
            text = note.content,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun ActionHistoryView(
    history: List<ActionHistoryItem>,
    windowSize: YuzinWindowSize,
    modifier: Modifier = Modifier
) {
    if (history.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(YuzinTheme.spacing.xs))
                Text(
                    text = "No action history recorded yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(YuzinTheme.spacing.xxs))
                Text(
                    text = "Timers, reminders, notes, and tasks will log here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    } else {
        val useTwoColumns = windowSize != YuzinWindowSize.COMPACT
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs),
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = YuzinTheme.spacing.lg)
        ) {
            if (useTwoColumns) {
                items(history.chunked(2), key = { it.first().id }) { pair ->
                    TwoColumnAdaptiveRow(left = pair[0], right = pair.getOrNull(1)) { item ->
                        ActionHistoryCard(item)
                    }
                }
            } else {
                items(history, key = { it.id }) { item ->
                    ActionHistoryCard(item)
                }
            }
        }
    }
}

@Composable
private fun ActionHistoryCard(item: ActionHistoryItem) {
    val semantic = YuzinTheme.colors
    val dateStr = remember(item.timestamp) {
        SimpleDateFormat("h:mm a, MMM d", Locale.getDefault()).format(Date(item.timestamp))
    }

    val (badgeBg, badgeFg, statusText) = when (item.status) {
        "COMPLETED" -> Triple(semantic.successContainer, semantic.onSuccessContainer, "Completed")
        "PENDING_CONFIRMATION" -> Triple(semantic.warningContainer, semantic.onWarningContainer, "Pending")
        "CANCELLED" -> Triple(semantic.disabledContainer, semantic.disabledContent, "Cancelled")
        else -> Triple(semantic.errorContainer, semantic.onErrorContainer, "Failed")
    }

    YuzinSurfaceCard(contentPadding = YuzinTheme.spacing.compactCardPadding) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                YuzinBadge(
                    label = item.actionType.replace("_", " "),
                    selected = true
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = dateStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            YuzinBadge(
                label = statusText,
                containerColor = badgeBg,
                contentColor = badgeFg
            )
        }

        Text(
            text = item.summary,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )

        if (item.resultMessage.isNotBlank()) {
            Text(
                text = item.resultMessage,
                style = MaterialTheme.typography.bodySmall,
                color = if (item.status == "FAILED") {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
fun CommandsGuideView(
    windowSize: YuzinWindowSize,
    modifier: Modifier = Modifier
) {
    val commands = ActionRegistry.getDefinitions()
    val useTwoColumns = windowSize != YuzinWindowSize.COMPACT

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = YuzinTheme.spacing.lg)
    ) {
        if (useTwoColumns) {
            items(commands.chunked(2), key = { it.first().type.name }) { pair ->
                TwoColumnAdaptiveRow(left = pair[0], right = pair.getOrNull(1)) { def ->
                    CommandGuideCard(def)
                }
            }
        } else {
            items(commands, key = { it.type.name }) { def ->
                CommandGuideCard(def)
            }
        }
    }
}

@Composable
private fun CommandGuideCard(def: ActionDefinition) {
    val semantic = YuzinTheme.colors
    YuzinSurfaceCard(contentPadding = YuzinTheme.spacing.compactCardPadding) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Text(
                text = def.type.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            if (def.requiresConfirmationByDefault) {
                YuzinBadge(
                    label = "Asks Confirmation",
                    containerColor = semantic.warningContainer,
                    contentColor = semantic.onWarningContainer
                )
            }
        }
        Text(
            text = def.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Examples (English, Hindi & Hinglish):",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
        def.examples.forEach { eg ->
            Text(
                text = "• \"$eg\"",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
