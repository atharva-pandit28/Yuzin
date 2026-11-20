package com.example.domain.action

import java.util.UUID

enum class ActionType(val displayName: String, val iconDescription: String) {
    SET_TIMER("Set Timer", "Timer"),
    MANAGE_TIMER("Timer Control", "Timer"),
    SET_ALARM("Set Alarm", "Alarm"),
    CREATE_NOTE("Save Note", "Note"),
    MANAGE_NOTE("Manage Note", "Note"),
    MANAGE_TASK("To-Do Task", "Task"),
    OPEN_APP("Open App", "App"),
    OPEN_URL("Open Link", "Web Link"),
    SEARCH_WEB("Search Web", "Search"),
    SHARE_TEXT("Share Text", "Share"),
    VIEW_CALENDAR("View Calendar", "Calendar"),
    CREATE_REMINDER("Set Reminder", "Reminder"),
    MANAGE_REMINDER("Manage Reminder", "Reminder")
}

enum class ActionStatus {
    PENDING_CONFIRMATION,
    EXECUTING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class ActionRequest(
    val id: String = UUID.randomUUID().toString(),
    val actionType: ActionType,
    val parameters: Map<String, String>,
    val summary: String,
    val requiresConfirmation: Boolean = false,
    val confirmationMessage: String? = null,
    val status: ActionStatus = if (requiresConfirmation) ActionStatus.PENDING_CONFIRMATION else ActionStatus.EXECUTING,
    val resultMessage: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

data class ExecutionResult(
    val isSuccess: Boolean,
    val message: String,
    val requiresPermission: String? = null
)
