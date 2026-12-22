package com.example.domain.action

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.data.repository.YuzinRepository
import com.example.domain.proactive.ProactiveManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object ActionExecutor {

    private val COMMON_PACKAGES = mapOf(
        "spotify" to "com.spotify.music",
        "स्पॉटिफ़ाई" to "com.spotify.music",
        "youtube" to "com.google.android.youtube",
        "यूट्यूब" to "com.google.android.youtube",
        "whatsapp" to "com.whatsapp",
        "व्हाट्सएप" to "com.whatsapp",
        "chrome" to "com.android.chrome",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "gmail" to "com.google.android.gm",
        "instagram" to "com.instagram.android",
        "twitter" to "com.twitter.android",
        "x" to "com.twitter.android",
        "telegram" to "org.telegram.messenger",
        "calculator" to "com.google.android.calculator",
        "कैलकुलेटर" to "com.google.android.calculator",
        "clock" to "com.google.android.deskclock",
        "camera" to "com.android.camera2",
        "कैमरा" to "com.android.camera2",
        "settings" to "com.android.settings",
        "photos" to "com.google.android.apps.photos",
        "gallery" to "com.google.android.apps.photos"
    )

    // Deduplication tracker: maps owner + action signature to last execution timestamp
    private val recentExecutions = ConcurrentHashMap<String, Long>()

    internal fun clearDeduplicationCacheForTest() {
        recentExecutions.clear()
    }

    /**
     * Executes the given ActionRequest natively, verifies persistence/scheduling,
     * and returns an honest ExecutionResult.
     */
    @JvmOverloads
    suspend fun executeAction(
        context: Context,
        request: ActionRequest,
        repository: YuzinRepository,
        nowMillis: Long = System.currentTimeMillis()
    ): ExecutionResult = withContext(Dispatchers.IO) {

        val signature = "${repository.activeOwnerId}:${request.actionType.name}:${request.parameters}"
        val lastTime = recentExecutions[signature] ?: 0L
        if (nowMillis - lastTime < 4000L && lastTime > 0L) {
            return@withContext ExecutionResult(
                isSuccess = false,
                message = "Duplicate action ignored (already requested recently)."
            )
        }
        recentExecutions[signature] = nowMillis

        try {
            when (request.actionType) {
                ActionType.SET_TIMER -> executeSetTimer(context, request, repository, nowMillis)
                ActionType.MANAGE_TIMER -> executeManageTimer(context, request, repository, nowMillis)
                ActionType.SET_ALARM -> executeSetAlarm(context, request)
                ActionType.CREATE_NOTE -> executeCreateNote(request, repository)
                ActionType.MANAGE_NOTE -> executeManageNote(request, repository)
                ActionType.MANAGE_TASK -> executeManageTask(request, repository, nowMillis)
                ActionType.OPEN_APP -> executeOpenApp(context, request)
                ActionType.OPEN_URL -> executeOpenUrl(context, request)
                ActionType.SEARCH_WEB -> executeSearchWeb(context, request)
                ActionType.SHARE_TEXT -> executeShareText(context, request)
                ActionType.VIEW_CALENDAR -> executeViewCalendar(context, request)
                ActionType.CREATE_REMINDER -> executeCreateReminder(context, request, repository, nowMillis)
                ActionType.MANAGE_REMINDER -> executeManageReminder(context, request, repository, nowMillis)
            }
        } catch (e: Exception) {
            ExecutionResult(
                isSuccess = false,
                message = "Action failed: ${e.localizedMessage ?: "Unknown error"}"
            )
        }
    }

    private suspend fun executeSetTimer(
        context: Context,
        request: ActionRequest,
        repository: YuzinRepository,
        nowMillis: Long
    ): ExecutionResult {
        val durationSeconds = request.parameters["durationSeconds"]?.toIntOrNull()
            ?: ((request.parameters["durationMinutes"]?.toIntOrNull() ?: 0) * 60)
        if (durationSeconds <= 0) {
            return ExecutionResult(
                isSuccess = false,
                message = "Timer duration must be greater than zero seconds."
            )
        }
        val label = request.parameters["label"]?.ifBlank { "Yuzin Timer" } ?: "Yuzin Timer"
        val durationMillis = durationSeconds * 1000L

        val timerId = repository.addTimer(
            label = label,
            durationMillis = durationMillis,
            startedAtEpochMillis = nowMillis
        )
        val savedTimer = repository.getTimerById(timerId)
            ?: return ExecutionResult(
                isSuccess = false,
                message = "Failed to save timer to local database."
            )

        val alarmResult = ProactiveManager.scheduleTimerAlarm(context, savedTimer, nowMillis)
        if (!alarmResult.scheduled) {
            repository.deleteTimer(timerId)
            return ExecutionResult(
                isSuccess = false,
                message = "Could not schedule timer alarm: ${alarmResult.reason}",
                requiresPermission = if (alarmResult.requiresExactAlarmPermission) Manifest.permission.SCHEDULE_EXACT_ALARM else null
            )
        }

        val durationFormatted = formatDuration(durationMillis)
        val permissionNotes = buildList {
            if (!alarmResult.isExact) {
                add("approximate alarm used because exact alarm permission is disabled")
            }
            if (!ProactiveManager.hasNotificationPermission(context)) {
                add("enable notifications to see the completion alert")
            }
        }
        val suffix = if (permissionNotes.isNotEmpty()) " (${permissionNotes.joinToString("; ")})" else ""
        return ExecutionResult(
            isSuccess = true,
            message = "Started $durationFormatted timer \"$label\".$suffix",
            requiresPermission = if (alarmResult.requiresExactAlarmPermission) Manifest.permission.SCHEDULE_EXACT_ALARM else null
        )
    }

    private suspend fun executeManageTimer(
        context: Context,
        request: ActionRequest,
        repository: YuzinRepository,
        nowMillis: Long
    ): ExecutionResult {
        val op = request.parameters["operation"]?.uppercase() ?: "CHECK"
        val ownerId = repository.activeOwnerId
        val ownerTimers = repository.getTimersForOwnerSync(ownerId)
        val running = ownerTimers.filter { it.status == "RUNNING" }
        val paused = ownerTimers.filter { it.status == "PAUSED" }
        val stateStore = com.example.data.local.Phase28_7StateStore.getInstance(context)

        // Mark any naturally expired timers complete so status is always truthful
        val stillRunning = mutableListOf<com.example.data.model.ActiveTimer>()
        for (timer in running) {
            if (timer.endTimeEpochMillis <= nowMillis) {
                repository.updateTimerStatus(timer.id, "COMPLETED")
            } else {
                stillRunning.add(timer)
            }
        }
        val activeTimers = stillRunning + paused
        val labelQuery = request.parameters["label"].orEmpty().trim()
        fun findTarget(candidates: List<com.example.data.model.ActiveTimer>): com.example.data.model.ActiveTimer? {
            if (candidates.isEmpty()) return null
            return if (labelQuery.isNotBlank()) {
                candidates.find { it.label.contains(labelQuery, ignoreCase = true) }
            } else {
                candidates.first()
            }
        }

        return when (op) {
            "STOP_ALARM" -> {
                val stopped = com.example.domain.proactive.YuzinSoundEngine.stopActiveAlert(context)
                ExecutionResult(
                    isSuccess = true,
                    message = if (stopped) "Stopped the active alarm sound." else "No alarm sound is currently playing."
                )
            }
            "CHECK" -> {
                if (activeTimers.isEmpty()) {
                    ExecutionResult(
                        isSuccess = true,
                        message = "You have no active timers running right now."
                    )
                } else {
                    val runtimeMap = stateStore.getTimerRecords(ownerId)
                    val summary = activeTimers.joinToString("\n") { t ->
                        val remaining = if (t.status == "PAUSED") {
                            (runtimeMap[t.id]?.remainingWhenPausedMillis
                                ?: (t.endTimeEpochMillis - t.startedAtEpochMillis))
                                .coerceIn(0L, t.durationMillis)
                        } else {
                            (t.endTimeEpochMillis - nowMillis).coerceAtLeast(0L)
                        }
                        val stateTag = if (t.status == "PAUSED") " (paused)" else " remaining"
                        "• ${t.label}: ${formatDuration(remaining)}$stateTag"
                    }
                    ExecutionResult(
                        isSuccess = true,
                        message = if (stillRunning.size == 1 && paused.isEmpty()) {
                            val t = stillRunning.first()
                            val remaining = (t.endTimeEpochMillis - nowMillis).coerceAtLeast(0L)
                            "Timer \"${t.label}\" has ${formatDuration(remaining)} remaining."
                        } else {
                            "Active timers:\n$summary"
                        }
                    )
                }
            }
            "PAUSE" -> {
                val target = findTarget(stillRunning)
                    ?: return ExecutionResult(isSuccess = false, message = "There is no running timer to pause.")
                val remaining = (target.endTimeEpochMillis - nowMillis).coerceIn(0L, target.durationMillis)
                stateStore.saveTimerPaused(ownerId, target.id, remaining, nowMillis)
                repository.updateTimer(
                    target.copy(
                        startedAtEpochMillis = nowMillis,
                        endTimeEpochMillis = nowMillis + remaining,
                        status = "PAUSED"
                    )
                )
                ProactiveManager.cancelTimerAlarm(context, target.id)
                ExecutionResult(
                    isSuccess = true,
                    message = "Paused timer \"${target.label}\" with ${formatDuration(remaining)} remaining."
                )
            }
            "RESUME" -> {
                val target = findTarget(paused)
                    ?: return ExecutionResult(isSuccess = false, message = "There is no paused timer to resume.")
                val savedRemaining = stateStore.getTimerRecords(ownerId)[target.id]?.remainingWhenPausedMillis
                    ?: (target.endTimeEpochMillis - target.startedAtEpochMillis)
                val remaining = savedRemaining.coerceIn(1000L, target.durationMillis)
                val newEnd = nowMillis + remaining
                val resumed = target.copy(
                    startedAtEpochMillis = newEnd - target.durationMillis,
                    endTimeEpochMillis = newEnd,
                    status = "RUNNING"
                )
                stateStore.clearTimerPausedOnResumeOrReset(ownerId, target.id, nowMillis)
                repository.updateTimer(resumed)
                ProactiveManager.scheduleTimerAlarm(context, resumed, nowMillis)
                ExecutionResult(
                    isSuccess = true,
                    message = "Resumed timer \"${target.label}\" (${formatDuration(remaining)} remaining)."
                )
            }
            "RESET" -> {
                val target = findTarget(activeTimers.ifEmpty { ownerTimers })
                    ?: return ExecutionResult(isSuccess = false, message = "No timer found to reset.")
                val reset = target.copy(
                    startedAtEpochMillis = nowMillis,
                    endTimeEpochMillis = nowMillis + target.durationMillis,
                    status = "RUNNING"
                )
                stateStore.clearTimerPausedOnResumeOrReset(ownerId, target.id, nowMillis)
                repository.updateTimer(reset)
                ProactiveManager.scheduleTimerAlarm(context, reset, nowMillis)
                ExecutionResult(
                    isSuccess = true,
                    message = "Reset timer \"${target.label}\" to ${formatDuration(target.durationMillis)}."
                )
            }
            "CANCEL" -> {
                if (activeTimers.isEmpty()) {
                    return ExecutionResult(
                        isSuccess = false,
                        message = "There is no active timer running to cancel."
                    )
                }
                val target = findTarget(activeTimers)
                if (target == null) {
                    return ExecutionResult(
                        isSuccess = false,
                        message = "No active timer matched \"$labelQuery\"."
                    )
                }
                repository.updateTimerStatus(target.id, "CANCELLED")
                ProactiveManager.cancelTimerAlarm(context, target.id)
                ExecutionResult(
                    isSuccess = true,
                    message = "Cancelled timer \"${target.label}\"."
                )
            }
            else -> ExecutionResult(isSuccess = false, message = "Unsupported timer operation: $op")
        }
    }

    private fun executeSetAlarm(context: Context, request: ActionRequest): ExecutionResult {
        if (request.parameters["ambiguityReason"] == "MISSING_AM_PM") {
            return ExecutionResult(
                isSuccess = false,
                message = request.confirmationMessage ?: "Please specify AM or PM for this alarm."
            )
        }
        val hour = request.parameters["hour"]?.toIntOrNull() ?: 7
        val minute = request.parameters["minute"]?.toIntOrNull() ?: 0
        val amPm = request.parameters["amPm"] ?: "AM"
        val label = request.parameters["label"] ?: "Yuzin Alarm"

        val militaryHour = if (amPm.equals("PM", ignoreCase = true) && hour < 12) hour + 12
        else if (amPm.equals("AM", ignoreCase = true) && hour == 12) 0
        else hour

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, militaryHour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            ExecutionResult(
                isSuccess = true,
                message = "Set alarm for $hour:${minute.toString().padStart(2, '0')} $amPm on your phone."
            )
        } else {
            ExecutionResult(
                isSuccess = false,
                message = "Clock application is not available on this device to set alarm."
            )
        }
    }

    private suspend fun executeCreateNote(
        request: ActionRequest,
        repository: YuzinRepository
    ): ExecutionResult {
        val content = request.parameters["content"].orEmpty().trim()
        val title = request.parameters["title"]?.trim()?.ifBlank { "Quick Note" } ?: "Quick Note"

        if (content.isBlank()) {
            return ExecutionResult(isSuccess = false, message = "Note content cannot be empty.")
        }

        val id = repository.addNote(title, content)
        return if (id > 0) {
            ExecutionResult(isSuccess = true, message = "Saved note: \"$title\".")
        } else {
            ExecutionResult(isSuccess = false, message = "Failed to save note to local database.")
        }
    }

    private suspend fun executeManageNote(
        request: ActionRequest,
        repository: YuzinRepository
    ): ExecutionResult {
        val op = request.parameters["operation"]?.uppercase() ?: "LIST"
        val query = request.parameters["query"].orEmpty().trim()

        return when (op) {
            "LIST" -> {
                val notes = repository.getAllNotesSync()
                if (notes.isEmpty()) {
                    ExecutionResult(isSuccess = true, message = "You don't have any saved notes yet.")
                } else {
                    val lines = notes.take(10).joinToString("\n") { n -> "• ${n.title}: ${n.content.take(80)}" }
                    ExecutionResult(isSuccess = true, message = "Your notes (${notes.size}):\n$lines")
                }
            }
            "SEARCH" -> {
                if (query.isBlank()) {
                    return ExecutionResult(isSuccess = false, message = "Please specify what to search for in your notes.")
                }
                val matches = repository.searchNotes(query)
                if (matches.isEmpty()) {
                    ExecutionResult(isSuccess = false, message = "No saved notes matched \"$query\".")
                } else {
                    val lines = matches.take(8).joinToString("\n") { n -> "• ${n.title}: ${n.content}" }
                    ExecutionResult(isSuccess = true, message = "Found ${matches.size} note(s):\n$lines")
                }
            }
            "EDIT" -> {
                val newContent = request.parameters["content"].orEmpty().trim()
                if (query.isBlank() || newContent.isBlank()) {
                    return ExecutionResult(isSuccess = false, message = "Note query and updated content are required.")
                }
                val notes = repository.getAllNotesSync()
                val target = notes.find {
                    it.title.contains(query, ignoreCase = true) || it.content.contains(query, ignoreCase = true)
                }
                if (target == null) {
                    ExecutionResult(isSuccess = false, message = "No note found matching \"$query\".")
                } else {
                    repository.updateNote(target.copy(content = newContent))
                    ExecutionResult(isSuccess = true, message = "Updated note \"${target.title}\".")
                }
            }
            "DELETE" -> {
                if (query.isBlank()) {
                    return ExecutionResult(isSuccess = false, message = "Please specify which note to delete.")
                }
                val notes = repository.getAllNotesSync()
                val target = notes.find {
                    it.title.contains(query, ignoreCase = true) || it.content.contains(query, ignoreCase = true)
                }
                if (target == null) {
                    ExecutionResult(isSuccess = false, message = "No note found matching \"$query\".")
                } else {
                    repository.deleteNote(target.id)
                    ExecutionResult(isSuccess = true, message = "Deleted note \"${target.title}\".")
                }
            }
            else -> ExecutionResult(isSuccess = false, message = "Unsupported note operation: $op")
        }
    }

    private suspend fun executeManageTask(
        request: ActionRequest,
        repository: YuzinRepository,
        nowMillis: Long
    ): ExecutionResult {
        val op = request.parameters["operation"]?.uppercase() ?: "ADD"
        val title = request.parameters["title"].orEmpty().trim()

        if (op == "LIST") {
            val filter = request.parameters["filter"]?.uppercase() ?: "PENDING"
            val all = repository.getAllTasksSync()
            val filtered = when (filter) {
                "PENDING" -> all.filter { !it.isCompleted }
                "OVERDUE" -> all.filter { !it.isCompleted && it.dueTimeEpochMillis != null && it.dueTimeEpochMillis!! < nowMillis }
                "COMPLETED" -> all.filter { it.isCompleted }
                else -> all
            }
            return if (filtered.isEmpty()) {
                val label = when (filter) {
                    "PENDING" -> "pending"
                    "OVERDUE" -> "overdue"
                    "COMPLETED" -> "completed"
                    else -> ""
                }
                ExecutionResult(
                    isSuccess = true,
                    message = "You have no $label tasks right now.".replace("  ", " ")
                )
            } else {
                val df = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                val lines = filtered.take(12).joinToString("\n") { t ->
                    val status = when {
                        t.isCompleted -> "[Done]"
                        t.dueTimeEpochMillis != null && t.dueTimeEpochMillis!! < nowMillis -> "[Overdue]"
                        else -> "[Pending]"
                    }
                    val due = t.dueTimeEpochMillis?.let { " (Due ${df.format(Date(it))})" } ?: ""
                    "• $status ${t.title}$due"
                }
                ExecutionResult(
                    isSuccess = true,
                    message = "Tasks (${filtered.size}):\n$lines"
                )
            }
        }

        if (title.isBlank()) {
            return ExecutionResult(isSuccess = false, message = "Task description cannot be empty.")
        }

        return when (op) {
            "ADD" -> {
                val due = request.parameters["dueTime"]?.toLongOrNull()
                val normalizedCandidate = com.example.domain.assistant.SmartTaskManager.normalizeTitle(title)
                val existingDup = repository.getAllTasksSync().firstOrNull {
                    !it.isCompleted &&
                        com.example.domain.assistant.SmartTaskManager.normalizeTitle(it.title) == normalizedCandidate
                }
                if (existingDup != null) {
                    return ExecutionResult(
                        isSuccess = true,
                        message = "You already have an active task named \"${existingDup.title}\", so I didn't create a duplicate."
                    )
                }
                val id = repository.addTask(title, dueTimeEpochMillis = due)
                if (id > 0) ExecutionResult(isSuccess = true, message = "Added \"$title\" to your to-do list.")
                else ExecutionResult(isSuccess = false, message = "Failed to add task to database.")
            }
            "COMPLETE" -> {
                val tasks = repository.getAllTasksSync()
                val target = tasks.find { !it.isCompleted && it.title.contains(title, ignoreCase = true) }
                    ?: tasks.find { it.title.contains(title, ignoreCase = true) }
                if (target != null) {
                    repository.updateTaskStatus(target.id, true)
                    ExecutionResult(isSuccess = true, message = "Marked task \"${target.title}\" as completed.")
                } else {
                    ExecutionResult(isSuccess = false, message = "No matching task found for \"$title\".")
                }
            }
            "UPDATE_DEADLINE" -> {
                val dueTime = request.parameters["dueTime"]?.toLongOrNull()
                val isPast = request.parameters["isPastTime"]?.toBooleanStrictOrNull() == true
                if (dueTime == null || isPast || dueTime <= nowMillis) {
                    return ExecutionResult(
                        isSuccess = false,
                        message = "Cannot set task deadline to an invalid or past time."
                    )
                }
                val tasks = repository.getAllTasksSync()
                val target = tasks.find { it.title.contains(title, ignoreCase = true) }
                if (target != null) {
                    repository.updateTaskDeadline(target.id, dueTime)
                    val formatted = SimpleDateFormat("h:mm a, MMM d", Locale.getDefault()).format(Date(dueTime))
                    ExecutionResult(isSuccess = true, message = "Updated deadline for \"${target.title}\" to $formatted.")
                } else {
                    ExecutionResult(isSuccess = false, message = "No matching task found for \"$title\".")
                }
            }
            "DELETE" -> {
                val tasks = repository.getAllTasksSync()
                val target = tasks.find { it.title.contains(title, ignoreCase = true) }
                if (target != null) {
                    repository.deleteTask(target.id)
                    ExecutionResult(isSuccess = true, message = "Deleted task \"${target.title}\".")
                } else {
                    ExecutionResult(isSuccess = false, message = "No matching task found for \"$title\".")
                }
            }
            else -> ExecutionResult(isSuccess = false, message = "Unsupported task operation: $op")
        }
    }

    private suspend fun executeCreateReminder(
        context: Context,
        request: ActionRequest,
        repository: YuzinRepository,
        nowMillis: Long
    ): ExecutionResult {
        val ambiguityReason = request.parameters["ambiguityReason"].orEmpty().trim()
        if (ambiguityReason.isNotBlank()) {
            return ExecutionResult(
                isSuccess = false,
                message = request.confirmationMessage?.ifBlank { null }
                    ?: "Please specify an exact future date and time before scheduling this reminder."
            )
        }

        val title = request.parameters["title"].orEmpty().trim()
        if (title.isBlank()) {
            return ExecutionResult(isSuccess = false, message = "Reminder title cannot be empty.")
        }

        val isPast = request.parameters["isPastTime"]?.toBooleanStrictOrNull() == true
        val dueTime = request.parameters["dueTime"]?.toLongOrNull()
        if (isPast || dueTime == null || dueTime <= nowMillis) {
            return ExecutionResult(
                isSuccess = false,
                message = "Cannot schedule reminder in the past. Please provide a future date and time."
            )
        }

        val recurrenceRule = request.parameters["recurrenceRule"]?.uppercase()?.ifBlank { "NONE" } ?: "NONE"
        val contactLookupUri = request.parameters["contactLookupUri"]?.trim()?.ifBlank { null }
        val contactDisplayName = request.parameters["contactDisplayName"]?.trim()?.ifBlank { null }
        val contactPhoneNumber = request.parameters["contactPhoneNumber"]?.trim()?.ifBlank { null }

        val reminderId = repository.addReminder(
            title = title,
            dueTimeEpochMillis = dueTime,
            recurrenceRule = recurrenceRule,
            contactLookupUri = contactLookupUri,
            contactDisplayName = contactDisplayName,
            contactPhoneNumber = contactPhoneNumber
        )

        val reminder = repository.getReminderById(reminderId)
            ?: return ExecutionResult(
                isSuccess = false,
                message = "Failed to save reminder to database."
            )

        val stateStore = com.example.data.local.Phase28_7StateStore.getInstance(context)
        val alarmResult = ProactiveManager.scheduleReminderAlarm(context, reminder, nowMillis)
        stateStore.recordScheduleOutcome(
            ownerId = reminder.ownerId,
            reminderId = reminderId,
            scheduled = alarmResult.scheduled,
            isExact = alarmResult.isExact,
            requiresExactAlarmPermission = alarmResult.requiresExactAlarmPermission,
            reason = alarmResult.reason,
            nowMillis = nowMillis
        )
        if (!alarmResult.scheduled) {
            repository.deleteReminder(reminderId)
            return ExecutionResult(
                isSuccess = false,
                message = "Reminder was not saved because alarm scheduling failed: ${alarmResult.reason}",
                requiresPermission = if (alarmResult.requiresExactAlarmPermission) Manifest.permission.SCHEDULE_EXACT_ALARM else null
            )
        }

        val wall = ProactiveManager.wallClockSpecFor(dueTime)
        stateStore.markReminderPending(reminder.ownerId, reminderId, dueTime, nowMillis)
        stateStore.saveReminderWallClockMeta(
            ownerId = reminder.ownerId,
            reminderId = reminderId,
            dueEpochMillis = dueTime,
            zoneId = wall.zoneId,
            wallHour = wall.hour,
            wallMinute = wall.minute,
            nowMillis = nowMillis
        )

        val formattedDate = SimpleDateFormat("h:mm a, MMM d", Locale.getDefault()).format(Date(dueTime))
        val recurrenceNote = if (recurrenceRule != "NONE") " (${ProactiveManager.formatRecurrenceRule(recurrenceRule).lowercase(Locale.ROOT)})" else ""
        val contactNote = if (!contactPhoneNumber.isNullOrBlank()) {
            val label = contactDisplayName ?: title
            " linked to $label ($contactPhoneNumber)"
        } else ""
        val warnings = buildList {
            if (!alarmResult.isExact) {
                add("approximate alarm scheduled because exact alarm permission is disabled")
            }
            if (!ProactiveManager.hasNotificationPermission(context)) {
                add("notifications permission is disabled")
            }
        }
        val warningText = if (warnings.isNotEmpty()) " Note: ${warnings.joinToString("; ")}." else ""

        return ExecutionResult(
            isSuccess = true,
            message = "Created reminder for \"$title\"$contactNote scheduled for $formattedDate$recurrenceNote.$warningText",
            requiresPermission = if (alarmResult.requiresExactAlarmPermission) Manifest.permission.SCHEDULE_EXACT_ALARM else null
        )
    }

    private suspend fun executeManageReminder(
        context: Context,
        request: ActionRequest,
        repository: YuzinRepository,
        nowMillis: Long
    ): ExecutionResult {
        val op = request.parameters["operation"]?.uppercase() ?: "LIST"
        val query = request.parameters["query"].orEmpty().trim()
        val ownerId = repository.activeOwnerId
        val ownerAllReminders = repository.getRemindersRawSync(ownerId).filter { !it.isDeleted }
        val activeReminders = ownerAllReminders.filter { !it.isCompleted && !it.status.equals("CANCELLED", ignoreCase = true) }
        val stateStore = com.example.data.local.Phase28_7StateStore.getInstance(context)

        return when (op) {
            "LIST" -> {
                val scope = request.parameters["scope"]?.uppercase() ?: "ALL"
                val filtered = when (scope) {
                    "TODAY" -> {
                        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
                        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
                        val start = cal.timeInMillis
                        cal.set(Calendar.HOUR_OF_DAY, 23); cal.set(Calendar.MINUTE, 59); cal.set(Calendar.SECOND, 59)
                        val end = cal.timeInMillis
                        activeReminders.filter { (it.snoozeUntilEpochMillis ?: it.dueTimeEpochMillis) in start..end }
                    }
                    "UPCOMING" -> activeReminders.filter { (it.snoozeUntilEpochMillis ?: it.dueTimeEpochMillis) >= nowMillis }
                    else -> activeReminders
                }

                if (filtered.isEmpty()) {
                    val label = if (scope == "TODAY") "for today" else "scheduled"
                    ExecutionResult(isSuccess = true, message = "You have no active reminders $label.")
                } else {
                    val df = SimpleDateFormat("h:mm a, MMM d", Locale.getDefault())
                    val lines = filtered.take(12).joinToString("\n") { r ->
                        val effective = r.snoozeUntilEpochMillis ?: r.dueTimeEpochMillis
                        val rec = if (r.recurrenceRule != "NONE") " [${ProactiveManager.formatRecurrenceRule(r.recurrenceRule)}]" else ""
                        val statusTag = if (r.status.equals("MISSED", ignoreCase = true)) " (Missed)" else ""
                        "• ${r.title} at ${df.format(Date(effective))}$rec$statusTag"
                    }
                    ExecutionResult(isSuccess = true, message = "Your reminders (${filtered.size}):\n$lines")
                }
            }
            "EDIT" -> {
                val target = findMatchingReminder(activeReminders, query)
                    ?: return ExecutionResult(isSuccess = false, message = "No active reminder found matching \"$query\".")

                val newDue = request.parameters["dueTime"]?.toLongOrNull()
                val isPast = request.parameters["isPastTime"]?.toBooleanStrictOrNull() == true
                if (newDue == null || isPast || newDue <= nowMillis) {
                    return ExecutionResult(
                        isSuccess = false,
                        message = "Cannot reschedule reminder to a past or unrecognized time."
                    )
                }

                val updated = target.copy(
                    dueTimeEpochMillis = newDue,
                    isCompleted = false,
                    isSnoozed = false,
                    snoozeUntilEpochMillis = null,
                    deliveredAt = null,
                    deliveredByDeviceId = null,
                    status = "SCHEDULED"
                )
                repository.updateReminder(updated)
                val alarmResult = ProactiveManager.scheduleReminderAlarm(context, updated, nowMillis)
                stateStore.recordScheduleOutcome(
                    ownerId = ownerId,
                    reminderId = target.id,
                    scheduled = alarmResult.scheduled,
                    isExact = alarmResult.isExact,
                    requiresExactAlarmPermission = alarmResult.requiresExactAlarmPermission,
                    reason = alarmResult.reason,
                    nowMillis = nowMillis
                )
                if (!alarmResult.scheduled) {
                    repository.updateReminder(target)
                    return ExecutionResult(
                        isSuccess = false,
                        message = "Failed to reschedule alarm: ${alarmResult.reason}"
                    )
                }
                val wall = ProactiveManager.wallClockSpecFor(newDue)
                stateStore.resetReminderForReschedule(ownerId, target.id, newDue, nowMillis)
                stateStore.saveReminderWallClockMeta(
                    ownerId = ownerId,
                    reminderId = target.id,
                    dueEpochMillis = newDue,
                    zoneId = wall.zoneId,
                    wallHour = wall.hour,
                    wallMinute = wall.minute,
                    nowMillis = nowMillis
                )
                val formatted = SimpleDateFormat("h:mm a, MMM d", Locale.getDefault()).format(Date(newDue))
                val approxNote = if (!alarmResult.isExact) " (approximate alarm; exact alarm permission is disabled)" else ""
                ExecutionResult(
                    isSuccess = true,
                    message = "Moved reminder \"${target.title}\" to $formatted.$approxNote",
                    requiresPermission = if (alarmResult.requiresExactAlarmPermission) Manifest.permission.SCHEDULE_EXACT_ALARM else null
                )
            }
            "SNOOZE", "REPEAT_OR_SNOOZE" -> {
                val prioritizedActive = activeReminders.sortedWith(
                    compareBy<com.example.data.model.ScheduledReminder> {
                        when (it.status.uppercase(Locale.ROOT)) {
                            "MISSED" -> 0
                            "SNOOZED" -> 1
                            "TRIGGERED", "DELIVERED" -> 2
                            else -> 3
                        }
                    }.thenBy { it.snoozeUntilEpochMillis ?: it.dueTimeEpochMillis }
                )
                val recentDelivered = ownerAllReminders
                    .filter {
                        !it.status.equals("CANCELLED", ignoreCase = true) &&
                            (it.deliveredAt != null || it.status.equals("DELIVERED", ignoreCase = true)) &&
                            (nowMillis - (it.deliveredAt ?: it.dueTimeEpochMillis)) <= 24L * 3600_000L
                    }
                    .sortedByDescending { it.deliveredAt ?: it.dueTimeEpochMillis }

                val target = if (query.isBlank()) {
                    prioritizedActive.firstOrNull() ?: recentDelivered.firstOrNull()
                } else {
                    findMatchingReminder(prioritizedActive, query)
                        ?: findMatchingReminder(recentDelivered, query)
                }
                if (target == null) {
                    val emptyMsg = if (query.isBlank()) {
                        "I couldn't find an active or recent reminder to remind you about again."
                    } else {
                        "No active or recent reminder found matching \"$query\"."
                    }
                    return ExecutionResult(isSuccess = false, message = emptyMsg)
                }
                val mins = (request.parameters["snoozeMinutes"]?.toIntOrNull() ?: 15).coerceIn(1, 1440)
                val snoozeUntil = nowMillis + (mins * 60_000L)
                val snoozedReminder = target.copy(
                    isCompleted = false,
                    isSnoozed = true,
                    snoozeCount = target.snoozeCount + 1,
                    snoozeUntilEpochMillis = snoozeUntil,
                    deliveredAt = null,
                    deliveredByDeviceId = null,
                    status = "SNOOZED"
                )
                repository.updateReminder(snoozedReminder)
                ProactiveManager.dismissReminderNotification(context, target.id)
                val alarmResult = ProactiveManager.scheduleReminderAlarm(context, snoozedReminder, nowMillis)
                stateStore.recordScheduleOutcome(
                    ownerId = ownerId,
                    reminderId = target.id,
                    scheduled = alarmResult.scheduled,
                    isExact = alarmResult.isExact,
                    requiresExactAlarmPermission = alarmResult.requiresExactAlarmPermission,
                    reason = alarmResult.reason,
                    nowMillis = nowMillis
                )
                val wall = ProactiveManager.wallClockSpecFor(target.dueTimeEpochMillis)
                stateStore.resetReminderForReschedule(ownerId, target.id, snoozeUntil, nowMillis)
                stateStore.saveReminderWallClockMeta(
                    ownerId = ownerId,
                    reminderId = target.id,
                    dueEpochMillis = snoozeUntil,
                    zoneId = wall.zoneId,
                    wallHour = wall.hour,
                    wallMinute = wall.minute,
                    snoozeMinutes = mins,
                    nowMillis = nowMillis
                )
                val approxNote = if (alarmResult.scheduled && !alarmResult.isExact) " (approximate alarm)" else ""
                ExecutionResult(
                    isSuccess = alarmResult.scheduled,
                    message = if (alarmResult.scheduled) {
                        "I'll remind you again about \"${target.title}\" in $mins minutes.$approxNote"
                    } else {
                        "Could not snooze reminder: ${alarmResult.reason}"
                    }
                )
            }
            "COMPLETE" -> {
                val target = findMatchingReminder(activeReminders, query)
                    ?: return ExecutionResult(isSuccess = false, message = "No active reminder found matching \"$query\".")
                repository.markReminderCompleted(target.id)
                ProactiveManager.cancelReminderAlarm(context, target.id)
                stateStore.markReminderTerminal(
                    ownerId,
                    target.id,
                    com.example.data.local.AnnouncementDeliveryState.COMPLETED,
                    nowMillis
                )
                ExecutionResult(isSuccess = true, message = "Marked reminder \"${target.title}\" as completed.")
            }
            "CANCEL", "DELETE" -> {
                val target = findMatchingReminder(activeReminders, query)
                    ?: return ExecutionResult(isSuccess = false, message = "No active reminder found matching \"$query\".")
                repository.cancelReminder(target.id)
                ProactiveManager.cancelReminderAlarm(context, target.id)
                stateStore.markReminderTerminal(
                    ownerId,
                    target.id,
                    com.example.data.local.AnnouncementDeliveryState.CANCELLED,
                    nowMillis
                )
                ExecutionResult(isSuccess = true, message = "Cancelled reminder \"${target.title}\".")
            }
            else -> ExecutionResult(isSuccess = false, message = "Unsupported reminder operation: $op")
        }
    }

    private fun findMatchingReminder(
        reminders: List<com.example.data.model.ScheduledReminder>,
        query: String
    ): com.example.data.model.ScheduledReminder? {
        if (query.isBlank()) return null
        // 1. Direct title match
        reminders.find { it.title.contains(query, ignoreCase = true) }?.let { return it }

        // 2. Match by formatted time (e.g., "7 PM", "7:00 PM", "19:00")
        val normQuery = query.lowercase().replace(".", "").replace(" ", "")
        val df12 = SimpleDateFormat("h:mma", Locale.US)
        val df12Short = SimpleDateFormat("ha", Locale.US)
        val df24 = SimpleDateFormat("H:mm", Locale.US)

        return reminders.find { r ->
            val effective = r.snoozeUntilEpochMillis ?: r.dueTimeEpochMillis
            val date = Date(effective)
            val s1 = df12.format(date).lowercase()
            val s2 = df12Short.format(date).lowercase()
            val s3 = df24.format(date).lowercase()
            s1 == normQuery || s2 == normQuery || s3 == normQuery ||
                s1.contains(normQuery) || normQuery.contains(s2)
        }
    }

    private fun executeOpenApp(context: Context, request: ActionRequest): ExecutionResult {
        val appName = request.parameters["appName"].orEmpty().trim()
        return AppLauncherHelper.executeAppLaunch(
            context = context,
            rawAppName = appName
        )
    }

    private fun executeOpenUrl(context: Context, request: ActionRequest): ExecutionResult {
        val url = request.parameters["url"].orEmpty()
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ExecutionResult(isSuccess = true, message = "Opened $url in browser.")
        } catch (e: Exception) {
            ExecutionResult(isSuccess = false, message = "Could not open URL: ${e.localizedMessage}")
        }
    }

    private fun executeSearchWeb(context: Context, request: ActionRequest): ExecutionResult {
        val query = request.parameters["query"].orEmpty()
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://www.google.com/search?q=$encoded"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ExecutionResult(isSuccess = true, message = "Searching Google for \"$query\".")
        } catch (e: Exception) {
            ExecutionResult(isSuccess = false, message = "Could not search web: ${e.localizedMessage}")
        }
    }

    private fun executeShareText(context: Context, request: ActionRequest): ExecutionResult {
        val text = request.parameters["text"].orEmpty()
        val title = request.parameters["title"] ?: "Share"
        return try {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(shareIntent, title).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            ExecutionResult(isSuccess = true, message = "Opened Android share sheet.")
        } catch (e: Exception) {
            ExecutionResult(isSuccess = false, message = "Failed to launch share sheet: ${e.localizedMessage}")
        }
    }

    private fun executeViewCalendar(context: Context, request: ActionRequest): ExecutionResult {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            return ExecutionResult(
                isSuccess = false,
                message = "Calendar permission (READ_CALENDAR) has not been granted.",
                requiresPermission = Manifest.permission.READ_CALENDAR
            )
        }

        val queryDate = request.parameters["queryDate"] ?: "today"
        val cal = Calendar.getInstance()
        if (queryDate.equals("tomorrow", ignoreCase = true)) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        val startOfDay = cal.timeInMillis
        cal.set(Calendar.HOUR_OF_DAY, 23)
        cal.set(Calendar.MINUTE, 59)
        val endOfDay = cal.timeInMillis

        return try {
            val cursor: Cursor? = context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART),
                "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?",
                arrayOf(startOfDay.toString(), endOfDay.toString()),
                "${CalendarContract.Events.DTSTART} ASC"
            )

            val events = mutableListOf<String>()
            cursor?.use {
                val titleIdx = it.getColumnIndex(CalendarContract.Events.TITLE)
                while (it.moveToNext()) {
                    if (titleIdx >= 0) {
                        events.add(it.getString(titleIdx))
                    }
                }
            }

            if (events.isEmpty()) {
                ExecutionResult(
                    isSuccess = true,
                    message = "You have no calendar events scheduled for $queryDate."
                )
            } else {
                ExecutionResult(
                    isSuccess = true,
                    message = "Calendar events for $queryDate: " + events.joinToString(", ")
                )
            }
        } catch (e: Exception) {
            ExecutionResult(
                isSuccess = false,
                message = "Could not access calendar: ${e.localizedMessage}"
            )
        }
    }

    fun formatDuration(millis: Long): String {
        val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0 -> "${hours}h ${minutes}m ${seconds}s"
            minutes > 0 && seconds > 0 -> "${minutes}m ${seconds}s"
            minutes > 0 -> "$minutes minute(s)"
            else -> "$seconds second(s)"
        }
    }
}
