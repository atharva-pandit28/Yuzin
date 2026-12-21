package com.example.domain.assistant

import com.example.data.local.PersonalAssistantStore
import com.example.data.model.ScheduledReminder
import com.example.data.model.UserTask
import com.example.data.repository.YuzinRepository
import com.example.domain.memory.MemoryIntelligenceCoordinator
import com.example.domain.memory.MemoryPrivacyFilter
import com.example.domain.proactive.ProactiveFollowUpEngine
import com.example.domain.proactive.ProactiveTimeParser
import com.example.domain.speech.NaturalSpeechPreparer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Unified Phase 42 Personal Assistant Coordinator.
 *
 * Orchestrates Room v16 tasks & reminders, owner-scoped extended metadata (DataStore),
 * deterministic daily planning, conversational task operations (text & voice parity),
 * confirmation-gated destructive actions, Phase 33 consent-gated memory hints,
 * opt-in proactive suggestions respecting quiet hours, and Research/Knowledge provenance links.
 */
class PersonalAssistantCoordinator(
    private val repository: YuzinRepository,
    private val store: PersonalAssistantStore,
    private val memoryCoordinator: MemoryIntelligenceCoordinator? = null,
    private val clockMillisProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val _richTasks = MutableStateFlow<List<RichTaskItem>>(emptyList())
    val richTasks: StateFlow<List<RichTaskItem>> = _richTasks.asStateFlow()

    private val _goals = MutableStateFlow<List<PersonalGoal>>(emptyList())
    val goals: StateFlow<List<PersonalGoal>> = _goals.asStateFlow()

    private val _dailyPlan = MutableStateFlow<DailyPlanSummary?>(null)
    val dailyPlan: StateFlow<DailyPlanSummary?> = _dailyPlan.asStateFlow()

    private val _prefs = MutableStateFlow(ProactiveAssistantPrefs())
    val prefs: StateFlow<ProactiveAssistantPrefs> = _prefs.asStateFlow()

    private val _proactiveSuggestions = MutableStateFlow<List<ProactiveSuggestion>>(emptyList())
    val proactiveSuggestions: StateFlow<List<ProactiveSuggestion>> = _proactiveSuggestions.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingAssistantConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingAssistantConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _diagnostics = MutableStateFlow(AssistantDiagnosticsSnapshot())
    val diagnostics: StateFlow<AssistantDiagnosticsSnapshot> = _diagnostics.asStateFlow()

    private val conversationRefsByOwner = mutableMapOf<String, ConversationTaskReference>()
    private var lastLoadedOwner: String = ""

    companion object {
        private const val CONFIRMATION_TTL_MILLIS = 5L * 60L * 1000L
        private const val MAX_GOALS_PER_OWNER = 50
    }

    private fun currentOwner(): String = repository.activeOwnerId.ifBlank { "local_user" }

    private fun hashOwner(ownerId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(ownerId.toByteArray())
        return digest.take(4).joinToString("") { "%02x".format(it) }
    }

    private fun redactError(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return MemoryPrivacyFilter.sanitize(raw).take(160)
    }

    suspend fun refreshState(
        ownerId: String = currentOwner(),
        rawTasksOverride: List<UserTask>? = null,
        rawRemindersOverride: List<ScheduledReminder>? = null,
        isQuietHoursActive: Boolean = false,
        notificationsPermitted: Boolean = true,
        availableWindowStartMillis: Long? = null,
        availableWindowEndMillis: Long? = null
    ) {
        val owner = ownerId.ifBlank { "local_user" }
        val now = clockMillisProvider()
        if (lastLoadedOwner != owner) {
            _pendingConfirmation.value = null
            lastLoadedOwner = owner
        }

        val tasks = rawTasksOverride ?: repository.getAllTasksSync().filter { it.ownerId == owner }
        val reminders = rawRemindersOverride ?: runCatching {
            repository.getAllRemindersSync().filter { it.ownerId == owner }
        }.getOrDefault(emptyList())

        val metaMap = store.loadTaskMetadataMap(owner)
        val rich = SmartTaskManager.enrichTasks(tasks, metaMap, owner, now)
        val goalsList = store.loadGoals(owner)
        val loadedPrefs = store.loadPrefs(owner)
        val audit = store.loadAuditMetrics(owner)

        val plan = DailyPlanningEngine.buildDailyPlan(
            richTasks = rich,
            scheduledReminders = reminders,
            nowMillis = now,
            availableWindowStartMillis = availableWindowStartMillis,
            availableWindowEndMillis = availableWindowEndMillis
        )

        val (suggestions, suppressedCount) = evaluateProactiveSuggestions(
            richTasks = rich,
            goals = goalsList,
            plan = plan,
            prefs = loadedPrefs,
            audit = audit,
            nowMillis = now,
            isQuietHoursActive = isQuietHoursActive,
            notificationsPermitted = notificationsPermitted
        )

        _richTasks.value = rich
        _goals.value = goalsList
        _prefs.value = loadedPrefs
        _dailyPlan.value = plan
        _proactiveSuggestions.value = suggestions

        // Drop expired confirmation automatically
        val pending = _pendingConfirmation.value
        if (pending != null && (pending.ownerId != owner || now > pending.expiresAtMillis)) {
            _pendingConfirmation.value = null
        }

        _diagnostics.value = AssistantDiagnosticsSnapshot(
            initialized = true,
            roomSchemaPreservedV16 = true,
            ownerIdHash = hashOwner(owner),
            totalTasks = rich.size,
            pendingTasks = rich.count { it.status == TaskStatus.PENDING },
            inProgressTasks = rich.count { it.status == TaskStatus.IN_PROGRESS },
            overdueTasks = rich.count { it.isOverdue },
            completedTasks = rich.count { it.status == TaskStatus.COMPLETED },
            cancelledTasks = rich.count { it.status == TaskStatus.CANCELLED },
            activeGoals = goalsList.count { !it.isCompleted },
            pendingConfirmations = if (_pendingConfirmation.value != null) 1 else 0,
            proactiveEnabled = loadedPrefs.enabled,
            proactiveSuppressedCount = suppressedCount + audit.proactiveSuppressedCount,
            activePlanConflicts = plan.conflicts.size,
            lastActionLifecycle = audit.lastLifecycle.name,
            lastActionTimestampMillis = audit.lastActionTimestampMillis,
            lastFailureRedacted = audit.lastFailureRedacted,
            duplicatePreventedCount = audit.duplicatePreventedCount,
            memoryIntegrationActive = memoryCoordinator != null,
            researchLinkSupportActive = true,
            voiceTextParityActive = true,
            externalCalendarConnected = false,
            backgroundAiJobsEnabled = false
        )
    }

    private fun evaluateProactiveSuggestions(
        richTasks: List<RichTaskItem>,
        goals: List<PersonalGoal>,
        plan: DailyPlanSummary,
        prefs: ProactiveAssistantPrefs,
        audit: AssistantAuditMetrics,
        nowMillis: Long,
        isQuietHoursActive: Boolean,
        notificationsPermitted: Boolean
    ): Pair<List<ProactiveSuggestion>, Int> {
        val candidates = mutableListOf<ProactiveSuggestion>()
        var suppressed = 0
        val suppressionReason = when {
            !prefs.enabled -> "Proactive nudges disabled (opt-in)"
            prefs.respectQuietHours && isQuietHoursActive -> "Suppressed during Quiet Hours"
            !notificationsPermitted -> "Notification permission not granted"
            else -> null
        }

        // 1. Overdue tasks
        if (prefs.overdueSurfacingEnabled) {
            richTasks.filter { it.isOverdue }.take(3).forEach { rt ->
                candidates.add(
                    ProactiveSuggestion(
                        id = "ov_${rt.cloudId}",
                        type = ProactiveSuggestionType.OVERDUE_TASK,
                        title = "Overdue: ${if (prefs.redactOnLockScreen) "Task due" else rt.title}",
                        summary = "\"${rt.title}\" is past its deadline. Would you like to complete or reschedule it?",
                        targetTaskId = rt.id,
                        priority = rt.priority,
                        requiresUserApproval = true,
                        suppressedReason = suppressionReason,
                        createdAtMillis = nowMillis
                    )
                )
            }
        }

        // 2. Conflict warnings
        if (prefs.conflictWarningsEnabled) {
            plan.conflicts.take(2).forEachIndexed { idx, conflict ->
                candidates.add(
                    ProactiveSuggestion(
                        id = "conf_$idx",
                        type = ProactiveSuggestionType.SCHEDULE_CONFLICT,
                        title = "Schedule overlap detected",
                        summary = conflict.description,
                        priority = TaskPriority.HIGH,
                        requiresUserApproval = true,
                        suppressedReason = suppressionReason,
                        createdAtMillis = nowMillis
                    )
                )
            }
        }

        // 3. Approaching deadlines (within next 6 hours)
        if (prefs.deadlineAlertsEnabled) {
            val soonCutoff = nowMillis + 6L * 3600L * 1000L
            richTasks.filter {
                it.isActive && !it.isOverdue && it.dueTimeEpochMillis != null && it.dueTimeEpochMillis!! <= soonCutoff
            }.take(2).forEach { rt ->
                val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
                candidates.add(
                    ProactiveSuggestion(
                        id = "soon_${rt.cloudId}",
                        type = ProactiveSuggestionType.DEADLINE_APPROACHING,
                        title = "Deadline approaching",
                        summary = "\"${rt.title}\" is due at ${timeFmt.format(Date(rt.dueTimeEpochMillis!!))}.",
                        targetTaskId = rt.id,
                        priority = rt.priority,
                        requiresUserApproval = true,
                        suppressedReason = suppressionReason,
                        createdAtMillis = nowMillis
                    )
                )
            }
        }

        // 4. Breakdown suggestion for large active tasks
        if (prefs.taskBreakdownSuggestionsEnabled) {
            richTasks.filter {
                it.isActive && (it.estimatedMinutes ?: 0) >= 90
            }.take(1).forEach { rt ->
                candidates.add(
                    ProactiveSuggestion(
                        id = "brk_${rt.cloudId}",
                        type = ProactiveSuggestionType.TASK_BREAKDOWN,
                        title = "Break down larger task",
                        summary = "\"${rt.title}\" looks sizeable (${rt.estimatedMinutes}m). Want suggested steps?",
                        targetTaskId = rt.id,
                        priority = rt.priority,
                        requiresUserApproval = true,
                        suppressedReason = suppressionReason,
                        createdAtMillis = nowMillis
                    )
                )
            }
        }

        // 5. Active goal nudge (when no tasks linked or near target)
        if (prefs.dailyPlanningNudgeEnabled) {
            goals.firstOrNull { !it.isCompleted && it.linkedTaskCloudIds.isEmpty() }?.let { g ->
                candidates.add(
                    ProactiveSuggestion(
                        id = "goal_${g.id}",
                        type = ProactiveSuggestionType.GOAL_PROGRESS,
                        title = "Goal needs a next step",
                        summary = "Goal \"${g.title}\" has no linked tasks yet. Want to add one?",
                        targetGoalId = g.id,
                        priority = TaskPriority.MEDIUM,
                        requiresUserApproval = true,
                        suppressedReason = suppressionReason,
                        createdAtMillis = nowMillis
                    )
                )
            }
        }

        val capped = candidates.take(prefs.maxDailyNudges.coerceIn(1, 10))
        suppressed += capped.count { it.suppressedReason != null }
        if (candidates.size > capped.size) {
            suppressed += (candidates.size - capped.size)
        }
        return capped to suppressed
    }

    suspend fun createTask(
        title: String,
        dueTimeEpochMillis: Long? = null,
        priority: TaskPriority = TaskPriority.MEDIUM,
        category: String? = null,
        description: String = "",
        recurrence: TaskRecurrence = TaskRecurrence.NONE,
        goalId: String? = null,
        provenance: TaskProvenance = TaskProvenance.MANUAL,
        sourceUrl: String? = null,
        sourceTitle: String? = null,
        estimatedMinutes: Int? = null,
        idempotencyKey: String? = null,
        allowDuplicate: Boolean = false,
        ownerId: String = currentOwner(),
        isQuietHoursActive: Boolean = false
    ): AssistantExecutionResult {
        val owner = ownerId.ifBlank { "local_user" }
        val now = clockMillisProvider()
        val (valid, err) = SmartTaskManager.validateTitle(title)
        if (!valid) {
            recordAudit(owner, AssistantActionLifecycle.FAILED, err, now)
            return AssistantExecutionResult(
                isSuccess = false,
                message = err ?: "Invalid task title.",
                lifecycle = AssistantActionLifecycle.FAILED
            )
        }

        val cleanTitle = title.trim()
        val existingRaw = repository.getAllTasksSync().filter { it.ownerId == owner }
        val existingMeta = store.loadTaskMetadataMap(owner)
        val existingRich = SmartTaskManager.enrichTasks(existingRaw, existingMeta, owner, now)
        val idemKey = idempotencyKey ?: SmartTaskManager.buildIdempotencyKey(owner, cleanTitle, dueTimeEpochMillis)
        val seenKeys = store.loadRecentIdempotencyKeys(owner)

        if (!allowDuplicate) {
            val dup = SmartTaskManager.findDuplicateTask(
                ownerId = owner,
                title = cleanTitle,
                dueTimeEpochMillis = dueTimeEpochMillis,
                existingTasks = existingRich,
                idempotencyKey = idemKey,
                recentIdempotencyKeys = seenKeys,
                nowMillis = now
            )
            if (dup != null) {
                incrementDuplicateCounter(owner, now)
                recordRef(owner, createdTaskId = dup.id, refTaskId = dup.id, refTitle = dup.title, nowMillis = now)
                refreshState(ownerId = owner, isQuietHoursActive = isQuietHoursActive)
                return AssistantExecutionResult(
                    isSuccess = true,
                    message = "You already have an active task named \"${dup.title}\", so I didn't create a duplicate.",
                    lifecycle = AssistantActionLifecycle.COMPLETED,
                    affectedTaskId = dup.id,
                    duplicatePrevented = true
                )
            }
        }

        return try {
            val taskId = repository.addTask(
                title = cleanTitle,
                dueTimeEpochMillis = dueTimeEpochMillis,
                ownerId = owner
            )
            if (taskId <= 0L) {
                recordAudit(owner, AssistantActionLifecycle.FAILED, "Database insert failed", now)
                return AssistantExecutionResult(
                    isSuccess = false,
                    message = "Could not save task to local storage.",
                    lifecycle = AssistantActionLifecycle.FAILED
                )
            }
            val savedTask = repository.getAllTasksSync().firstOrNull { it.id == taskId }
            val resolvedCloudId = savedTask?.cloudId ?: "task_$taskId"
            val effectiveCategory = SmartTaskManager.sanitizeCategory(
                category ?: SmartTaskManager.inferCategoryFromTitle(cleanTitle)
            )
            val meta = TaskMetadata(
                cloudId = resolvedCloudId,
                ownerId = owner,
                priority = priority,
                status = TaskStatus.PENDING,
                category = effectiveCategory,
                description = SmartTaskManager.sanitizeDescription(description),
                recurrence = recurrence,
                goalId = goalId,
                idempotencyKey = idemKey,
                provenance = provenance,
                sourceUrl = sourceUrl?.take(500),
                sourceTitle = sourceTitle?.take(160),
                estimatedMinutes = SmartTaskManager.sanitizeEstimatedMinutes(estimatedMinutes),
                updatedAtMillis = now
            )
            store.upsertTaskMetadata(owner, meta)
            store.recordIdempotencyKey(owner, idemKey, now)

            if (!goalId.isNullOrBlank()) {
                linkTaskToGoal(goalId, resolvedCloudId, owner)
            }
            recordRef(owner, createdTaskId = taskId, refTaskId = taskId, refTitle = cleanTitle, nowMillis = now)
            recordAudit(owner, AssistantActionLifecycle.COMPLETED, null, now)
            refreshState(ownerId = owner, isQuietHoursActive = isQuietHoursActive)

            val dueHint = dueTimeEpochMillis?.let {
                val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                " (due ${fmt.format(Date(it))})"
            }.orEmpty()
            val priHint = if (priority != TaskPriority.MEDIUM) " [${priority.displayLabel}]" else ""
            AssistantExecutionResult(
                isSuccess = true,
                message = "Added task \"$cleanTitle\"$priHint$dueHint.",
                lifecycle = AssistantActionLifecycle.COMPLETED,
                affectedTaskId = taskId,
                affectedTaskIds = listOf(taskId)
            )
        } catch (e: Exception) {
            recordAudit(owner, AssistantActionLifecycle.FAILED, redactError(e.message), now)
            AssistantExecutionResult(
                isSuccess = false,
                message = "Failed to save task safely. Please try again.",
                lifecycle = AssistantActionLifecycle.FAILED
            )
        }
    }

    suspend fun updateTaskDetails(
        taskId: Long,
        newTitle: String? = null,
        newDueTimeMillis: Long? = null,
        clearDueTime: Boolean = false,
        newPriority: TaskPriority? = null,
        newStatus: TaskStatus? = null,
        newCategory: String? = null,
        newDescription: String? = null,
        newRecurrence: TaskRecurrence? = null,
        newEstimatedMinutes: Int? = null,
        ownerId: String = currentOwner()
    ): AssistantExecutionResult {
        val owner = ownerId.ifBlank { "local_user" }
        val now = clockMillisProvider()
        val existingTask = repository.getAllTasksSync().firstOrNull { it.id == taskId && it.ownerId == owner }
            ?: return AssistantExecutionResult(
                isSuccess = false,
                message = "Task not found for this account.",
                lifecycle = AssistantActionLifecycle.FAILED
            )

        val updatedTitle = if (newTitle != null) {
            val (ok, err) = SmartTaskManager.validateTitle(newTitle)
            if (!ok) {
                return AssistantExecutionResult(
                    isSuccess = false,
                    message = err ?: "Invalid task title.",
                    lifecycle = AssistantActionLifecycle.FAILED
                )
            }
            newTitle.trim()
        } else existingTask.title

        val updatedDue = when {
            clearDueTime -> null
            newDueTimeMillis != null -> newDueTimeMillis
            else -> existingTask.dueTimeEpochMillis
        }

        val currentMeta = store.loadTaskMetadataMap(owner)[existingTask.cloudId]
            ?: TaskMetadata(cloudId = existingTask.cloudId, ownerId = owner)
        val effectiveStatus = newStatus ?: currentMeta.status
        val isCompleted = effectiveStatus == TaskStatus.COMPLETED

        repository.updateTask(
            existingTask.copy(
                title = updatedTitle,
                dueTimeEpochMillis = updatedDue,
                isCompleted = isCompleted
            )
        )
        val updatedMeta = currentMeta.copy(
            priority = newPriority ?: currentMeta.priority,
            status = effectiveStatus,
            category = if (newCategory != null) SmartTaskManager.sanitizeCategory(newCategory) else currentMeta.category,
            description = if (newDescription != null) SmartTaskManager.sanitizeDescription(newDescription) else currentMeta.description,
            recurrence = newRecurrence ?: currentMeta.recurrence,
            estimatedMinutes = if (newEstimatedMinutes != null) SmartTaskManager.sanitizeEstimatedMinutes(newEstimatedMinutes) else currentMeta.estimatedMinutes,
            updatedAtMillis = now
        )
        store.upsertTaskMetadata(owner, updatedMeta)

        // Recurring rollover: if transitioning to COMPLETED and task recurs, schedule the next occurrence once.
        var rolloverNote = ""
        if (!existingTask.isCompleted && isCompleted && updatedMeta.recurrence != TaskRecurrence.NONE) {
            val nextDue = SmartTaskManager.computeNextRecurrenceDueMillis(updatedDue, updatedMeta.recurrence, now)
            if (nextDue != null) {
                val rollover = createTask(
                    title = updatedTitle,
                    dueTimeEpochMillis = nextDue,
                    priority = updatedMeta.priority,
                    category = updatedMeta.category,
                    description = updatedMeta.description,
                    recurrence = updatedMeta.recurrence,
                    goalId = updatedMeta.goalId,
                    provenance = TaskProvenance.RECURRENCE,
                    estimatedMinutes = updatedMeta.estimatedMinutes,
                    ownerId = owner
                )
                if (rollover.isSuccess && !rollover.duplicatePrevented) {
                    val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                    rolloverNote = " Scheduled next ${updatedMeta.recurrence.displayLabel.lowercase()} occurrence for ${fmt.format(Date(nextDue))}."
                }
            }
        }

        recordRef(owner, refTaskId = taskId, refTitle = updatedTitle, nowMillis = now)
        recordAudit(owner, AssistantActionLifecycle.COMPLETED, null, now)
        refreshState(ownerId = owner)
        return AssistantExecutionResult(
            isSuccess = true,
            message = "Updated task \"$updatedTitle\".$rolloverNote",
            lifecycle = AssistantActionLifecycle.COMPLETED,
            affectedTaskId = taskId,
            affectedTaskIds = listOf(taskId)
        )
    }

    suspend fun requestDeleteTaskWithConfirmation(
        taskIds: List<Long>,
        ownerId: String = currentOwner()
    ): AssistantExecutionResult {
        val owner = ownerId.ifBlank { "local_user" }
        val now = clockMillisProvider()
        val matching = repository.getAllTasksSync()
            .filter { it.ownerId == owner && it.id in taskIds }
        if (matching.isEmpty()) {
            return AssistantExecutionResult(
                isSuccess = false,
                message = "No matching tasks found to delete.",
                lifecycle = AssistantActionLifecycle.FAILED
            )
        }
        val names = matching.joinToString(", ") { "\"${it.title}\"" }
        val pending = PendingAssistantConfirmation(
            id = UUID.randomUUID().toString(),
            ownerId = owner,
            actionType = "DELETE_TASKS",
            summary = "Delete ${matching.size} task(s): $names",
            confirmationPrompt = "Are you sure you want to delete ${matching.size} task(s): $names?",
            targetTaskIds = matching.map { it.id },
            requiresExplicitConfirm = true,
            expiresAtMillis = now + CONFIRMATION_TTL_MILLIS,
            createdAtMillis = now
        )
        _pendingConfirmation.value = pending
        recordAudit(owner, AssistantActionLifecycle.WAITING_FOR_CONFIRMATION, null, now)
        refreshState(ownerId = owner)
        return AssistantExecutionResult(
            isSuccess = true,
            message = pending.confirmationPrompt,
            lifecycle = AssistantActionLifecycle.WAITING_FOR_CONFIRMATION,
            affectedTaskIds = pending.targetTaskIds,
            requiresConfirmation = true,
            pendingConfirmation = pending
        )
    }

    suspend fun confirmPendingAssistantAction(ownerId: String = currentOwner()): AssistantExecutionResult {
        val owner = ownerId.ifBlank { "local_user" }
        val now = clockMillisProvider()
        val pending = _pendingConfirmation.value
            ?: return AssistantExecutionResult(
                isSuccess = false,
                message = "There is no pending action to confirm.",
                lifecycle = AssistantActionLifecycle.IDLE
            )
        if (pending.ownerId != owner) {
            _pendingConfirmation.value = null
            return AssistantExecutionResult(
                isSuccess = false,
                message = "Confirmation rejected: account changed.",
                lifecycle = AssistantActionLifecycle.CANCELLED
            )
        }
        if (now > pending.expiresAtMillis) {
            _pendingConfirmation.value = null
            return AssistantExecutionResult(
                isSuccess = false,
                message = "That confirmation expired. Please repeat your request.",
                lifecycle = AssistantActionLifecycle.CANCELLED
            )
        }
        _pendingConfirmation.value = null
        return when (pending.actionType) {
            "DELETE_TASKS" -> {
                var deletedCount = 0
                pending.targetTaskIds.forEach { tid ->
                    val existing = repository.getAllTasksSync().firstOrNull { it.id == tid && it.ownerId == owner }
                    if (existing != null) {
                        store.removeTaskMetadata(owner, existing.cloudId)
                        repository.deleteTask(tid)
                        deletedCount++
                    }
                }
                recordAudit(owner, AssistantActionLifecycle.COMPLETED, null, now)
                refreshState(ownerId = owner)
                AssistantExecutionResult(
                    isSuccess = deletedCount > 0,
                    message = if (deletedCount > 0) "Deleted $deletedCount task(s)." else "No matching tasks remained to delete.",
                    lifecycle = if (deletedCount > 0) AssistantActionLifecycle.COMPLETED else AssistantActionLifecycle.FAILED,
                    affectedTaskIds = pending.targetTaskIds
                )
            }
            else -> AssistantExecutionResult(
                isSuccess = false,
                message = "Unsupported confirmation action.",
                lifecycle = AssistantActionLifecycle.FAILED
            )
        }
    }

    suspend fun cancelPendingAssistantAction(ownerId: String = currentOwner()): AssistantExecutionResult {
        val owner = ownerId.ifBlank { "local_user" }
        val now = clockMillisProvider()
        _pendingConfirmation.value = null
        recordAudit(owner, AssistantActionLifecycle.CANCELLED, null, now)
        refreshState(ownerId = owner)
        return AssistantExecutionResult(
            isSuccess = true,
            message = "Cancelled. No changes were made.",
            lifecycle = AssistantActionLifecycle.CANCELLED
        )
    }

    suspend fun createGoal(
        title: String,
        category: String = "Personal",
        targetDateMillis: Long? = null,
        notes: String = "",
        ownerId: String = currentOwner()
    ): PersonalGoal? {
        val owner = ownerId.ifBlank { "local_user" }
        val cleanTitle = title.trim().take(160)
        if (cleanTitle.isBlank()) return null
        val now = clockMillisProvider()
        val existing = store.loadGoals(owner)
        val duplicate = existing.firstOrNull {
            !it.isCompleted && SmartTaskManager.normalizeTitle(it.title) == SmartTaskManager.normalizeTitle(cleanTitle)
        }
        if (duplicate != null) return duplicate

        val goal = PersonalGoal(
            id = "goal_${UUID.randomUUID().toString().take(12)}",
            ownerId = owner,
            title = cleanTitle,
            category = SmartTaskManager.sanitizeCategory(category),
            targetDateMillis = targetDateMillis,
            notes = notes.trim().take(500),
            createdAtMillis = now,
            updatedAtMillis = now
        )
        store.saveGoals(owner, (listOf(goal) + existing).take(MAX_GOALS_PER_OWNER))
        refreshState(ownerId = owner)
        return goal
    }

    suspend fun toggleGoalCompleted(goalId: String, completed: Boolean, ownerId: String = currentOwner()) {
        val owner = ownerId.ifBlank { "local_user" }
        val now = clockMillisProvider()
        val updated = store.loadGoals(owner).map {
            if (it.id == goalId) it.copy(isCompleted = completed, updatedAtMillis = now) else it
        }
        store.saveGoals(owner, updated)
        refreshState(ownerId = owner)
    }

    suspend fun deleteGoal(goalId: String, ownerId: String = currentOwner()) {
        val owner = ownerId.ifBlank { "local_user" }
        val updated = store.loadGoals(owner).filterNot { it.id == goalId }
        store.saveGoals(owner, updated)
        refreshState(ownerId = owner)
    }

    private suspend fun linkTaskToGoal(goalId: String, taskCloudId: String, ownerId: String) {
        val goals = store.loadGoals(ownerId)
        val updated = goals.map { g ->
            if (g.id == goalId && taskCloudId !in g.linkedTaskCloudIds) {
                g.copy(
                    linkedTaskCloudIds = g.linkedTaskCloudIds + taskCloudId,
                    updatedAtMillis = clockMillisProvider()
                )
            } else g
        }
        store.saveGoals(ownerId, updated)
    }

    suspend fun updateProactivePrefs(
        prefs: ProactiveAssistantPrefs,
        ownerId: String = currentOwner(),
        isQuietHoursActive: Boolean = false
    ) {
        val owner = ownerId.ifBlank { "local_user" }
        store.savePrefs(owner, prefs)
        refreshState(ownerId = owner, isQuietHoursActive = isQuietHoursActive)
    }

    /**
     * Converts a verified Research or Knowledge Library insight into a task WITH explicit provenance.
     * Caller must confirm intent; never auto-creates unverified commitments silently.
     */
    suspend fun createTaskFromVerifiedSource(
        title: String,
        summary: String,
        provenance: TaskProvenance,
        sourceTitle: String,
        sourceUrl: String? = null,
        dueTimeEpochMillis: Long? = null,
        priority: TaskPriority = TaskPriority.MEDIUM,
        ownerId: String = currentOwner()
    ): AssistantExecutionResult {
        val safeProvenance = if (provenance == TaskProvenance.RESEARCH || provenance == TaskProvenance.KNOWLEDGE) {
            provenance
        } else {
            TaskProvenance.MANUAL
        }
        return createTask(
            title = title,
            dueTimeEpochMillis = dueTimeEpochMillis,
            priority = priority,
            category = if (safeProvenance == TaskProvenance.RESEARCH || safeProvenance == TaskProvenance.KNOWLEDGE) "Study" else null,
            description = summary.take(SmartTaskManager.MAX_DESCRIPTION_LENGTH),
            provenance = safeProvenance,
            sourceUrl = sourceUrl,
            sourceTitle = sourceTitle,
            ownerId = ownerId
        )
    }

    /**
     * Handles natural-language personal assistant turns across BOTH text and voice paths
     * without hijacking normal Gemini chat or Phase 35/40 specialized flows.
     */
    suspend fun tryHandleNaturalTurn(
        userMessage: String,
        conversationId: String,
        ownerId: String = currentOwner(),
        profileMemoryEnabled: Boolean = false,
        isQuietHoursActive: Boolean = false
    ): AssistantTurnOutcome {
        val raw = userMessage.trim()
        if (raw.isBlank()) return AssistantTurnOutcome(handled = false)
        val lower = raw.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()
        val now = clockMillisProvider()
        val owner = ownerId.ifBlank { "local_user" }

        // 0. Handle pending Phase 42 confirmation reply first
        val pending = _pendingConfirmation.value
        if (pending != null && pending.ownerId == owner) {
            if (lower in setOf("yes", "confirm", "yes delete", "go ahead", "haan", "proceed")) {
                val res = confirmPendingAssistantAction(owner)
                return AssistantTurnOutcome(
                    handled = true,
                    replyText = res.message,
                    spokenReplyText = toSpoken(res.message),
                    lifecycle = res.lifecycle,
                    actionType = pending.actionType
                )
            }
            if (lower in setOf("no", "cancel", "stop", "nahi", "never mind", "nevermind")) {
                val res = cancelPendingAssistantAction(owner)
                return AssistantTurnOutcome(
                    handled = true,
                    replyText = res.message,
                    spokenReplyText = toSpoken(res.message),
                    lifecycle = res.lifecycle,
                    actionType = pending.actionType
                )
            }
        }

        // Refresh latest state for accurate context resolution
        refreshState(ownerId = owner, isQuietHoursActive = isQuietHoursActive)
        val currentTasks = _richTasks.value
        val ref = conversationRefsByOwner[owner] ?: ConversationTaskReference()

        // 1. Daily planning & focus queries
        val isPlanQuery = listOf(
            "help me plan my day", "plan my day", "what should i focus on today",
            "what's on my plate today", "whats on my plate today", "organize my day",
            "organize my week", "daily plan", "today's plan", "todays plan",
            "aaj ka plan", "aaj kya karna hai"
        ).any { lower.contains(it) }
        if (isPlanQuery) {
            val plan = _dailyPlan.value ?: return AssistantTurnOutcome(handled = false)
            val text = DailyPlanningEngine.formatReadablePlanSummary(plan)
            recordRefList(owner, plan.priorityToday.map { it.id }, now)
            recordAudit(owner, AssistantActionLifecycle.COMPLETED, null, now)
            return AssistantTurnOutcome(
                handled = true,
                replyText = text,
                spokenReplyText = toSpoken(text),
                lifecycle = AssistantActionLifecycle.COMPLETED,
                actionType = "PLAN_DAY"
            )
        }

        // 2. Overdue tasks query
        val isOverdueQuery = listOf(
            "what's overdue", "whats overdue", "show me what's overdue", "show overdue",
            "overdue tasks", "missed deadlines", "late tasks"
        ).any { lower.contains(it) }
        if (isOverdueQuery) {
            val overdue = currentTasks.filter { it.isOverdue }
            recordRefList(owner, overdue.map { it.id }, now)
            val reply = if (overdue.isEmpty()) {
                "You have no overdue tasks right now."
            } else {
                val lines = overdue.take(8).joinToString("\n") { "• ${it.title} [${it.priority.displayLabel}]" }
                "Overdue tasks (${overdue.size}):\n$lines"
            }
            return AssistantTurnOutcome(
                handled = true,
                replyText = reply,
                spokenReplyText = toSpoken(reply),
                lifecycle = AssistantActionLifecycle.COMPLETED,
                actionType = "LIST_OVERDUE"
            )
        }

        // 3. Reschedule / move task: "Move my study task to Saturday"
        val moveMatch = Regex("""(?i)\b(?:move|reschedule|postpone|shift|push)\s+(?:my\s+|the\s+)?(.+?)\s+to\s+(.+)$""").find(raw)
        if (moveMatch != null && !lower.contains("reminder")) {
            val queryPart = moveMatch.groupValues[1].trim()
            val whenPart = moveMatch.groupValues[2].trim()
            val targets = SmartTaskManager.resolveTaskReferences(queryPart, currentTasks, ref)
            if (targets.isEmpty()) {
                // Only handle if user clearly said "task"
                if (lower.contains("task") || lower.contains("assignment") || lower.contains("to-do")) {
                    val msg = "I couldn't find a matching task for \"$queryPart\". Which task did you want to move?"
                    return AssistantTurnOutcome(
                        handled = true,
                        replyText = msg,
                        spokenReplyText = toSpoken(msg),
                        lifecycle = AssistantActionLifecycle.WAITING_FOR_CONFIRMATION,
                        actionType = "RESCHEDULE_TASK"
                    )
                }
            } else {
                val parsed = ProactiveTimeParser.parseDateTimeExpression(whenPart, now)
                if (parsed == null || parsed.isPastTime) {
                    val msg = "I couldn't resolve \"$whenPart\" to a future date/time. When would you like to move \"${targets.first().title}\"?"
                    return AssistantTurnOutcome(
                        handled = true,
                        replyText = msg,
                        spokenReplyText = toSpoken(msg),
                        lifecycle = AssistantActionLifecycle.WAITING_FOR_CONFIRMATION,
                        actionType = "RESCHEDULE_TASK"
                    )
                }
                val res = updateTaskDetails(
                    taskId = targets.first().id,
                    newDueTimeMillis = parsed.epochMillis,
                    ownerId = owner
                )
                return AssistantTurnOutcome(
                    handled = true,
                    replyText = res.message,
                    spokenReplyText = toSpoken(res.message),
                    lifecycle = res.lifecycle,
                    actionType = "RESCHEDULE_TASK"
                )
            }
        }

        // 4. Contextual multi-task completion: "I finished the first two tasks", "Mark my assignment as completed"
        val finishedRefMatch = Regex("""(?i)\b(?:i\s+)?(?:finished|completed|done\s+with)\s+(?:the\s+|my\s+)?(first\s+(?:two|three|2|3)(?:\s+tasks?)?|first\s+task|second\s+task|third\s+task|last\s+task)\b""").find(raw)
        if (finishedRefMatch != null) {
            val targets = SmartTaskManager.resolveTaskReferences(finishedRefMatch.groupValues[1], currentTasks, ref)
            if (targets.isNotEmpty()) {
                val doneNames = mutableListOf<String>()
                targets.forEach { t ->
                    val r = updateTaskDetails(taskId = t.id, newStatus = TaskStatus.COMPLETED, ownerId = owner)
                    if (r.isSuccess) doneNames.add(t.title)
                }
                val msg = if (doneNames.size == 1) {
                    "Marked \"${doneNames.first()}\" as completed."
                } else {
                    "Marked ${doneNames.size} tasks as completed: ${doneNames.joinToString(", ")}."
                }
                return AssistantTurnOutcome(
                    handled = true,
                    replyText = msg,
                    spokenReplyText = toSpoken(msg),
                    lifecycle = AssistantActionLifecycle.COMPLETED,
                    actionType = "COMPLETE_TASKS"
                )
            }
        }

        // 5. Priority update: "Set priority of study task to high", "Mark report task urgent"
        val priorityMatch = Regex("""(?i)\b(?:set\s+priority\s+(?:of|for)\s+|mark\s+)(?:my\s+|the\s+)?(.+?)\s+(?:as\s+|to\s+)?(urgent|high|medium|low)(?:\s+priority)?$""").find(raw)
        if (priorityMatch != null && (lower.contains("priority") || lower.contains("task"))) {
            val queryPart = priorityMatch.groupValues[1].trim()
            val newPri = TaskPriority.fromString(priorityMatch.groupValues[2])
            val targets = SmartTaskManager.resolveTaskReferences(queryPart, currentTasks, ref)
            if (targets.isNotEmpty()) {
                val res = updateTaskDetails(taskId = targets.first().id, newPriority = newPri, ownerId = owner)
                return AssistantTurnOutcome(
                    handled = true,
                    replyText = "Updated priority of \"${targets.first().title}\" to ${newPri.displayLabel}.",
                    spokenReplyText = toSpoken("Updated priority of ${targets.first().title} to ${newPri.displayLabel}."),
                    lifecycle = res.lifecycle,
                    actionType = "SET_PRIORITY"
                )
            }
        }

        // 6. Start / mark in-progress: "Start my assignment task"
        val startMatch = Regex("""(?i)\b(?:start|begin|working\s+on|mark\s+in\s+progress)\s+(?:my\s+|the\s+)?(.+?)\s+task\b""").find(raw)
        if (startMatch != null) {
            val targets = SmartTaskManager.resolveTaskReferences(startMatch.groupValues[1], currentTasks, ref)
            if (targets.isNotEmpty()) {
                val res = updateTaskDetails(taskId = targets.first().id, newStatus = TaskStatus.IN_PROGRESS, ownerId = owner)
                return AssistantTurnOutcome(
                    handled = true,
                    replyText = "Marked \"${targets.first().title}\" as in progress.",
                    spokenReplyText = toSpoken("Marked ${targets.first().title} as in progress."),
                    lifecycle = res.lifecycle,
                    actionType = "START_TASK"
                )
            }
        }

        // 7. Cancel task (distinct from delete — preserves history)
        val cancelMatch = Regex("""(?i)\bcancel\s+(?:my\s+|the\s+)?(.+?)\s+task\b""").find(raw)
        if (cancelMatch != null) {
            val targets = SmartTaskManager.resolveTaskReferences(cancelMatch.groupValues[1], currentTasks, ref)
            if (targets.isNotEmpty()) {
                val res = updateTaskDetails(taskId = targets.first().id, newStatus = TaskStatus.CANCELLED, ownerId = owner)
                return AssistantTurnOutcome(
                    handled = true,
                    replyText = "Cancelled task \"${targets.first().title}\".",
                    spokenReplyText = toSpoken("Cancelled task ${targets.first().title}."),
                    lifecycle = res.lifecycle,
                    actionType = "CANCEL_TASK"
                )
            }
        }

        // 8. Non-destructive Phase 33 memory hint staging for personal goals/commitments (strictly consent-gated)
        if (profileMemoryEnabled && memoryCoordinator != null && !ProactiveFollowUpEngine.isSensitiveConversation(raw)) {
            if (lower.startsWith("my goal is ") || lower.startsWith("i'm working towards ") || lower.startsWith("i am preparing for ")) {
                runCatching {
                    memoryCoordinator?.stageInferredHint(
                        ownerId = owner,
                        category = "Goals",
                        content = MemoryPrivacyFilter.sanitize(raw).take(180),
                        sourceUserMessage = raw,
                        conversationId = conversationId,
                        profileMemoryEnabled = profileMemoryEnabled
                    )
                }
            }
        }

        return AssistantTurnOutcome(handled = false)
    }

    fun recordListedTasks(taskIds: List<Long>, ownerId: String = currentOwner()) {
        recordRefList(ownerId.ifBlank { "local_user" }, taskIds, clockMillisProvider())
    }

    private fun recordRef(
        ownerId: String,
        createdTaskId: Long? = null,
        refTaskId: Long? = null,
        refTitle: String? = null,
        nowMillis: Long
    ) {
        val current = conversationRefsByOwner[ownerId] ?: ConversationTaskReference()
        conversationRefsByOwner[ownerId] = current.copy(
            lastCreatedTaskId = createdTaskId ?: current.lastCreatedTaskId,
            lastReferencedTaskId = refTaskId ?: current.lastReferencedTaskId,
            lastReferencedTitle = refTitle ?: current.lastReferencedTitle,
            updatedAtMillis = nowMillis
        )
    }

    private fun recordRefList(ownerId: String, taskIds: List<Long>, nowMillis: Long) {
        val current = conversationRefsByOwner[ownerId] ?: ConversationTaskReference()
        conversationRefsByOwner[ownerId] = current.copy(
            lastListedTaskIds = taskIds.take(20),
            updatedAtMillis = nowMillis
        )
    }

    private suspend fun recordAudit(
        ownerId: String,
        lifecycle: AssistantActionLifecycle,
        failureRedacted: String?,
        nowMillis: Long
    ) {
        val prev = store.loadAuditMetrics(ownerId)
        store.saveAuditMetrics(
            ownerId,
            prev.copy(
                lastLifecycle = lifecycle,
                lastActionTimestampMillis = nowMillis,
                lastFailureRedacted = if (lifecycle == AssistantActionLifecycle.FAILED) failureRedacted else prev.lastFailureRedacted
            )
        )
    }

    private suspend fun incrementDuplicateCounter(ownerId: String, nowMillis: Long) {
        val prev = store.loadAuditMetrics(ownerId)
        store.saveAuditMetrics(
            ownerId,
            prev.copy(
                duplicatePreventedCount = prev.duplicatePreventedCount + 1,
                lastActionTimestampMillis = nowMillis
            )
        )
    }

    private fun toSpoken(text: String): String {
        return NaturalSpeechPreparer.cleanForSpeech(text)
    }
}
