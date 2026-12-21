package com.example.ui.screens.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.assistant.DailyPlanItem
import com.example.domain.assistant.DailyPlanSummary
import com.example.domain.assistant.PersonalGoal
import com.example.domain.assistant.ProactiveAssistantPrefs
import com.example.domain.assistant.ProactiveSuggestion
import com.example.domain.assistant.RichTaskItem
import com.example.domain.assistant.TaskPriority
import com.example.domain.assistant.TaskRecurrence
import com.example.domain.assistant.TaskStatus
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinPrimaryButton
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AssistantFilter(val label: String) {
    TODAY("Today"),
    OVERDUE("Overdue"),
    HIGH("Priority"),
    UPCOMING("Upcoming"),
    COMPLETED("Done"),
    GOALS("Goals")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PersonalAssistantScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToActions: () -> Unit = {}
) {
    val richTasks by viewModel.richTasks.collectAsStateWithLifecycle()
    val goals by viewModel.personalGoals.collectAsStateWithLifecycle()
    val dailyPlan by viewModel.dailyPlan.collectAsStateWithLifecycle()
    val proactivePrefs by viewModel.proactiveAssistantPrefs.collectAsStateWithLifecycle()
    val proactiveSuggestions by viewModel.proactiveSuggestions.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingAssistantConfirmation.collectAsStateWithLifecycle()
    val feedback by viewModel.latestActionFeedback.collectAsStateWithLifecycle()

    var selectedFilter by remember { mutableStateOf(AssistantFilter.TODAY) }
    var showCreateTaskDialog by remember { mutableStateOf(false) }
    var showCreateGoalDialog by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<RichTaskItem?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshPersonalAssistant()
    }

    val overdueTasks = remember(richTasks) { richTasks.filter { it.isOverdue } }
    val priorityTasks = remember(richTasks) {
        richTasks.filter { it.isActive && (it.priority == TaskPriority.URGENT || it.priority == TaskPriority.HIGH) }
    }
    val todayTasks = remember(richTasks) {
        richTasks.filter { it.isActive && (it.isDueToday || it.isOverdue || it.dueTimeEpochMillis == null) }
    }
    val upcomingTasks = remember(richTasks) { richTasks.filter { it.isUpcoming } }
    val completedTasks = remember(richTasks) { richTasks.filter { it.status == TaskStatus.COMPLETED } }

    val displayedTasks = when (selectedFilter) {
        AssistantFilter.TODAY -> todayTasks
        AssistantFilter.OVERDUE -> overdueTasks
        AssistantFilter.HIGH -> priorityTasks
        AssistantFilter.UPCOMING -> upcomingTasks
        AssistantFilter.COMPLETED -> completedTasks
        AssistantFilter.GOALS -> emptyList()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Personal Assistant",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("assistant_screen_title")
                        )
                        Text(
                            text = "${richTasks.count { it.isActive }} active • ${overdueTasks.size} overdue",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("assistant_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Navigate back"
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = onNavigateToActions,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("assistant_open_actions_btn")
                    ) {
                        Text("Tools")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (selectedFilter == AssistantFilter.GOALS) showCreateGoalDialog = true
                    else showCreateTaskDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .testTag("assistant_fab_add")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = if (selectedFilter == AssistantFilter.GOALS) "Add goal" else "Add task"
                )
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val horizontalPad = if (maxWidth >= 600.dp) 24.dp else 16.dp
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .testTag("assistant_lazy_column"),
                contentPadding = PaddingValues(
                    start = horizontalPad,
                    end = horizontalPad,
                    top = 8.dp,
                    bottom = 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Pending confirmation banner
                if (pendingConfirmation != null) {
                    item(key = "pending_confirm") {
                        YuzinSurfaceCard(
                            borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.5f),
                            modifier = Modifier.testTag("assistant_confirmation_card")
                        ) {
                            Text(
                                text = "Confirmation Required",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = pendingConfirmation!!.confirmationPrompt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                YuzinPrimaryButton(
                                    onClick = { viewModel.confirmPendingAssistantAction() },
                                    modifier = Modifier.testTag("assistant_confirm_action_btn")
                                ) {
                                    Text("Confirm")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.cancelPendingAssistantAction() },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("assistant_cancel_action_btn")
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }

                // Inline transient feedback
                if (feedback != null) {
                    item(key = "feedback") {
                        YuzinSurfaceCard(
                            borderColor = if (feedback!!.isSuccess) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                            }
                        ) {
                            Text(
                                text = feedback!!.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Today's Daily Plan Overview Card
                item(key = "daily_plan") {
                    DailyPlanOverviewCard(
                        plan = dailyPlan,
                        overdueCount = overdueTasks.size,
                        activeGoalsCount = goals.count { !it.isCompleted }
                    )
                }

                // Proactive Suggestions (opt-in aware)
                if (proactiveSuggestions.isNotEmpty()) {
                    item(key = "proactive_suggestions") {
                        ProactiveSuggestionsCard(
                            suggestions = proactiveSuggestions,
                            proactiveEnabled = proactivePrefs.enabled
                        )
                    }
                }

                // Filter Chips
                item(key = "filter_chips") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AssistantFilter.entries.forEach { filter ->
                            val count = when (filter) {
                                AssistantFilter.TODAY -> todayTasks.size
                                AssistantFilter.OVERDUE -> overdueTasks.size
                                AssistantFilter.HIGH -> priorityTasks.size
                                AssistantFilter.UPCOMING -> upcomingTasks.size
                                AssistantFilter.COMPLETED -> completedTasks.size
                                AssistantFilter.GOALS -> goals.count { !it.isCompleted }
                            }
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = { selectedFilter = filter },
                                label = { Text("${filter.label} ($count)") },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("assistant_filter_${filter.name.lowercase()}")
                            )
                        }
                    }
                }

                // Main List Content
                if (selectedFilter == AssistantFilter.GOALS) {
                    item(key = "goals_header") {
                        YuzinSectionHeader(title = "Personal Goals")
                    }
                    if (goals.isEmpty()) {
                        item(key = "goals_empty") {
                            EmptyStateCard(
                                title = "No goals saved yet",
                                body = "Add a goal to track progress across linked tasks.",
                                actionLabel = "Create Goal",
                                onAction = { showCreateGoalDialog = true }
                            )
                        }
                    } else {
                        items(goals, key = { it.id }) { goal ->
                            GoalRowCard(
                                goal = goal,
                                allTasks = richTasks,
                                onToggleComplete = { viewModel.togglePersonalGoal(goal.id, !goal.isCompleted) },
                                onDelete = { viewModel.deletePersonalGoal(goal.id) }
                            )
                        }
                    }
                } else {
                    item(key = "tasks_header") {
                        YuzinSectionHeader(title = "${selectedFilter.label} Tasks")
                    }
                    if (displayedTasks.isEmpty()) {
                        item(key = "tasks_empty") {
                            EmptyStateCard(
                                title = "Nothing in ${selectedFilter.label.lowercase()}",
                                body = "Add a task here or ask Yuzin by voice or chat.",
                                actionLabel = "Quick Add Task",
                                onAction = { showCreateTaskDialog = true }
                            )
                        }
                    } else {
                        items(displayedTasks, key = { it.cloudId }) { item ->
                            RichTaskRowCard(
                                item = item,
                                onToggleComplete = {
                                    val nextStatus = if (item.status == TaskStatus.COMPLETED) {
                                        TaskStatus.PENDING
                                    } else {
                                        TaskStatus.COMPLETED
                                    }
                                    viewModel.updateRichTaskStatus(item.id, nextStatus)
                                },
                                onStart = { viewModel.updateRichTaskStatus(item.id, TaskStatus.IN_PROGRESS) },
                                onEdit = { editingTask = item },
                                onDeleteRequest = { viewModel.requestDeleteAssistantTask(item.id) }
                            )
                        }
                    }
                }

                // Opt-in Proactive Assistant Settings Card
                item(key = "proactive_prefs") {
                    ProactivePreferencesCard(
                        prefs = proactivePrefs,
                        onUpdate = { viewModel.updateProactiveAssistantPrefs(it) }
                    )
                }
            }
        }
    }

    if (showCreateTaskDialog) {
        CreateTaskDialog(
            goals = goals.filter { !it.isCompleted },
            onDismiss = { showCreateTaskDialog = false },
            onCreate = { title, priority, category, recurrence, estMinutes, goalId, description ->
                viewModel.createRichTask(
                    title = title,
                    priority = priority,
                    category = category,
                    recurrence = recurrence,
                    estimatedMinutes = estMinutes,
                    goalId = goalId,
                    description = description
                )
                showCreateTaskDialog = false
            }
        )
    }

    if (showCreateGoalDialog) {
        CreateGoalDialog(
            onDismiss = { showCreateGoalDialog = false },
            onCreate = { title, category, notes ->
                viewModel.createPersonalGoal(title = title, category = category, notes = notes)
                showCreateGoalDialog = false
            }
        )
    }

    val taskToEdit = editingTask
    if (taskToEdit != null) {
        EditTaskDialog(
            item = taskToEdit,
            onDismiss = { editingTask = null },
            onSave = { title, priority, status, category, recurrence, estMinutes, description ->
                viewModel.editRichTask(
                    taskId = taskToEdit.id,
                    newTitle = title,
                    newPriority = priority,
                    newStatus = status,
                    newCategory = category,
                    newRecurrence = recurrence,
                    newEstimatedMinutes = estMinutes,
                    newDescription = description
                )
                editingTask = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyPlanOverviewCard(
    plan: DailyPlanSummary?,
    overdueCount: Int,
    activeGoalsCount: Int
) {
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    YuzinSurfaceCard(
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
        modifier = Modifier.testTag("assistant_daily_plan_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarToday,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Today's Plan",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            YuzinBadge(
                label = if (plan?.hasUserProvidedWindow == true) "Window Planned" else "Priority Order",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            YuzinBadge(
                label = "${plan?.totalPendingCount ?: 0} active",
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface
            )
            YuzinBadge(
                label = "$overdueCount overdue",
                containerColor = if (overdueCount > 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (overdueCount > 0) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
            )
            YuzinBadge(
                label = "${plan?.actualEvents?.size ?: 0} scheduled",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
            YuzinBadge(
                label = "$activeGoalsCount goals",
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }

        if (plan != null && plan.conflicts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = "Schedule conflict warning",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = plan.conflicts.first().description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        val highlights: List<DailyPlanItem> = remember(plan) {
            (plan?.actualEvents.orEmpty().take(2) + plan?.suggestedSlots.orEmpty().take(3))
        }
        if (highlights.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            highlights.forEach { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (entry.startMillis != null) Icons.Rounded.EventAvailable else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (entry.startMillis != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = buildString {
                            if (entry.startMillis != null) {
                                append(timeFmt.format(Date(entry.startMillis)))
                                append(" · ")
                            }
                            append(entry.title)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = entry.kind.displayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (plan != null && plan.honestNotes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = plan.honestNotes.first(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ProactiveSuggestionsCard(
    suggestions: List<ProactiveSuggestion>,
    proactiveEnabled: Boolean
) {
    YuzinSurfaceCard(modifier = Modifier.testTag("assistant_proactive_suggestions_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Assistant Suggestions",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            YuzinBadge(
                label = if (proactiveEnabled) "Active" else "Preview",
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        suggestions.take(3).forEach { s ->
            Column(modifier = Modifier.padding(vertical = 3.dp)) {
                Text(
                    text = s.title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = s.summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (s.suppressedReason != null) {
                    Text(
                        text = s.suppressedReason,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RichTaskRowCard(
    item: RichTaskItem,
    onToggleComplete: () -> Unit,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
    YuzinSurfaceCard(modifier = Modifier.testTag("assistant_task_card_${item.id}")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            IconButton(
                onClick = onToggleComplete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("assistant_task_toggle_${item.id}")
            ) {
                Icon(
                    imageVector = if (item.status == TaskStatus.COMPLETED) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.RadioButtonUnchecked
                    },
                    contentDescription = if (item.status == TaskStatus.COMPLETED) "Reopen task" else "Complete task",
                    tint = if (item.status == TaskStatus.COMPLETED) {
                        MaterialTheme.colorScheme.primary
                    } else if (item.isOverdue) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 6.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (item.status == TaskStatus.COMPLETED) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (item.status == TaskStatus.COMPLETED) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                if (item.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    YuzinBadge(
                        label = item.priority.displayLabel,
                        containerColor = when (item.priority) {
                            TaskPriority.URGENT -> MaterialTheme.colorScheme.errorContainer
                            TaskPriority.HIGH -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = when (item.priority) {
                            TaskPriority.URGENT -> MaterialTheme.colorScheme.onErrorContainer
                            TaskPriority.HIGH -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    YuzinBadge(
                        label = item.category,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (item.status == TaskStatus.IN_PROGRESS) {
                        YuzinBadge(
                            label = "In Progress",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (item.isOverdue) {
                        YuzinBadge(
                            label = "Overdue",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    if (item.recurrence != TaskRecurrence.NONE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Repeat, contentDescription = null, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = item.recurrence.displayLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (item.dueTimeEpochMillis != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = if (item.isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = dateFmt.format(Date(item.dueTimeEpochMillis!!)),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!item.sourceTitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Source: ${item.sourceTitle} (${item.provenance.displayLabel})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (item.status == TaskStatus.PENDING) {
                    IconButton(
                        onClick = onStart,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("assistant_task_start_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Mark in progress",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("assistant_task_edit_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit task",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDeleteRequest,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("assistant_task_delete_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete task",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun GoalRowCard(
    goal: PersonalGoal,
    allTasks: List<RichTaskItem>,
    onToggleComplete: () -> Unit,
    onDelete: () -> Unit
) {
    val linked = remember(goal, allTasks) {
        allTasks.filter { it.cloudId in goal.linkedTaskCloudIds }
    }
    val completedCount = linked.count { it.status == TaskStatus.COMPLETED }
    val progress = if (linked.isEmpty()) {
        if (goal.isCompleted) 1f else 0f
    } else {
        completedCount.toFloat() / linked.size.toFloat()
    }

    YuzinSurfaceCard(modifier = Modifier.testTag("assistant_goal_card_${goal.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Flag,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = goal.title,
                    style = MaterialTheme.typography.titleSmall,
                    textDecoration = if (goal.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                )
                Text(
                    text = "${goal.category} • $completedCount/${linked.size} tasks completed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onToggleComplete,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = if (goal.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (goal.isCompleted) "Reopen goal" else "Complete goal"
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Delete goal",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ProactivePreferencesCard(
    prefs: ProactiveAssistantPrefs,
    onUpdate: (ProactiveAssistantPrefs) -> Unit
) {
    YuzinSurfaceCard(modifier = Modifier.testTag("assistant_proactive_prefs_card")) {
        Text(
            text = "Proactive Assistance (Opt-In)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Honors Quiet Hours, lock-screen redaction, and daily nudge limits. No background AI jobs run.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))
        PrefToggleRow(
            label = "Enable proactive nudges",
            checked = prefs.enabled,
            testTag = "assistant_pref_enabled",
            onCheckedChange = { onUpdate(prefs.copy(enabled = it)) }
        )
        PrefToggleRow(
            label = "Approaching deadline alerts",
            checked = prefs.deadlineAlertsEnabled,
            testTag = "assistant_pref_deadline",
            onCheckedChange = { onUpdate(prefs.copy(deadlineAlertsEnabled = it)) }
        )
        PrefToggleRow(
            label = "Surface overdue tasks",
            checked = prefs.overdueSurfacingEnabled,
            testTag = "assistant_pref_overdue",
            onCheckedChange = { onUpdate(prefs.copy(overdueSurfacingEnabled = it)) }
        )
        PrefToggleRow(
            label = "Conflict warnings",
            checked = prefs.conflictWarningsEnabled,
            testTag = "assistant_pref_conflicts",
            onCheckedChange = { onUpdate(prefs.copy(conflictWarningsEnabled = it)) }
        )
        PrefToggleRow(
            label = "Redact task titles on lock screen",
            checked = prefs.redactOnLockScreen,
            testTag = "assistant_pref_redact",
            onCheckedChange = { onUpdate(prefs.copy(redactOnLockScreen = it)) }
        )
    }
}

@Composable
private fun PrefToggleRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(testTag)
        )
    }
}

@Composable
private fun EmptyStateCard(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    YuzinSurfaceCard {
        Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onAction,
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Text(actionLabel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateTaskDialog(
    goals: List<PersonalGoal>,
    onDismiss: () -> Unit,
    onCreate: (String, TaskPriority, String, TaskRecurrence, Int?, String?, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Personal") }
    var priority by remember { mutableStateOf(TaskPriority.MEDIUM) }
    var recurrence by remember { mutableStateOf(TaskRecurrence.NONE) }
    var estMinutes by remember { mutableStateOf("30") }
    var selectedGoalId by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("assistant_create_task_title")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Notes (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = estMinutes,
                    onValueChange = { estMinutes = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Estimated minutes") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Priority", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TaskPriority.entries.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p.displayLabel) }
                        )
                    }
                }
                Text("Repeat", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TaskRecurrence.entries.forEach { r ->
                        FilterChip(
                            selected = recurrence == r,
                            onClick = { recurrence = r },
                            label = { Text(r.displayLabel) }
                        )
                    }
                }
                if (goals.isNotEmpty()) {
                    Text("Link Goal", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        goals.take(4).forEach { g ->
                            FilterChip(
                                selected = selectedGoalId == g.id,
                                onClick = { selectedGoalId = if (selectedGoalId == g.id) null else g.id },
                                label = { Text(g.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (title.isNotBlank()) {
                        onCreate(title, priority, category, recurrence, estMinutes.toIntOrNull(), selectedGoalId, description)
                    }
                },
                modifier = Modifier.testTag("assistant_create_task_save")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun CreateGoalDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Personal") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Goal title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (title.isNotBlank()) onCreate(title, category, notes) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditTaskDialog(
    item: RichTaskItem,
    onDismiss: () -> Unit,
    onSave: (String, TaskPriority, TaskStatus, String, TaskRecurrence, Int?, String) -> Unit
) {
    var title by remember { mutableStateOf(item.title) }
    var description by remember { mutableStateOf(item.description) }
    var category by remember { mutableStateOf(item.category) }
    var priority by remember { mutableStateOf(item.priority) }
    var status by remember { mutableStateOf(item.status) }
    var recurrence by remember { mutableStateOf(item.recurrence) }
    var estMinutes by remember { mutableStateOf((item.estimatedMinutes ?: 30).toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Notes") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = estMinutes,
                    onValueChange = { estMinutes = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Estimated minutes") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Status", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TaskStatus.entries.forEach { s ->
                        FilterChip(
                            selected = status == s,
                            onClick = { status = s },
                            label = { Text(s.displayLabel) }
                        )
                    }
                }
                Text("Priority", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TaskPriority.entries.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p.displayLabel) }
                        )
                    }
                }
                Text("Repeat", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TaskRecurrence.entries.forEach { r ->
                        FilterChip(
                            selected = recurrence == r,
                            onClick = { recurrence = r },
                            label = { Text(r.displayLabel) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (title.isNotBlank()) {
                    onSave(title, priority, status, category, recurrence, estMinutes.toIntOrNull(), description)
                }
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
