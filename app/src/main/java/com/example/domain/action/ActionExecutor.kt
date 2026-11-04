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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.util.Calendar

object ActionExecutor {

    // Common app packages cache for instant native launch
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

    // Deduplication tracker: maps action signature to last execution timestamp
    private val recentExecutions = mutableMapOf<String, Long>()

    /**
     * Executes the given ActionRequest natively and records the outcome.
     */
    suspend fun executeAction(
        context: Context,
        request: ActionRequest,
        repository: YuzinRepository
    ): ExecutionResult = withContext(Dispatchers.IO) {

        // Duplicate prevention check (within 4 seconds)
        val signature = "${request.actionType.name}:${request.parameters}"
        val now = System.currentTimeMillis()
        val lastTime = recentExecutions[signature] ?: 0L
        if (now - lastTime < 4000L) {
            return@withContext ExecutionResult(
                isSuccess = false,
                message = "Duplicate action ignored (already requested recently)."
            )
        }
        recentExecutions[signature] = now

        try {
            when (request.actionType) {
                ActionType.SET_TIMER -> executeSetTimer(context, request)
                ActionType.SET_ALARM -> executeSetAlarm(context, request)
                ActionType.CREATE_NOTE -> executeCreateNote(request, repository)
                ActionType.MANAGE_TASK -> executeManageTask(request, repository)
                ActionType.OPEN_APP -> executeOpenApp(context, request)
                ActionType.OPEN_URL -> executeOpenUrl(context, request)
                ActionType.SEARCH_WEB -> executeSearchWeb(context, request)
                ActionType.SHARE_TEXT -> executeShareText(context, request)
                ActionType.VIEW_CALENDAR -> executeViewCalendar(context, request)
                ActionType.CREATE_REMINDER -> executeCreateReminder(context, request, repository)
            }
        } catch (e: Exception) {
            ExecutionResult(
                isSuccess = false,
                message = "Action failed: ${e.localizedMessage ?: "Unknown error"}"
            )
        }
    }

    private fun executeSetTimer(context: Context, request: ActionRequest): ExecutionResult {
        val durationSeconds = request.parameters["durationSeconds"]?.toIntOrNull()
            ?: ((request.parameters["durationMinutes"]?.toIntOrNull() ?: 5) * 60)
        val label = request.parameters["label"] ?: "Yuzin Timer"

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, durationSeconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            val mins = durationSeconds / 60
            ExecutionResult(
                isSuccess = true,
                message = "Started a $mins-minute countdown timer on your phone."
            )
        } else {
            ExecutionResult(
                isSuccess = false,
                message = "Clock application is not available on this device to start timer."
            )
        }
    }

    private fun executeSetAlarm(context: Context, request: ActionRequest): ExecutionResult {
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
        val content = request.parameters["content"].orEmpty()
        val title = request.parameters["title"]?.ifBlank { "Quick Note" } ?: "Quick Note"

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

    private suspend fun executeManageTask(
        request: ActionRequest,
        repository: YuzinRepository
    ): ExecutionResult {
        val op = request.parameters["operation"]?.uppercase() ?: "ADD"
        val title = request.parameters["title"].orEmpty()

        if (title.isBlank()) {
            return ExecutionResult(isSuccess = false, message = "Task description cannot be empty.")
        }

        return when (op) {
            "ADD" -> {
                val id = repository.addTask(title)
                if (id > 0) ExecutionResult(isSuccess = true, message = "Added \"$title\" to your to-do list.")
                else ExecutionResult(isSuccess = false, message = "Failed to add task to database.")
            }
            "COMPLETE" -> {
                val tasks = repository.allTasks.first()
                val target = tasks.find { it.title.contains(title, ignoreCase = true) }
                if (target != null) {
                    repository.updateTaskStatus(target.id, true)
                    ExecutionResult(isSuccess = true, message = "Marked task \"${target.title}\" as completed.")
                } else {
                    ExecutionResult(isSuccess = false, message = "No matching task found for \"$title\".")
                }
            }
            "DELETE" -> {
                val tasks = repository.allTasks.first()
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

    private fun executeOpenApp(context: Context, request: ActionRequest): ExecutionResult {
        val appName = request.parameters["appName"].orEmpty().trim()
        val lower = appName.lowercase()
        val pm = context.packageManager

        // Special system handlers
        if (lower == "camera") {
            val cameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (cameraIntent.resolveActivity(pm) != null) {
                context.startActivity(cameraIntent)
                return ExecutionResult(isSuccess = true, message = "Opened Camera.")
            }
        } else if (lower == "settings") {
            val settingsIntent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return ExecutionResult(isSuccess = true, message = "Opened Settings.")
        }

        // Check common dictionary
        val targetPackage = COMMON_PACKAGES[lower]
        if (targetPackage != null) {
            val launchIntent = pm.getLaunchIntentForPackage(targetPackage)
            if (launchIntent != null) {
                context.startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return ExecutionResult(isSuccess = true, message = "Opened $appName.")
            }
        }

        // Search installed launcher activities
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(mainIntent, 0)
        for (info in apps) {
            val label = info.loadLabel(pm).toString().lowercase()
            if (label.contains(lower) || lower.contains(label)) {
                val launchIntent = pm.getLaunchIntentForPackage(info.activityInfo.packageName)
                if (launchIntent != null) {
                    context.startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return ExecutionResult(isSuccess = true, message = "Opened ${info.loadLabel(pm)}.")
                }
            }
        }

        return ExecutionResult(
            isSuccess = false,
            message = "\"$appName\" is not installed or cannot be opened on this device."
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

    private suspend fun executeCreateReminder(
        context: Context,
        request: ActionRequest,
        repository: YuzinRepository
    ): ExecutionResult {
        val title = request.parameters["title"].orEmpty()
        val timePart = request.parameters["time"] ?: ""
        val dueTime = request.parameters["dueTime"]?.toLongOrNull() ?: (System.currentTimeMillis() + 3600000L)

        // 1. Add ScheduledReminder to Room persistent database
        val reminderId = repository.addReminder(
            title = title,
            dueTimeEpochMillis = dueTime
        )

        // 2. Schedule native AlarmManager alarm
        val reminder = repository.getReminderById(reminderId)
        if (reminder != null) {
            com.example.domain.proactive.ProactiveManager.scheduleReminderAlarm(context, reminder)
        }

        // 3. Keep in Task checklist for unified visibility
        repository.addTask("Reminder: $title ${if (timePart.isNotBlank()) "($timePart)" else ""}".trim())

        // 4. Also attempt to set Android Clock alarm if time was parsed as numeric hour
        val hourMatch = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""", RegexOption.IGNORE_CASE).find(timePart)
        if (hourMatch != null) {
            val h = hourMatch.groupValues[1].toIntOrNull() ?: 9
            val m = hourMatch.groupValues[2].toIntOrNull() ?: 0
            val amPm = hourMatch.groupValues[3].uppercase()
            val militaryHour = if (amPm == "PM" && h < 12) h + 12 else h

            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, militaryHour)
                putExtra(AlarmClock.EXTRA_MINUTES, m)
                putExtra(AlarmClock.EXTRA_MESSAGE, title)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                try {
                    context.startActivity(intent)
                } catch (_: Exception) {}
            }
        }

        val formattedDate = java.text.SimpleDateFormat("h:mm a, MMM d", java.util.Locale.getDefault()).format(java.util.Date(dueTime))
        return ExecutionResult(
            isSuccess = true,
            message = "Created reminder for \"$title\" scheduled for $formattedDate."
        )
    }
}
