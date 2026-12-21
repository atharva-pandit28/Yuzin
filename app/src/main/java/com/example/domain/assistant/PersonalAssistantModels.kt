package com.example.domain.assistant

import com.example.data.model.UserTask

enum class TaskPriority(val rank: Int, val displayLabel: String) {
    LOW(1, "Low"),
    MEDIUM(2, "Medium"),
    HIGH(3, "High"),
    URGENT(4, "Urgent");

    companion object {
        fun fromString(raw: String?): TaskPriority {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: MEDIUM
        }
    }
}

enum class TaskStatus(val displayLabel: String) {
    PENDING("Pending"),
    IN_PROGRESS("In Progress"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled");

    val isTerminal: Boolean
        get() = this == COMPLETED || this == CANCELLED

    companion object {
        fun fromString(raw: String?, fallbackCompleted: Boolean = false): TaskStatus {
            val found = entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
            if (found != null) return found
            return if (fallbackCompleted) COMPLETED else PENDING
        }
    }
}

enum class TaskRecurrence(val displayLabel: String) {
    NONE("None"),
    DAILY("Daily"),
    WEEKDAYS("Weekdays"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly");

    companion object {
        fun fromString(raw: String?): TaskRecurrence {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: NONE
        }
    }
}

enum class TaskProvenance(val displayLabel: String) {
    MANUAL("Manual"),
    VOICE("Voice"),
    CHAT("Chat"),
    FOLLOW_UP("Follow-up"),
    RESEARCH("Research"),
    KNOWLEDGE("Knowledge Library"),
    RECURRENCE("Recurring Rollover");

