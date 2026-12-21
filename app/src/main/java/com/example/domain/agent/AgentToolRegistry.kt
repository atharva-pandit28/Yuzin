package com.example.domain.agent

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.example.domain.action.ActionType

class AgentToolRegistry {

    private val toolsById: LinkedHashMap<String, AgentToolDefinition> = linkedMapOf()

    init {
        registerAll(defaultDefinitions())
    }

    private fun registerAll(list: List<AgentToolDefinition>) {
        list.forEach { toolsById[it.toolId] = it }
    }

    fun listTools(): List<AgentToolDefinition> = toolsById.values.toList()

    fun getTool(toolId: String): AgentToolDefinition? = toolsById[toolId]

    fun checkAvailability(context: Context, tool: AgentToolDefinition): ToolAvailabilityStatus {
        for (perm in tool.requiredPermissions) {
            // Normal install-time permission (e.g., SET_ALARM) or dangerous permission (READ_CALENDAR)
            if (perm == Manifest.permission.READ_CALENDAR) {
                val granted = ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    return ToolAvailabilityStatus(
                        toolId = tool.toolId,
                        available = false,
                        reason = "Requires Calendar permission (READ_CALENDAR)."
                    )
                }
            }
        }
        return ToolAvailabilityStatus(toolId = tool.toolId, available = true)
    }

    fun validateArguments(toolId: String, arguments: Map<String, String>): Result<AgentToolDefinition> {
        val def = toolsById[toolId]
            ?: return Result.failure(IllegalArgumentException("Tool '$toolId' is not registered."))

        val allowedKeys = def.inputSchema.map { it.name }.toSet()
        // Permit internal ActionParser enrichment keys only for Android ActionType-mapped tools when harmless
        val extraKeysAllowed = if (def.mappedActionType != null) {
            setOf(
                "durationSeconds", "durationMinutes", "label", "hour", "minute", "amPm",
                "title", "content", "operation", "query", "filter", "appName", "url", "text",
                "queryDate", "dueTime", "recurrenceRule", "snoozeMinutes", "scope",
                "ambiguityReason", "isPastTime", "isCallReminder", "contactQueryName",
                "targetDateMillis"
            )
        } else {
            emptySet()
        }

        for (argKey in arguments.keys) {
            if (argKey !in allowedKeys && argKey !in extraKeysAllowed) {
                return Result.failure(
                    IllegalArgumentException("Unexpected argument '$argKey' for tool '$toolId'.")
                )
            }
        }

        for (field in def.inputSchema) {
            val raw = arguments[field.name]
            if (field.required && raw.isNullOrBlank()) {
                return Result.failure(
                    IllegalArgumentException("Tool '$toolId' requires '${field.name}'.")
                )
            }
            if (raw.isNullOrBlank()) continue
            if (raw.length > field.maxLength) {
                return Result.failure(
                    IllegalArgumentException("Argument '${field.name}' exceeds max length ${field.maxLength}.")
                )
            }
            when (field.type) {
                SchemaFieldType.INT -> {
                    val intVal = raw.toIntOrNull()
                        ?: return Result.failure(IllegalArgumentException("Argument '${field.name}' must be an integer."))
                    if (field.minInt != null && intVal < field.minInt) {
                        return Result.failure(IllegalArgumentException("Argument '${field.name}' must be >= ${field.minInt}."))
                    }
                    if (field.maxInt != null && intVal > field.maxInt) {
                        return Result.failure(IllegalArgumentException("Argument '${field.name}' must be <= ${field.maxInt}."))
                    }
                }
                SchemaFieldType.BOOLEAN -> {
                    if (raw != "true" && raw != "false") {
                        return Result.failure(IllegalArgumentException("Argument '${field.name}' must be boolean."))
                    }
                }
                SchemaFieldType.STRING -> {
                    if (field.allowedValues.isNotEmpty() && raw.uppercase() !in field.allowedValues) {
                        return Result.failure(
                            IllegalArgumentException("Argument '${field.name}' must be one of ${field.allowedValues}.")
                        )
                    }
                }
            }
        }
        return Result.success(def)
    }

    private fun defaultDefinitions(): List<AgentToolDefinition> = listOf(
        AgentToolDefinition(
            toolId = "knowledge.search",
            name = "Search Knowledge Library",
            description = "Search approved documents in the local Hybrid RAG Knowledge Library.",
            inputSchema = listOf(
                AgentToolSchemaField("query", SchemaFieldType.STRING, required = true, maxLength = 240),
                AgentToolSchemaField("topK", SchemaFieldType.INT, required = false, minInt = 1, maxInt = 10)
            ),
            outputSchema = listOf("summary", "citations", "count"),
            baseRiskLevel = ActionRiskLevel.LOW,
            defaultRequiresConfirmation = false
        ),
        AgentToolDefinition(
            toolId = "memory.search",
            name = "Search Approved Memories",
            description = "Retrieve relevant owner-approved conversational memories.",
            inputSchema = listOf(
                AgentToolSchemaField("query", SchemaFieldType.STRING, required = true, maxLength = 200),
                AgentToolSchemaField("maxResults", SchemaFieldType.INT, required = false, minInt = 1, maxInt = 10)
            ),
            outputSchema = listOf("summary", "count"),
            baseRiskLevel = ActionRiskLevel.LOW,
            defaultRequiresConfirmation = false
        ),
        AgentToolDefinition(
            toolId = "conversation.summarize",
            name = "Summarize Conversation",
            description = "Create a concise summary of recent turns in this session.",
            inputSchema = listOf(
                AgentToolSchemaField("focus", SchemaFieldType.STRING, required = false, maxLength = 160)
            ),
            outputSchema = listOf("summary"),
            baseRiskLevel = ActionRiskLevel.LOW,
            defaultRequiresConfirmation = false
        ),
        AgentToolDefinition(
            toolId = "research.investigate",
            name = "Grounded Research Investigation",
            description = "Run bounded multi-source verification and evidence synthesis.",
            inputSchema = listOf(
                AgentToolSchemaField("query", SchemaFieldType.STRING, required = true, maxLength = 300),
                AgentToolSchemaField("forceResearch", SchemaFieldType.BOOLEAN, required = false)
            ),
            outputSchema = listOf("summary", "status", "sourceCount"),
            baseRiskLevel = ActionRiskLevel.LOW,
            defaultRequiresConfirmation = false
        ),
        AgentToolDefinition(
            toolId = "timer.create",
            name = "Set Timer",
            description = "Start a countdown timer in Room & AlarmManager.",
            inputSchema = listOf(
                AgentToolSchemaField("durationSeconds", SchemaFieldType.INT, required = false, minInt = 1, maxInt = 86400),
                AgentToolSchemaField("durationMinutes", SchemaFieldType.INT, required = false, minInt = 1, maxInt = 1440),
                AgentToolSchemaField("label", SchemaFieldType.STRING, required = false, maxLength = 80)
            ),
            outputSchema = listOf("status", "message"),
            requiredPermissions = listOf("com.android.alarm.permission.SET_ALARM"),
            baseRiskLevel = ActionRiskLevel.MEDIUM,
            defaultRequiresConfirmation = true,
            mappedActionType = ActionType.SET_TIMER
        ),
        AgentToolDefinition(
            toolId = "timer.manage",
            name = "Manage Timers",
            description = "Check, pause, resume, reset, or cancel active timers.",
            inputSchema = listOf(
                AgentToolSchemaField("operation", SchemaFieldType.STRING, required = true, allowedValues = setOf("CHECK", "PAUSE", "RESUME", "RESET", "CANCEL")),
                AgentToolSchemaField("label", SchemaFieldType.STRING, required = false, maxLength = 80)
            ),
            outputSchema = listOf("status", "message"),
            baseRiskLevel = ActionRiskLevel.MEDIUM,
            mappedActionType = ActionType.MANAGE_TIMER
        ),
        AgentToolDefinition(
            toolId = "alarm.set",
            name = "Set Alarm",
            description = "Schedule an alarm through Android Clock.",
            inputSchema = listOf(
                AgentToolSchemaField("hour", SchemaFieldType.INT, required = true, minInt = 1, maxInt = 23),
                AgentToolSchemaField("minute", SchemaFieldType.INT, required = true, minInt = 0, maxInt = 59),
                AgentToolSchemaField("amPm", SchemaFieldType.STRING, required = false, allowedValues = setOf("AM", "PM")),
                AgentToolSchemaField("label", SchemaFieldType.STRING, required = false, maxLength = 80)
            ),
            outputSchema = listOf("status", "message"),
            requiredPermissions = listOf("com.android.alarm.permission.SET_ALARM"),
            baseRiskLevel = ActionRiskLevel.MEDIUM,
            defaultRequiresConfirmation = true,
            mappedActionType = ActionType.SET_ALARM
        ),
        AgentToolDefinition(
            toolId = "note.create",
            name = "Save Note",
            description = "Save a new persistent note in owner Room storage.",
            inputSchema = listOf(
                AgentToolSchemaField("content", SchemaFieldType.STRING, required = true, maxLength = 2000),
                AgentToolSchemaField("title", SchemaFieldType.STRING, required = false, maxLength = 120)
            ),
            outputSchema = listOf("status", "message"),
            baseRiskLevel = ActionRiskLevel.MEDIUM,
            defaultRequiresConfirmation = true,
            mappedActionType = ActionType.CREATE_NOTE
        ),
        AgentToolDefinition(
            toolId = "note.manage",
            name = "Manage Notes",
            description = "List, search, edit, or delete saved notes.",
            inputSchema = listOf(
                AgentToolSchemaField("operation", SchemaFieldType.STRING, required = true, allowedValues = setOf("LIST", "SEARCH", "EDIT", "DELETE")),
                AgentToolSchemaField("query", SchemaFieldType.STRING, required = false, maxLength = 160),
                AgentToolSchemaField("content", SchemaFieldType.STRING, required = false, maxLength = 2000)
            ),
            outputSchema = listOf("status", "message"),
            baseRiskLevel = ActionRiskLevel.MEDIUM,
            mappedActionType = ActionType.MANAGE_NOTE
        ),
        AgentToolDefinition(
            toolId = "task.manage",
            name = "Manage Tasks",
            description = "Add, list, edit, start, reschedule, prioritize, complete, cancel, or delete to-do items.",
            inputSchema = listOf(
                AgentToolSchemaField(
                    "operation",
                    SchemaFieldType.STRING,
                    required = true,
                    allowedValues = setOf("ADD", "LIST", "COMPLETE", "EDIT", "START", "CANCEL", "UPDATE_DEADLINE", "SET_PRIORITY", "DELETE")
                ),
                AgentToolSchemaField("title", SchemaFieldType.STRING, required = false, maxLength = 200),
                AgentToolSchemaField("priority", SchemaFieldType.STRING, required = false, allowedValues = setOf("LOW", "MEDIUM", "HIGH", "URGENT")),
                AgentToolSchemaField("filter", SchemaFieldType.STRING, required = false, allowedValues = setOf("PENDING", "IN_PROGRESS", "OVERDUE", "COMPLETED", "ALL"))
            ),
            outputSchema = listOf("status", "message"),
            baseRiskLevel = ActionRiskLevel.MEDIUM,
            mappedActionType = ActionType.MANAGE_TASK
        ),
        AgentToolDefinition(
            toolId = "assistant.plan_day",
            name = "Plan Day",
            description = "Generate a deterministic daily plan separating actual reminders from suggested task priorities.",
            inputSchema = listOf(
                AgentToolSchemaField("windowStart", SchemaFieldType.STRING, required = false, maxLength = 64),
                AgentToolSchemaField("windowEnd", SchemaFieldType.STRING, required = false, maxLength = 64)
            ),
            outputSchema = listOf("summary", "overdueCount", "conflictCount"),
            baseRiskLevel = ActionRiskLevel.LOW,
            defaultRequiresConfirmation = false
        ),
        AgentToolDefinition(
            toolId = "reminder.create",
            name = "Create Reminder",
            description = "Schedule a persistent reminder with notification/alarm.",
            inputSchema = listOf(
                AgentToolSchemaField("title", SchemaFieldType.STRING, required = true, maxLength = 200),
                AgentToolSchemaField("dueTime", SchemaFieldType.STRING, required = false, maxLength = 64)
            ),
            outputSchema = listOf("status", "message"),
            requiredPermissions = listOf("com.android.alarm.permission.SET_ALARM"),
            baseRiskLevel = ActionRiskLevel.MEDIUM,
            defaultRequiresConfirmation = true,
            mappedActionType = ActionType.CREATE_REMINDER
        ),
        AgentToolDefinition(
            toolId = "reminder.manage",
            name = "Manage Reminders",
            description = "List, edit, snooze, complete, or cancel scheduled reminders.",
            inputSchema = listOf(
                AgentToolSchemaField("operation", SchemaFieldType.STRING, required = true, allowedValues = setOf("LIST", "EDIT", "SNOOZE", "COMPLETE", "CANCEL", "DELETE")),
                AgentToolSchemaField("query", SchemaFieldType.STRING, required = false, maxLength = 160)
            ),
            outputSchema = listOf("status", "message"),
            baseRiskLevel = ActionRiskLevel.MEDIUM,
            mappedActionType = ActionType.MANAGE_REMINDER
        ),
        AgentToolDefinition(
            toolId = "app.open",
            name = "Open App",
            description = "Open an installed app on the user's phone.",
            inputSchema = listOf(
                AgentToolSchemaField("appName", SchemaFieldType.STRING, required = true, maxLength = 100)
            ),
            outputSchema = listOf("status", "message"),
            baseRiskLevel = ActionRiskLevel.MEDIUM,
            mappedActionType = ActionType.OPEN_APP
        ),
        AgentToolDefinition(
            toolId = "web.open_url",
            name = "Open Web Link",
            description = "Open a URL in the default browser.",
            inputSchema = listOf(
                AgentToolSchemaField("url", SchemaFieldType.STRING, required = true, maxLength = 500)
            ),
            outputSchema = listOf("status", "message"),
            baseRiskLevel = ActionRiskLevel.MEDIUM,
            mappedActionType = ActionType.OPEN_URL
        ),
        AgentToolDefinition(
            toolId = "web.search",
            name = "Web Search",
            description = "Launch web search in the default browser.",
            inputSchema = listOf(
                AgentToolSchemaField("query", SchemaFieldType.STRING, required = true, maxLength = 240)
            ),
            outputSchema = listOf("status", "message"),
            baseRiskLevel = ActionRiskLevel.LOW,
            mappedActionType = ActionType.SEARCH_WEB
        ),
        AgentToolDefinition(
            toolId = "calendar.view",
            name = "View Calendar",
            description = "Read calendar events when READ_CALENDAR permission is granted.",
            inputSchema = listOf(
                AgentToolSchemaField("queryDate", SchemaFieldType.STRING, required = false, allowedValues = setOf("TODAY", "TOMORROW"))
            ),
            outputSchema = listOf("status", "message"),
            requiredPermissions = listOf(Manifest.permission.READ_CALENDAR),
            baseRiskLevel = ActionRiskLevel.LOW,
            mappedActionType = ActionType.VIEW_CALENDAR
        ),
        AgentToolDefinition(
            toolId = "system.share_text",
            name = "Share Text",
            description = "Send text externally via the Android system share sheet.",
            inputSchema = listOf(
                AgentToolSchemaField("text", SchemaFieldType.STRING, required = true, maxLength = 2000),
                AgentToolSchemaField("title", SchemaFieldType.STRING, required = false, maxLength = 120)
            ),
            outputSchema = listOf("status", "message"),
            baseRiskLevel = ActionRiskLevel.HIGH,
            defaultRequiresConfirmation = true,
            mappedActionType = ActionType.SHARE_TEXT
        )
    )
}
