package com.example.ui.screens.actions

import com.example.data.local.AnnouncementDeliveryState
import com.example.data.local.ReminderAnnouncementRecord
import com.example.data.model.ScheduledReminder
import com.example.domain.proactive.ProactiveManager
import java.util.Locale

enum class ActionsTab(val label: String) {
    QUICK_TOOLS("Quick Tools"),
    REMINDERS("Reminders"),
    PROACTIVE("Companion"),
    TASKS("To-Do List"),
    NOTES("Notes"),
    HISTORY("Activity Log"),
    COMMANDS("Voice Commands")
}

enum class ReminderFilter(val label: String) {
    ALL("All"),
    UPCOMING("Upcoming"),
    MISSED("Missed"),
    COMPLETED("Completed")
}

data class TimerControlCallbacks(
    val onStart: (durationSeconds: Int, label: String) -> Unit,
    val onPause: (timerId: Long) -> Unit,
    val onResume: (timerId: Long) -> Unit,
    val onReset: (timerId: Long) -> Unit,
    val onCancel: (timerId: Long) -> Unit,
    val onDismissCompleted: (timerId: Long) -> Unit,
    val onToggleSpoken: (enabled: Boolean) -> Unit
)

internal fun resolveReminderDeliveryState(
    reminder: ScheduledReminder,
    record: ReminderAnnouncementRecord?
): AnnouncementDeliveryState {
    if (reminder.isCompleted || reminder.status.equals("COMPLETED", ignoreCase = true)) {
        return AnnouncementDeliveryState.COMPLETED
    }
    if (reminder.status.equals("CANCELLED", ignoreCase = true)) {
        return AnnouncementDeliveryState.CANCELLED
    }
    if (reminder.status.equals("MISSED", ignoreCase = true) || record?.state == AnnouncementDeliveryState.MISSED) {
        return AnnouncementDeliveryState.MISSED
    }
    return record?.state ?: when (reminder.status.uppercase(Locale.ROOT)) {
        "TRIGGERED" -> AnnouncementDeliveryState.NOTIFICATION_DELIVERED
        "DISMISSED" -> AnnouncementDeliveryState.DISMISSED
        else -> AnnouncementDeliveryState.PENDING
    }
}

internal fun isReminderMissed(
    reminder: ScheduledReminder,
    record: ReminderAnnouncementRecord?,
    nowMillis: Long = System.currentTimeMillis()
): Boolean {
    if (reminder.isCompleted || reminder.status.equals("CANCELLED", ignoreCase = true)) return false
    if (reminder.status.equals("MISSED", ignoreCase = true) || record?.state == AnnouncementDeliveryState.MISSED) {
        return true
    }
    val targetMillis = reminder.snoozeUntilEpochMillis ?: reminder.dueTimeEpochMillis
    val state = record?.state
    return targetMillis > 0L &&
        targetMillis < nowMillis - ProactiveManager.MISSED_GRACE_WINDOW_MS &&
        state != AnnouncementDeliveryState.SPOKEN &&
        state != AnnouncementDeliveryState.DISMISSED &&
        state != AnnouncementDeliveryState.NOTIFICATION_DELIVERED
}

internal fun matchesReminderFilter(
    reminder: ScheduledReminder,
    record: ReminderAnnouncementRecord?,
    filter: ReminderFilter,
    nowMillis: Long = System.currentTimeMillis()
): Boolean {
    return when (filter) {
        ReminderFilter.ALL -> true
        ReminderFilter.COMPLETED -> reminder.isCompleted ||
            reminder.status.equals("COMPLETED", ignoreCase = true) ||
            reminder.status.equals("CANCELLED", ignoreCase = true)
        ReminderFilter.MISSED -> isReminderMissed(reminder, record, nowMillis)
        ReminderFilter.UPCOMING -> !reminder.isCompleted &&
            !reminder.status.equals("CANCELLED", ignoreCase = true) &&
            !isReminderMissed(reminder, record, nowMillis)
    }
}

internal fun formatClockHour(hour24: Int, minute: Int): String {
    val h12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    val amPm = if (hour24 < 12) "AM" else "PM"
    return String.format(Locale.getDefault(), "%d:%02d %s", h12, minute, amPm)
}