    companion object {
        fun fromString(raw: String?): TaskProvenance {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: MANUAL
        }
    }
}

data class TaskMetadata(
    val cloudId: String,
    val ownerId: String,
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val status: TaskStatus = TaskStatus.PENDING,
    val category: String = "General",
    val description: String = "",
    val recurrence: TaskRecurrence = TaskRecurrence.NONE,
    val goalId: String? = null,
    val idempotencyKey: String? = null,
    val provenance: TaskProvenance = TaskProvenance.MANUAL,
    val sourceUrl: String? = null,
    val sourceTitle: String? = null,
    val estimatedMinutes: Int? = null,
    val parentTaskCloudId: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class RichTaskItem(
    val task: UserTask,
    val metadata: TaskMetadata,
    val isOverdue: Boolean = false,
    val isDueToday: Boolean = false,
    val isUpcoming: Boolean = false
) {
    val id: Long get() = task.id
    val cloudId: String get() = task.cloudId
    val ownerId: String get() = task.ownerId
    val title: String get() = task.title
    val dueTimeEpochMillis: Long? get() = task.dueTimeEpochMillis
    val priority: TaskPriority get() = metadata.priority
    val status: TaskStatus get() = when {
        metadata.status == TaskStatus.CANCELLED -> TaskStatus.CANCELLED
        task.isCompleted -> TaskStatus.COMPLETED
        metadata.status == TaskStatus.IN_PROGRESS -> TaskStatus.IN_PROGRESS
        else -> TaskStatus.PENDING
    }
    val category: String get() = metadata.category.ifBlank { "General" }
    val description: String get() = metadata.description
    val recurrence: TaskRecurrence get() = metadata.recurrence
    val goalId: String? get() = metadata.goalId
    val provenance: TaskProvenance get() = metadata.provenance
    val sourceUrl: String? get() = metadata.sourceUrl
    val sourceTitle: String? get() = metadata.sourceTitle
    val estimatedMinutes: Int? get() = metadata.estimatedMinutes
    val isActive: Boolean get() = !status.isTerminal && !task.isDeleted
}

data class PersonalGoal(
    val id: String,
    val ownerId: String,
    val title: String,
    val category: String = "Personal",
    val targetDateMillis: Long? = null,
    val notes: String = "",
    val linkedTaskCloudIds: List<String> = emptyList(),
    val isCompleted: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

enum class PlanItemKind(val displayLabel: String) {
    ACTUAL_SCHEDULED_EVENT("Scheduled"),
    SUGGESTED_TASK_SLOT("Suggested"),
    OVERDUE_CARRYOVER("Overdue")
}

data class DailyPlanItem(
    val id: String,
    val title: String,
    val kind: PlanItemKind,
    val startMillis: Long? = null,
    val endMillis: Long? = null,
    val estimatedMinutes: Int? = null,
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val dueTimeEpochMillis: Long? = null,
    val isConfirmedByUser: Boolean = false,
    val sourceTaskId: Long? = null,
    val sourceReminderId: Long? = null,
    val reason: String = ""
)

data class ScheduleConflict(
    val firstTitle: String,
    val secondTitle: String,
    val overlapStartMillis: Long,
    val overlapEndMillis: Long,
    val severity: String = "WARNING",
    val description: String
)

data class DailyPlanSummary(
    val dateMillis: Long,
    val items: List<DailyPlanItem> = emptyList(),
    val actualEvents: List<DailyPlanItem> = emptyList(),
    val suggestedSlots: List<DailyPlanItem> = emptyList(),
    val overdueCarryover: List<DailyPlanItem> = emptyList(),
    val priorityToday: List<RichTaskItem> = emptyList(),
    val upcomingWeek: List<RichTaskItem> = emptyList(),
    val conflicts: List<ScheduleConflict> = emptyList(),
    val hasUserProvidedWindow: Boolean = false,
    val honestNotes: List<String> = emptyList(),
    val completedTodayCount: Int = 0,
    val totalPendingCount: Int = 0,
    val generatedAtMillis: Long = System.currentTimeMillis()
)

data class ProactiveAssistantPrefs(
    val enabled: Boolean = false,
    val deadlineAlertsEnabled: Boolean = false,
    val overdueSurfacingEnabled: Boolean = true,
    val dailyPlanningNudgeEnabled: Boolean = false,
    val conflictWarningsEnabled: Boolean = true,
    val taskBreakdownSuggestionsEnabled: Boolean = false,
    val respectQuietHours: Boolean = true,
    val redactOnLockScreen: Boolean = true,
    val maxDailyNudges: Int = 3,
    val defaultDailyPlanningHour: Int = 8
)

enum class ProactiveSuggestionType(val displayLabel: String) {
    DEADLINE_APPROACHING("Deadline"),
    OVERDUE_TASK("Overdue"),
    SCHEDULE_CONFLICT("Conflict"),
    DAILY_PLANNING("Plan"),
    TASK_BREAKDOWN("Breakdown"),
    GOAL_PROGRESS("Goal")
}

data class ProactiveSuggestion(
    val id: String,
    val type: ProactiveSuggestionType,
    val title: String,
    val summary: String,
    val targetTaskId: Long? = null,
    val targetGoalId: String? = null,
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val requiresUserApproval: Boolean = true,
    val suppressedReason: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

enum class AssistantActionLifecycle(val displayLabel: String) {
    IDLE("Idle"),
    UNDERSTANDING("Understanding"),
    PLANNING("Planning"),
    WAITING_FOR_CONFIRMATION("Waiting for Confirmation"),
    EXECUTING("Executing"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

data class PendingAssistantConfirmation(
    val id: String,
    val ownerId: String,
    val actionType: String,
    val summary: String,
    val confirmationPrompt: String,
    val parameters: Map<String, String> = emptyMap(),
    val targetTaskIds: List<Long> = emptyList(),
    val requiresExplicitConfirm: Boolean = true,
    val expiresAtMillis: Long,
    val createdAtMillis: Long
)

data class AssistantExecutionResult(
    val isSuccess: Boolean,
    val message: String,
    val lifecycle: AssistantActionLifecycle,
    val affectedTaskId: Long? = null,
    val affectedTaskIds: List<Long> = emptyList(),
    val requiresClarification: Boolean = false,
    val clarificationQuestion: String? = null,
    val requiresConfirmation: Boolean = false,
    val pendingConfirmation: PendingAssistantConfirmation? = null,
    val duplicatePrevented: Boolean = false,
    val sourceUsed: String = "local_room_v16"
)

data class AssistantTurnOutcome(
    val handled: Boolean,
    val replyText: String = "",
    val spokenReplyText: String = "",
    val lifecycle: AssistantActionLifecycle = AssistantActionLifecycle.IDLE,
    val requiresConfirmation: Boolean = false,
    val pendingConfirmation: PendingAssistantConfirmation? = null,
    val actionType: String? = null,
    val duplicatePrevented: Boolean = false
)

data class ConversationTaskReference(
    val lastListedTaskIds: List<Long> = emptyList(),
    val lastCreatedTaskId: Long? = null,
    val lastReferencedTaskId: Long? = null,
    val lastReferencedTitle: String? = null,
    val updatedAtMillis: Long = 0L
)

data class AssistantAuditMetrics(
    val lastLifecycle: AssistantActionLifecycle = AssistantActionLifecycle.IDLE,
    val lastActionTimestampMillis: Long = 0L,
    val lastFailureRedacted: String? = null,
    val duplicatePreventedCount: Int = 0,
    val proactiveSuppressedCount: Int = 0,
    val nudgesSentToday: Int = 0,
    val nudgesDayKey: String = ""
)

data class AssistantDiagnosticsSnapshot(
    val initialized: Boolean = false,
    val roomSchemaPreservedV16: Boolean = true,
    val ownerIdHash: String = "none",
    val totalTasks: Int = 0,
    val pendingTasks: Int = 0,
    val inProgressTasks: Int = 0,
    val overdueTasks: Int = 0,
    val completedTasks: Int = 0,
    val cancelledTasks: Int = 0,
    val activeGoals: Int = 0,
    val pendingConfirmations: Int = 0,
    val proactiveEnabled: Boolean = false,
    val proactiveSuppressedCount: Int = 0,
    val activePlanConflicts: Int = 0,
    val lastActionLifecycle: String = AssistantActionLifecycle.IDLE.name,
    val lastActionTimestampMillis: Long = 0L,
    val lastFailureRedacted: String? = null,
    val duplicatePreventedCount: Int = 0,
    val memoryIntegrationActive: Boolean = true,
    val researchLinkSupportActive: Boolean = true,
    val voiceTextParityActive: Boolean = true,
    val externalCalendarConnected: Boolean = false,
    val backgroundAiJobsEnabled: Boolean = false,
    val capabilities: List<String> = listOf(
        "Room v16 primary task store",
        "Owner-scoped extended task metadata (DataStore)",
        "Natural language task & goal operations",
        "Deterministic daily planning (no fabricated events)",
        "Confirmation-gated destructive actions",
        "Consent-gated Phase 33 memory hints",
        "Opt-in proactive nudges honoring quiet hours",
        "Knowledge & Research provenance task links"
    )
)
