package com.example.domain.action

data class ActionDefinition(
    val type: ActionType,
    val description: String,
    val requiredParameters: List<String>,
    val optionalParameters: List<String> = emptyList(),
    val requiredPermission: String? = null,
    val requiresConfirmationByDefault: Boolean = false,
    val examples: List<String>
)

object ActionRegistry {

    private val actions = listOf(
        ActionDefinition(
            type = ActionType.SET_TIMER,
            description = "Start a countdown timer using the Android Clock app",
            requiredParameters = listOf("durationMinutes"),
            optionalParameters = listOf("label"),
            requiredPermission = "com.android.alarm.permission.SET_ALARM",
            requiresConfirmationByDefault = false,
            examples = listOf(
                "Set a timer for 15 minutes",
                "10 minute ka timer lagao",
                "15 मिनट का टाइमर लगाओ"
            )
        ),
        ActionDefinition(
            type = ActionType.SET_ALARM,
            description = "Set an alarm using the Android Clock app",
            requiredParameters = listOf("hour", "minute"),
            optionalParameters = listOf("amPm", "label"),
            requiredPermission = "com.android.alarm.permission.SET_ALARM",
            requiresConfirmationByDefault = false,
            examples = listOf(
                "Set an alarm for 7:30 AM",
                "Kal subah 6 baje ka alarm lagao",
                "सुबह 7 बजे का अलार्म लगाओ"
            )
        ),
        ActionDefinition(
            type = ActionType.CREATE_NOTE,
            description = "Save thoughts, ideas, or references to persistent local notes",
            requiredParameters = listOf("content"),
            optionalParameters = listOf("title"),
            requiresConfirmationByDefault = false,
            examples = listOf(
                "Save this idea in my notes: Build with Jetpack Compose",
                "Notes mein likho project meeting notes",
                "यह नोट्स में सेव करो"
            )
        ),
        ActionDefinition(
            type = ActionType.MANAGE_TASK,
            description = "Add, mark complete, or remove to-do checklist items",
            requiredParameters = listOf("operation", "title"), // operation: ADD, COMPLETE, DELETE
            requiresConfirmationByDefault = false, // true only for DELETE
            examples = listOf(
                "Add finish my project to my task list",
                "Task list mein 'call doctor' add karo",
                "टास्क लिस्ट में जोड़ो",
                "Complete task finish my project"
            )
        ),
        ActionDefinition(
            type = ActionType.OPEN_APP,
            description = "Launch an installed application on the user's phone",
            requiredParameters = listOf("appName"),
            requiresConfirmationByDefault = false,
            examples = listOf(
                "Open Spotify",
                "Spotify kholo",
                "स्पॉटिफ़ाई खोलो",
                "Launch YouTube",
                "Open Camera"
            )
        ),
        ActionDefinition(
            type = ActionType.OPEN_URL,
            description = "Open a website link in the user's default browser",
            requiredParameters = listOf("url"),
            requiresConfirmationByDefault = false,
            examples = listOf(
                "Open https://developer.android.com",
                "Open github.com"
            )
        ),
        ActionDefinition(
            type = ActionType.SEARCH_WEB,
            description = "Perform a Google search in browser",
            requiredParameters = listOf("query"),
            requiresConfirmationByDefault = false,
            examples = listOf(
                "Search the web for quantum physics breakthroughs",
                "Google par search karo best budget phones",
                "वेब पर खोजो"
            )
        ),
        ActionDefinition(
            type = ActionType.SHARE_TEXT,
            description = "Share text or note through Android system share sheet",
            requiredParameters = listOf("text"),
            optionalParameters = listOf("title"),
            requiresConfirmationByDefault = true, // Ask before sharing data externally!
            examples = listOf(
                "Share this text: Meeting is delayed by 15 mins",
                "Share my project notes"
            )
        ),
        ActionDefinition(
            type = ActionType.VIEW_CALENDAR,
            description = "Inspect schedule or open device calendar events",
            requiredParameters = emptyList(),
            optionalParameters = listOf("queryDate"),
            requiredPermission = "android.permission.READ_CALENDAR",
            requiresConfirmationByDefault = false,
            examples = listOf(
                "What do I have planned tomorrow?",
                "What's on my calendar?",
                "कल का क्या प्लान है?"
            )
        ),
        ActionDefinition(
            type = ActionType.CREATE_REMINDER,
            description = "Create a reminder with alarm or notification",
            requiredParameters = listOf("title"),
            optionalParameters = listOf("time", "date", "dueTime", "recurrenceRule"),
            requiredPermission = "com.android.alarm.permission.SET_ALARM",
            requiresConfirmationByDefault = false,
            examples = listOf(
                "Remind me to call Mom at 7 PM",
                "Kal subah 8 baje mujhe uthne ke liye remind karna",
                "Remind me to submit my assignment tomorrow"
            )
        ),
        ActionDefinition(
            type = ActionType.MANAGE_REMINDER,
            description = "List, edit/move, snooze, complete, or cancel scheduled reminders",
            requiredParameters = listOf("operation"), // LIST, EDIT, SNOOZE, COMPLETE, CANCEL
            optionalParameters = listOf("query", "dueTime", "scope", "snoozeMinutes"),
            requiresConfirmationByDefault = false, // true for CANCEL/DELETE
            examples = listOf(
                "What reminders do I have today?",
                "Move my gym reminder to 6 PM",
                "Cancel my 7 PM reminder"
            )
        ),
        ActionDefinition(
            type = ActionType.MANAGE_TIMER,
            description = "Check remaining time or cancel active timers",
            requiredParameters = listOf("operation"), // CHECK, CANCEL
            optionalParameters = listOf("label"),
            requiresConfirmationByDefault = false,
            examples = listOf(
                "How much time is left on my timer?",
                "Cancel my timer"
            )
        ),
        ActionDefinition(
            type = ActionType.MANAGE_NOTE,
            description = "Search, list, edit, or delete saved notes",
            requiredParameters = listOf("operation"), // LIST, SEARCH, EDIT, DELETE
            optionalParameters = listOf("query", "content"),
            requiresConfirmationByDefault = false, // true for DELETE
            examples = listOf(
                "Find my note about project deadline",
                "Edit my deadline note to Monday",
                "Delete my project note"
            )
        )
    )

    fun getDefinitions(): List<ActionDefinition> = actions

    fun getDefinition(type: ActionType): ActionDefinition? {
        return actions.find { it.type == type }
    }

    fun isConfirmationRequired(type: ActionType, parameters: Map<String, String>): Boolean {
        if (type == ActionType.SHARE_TEXT) return true
        val op = parameters["operation"]?.uppercase() ?: ""
        if (type == ActionType.MANAGE_TASK && op == "DELETE") return true
        if (type == ActionType.MANAGE_NOTE && op == "DELETE") return true
        if (type == ActionType.MANAGE_REMINDER && (op == "CANCEL" || op == "DELETE")) return true
        return getDefinition(type)?.requiresConfirmationByDefault ?: false
    }
}
