package com.example.domain.proactive

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.os.Build
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.model.ScheduledReminder
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object ProactiveManager {

    const val CHANNEL_REMINDERS = "yuzin_reminders_channel"
    const val CHANNEL_PROACTIVE = "yuzin_proactive_channel"

    const val ACTION_TRIGGER_REMINDER = "com.example.yuzin.ACTION_TRIGGER_REMINDER"
    const val ACTION_TRIGGER_CHECKIN = "com.example.yuzin.ACTION_TRIGGER_CHECKIN"
    const val ACTION_TRIGGER_SUMMARY = "com.example.yuzin.ACTION_TRIGGER_SUMMARY"
    const val ACTION_SNOOZE_REMINDER = "com.example.yuzin.ACTION_SNOOZE_REMINDER"
    const val ACTION_COMPLETE_REMINDER = "com.example.yuzin.ACTION_COMPLETE_REMINDER"

    const val EXTRA_REMINDER_ID = "extra_reminder_id"
    const val EXTRA_REMINDER_TITLE = "extra_reminder_title"

    // Deduplication tracker for notification delivery: reminderId -> lastDeliveredEpochMillis
    private val deliveredCache = mutableMapOf<Long, Long>()

    /**
     * Determines whether the given time falls within the configured quiet hours.
     * Supports both overnight ranges (e.g., 22:00 to 07:00) and daytime ranges (e.g., 13:00 to 15:00).
     */
    fun isWithinQuietHours(
        nowHour: Int,
        nowMinute: Int,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        quietHoursEnabled: Boolean
    ): Boolean {
        if (!quietHoursEnabled) return false
        val nowMinutes = nowHour * 60 + nowMinute
        val startMinutes = startHour * 60 + startMinute
        val endMinutes = endHour * 60 + endMinute

        return if (startMinutes <= endMinutes) {
            // Daytime interval, e.g. 13:00 to 15:00
            nowMinutes in startMinutes until endMinutes
        } else {
            // Overnight interval, e.g. 22:00 to 07:00
            nowMinutes >= startMinutes || nowMinutes < endMinutes
        }
    }

    /**
     * Checks if quiet hours are currently active based on current device clock.
     */
    fun isCurrentlyInQuietHours(profile: UserProfile): Boolean {
        if (!profile.quietHoursEnabled) return false
        val cal = Calendar.getInstance()
        return isWithinQuietHours(
            nowHour = cal.get(Calendar.HOUR_OF_DAY),
            nowMinute = cal.get(Calendar.MINUTE),
            startHour = profile.quietHoursStartHour,
            startMinute = profile.quietHoursStartMinute,
            endHour = profile.quietHoursEndHour,
            endMinute = profile.quietHoursEndMinute,
            quietHoursEnabled = profile.quietHoursEnabled
        )
    }

    /**
     * Evaluates whether proactive notifications can be delivered given user settings,
     * quiet hours, pause states, and permission grants.
     */
    fun canDeliverProactiveNotification(
        context: Context,
        profile: UserProfile,
        isUrgent: Boolean = false
    ): Boolean {
        if (profile.globalNotificationsPaused) return false
        if (!hasNotificationPermission(context)) return false

        val inQuietHours = isCurrentlyInQuietHours(profile)
        if (inQuietHours) {
            return isUrgent && profile.allowUrgentDuringQuietHours
        }
        return true
    }

    /**
     * Checks if Android POST_NOTIFICATIONS permission is granted.
     */
    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Creates standard notification channels on Android 8.0+ (API 26+).
     */
    fun ensureNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            val remindersChannel = NotificationChannel(
                CHANNEL_REMINDERS,
                "Yuzin Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for scheduled user reminders and alarms"
                enableVibration(true)
            }

            val proactiveChannel = NotificationChannel(
                CHANNEL_PROACTIVE,
                "Yuzin Proactive Companion",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Daily summaries and project check-ins"
            }

            nm.createNotificationChannel(remindersChannel)
            nm.createNotificationChannel(proactiveChannel)
        }
    }

    /**
     * Schedules a native AlarmManager alarm for a reminder.
     * Uses setExactAndAllowWhileIdle where permitted, with fallback to setAndAllowWhileIdle.
     */
    fun scheduleReminderAlarm(context: Context, reminder: ScheduledReminder) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerTime = reminder.snoozeUntilEpochMillis ?: reminder.dueTimeEpochMillis
        if (triggerTime <= System.currentTimeMillis()) return

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_TRIGGER_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminder.id)
            putExtra(EXTRA_REMINDER_TITLE, reminder.title)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reminder.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (am.canScheduleExactAlarms()) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                }
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
        }
    }

    /**
     * Cancels an existing scheduled alarm for a reminder.
     */
    fun cancelReminderAlarm(context: Context, reminderId: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_TRIGGER_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            am.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    /**
     * Posts a notification for a due reminder with Snooze (+15m) and Mark Complete actions.
     */
    fun postReminderNotification(context: Context, reminderId: Long, title: String) {
        // Prevent duplicate firing within 60 seconds
        val now = System.currentTimeMillis()
        val lastDelivered = deliveredCache[reminderId] ?: 0L
        if (now - lastDelivered < 60_000L) {
            return
        }
        deliveredCache[reminderId] = now

        ensureNotificationChannels(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            reminderId.toInt(),
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Snooze Action (+15 minutes)
        val snoozeIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_SNOOZE_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            (reminderId + 100000).toInt(),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Complete Action
        val completeIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_COMPLETE_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val completePendingIntent = PendingIntent.getBroadcast(
            context,
            (reminderId + 200000).toInt(),
            completeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Yuzin Reminder")
            .setContentText(title)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .addAction(android.R.drawable.ic_media_pause, "Snooze 15m", snoozePendingIntent)
            .addAction(android.R.drawable.checkbox_on_background, "Done", completePendingIntent)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(reminderId.toInt(), builder.build())
    }

    /**
     * Builds a truthful Daily Summary based on actual saved reminders, pending tasks,
     * and device calendar events (if user granted READ_CALENDAR).
     */
    suspend fun buildDailySummary(
        context: Context,
        repository: YuzinRepository
    ): DailySummary = withContext(Dispatchers.IO) {
        val todayStr = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date())

        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        val startOfDay = cal.timeInMillis
        cal.set(Calendar.HOUR_OF_DAY, 23)
        cal.set(Calendar.MINUTE, 59)
        val endOfDay = cal.timeInMillis

        // 1. Reminders for today
        val allReminders = repository.allReminders.first()
        val todayReminders = allReminders.filter {
            it.dueTimeEpochMillis in startOfDay..endOfDay && !it.isCompleted
        }

        // 2. Pending to-do tasks
        val allTasks = repository.allTasks.first()
        val pendingTasks = allTasks.filter { !it.isCompleted }

        // 3. Calendar events if permission granted
        val calendarEvents = queryTodayCalendarEvents(context, startOfDay, endOfDay)

        // Build truthful, informative summary text
        val sb = StringBuilder()
        sb.append("Here is your daily overview for $todayStr:\n\n")

        if (todayReminders.isNotEmpty()) {
            sb.append("⏰ Reminders (${todayReminders.size}):\n")
            todayReminders.forEach { r ->
                val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(r.dueTimeEpochMillis))
                sb.append("• ${r.title} ($timeFormat)\n")
            }
            sb.append("\n")
        } else {
            sb.append("⏰ No scheduled reminders for today.\n\n")
        }

        if (pendingTasks.isNotEmpty()) {
            sb.append("✅ Pending Tasks (${pendingTasks.size}):\n")
            pendingTasks.take(5).forEach { t ->
                sb.append("• ${t.title}\n")
            }
            if (pendingTasks.size > 5) {
                sb.append("• ...and ${pendingTasks.size - 5} more\n")
            }
            sb.append("\n")
        } else {
            sb.append("✅ All to-do tasks are complete.\n\n")
        }

        if (calendarEvents.isNotEmpty()) {
            sb.append("📅 Calendar Schedule:\n")
            calendarEvents.forEach { e ->
                sb.append("• $e\n")
            }
        } else if (hasCalendarPermission(context)) {
            sb.append("📅 No calendar events scheduled for today.")
        } else {
            sb.append("📅 Calendar access is optional and currently disabled.")
        }

        DailySummary(
            title = "Daily Summary ($todayStr)",
            dateFormatted = todayStr,
            reminders = todayReminders,
            tasks = pendingTasks,
            calendarEvents = calendarEvents,
            summaryBody = sb.toString().trim()
        )
    }

    /**
     * Generates a grounded, non-fake proactive check-in question.
     * Looks at open tasks or ongoing project memories.
     */
    suspend fun generateProactiveCheckIn(
        repository: YuzinRepository
    ): ProactiveCheckIn = withContext(Dispatchers.IO) {
        val tasks = repository.allTasks.first().filter { !it.isCompleted }
        val memories = repository.allMemories.first()

        // 1. Check for open to-do tasks
        if (tasks.isNotEmpty()) {
            val task = tasks.first()
            return@withContext ProactiveCheckIn(
                title = "Task Progress Check",
                question = "Hey! Quick check-in on your task: \"${task.title}\". Did you get a chance to work on this, or would you like to reschedule it?",
                relatedTaskTitle = task.title
            )
        }

        // 2. Check for project memories
        val projectMemory = memories.find { it.layer == "PROJECT" }
        if (projectMemory != null) {
            return@withContext ProactiveCheckIn(
                title = "Project Check-in",
                question = "Hey! Following up on your project: \"${projectMemory.content.take(50)}\". How are things progressing?",
                relatedProjectTitle = projectMemory.content
            )
        }

        // 3. Grounded general check-in (truthful, no fake emotions)
        ProactiveCheckIn(
            title = "Daily Focus Check",
            question = "Hey! Anything specific on your agenda you'd like to plan or organize together today?"
        )
    }

    /**
     * Reschedules all active reminders upon device reboot or timezone change.
     */
    suspend fun rescheduleAllActiveReminders(
        context: Context,
        repository: YuzinRepository
    ) = withContext(Dispatchers.IO) {
        val active = repository.getActiveRemindersSync()
        val now = System.currentTimeMillis()
        for (reminder in active) {
            val due = reminder.snoozeUntilEpochMillis ?: reminder.dueTimeEpochMillis
            if (due > now) {
                scheduleReminderAlarm(context, reminder)
            }
        }
    }

    private fun hasCalendarPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun queryTodayCalendarEvents(
        context: Context,
        startOfDay: Long,
        endOfDay: Long
    ): List<String> {
        if (!hasCalendarPermission(context)) return emptyList()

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
                val startIdx = it.getColumnIndex(CalendarContract.Events.DTSTART)
                while (it.moveToNext()) {
                    if (titleIdx >= 0) {
                        val t = it.getString(titleIdx) ?: "Event"
                        val timeStr = if (startIdx >= 0) {
                            val st = it.getLong(startIdx)
                            SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(st))
                        } else ""
                        events.add(if (timeStr.isNotBlank()) "$t at $timeStr" else t)
                    }
                }
            }
            events
        } catch (_: Exception) {
            emptyList()
        }
    }
}
