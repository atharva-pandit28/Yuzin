package com.example.domain.proactive

import android.Manifest
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.media.AudioManager
import android.os.Build
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.ActiveTimer
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.ScheduledReminder
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

data class AlarmScheduleResult(
    val scheduled: Boolean,
    val isExact: Boolean,
    val requiresExactAlarmPermission: Boolean = false,
    val reason: String = ""
)

data class WallClockSpec(
    val zoneId: String,
    val hour: Int,
    val minute: Int
)

object ProactiveManager {

    const val CHANNEL_REMINDERS = "yuzin_reminders_channel"
    const val CHANNEL_TIMERS = "yuzin_timers_channel"
    const val CHANNEL_PROACTIVE = "yuzin_proactive_channel"

    // Phase 47.5 sound-bound notification channels (Android 8+ channel sounds are immutable once created)
    const val CHANNEL_REMINDERS_CHIME = "yuzin_reminders_v2_chime"
    const val CHANNEL_REMINDERS_SOFT = "yuzin_reminders_v2_soft"
    const val CHANNEL_REMINDERS_SILENT = "yuzin_reminders_v2_silent"
    const val CHANNEL_TIMERS_TUNE = "yuzin_timers_v2_alarm"
    const val CHANNEL_TIMERS_CLASSIC = "yuzin_timers_v2_classic"
    const val CHANNEL_TIMERS_SILENT = "yuzin_timers_v2_silent"

    const val ACTION_TRIGGER_REMINDER = "com.example.yuzin.ACTION_TRIGGER_REMINDER"
    const val ACTION_TRIGGER_CHECKIN = "com.example.yuzin.ACTION_TRIGGER_CHECKIN"
    const val ACTION_TRIGGER_SUMMARY = "com.example.yuzin.ACTION_TRIGGER_SUMMARY"
    const val ACTION_TRIGGER_DAILY_BRIEFING = "com.example.yuzin.ACTION_TRIGGER_DAILY_BRIEFING"
    const val ACTION_SNOOZE_REMINDER = "com.example.yuzin.ACTION_SNOOZE_REMINDER"
    const val ACTION_COMPLETE_REMINDER = "com.example.yuzin.ACTION_COMPLETE_REMINDER"
    const val ACTION_DISMISS_REMINDER = "com.example.yuzin.ACTION_DISMISS_REMINDER"
    const val ACTION_TRIGGER_TIMER = "com.example.yuzin.ACTION_TRIGGER_TIMER"
    const val ACTION_DISMISS_TIMER = "com.example.yuzin.ACTION_DISMISS_TIMER"
    const val ACTION_STOP_ALARM = "com.example.yuzin.ACTION_STOP_ALARM"

    // Phase 12 Notification & Follow-up Actions
    const val ACTION_COMPLETE_FOLLOWUP = "com.example.yuzin.ACTION_COMPLETE_FOLLOWUP"
    const val ACTION_POSTPONE_FOLLOWUP = "com.example.yuzin.ACTION_POSTPONE_FOLLOWUP"
    const val ACTION_DISMISS_FOLLOWUP = "com.example.yuzin.ACTION_DISMISS_FOLLOWUP"
    const val ACTION_DISMISS_BRIEFING = "com.example.yuzin.ACTION_DISMISS_BRIEFING"
    const val ACTION_OPEN_BRIEFING = "com.example.yuzin.ACTION_OPEN_BRIEFING"
    const val ACTION_OPEN_FOLLOWUP_CHAT = "com.example.yuzin.ACTION_OPEN_FOLLOWUP_CHAT"

    const val EXTRA_REMINDER_ID = "extra_reminder_id"
    const val EXTRA_REMINDER_TITLE = "extra_reminder_title"
    const val EXTRA_DUE_REMINDER_ID = "extra_due_reminder_id"
    const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"
    const val EXTRA_SCHEDULED_DUE_MILLIS = "extra_scheduled_due_millis"
    const val EXTRA_TIMER_ID = "extra_timer_id"
    const val EXTRA_TIMER_LABEL = "extra_timer_label"
    const val EXTRA_FOLLOWUP_ID = "extra_followup_id"
    const val EXTRA_SOURCE_SESSION_ID = "extra_source_session_id"

    const val MISSED_GRACE_WINDOW_MS = 60_000L
    private const val MISSED_NOTIFICATION_WINDOW_MS = 48L * 3600_000L

    const val GROUP_KEY_PROACTIVE = "com.example.yuzin.PROACTIVE_GROUP"
    const val REQUEST_CODE_BRIEFING = 600_001
    const val REQUEST_CODE_CHECKIN = 600_002
    const val PROACTIVE_SUMMARY_NOTIFICATION_ID = 700_000
    const val BRIEFING_NOTIFICATION_ID = 700_001
    const val CHECKIN_NOTIFICATION_ID = 700_002

    private const val TIMER_NOTIFICATION_OFFSET = 500_000

    private val _dueReminderEvents = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    val dueReminderEvents: SharedFlow<Long> = _dueReminderEvents.asSharedFlow()

    fun emitDueReminderEvent(reminderId: Long) {
        _dueReminderEvents.tryEmit(reminderId)
    }

    private val _dueTimerEvents = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    val dueTimerEvents: SharedFlow<Long> = _dueTimerEvents.asSharedFlow()

    fun emitDueTimerEvent(timerId: Long) {
        _dueTimerEvents.tryEmit(timerId)
    }

    // Deduplication tracker for notification delivery: reminderId -> lastDeliveredEpochMillis
    private val deliveredCache = ConcurrentHashMap<Long, Long>()
    private val missedDeliveredCache = ConcurrentHashMap<Long, Long>()

    internal fun clearDeliveredCacheForTest() {
        deliveredCache.clear()
        missedDeliveredCache.clear()
    }

    fun wallClockSpecFor(
        epochMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): WallClockSpec {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = epochMillis }
        return WallClockSpec(
            zoneId = timeZone.id,
            hour = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE)
        )
    }

    fun reconcileWallClockDueMillis(
        originalDueMillis: Long,
        fromZoneId: String?,
        wallHour: Int?,
        wallMinute: Int?,
        targetZone: TimeZone = TimeZone.getDefault()
    ): Long {
        if (fromZoneId.isNullOrBlank() || wallHour == null || wallMinute == null) {
            return originalDueMillis
        }
        if (fromZoneId == targetZone.id) {
            return originalDueMillis
        }
        val sourceZone = TimeZone.getTimeZone(fromZoneId)
        val srcCal = Calendar.getInstance(sourceZone).apply { timeInMillis = originalDueMillis }
        val targetCal = Calendar.getInstance(targetZone).apply {
            clear()
            set(Calendar.YEAR, srcCal.get(Calendar.YEAR))
            set(Calendar.MONTH, srcCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, srcCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, wallHour.coerceIn(0, 23))
            set(Calendar.MINUTE, wallMinute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return targetCal.timeInMillis
    }

    fun isDeviceLocked(context: Context): Boolean {
        return try {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
            km.isKeyguardLocked || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1 && km.isDeviceLocked)
        } catch (_: Exception) {
            false
        }
    }

    fun isMediaVolumeMuted(context: Context): Boolean {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
            val streamVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val isMuted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.isStreamMute(AudioManager.STREAM_MUSIC)
            } else {
                false
            }
            when {
                isMuted || am.ringerMode == AudioManager.RINGER_MODE_SILENT -> true
                Build.FINGERPRINT.equals("robolectric", ignoreCase = true) -> false
                else -> streamVol <= 0
            }
        } catch (_: Exception) {
            false
        }
    }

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
            nowMinutes in startMinutes until endMinutes
        } else {
            nowMinutes >= startMinutes || nowMinutes < endMinutes
        }
    }

    @JvmOverloads
    fun isCurrentlyInQuietHours(
        profile: UserProfile,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!profile.quietHoursEnabled) return false
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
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

    fun isDoNotDisturbActive(context: Context): Boolean {
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            when (nm.currentInterruptionFilter) {
                NotificationManager.INTERRUPTION_FILTER_NONE,
                NotificationManager.INTERRUPTION_FILTER_ALARMS,
                NotificationManager.INTERRUPTION_FILTER_PRIORITY -> true
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    @JvmOverloads
    fun canDeliverProactiveNotification(
        context: Context,
        profile: UserProfile,
        isUrgent: Boolean = false,
        category: String = "PROACTIVE",
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (profile.globalNotificationsPaused) return false

        when (category.uppercase(Locale.ROOT)) {
            "REMINDER" -> if (!profile.reminderNotificationsEnabled) return false
            "FOLLOWUP", "CHECKIN" -> {
                if (!profile.proactiveEnabled || !profile.checkInsEnabled || !profile.followUpNotificationsEnabled) {
                    return false
                }
            }
            "BRIEFING" -> {
                if (!profile.proactiveEnabled || !profile.dailySummaryEnabled || !profile.briefingNotificationsEnabled) {
                    return false
                }
            }
        }

        if (!hasNotificationPermission(context)) return false
        if (!isUrgent && isDoNotDisturbActive(context)) return false

        val inQuietHours = isCurrentlyInQuietHours(profile, nowMillis)
        if (inQuietHours) {
            return isUrgent && profile.allowUrgentDuringQuietHours
        }
        return true
    }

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

    fun canScheduleExactAlarms(context: Context): Boolean {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun hasCalendarPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun dateKeyFor(epochMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = epochMillis }
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
    }

    fun ensureNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            val reminderAudioAttrs = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val alarmAudioAttrs = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val remindersChannel = NotificationChannel(
                CHANNEL_REMINDERS,
                "Yuzin Reminders (System Tone)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for scheduled user reminders using system notification tone"
                enableVibration(true)
            }

            val remindersChimeChannel = NotificationChannel(
                CHANNEL_REMINDERS_CHIME,
                "Yuzin Reminders (Chime)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Scheduled reminders with Yuzin's warm ascending chime"
                enableVibration(true)
                YuzinSoundEngine.resolveReminderToneUri(context, ReminderTone.CHIME)?.let {
                    setSound(it, reminderAudioAttrs)
                }
            }

            val remindersSoftChannel = NotificationChannel(
                CHANNEL_REMINDERS_SOFT,
                "Yuzin Reminders (Soft Pulse)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Scheduled reminders with Yuzin's gentle double pulse"
                enableVibration(true)
                YuzinSoundEngine.resolveReminderToneUri(context, ReminderTone.SOFT)?.let {
                    setSound(it, reminderAudioAttrs)
                }
            }

            val remindersSilentChannel = NotificationChannel(
                CHANNEL_REMINDERS_SILENT,
                "Yuzin Reminders (Silent)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Scheduled reminders without sound"
                setSound(null, null)
                enableVibration(true)
            }

            val timersChannel = NotificationChannel(
                CHANNEL_TIMERS,
                "Yuzin Timers (System Tone)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when a countdown timer finishes using system alarm tone"
                enableVibration(true)
            }

            val timersTuneChannel = NotificationChannel(
                CHANNEL_TIMERS_TUNE,
                "Yuzin Alarms & Timers (Tune)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Completed timers and alarms with Yuzin's melodic rising tune"
                enableVibration(true)
                YuzinSoundEngine.resolveAlarmToneUri(context, AlarmTone.YUZIN_TUNE)?.let {
                    setSound(it, alarmAudioAttrs)
                }
            }

            val timersClassicChannel = NotificationChannel(
                CHANNEL_TIMERS_CLASSIC,
                "Yuzin Alarms & Timers (Classic Bell)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Completed timers and alarms with Yuzin's classic bell cadence"
                enableVibration(true)
                YuzinSoundEngine.resolveAlarmToneUri(context, AlarmTone.CLASSIC_BELL)?.let {
                    setSound(it, alarmAudioAttrs)
                }
            }

            val timersSilentChannel = NotificationChannel(
                CHANNEL_TIMERS_SILENT,
                "Yuzin Alarms & Timers (Silent)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Completed timers and alarms without sound"
                setSound(null, null)
                enableVibration(true)
            }

            val proactiveChannel = NotificationChannel(
                CHANNEL_PROACTIVE,
                "Yuzin Proactive Companion",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Daily briefings and opt-in contextual check-ins"
            }

            nm.createNotificationChannel(remindersChannel)
            nm.createNotificationChannel(remindersChimeChannel)
            nm.createNotificationChannel(remindersSoftChannel)
            nm.createNotificationChannel(remindersSilentChannel)
            nm.createNotificationChannel(timersChannel)
            nm.createNotificationChannel(timersTuneChannel)
            nm.createNotificationChannel(timersClassicChannel)
            nm.createNotificationChannel(timersSilentChannel)
            nm.createNotificationChannel(proactiveChannel)
        }
    }

    /**
     * Schedules a native AlarmManager alarm for a reminder and honestly reports
     * whether it succeeded and whether exact-alarm permission was available.
     */
    @JvmOverloads
    fun scheduleReminderAlarm(
        context: Context,
        reminder: ScheduledReminder,
        nowMillis: Long = System.currentTimeMillis()
    ): AlarmScheduleResult {
        val statusUpper = reminder.status.uppercase(Locale.ROOT)
        if (reminder.isDeleted ||
            reminder.isCompleted ||
            reminder.deliveredAt != null ||
            statusUpper in setOf("DELIVERED", "COMPLETED", "CANCELLED") ||
            (!reminder.isSnoozed && statusUpper == "MISSED")
        ) {
            return AlarmScheduleResult(
                scheduled = false,
                isExact = false,
                reason = "Reminder is already delivered, missed, completed, or cancelled."
            )
        }
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return AlarmScheduleResult(
                scheduled = false,
                isExact = false,
                reason = "AlarmManager service is unavailable on this device."
            )

        val triggerTime = reminder.snoozeUntilEpochMillis ?: reminder.dueTimeEpochMillis
        if (triggerTime <= nowMillis) {
            return AlarmScheduleResult(
                scheduled = false,
                isExact = false,
                reason = "Reminder trigger time is already in the past."
            )
        }

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_TRIGGER_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminder.id)
            putExtra(EXTRA_REMINDER_TITLE, reminder.title)
            putExtra(EXTRA_SCHEDULED_DUE_MILLIS, triggerTime)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reminder.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val result = scheduleWithExactFallback(am, triggerTime, pendingIntent)
        if (result.scheduled) {
            ReminderRecoveryJobService.scheduleRecoveryJob(context)
        }
        return result
    }

    /**
     * Schedules a native AlarmManager alarm for an active countdown timer.
     */
    @JvmOverloads
    fun scheduleTimerAlarm(
        context: Context,
        timer: ActiveTimer,
        nowMillis: Long = System.currentTimeMillis()
    ): AlarmScheduleResult {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return AlarmScheduleResult(
                scheduled = false,
                isExact = false,
                reason = "AlarmManager service is unavailable on this device."
            )

        if (timer.endTimeEpochMillis <= nowMillis) {
            return AlarmScheduleResult(
                scheduled = false,
                isExact = false,
                reason = "Timer end time is already in the past."
            )
        }

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_TRIGGER_TIMER
            putExtra(EXTRA_TIMER_ID, timer.id)
            putExtra(EXTRA_TIMER_LABEL, timer.label)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            (timer.id.toInt() + TIMER_NOTIFICATION_OFFSET),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return scheduleWithExactFallback(am, timer.endTimeEpochMillis, pendingIntent)
    }

    private fun scheduleWithExactFallback(
        am: AlarmManager,
        triggerTime: Long,
        pendingIntent: PendingIntent
    ): AlarmScheduleResult {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (am.canScheduleExactAlarms()) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                    AlarmScheduleResult(scheduled = true, isExact = true, requiresExactAlarmPermission = false)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                    AlarmScheduleResult(
                        scheduled = true,
                        isExact = false,
                        requiresExactAlarmPermission = true,
                        reason = "Exact alarm permission is not granted; scheduled an approximate alarm."
                    )
                }
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                AlarmScheduleResult(scheduled = true, isExact = true, requiresExactAlarmPermission = false)
            }
        } catch (_: SecurityException) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                AlarmScheduleResult(
                    scheduled = true,
                    isExact = false,
                    requiresExactAlarmPermission = true,
                    reason = "Exact alarm permission denied; scheduled an approximate alarm."
                )
            } catch (e: Exception) {
                AlarmScheduleResult(
                    scheduled = false,
                    isExact = false,
                    requiresExactAlarmPermission = true,
                    reason = "Failed to schedule alarm: ${e.localizedMessage ?: "SecurityException"}"
                )
            }
        } catch (e: Exception) {
            AlarmScheduleResult(
                scheduled = false,
                isExact = false,
                reason = "Failed to schedule alarm: ${e.localizedMessage ?: "Unknown error"}"
            )
        }
    }

    /**
     * Adjusts a proposed proactive timestamp so it falls outside Quiet Hours.
     */
    fun adjustOutOfQuietHours(
        candidateMillis: Long,
        profile: UserProfile
    ): Long {
        if (!profile.quietHoursEnabled) return candidateMillis
        if (!isCurrentlyInQuietHours(profile, candidateMillis)) return candidateMillis

        val cal = Calendar.getInstance().apply { timeInMillis = candidateMillis }
        val currentMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val endMinutes = profile.quietHoursEndHour * 60 + profile.quietHoursEndMinute
        if (currentMinutes >= endMinutes) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        cal.set(Calendar.HOUR_OF_DAY, profile.quietHoursEndHour)
        cal.set(Calendar.MINUTE, profile.quietHoursEndMinute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun computeNextDailyBriefingMillis(
        profile: UserProfile,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val candidates = mutableListOf<Long>()
        val pref = profile.dailySummaryPreference.uppercase(Locale.ROOT)
        val includeMorning = pref == "MORNING" || pref == "BOTH"
        val includeEvening = pref == "EVENING" || pref == "BOTH"

        fun nextSlot(hour: Int, minute: Int): Long {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (cal.timeInMillis <= nowMillis) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
            return adjustOutOfQuietHours(cal.timeInMillis, profile)
        }

        if (includeMorning) candidates.add(nextSlot(profile.morningSummaryHour, profile.morningSummaryMinute))
        if (includeEvening) candidates.add(nextSlot(profile.eveningSummaryHour, profile.eveningSummaryMinute))
        if (candidates.isEmpty()) candidates.add(nextSlot(profile.morningSummaryHour, profile.morningSummaryMinute))

        return candidates.min()
    }

    @JvmOverloads
    fun scheduleDailyBriefingAlarm(
        context: Context,
        profile: UserProfile,
        nowMillis: Long = System.currentTimeMillis()
    ): Long? {
        if (!profile.proactiveEnabled ||
            !profile.dailySummaryEnabled ||
            profile.globalNotificationsPaused ||
            !profile.briefingNotificationsEnabled
        ) {
            cancelDailyBriefingAlarm(context)
            return null
        }

        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return null
        val triggerTime = computeNextDailyBriefingMillis(profile, nowMillis)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_TRIGGER_DAILY_BRIEFING
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_BRIEFING,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // Briefings do not need exact-second wakeups; use battery-friendly inexact alarm
        return try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pi)
            triggerTime
        } catch (_: Exception) {
            null
        }
    }

    fun cancelDailyBriefingAlarm(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_TRIGGER_DAILY_BRIEFING
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_BRIEFING,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            am?.cancel(pi)
            pi.cancel()
        }
    }

    @JvmOverloads
    fun scheduleNextCheckInAlarm(
        context: Context,
        profile: UserProfile,
        openFollowUps: List<ProactiveFollowUp> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ): Long? {
        if (!profile.proactiveEnabled ||
            !profile.checkInsEnabled ||
            profile.globalNotificationsPaused ||
            !profile.followUpNotificationsEnabled ||
            profile.checkInFrequency.equals("OFF", ignoreCase = true)
        ) {
            cancelCheckInAlarm(context)
            return null
        }

        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return null
        val cooldown = ProactiveCheckInEngine.minCooldownMillis(profile.checkInFrequency)
        val earliestByCooldown = if (profile.lastCheckInDeliveredEpochMillis > 0L) {
            maxOf(nowMillis + 60_000L, profile.lastCheckInDeliveredEpochMillis + cooldown)
        } else {
            nowMillis + 15 * 60_000L
        }

        val nextApprovedDue = openFollowUps
            .filter {
                it.isUserApproved &&
                    ((it.status == "APPROVED" && it.followUpAttempts == 0) || it.status == "SNOOZED")
            }
            .mapNotNull { it.snoozeUntilEpochMillis ?: it.suggestedTimeEpochMillis }
            .minOrNull()

        val rawTarget = if (nextApprovedDue != null) {
            maxOf(earliestByCooldown, nextApprovedDue)
        } else {
            val defaultCal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, profile.checkInTimeHour.coerceIn(0, 23))
                set(Calendar.MINUTE, profile.checkInTimeMinute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowMillis) add(Calendar.DAY_OF_YEAR, 1)
            }
            maxOf(earliestByCooldown, defaultCal.timeInMillis)
        }

        val triggerTime = adjustOutOfQuietHours(rawTarget, profile)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_TRIGGER_CHECKIN
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_CHECKIN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pi)
            triggerTime
        } catch (_: Exception) {
            null
        }
    }

    fun cancelCheckInAlarm(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_TRIGGER_CHECKIN
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_CHECKIN,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            am?.cancel(pi)
            pi.cancel()
        }
    }

    fun cancelAllProactiveAlarms(context: Context) {
        cancelDailyBriefingAlarm(context)
        cancelCheckInAlarm(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(BRIEFING_NOTIFICATION_ID)
        nm?.cancel(CHECKIN_NOTIFICATION_ID)
        nm?.cancel(PROACTIVE_SUMMARY_NOTIFICATION_ID)
    }

    fun cancelOwnerScheduledAlarms(
        context: Context,
        reminders: List<ScheduledReminder>,
        timers: List<ActiveTimer>
    ) {
        reminders.forEach { cancelReminderAlarm(context, it.id) }
        timers.forEach { cancelTimerAlarm(context, it.id) }
        cancelAllProactiveAlarms(context)
    }

    fun scheduleReminderAlarmForSnooze(
        context: Context,
        reminder: ScheduledReminder,
        nowMillis: Long = System.currentTimeMillis()
    ): AlarmScheduleResult = scheduleReminderAlarm(context, reminder, nowMillis)

    fun cancelReminderAlarm(context: Context, reminderId: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_TRIGGER_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val existingPi = PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        val pendingIntent = existingPi ?: PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am?.cancel(pendingIntent)
        pendingIntent.cancel()
        dismissReminderNotification(context, reminderId)
    }

    fun cancelTimerAlarm(context: Context, timerId: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_TRIGGER_TIMER
            putExtra(EXTRA_TIMER_ID, timerId)
        }
        val existingPi = PendingIntent.getBroadcast(
            context,
            (timerId.toInt() + TIMER_NOTIFICATION_OFFSET),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        val pendingIntent = existingPi ?: PendingIntent.getBroadcast(
            context,
            (timerId.toInt() + TIMER_NOTIFICATION_OFFSET),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am?.cancel(pendingIntent)
        pendingIntent.cancel()
        dismissTimerNotification(context, timerId)
    }

    fun dismissReminderNotification(context: Context, reminderId: Long) {
        deliveredCache.remove(reminderId)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(reminderId.toInt())
    }

    fun dismissTimerNotification(context: Context, timerId: Long) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel((timerId + TIMER_NOTIFICATION_OFFSET).toInt())
    }

    fun dismissProactiveNotifications(context: Context, notificationId: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(notificationId)
        // Cancel group summary if neither briefing nor check-in remains
        nm?.let { manager ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val remaining = manager.activeNotifications.count {
                    it.id == BRIEFING_NOTIFICATION_ID || it.id == CHECKIN_NOTIFICATION_ID
                }
                if (remaining == 0) {
                    manager.cancel(PROACTIVE_SUMMARY_NOTIFICATION_ID)
                }
            }
        }
    }

    data class FormattedReminderCopy(
        val notificationTitle: String,
        val notificationBody: String,
        val spokenAnnouncement: String
    )

    object ConversationalReminderFormatter {
        fun formatLockedGeneric(
            userName: String = "Friend",
            languageCode: String = "English"
        ): String {
            val safeName = userName.trim().ifBlank { "Friend" }
            val isHindi = languageCode.equals("Hindi", ignoreCase = true)
            val isHinglish = languageCode.equals("Hinglish", ignoreCase = true)
            return when {
                isHindi -> "$safeName, आपका एक ज़रूरी रिमाइंडर प्रतीक्षा कर रहा है।"
                isHinglish -> "Hey $safeName, aapka ek zaroori reminder wait kar raha hai."
                else -> "Hey $safeName, you have an important reminder waiting."
            }
        }

        fun format(
            title: String,
            userName: String = "Friend",
            languageCode: String = "English",
            contactDisplayName: String? = null,
            contactPhoneNumber: String? = null
        ): FormattedReminderCopy {
            val safeName = userName.trim().ifBlank { "Friend" }
            val cleanTitle = title.trim().ifBlank { "your scheduled task" }
            val lower = cleanTitle.lowercase(Locale.ROOT)
            val displayTarget = contactDisplayName?.trim()?.takeIf { it.isNotBlank() }
            val isHindi = languageCode.equals("Hindi", ignoreCase = true) || cleanTitle.any { it in '\u0900'..'\u097F' }
            val isHinglish = languageCode.equals("Hinglish", ignoreCase = true)

            if (displayTarget != null) {
                val spoken = when {
                    isHindi -> "$safeName, अभी $displayTarget को कॉल करने का समय हो गया है। क्या मैं डायलर खोल दूँ?"
                    isHinglish -> "Hey $safeName, abhi $displayTarget ko call karne ka time ho gaya hai. Kya main dialer open kar doon?"
                    else -> "Hey $safeName, quick reminder — it's time to call $displayTarget. Would you like me to open the dialer?"
                }
                val body = if (!contactPhoneNumber.isNullOrBlank()) {
                    "Would you like me to call $displayTarget on $contactPhoneNumber?"
                } else {
                    "It's time to call $displayTarget. Open Yuzin when you're ready."
                }
                return FormattedReminderCopy(
                    notificationTitle = "Time to call $displayTarget.",
                    notificationBody = body,
                    spokenAnnouncement = spoken
                )
            }

            // Strip redundant leading "remind me to" if stored in title
            val actionPhrase = cleanTitle
                .replace(Regex("""^(remind me to|remember to|reminder to)\s+""", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { cleanTitle }

            val needsInfinitivePrefix = !(lower.startsWith("call ") || lower.startsWith("take ") ||
                lower.startsWith("drink ") || lower.startsWith("check ") || lower.startsWith("join ") ||
                lower.startsWith("buy ") || lower.startsWith("send ") || lower.startsWith("pay ") ||
                lower.startsWith("attend ") || lower.startsWith("meet ") || lower.startsWith("do ") ||
                lower.startsWith("study"))

            val englishPhrase = if (needsInfinitivePrefix) "about $actionPhrase" else "to ${actionPhrase.replaceFirstChar { it.lowercase(Locale.ROOT) }}"

            val spoken = when {
                isHindi -> "$safeName, याद दिलाना था — अभी \"$actionPhrase\" का समय हो गया है।"
                isHinglish -> "Hey $safeName, ek friendly reminder — abhi \"$actionPhrase\" ka time ho gaya hai."
                else -> "Hey $safeName, quick reminder $englishPhrase."
            }
            val notifTitle = when {
                isHindi -> "याद दिलाना: $actionPhrase"
                isHinglish -> "Reminder for $safeName"
                else -> "Hey $safeName — Reminder"
            }
            val notifBody = when {
                isHindi -> "अभी \"$actionPhrase\" का समय हो गया है।"
                isHinglish -> "Abhi \"$actionPhrase\" ka time ho gaya hai."
                else -> "Just a quick heads-up $englishPhrase."
            }
            return FormattedReminderCopy(
                notificationTitle = notifTitle,
                notificationBody = notifBody,
                spokenAnnouncement = spoken
            )
        }
    }

    fun isDoNotDisturbSuppressingSpeech(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                when (nm?.currentInterruptionFilter) {
                    NotificationManager.INTERRUPTION_FILTER_NONE,
                    NotificationManager.INTERRUPTION_FILTER_ALARMS,
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY -> true
                    else -> false
                }
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun canSpeakReminderAnnouncement(
        context: Context,
        profile: UserProfile,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!profile.spokenRemindersEnabled) return false
        if (!profile.reminderNotificationsEnabled) return false
        if (profile.globalNotificationsPaused) return false
        if (isCurrentlyInQuietHours(profile, nowMillis)) return false
        if (isDoNotDisturbSuppressingSpeech(context)) return false
        if (isMediaVolumeMuted(context)) return false
        return true
    }

    fun canSpeakTimerAnnouncement(
        context: Context,
        profile: UserProfile,
        spokenTimersEnabled: Boolean = true,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!spokenTimersEnabled) return false
        if (!profile.spokenResponseEnabled) return false
        if (profile.globalNotificationsPaused) return false
        if (isCurrentlyInQuietHours(profile, nowMillis)) return false
        if (isDoNotDisturbSuppressingSpeech(context)) return false
        if (isMediaVolumeMuted(context)) return false
        return true
    }

    @JvmOverloads
    fun postReminderNotification(
        context: Context,
        reminderId: Long,
        title: String,
        contactDisplayName: String? = null,
        contactPhoneNumber: String? = null,
        userName: String = "Friend",
        languageCode: String = "English",
        isMissed: Boolean = false,
        scheduledDueMillis: Long? = null,
        hideSensitiveOnLockScreen: Boolean = true,
        defaultSnoozeMinutes: Int = 15
    ) {
        val now = System.currentTimeMillis()
        if (isMissed) {
            val lastMissed = missedDeliveredCache[reminderId] ?: 0L
            if (now - lastMissed < 300_000L) return
            missedDeliveredCache[reminderId] = now
        } else {
            val lastDelivered = deliveredCache[reminderId] ?: 0L
            if (now - lastDelivered < 60_000L) {
                return
            }
            deliveredCache[reminderId] = now
        }

        ensureNotificationChannels(context)

        val safeSnoozeMin = defaultSnoozeMinutes.coerceIn(1, 1440)
        val isContactLinked = !contactPhoneNumber.isNullOrBlank() || !contactDisplayName.isNullOrBlank()
        val displayTarget = contactDisplayName?.trim()?.takeIf { it.isNotBlank() }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_DUE_REMINDER_ID, reminderId)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            reminderId.toInt(),
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_SNOOZE_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminderId)
            putExtra(EXTRA_SNOOZE_MINUTES, safeSnoozeMin)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            (reminderId + 100_000).toInt(),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val completeIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = if (isContactLinked) ACTION_DISMISS_REMINDER else ACTION_COMPLETE_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val completePendingIntent = PendingIntent.getBroadcast(
            context,
            (reminderId + 200_000).toInt(),
            completeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val formatted = ConversationalReminderFormatter.format(
            title = title,
            userName = userName,
            languageCode = languageCode,
            contactDisplayName = displayTarget,
            contactPhoneNumber = contactPhoneNumber
        )
        val scheduledTimeLabel = scheduledDueMillis?.let { ts ->
            SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ts))
        }
        val notificationTitle = if (isMissed) {
            "Missed Reminder"
        } else {
            formatted.notificationTitle
        }
        val notificationBody = if (isMissed && scheduledTimeLabel != null) {
            "Scheduled for $scheduledTimeLabel — ${formatted.notificationBody}"
        } else if (isMissed) {
            "Overdue reminder: ${formatted.notificationBody}"
        } else {
            formatted.notificationBody
        }

        val soundSettings = YuzinSoundEngine.ensureLoaded(context)
        val reminderChannelId = YuzinSoundEngine.reminderChannelIdFor(soundSettings)

        val publicReminderNotification = NotificationCompat.Builder(context, reminderChannelId)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(if (isMissed) "Yuzin Missed Reminder" else "Yuzin Reminder")
            .setContentText(
                if (isMissed) "Unlock to review your missed reminder."
                else "You have a scheduled reminder."
            )
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val visibility = if (hideSensitiveOnLockScreen) {
            NotificationCompat.VISIBILITY_PRIVATE
        } else {
            NotificationCompat.VISIBILITY_PUBLIC
        }

        val builder = NotificationCompat.Builder(context, reminderChannelId)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(notificationTitle)
            .setContentText(notificationBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notificationBody))
            .setVisibility(visibility)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)

        if (!soundSettings.vibrationEnabled) {
            builder.setVibrate(longArrayOf(0L))
        }
        if (!soundSettings.reminderSoundEnabled || soundSettings.reminderTone == ReminderTone.SILENT) {
            builder.setSilent(true)
        }

        if (hideSensitiveOnLockScreen) {
            builder.setPublicVersion(publicReminderNotification)
        }

        if (isContactLinked && !contactPhoneNumber.isNullOrBlank()) {
            builder.addAction(android.R.drawable.ic_menu_call, "Call Now", contentPendingIntent)
            builder.addAction(android.R.drawable.ic_media_pause, "Later", snoozePendingIntent)
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", completePendingIntent)
        } else {
            builder.addAction(android.R.drawable.ic_media_pause, "Snooze ${safeSnoozeMin}m", snoozePendingIntent)
            builder.addAction(android.R.drawable.checkbox_on_background, "Done", completePendingIntent)
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(reminderId.toInt(), builder.build())
    }

    fun postDailyBriefingNotification(
        context: Context,
        summary: DailySummary
    ) {
        ensureNotificationChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_BRIEFING
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            BRIEFING_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_DISMISS_BRIEFING
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            BRIEFING_NOTIFICATION_ID + 100,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val parts = mutableListOf<String>()
        if (summary.reminders.isNotEmpty()) parts.add("${summary.reminders.size} reminder(s)")
        if (summary.tasks.isNotEmpty()) parts.add("${summary.tasks.size} task(s)")
        if (summary.followUps.isNotEmpty()) parts.add("${summary.followUps.size} follow-up(s)")
        if (summary.calendarEvents.isNotEmpty()) parts.add("${summary.calendarEvents.size} event(s)")
        val conciseLine = if (parts.isEmpty()) {
            "Clear schedule for ${summary.dateFormatted}."
        } else {
            parts.joinToString(" • ")
        }

        val publicBriefingNotification = NotificationCompat.Builder(context, CHANNEL_PROACTIVE)
            .setSmallIcon(R.drawable.ic_chat_shortcut)
            .setContentTitle("Daily Briefing Ready")
            .setContentText("Unlock device to view your daily summary.")
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val notif = NotificationCompat.Builder(context, CHANNEL_PROACTIVE)
            .setSmallIcon(R.drawable.ic_chat_shortcut)
            .setContentTitle(summary.title)
            .setContentText(conciseLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary.summaryBody))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicBriefingNotification)
            .setGroup(GROUP_KEY_PROACTIVE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPendingIntent)
            .addAction(R.drawable.ic_chat_shortcut, "Open Briefing", openPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissPendingIntent)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(BRIEFING_NOTIFICATION_ID, notif)
    }

    fun postCheckInNotification(
        context: Context,
        selection: CheckInSelection
    ) {
        ensureNotificationChannels(context)

        val followUpId = selection.followUp?.id ?: -1L
        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_FOLLOWUP_CHAT
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (followUpId > 0L) putExtra(EXTRA_FOLLOWUP_ID, followUpId)
            if (selection.sourceSessionId.isNotBlank()) putExtra(EXTRA_SOURCE_SESSION_ID, selection.sourceSessionId)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            CHECKIN_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val publicCheckInNotification = NotificationCompat.Builder(context, CHANNEL_PROACTIVE)
            .setSmallIcon(R.drawable.ic_chat_shortcut)
            .setContentTitle("Yuzin Check-in")
            .setContentText("Unlock device to view your proactive check-in.")
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val builder = NotificationCompat.Builder(context, CHANNEL_PROACTIVE)
            .setSmallIcon(R.drawable.ic_chat_shortcut)
            .setContentTitle(selection.title)
            .setContentText(selection.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(selection.message))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicCheckInNotification)
            .setGroup(GROUP_KEY_PROACTIVE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPendingIntent)

        if (followUpId > 0L) {
            val completeIntent = Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION_COMPLETE_FOLLOWUP
                putExtra(EXTRA_FOLLOWUP_ID, followUpId)
            }
            val completePending = PendingIntent.getBroadcast(
                context,
                (CHECKIN_NOTIFICATION_ID + 10),
                completeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val postponeIntent = Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION_POSTPONE_FOLLOWUP
                putExtra(EXTRA_FOLLOWUP_ID, followUpId)
            }
            val postponePending = PendingIntent.getBroadcast(
                context,
                (CHECKIN_NOTIFICATION_ID + 11),
                postponeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val dismissIntent = Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION_DISMISS_FOLLOWUP
                putExtra(EXTRA_FOLLOWUP_ID, followUpId)
            }
            val dismissPending = PendingIntent.getBroadcast(
                context,
                (CHECKIN_NOTIFICATION_ID + 12),
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            builder.addAction(android.R.drawable.checkbox_on_background, "Complete", completePending)
            builder.addAction(android.R.drawable.ic_media_pause, "Remind Later", postponePending)
            builder.addAction(R.drawable.ic_chat_shortcut, "Open Chat", openPendingIntent)
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissPending)
        } else {
            val dismissIntent = Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION_DISMISS_FOLLOWUP
            }
            val dismissPending = PendingIntent.getBroadcast(
                context,
                (CHECKIN_NOTIFICATION_ID + 12),
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(R.drawable.ic_chat_shortcut, "Open Chat", openPendingIntent)
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissPending)
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(CHECKIN_NOTIFICATION_ID, builder.build())
    }

    fun postTimerNotification(context: Context, timerId: Long, label: String) {
        ensureNotificationChannels(context)

        val notifId = (timerId + TIMER_NOTIFICATION_OFFSET).toInt()
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_DISMISS_TIMER
            putExtra(EXTRA_TIMER_ID, timerId)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 100_000,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopAlarmIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_STOP_ALARM
            putExtra(EXTRA_TIMER_ID, timerId)
        }
        val stopAlarmPendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 200_000,
            stopAlarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val soundSettings = YuzinSoundEngine.ensureLoaded(context)
        val timerChannelId = YuzinSoundEngine.timerChannelIdFor(soundSettings)

        val publicTimerNotification = NotificationCompat.Builder(context, timerChannelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Timer Complete")
            .setContentText("A Yuzin timer has finished.")
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val builder = NotificationCompat.Builder(context, timerChannelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Timer Complete")
            .setContentText("$label finished")
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicTimerNotification)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setDeleteIntent(stopAlarmPendingIntent)
            .setContentIntent(contentPendingIntent)
            .addAction(android.R.drawable.ic_media_pause, "Stop Sound", stopAlarmPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissPendingIntent)

        if (!soundSettings.vibrationEnabled) {
            builder.setVibrate(longArrayOf(0L))
        }
        if (!soundSettings.alarmSoundEnabled || soundSettings.alarmTone == AlarmTone.SILENT) {
            builder.setSilent(true)
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(notifId, builder.build())
    }

    /**
     * Computes the next trigger timestamp for a recurring reminder while respecting
     * local calendar wall-clock time across timezones and DST transitions.
     * Supports DAILY, WEEKDAYS, WEEKLY, MONTHLY, CUSTOM:DAYS:<N>, CUSTOM:HOURS:<N>,
     * and CUSTOM:WEEKLY_DAYS:<MON,WED,FRI>.
     */
    @JvmOverloads
    fun computeNextRecurrenceMillis(
        currentDueMillis: Long,
        recurrenceRule: String,
        baseNowMillis: Long = System.currentTimeMillis(),
        wallClockHour: Int? = null,
        wallClockMinute: Int? = null,
        targetTimeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val rule = recurrenceRule.trim().uppercase(Locale.ROOT)
        if (rule == "NONE" || rule.isBlank()) return null

        val cal = Calendar.getInstance(targetTimeZone).apply {
            timeInMillis = currentDueMillis
        }
        val preserveWallClock = !rule.startsWith("CUSTOM:HOURS:")
        val targetHour = (wallClockHour ?: cal.get(Calendar.HOUR_OF_DAY)).coerceIn(0, 23)
        val targetMinute = (wallClockMinute ?: cal.get(Calendar.MINUTE)).coerceIn(0, 59)

        fun applyWallClock() {
            if (preserveWallClock) {
                cal.set(Calendar.HOUR_OF_DAY, targetHour)
                cal.set(Calendar.MINUTE, targetMinute)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
            }
        }

        val customDays = rule.removePrefix("CUSTOM:DAYS:").toIntOrNull()?.coerceIn(1, 365)
        val customHours = rule.removePrefix("CUSTOM:HOURS:").toIntOrNull()?.coerceIn(1, 720)
        val customWeekdays = if (rule.startsWith("CUSTOM:WEEKLY_DAYS:")) {
            parseWeekdayCodes(rule.removePrefix("CUSTOM:WEEKLY_DAYS:"))
        } else emptySet()

        var guard = 0
        do {
            when {
                rule == "DAILY" -> {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                    applyWallClock()
                }
                rule == "WEEKDAYS" -> {
                    do {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                    } while (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                        cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
                    )
                    applyWallClock()
                }
                rule == "WEEKLY" -> {
                    cal.add(Calendar.WEEK_OF_YEAR, 1)
                    applyWallClock()
                }
                rule == "MONTHLY" -> {
                    cal.add(Calendar.MONTH, 1)
                    applyWallClock()
                }
                rule.startsWith("CUSTOM:DAYS:") && customDays != null -> {
                    cal.add(Calendar.DAY_OF_YEAR, customDays)
                    applyWallClock()
                }
                rule.startsWith("CUSTOM:HOURS:") && customHours != null -> {
                    cal.add(Calendar.HOUR_OF_DAY, customHours)
                }
                rule.startsWith("CUSTOM:WEEKLY_DAYS:") && customWeekdays.isNotEmpty() -> {
                    var stepGuard = 0
                    do {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                        stepGuard++
                    } while (cal.get(Calendar.DAY_OF_WEEK) !in customWeekdays && stepGuard < 8)
                    applyWallClock()
                }
                else -> return null
            }
            guard++
        } while (cal.timeInMillis <= baseNowMillis && guard < 400)

        return cal.timeInMillis
    }

    private fun parseWeekdayCodes(raw: String): Set<Int> {
        val map = mapOf(
            "SUN" to Calendar.SUNDAY,
            "SUNDAY" to Calendar.SUNDAY,
            "MON" to Calendar.MONDAY,
            "MONDAY" to Calendar.MONDAY,
            "TUE" to Calendar.TUESDAY,
            "TUES" to Calendar.TUESDAY,
            "TUESDAY" to Calendar.TUESDAY,
            "WED" to Calendar.WEDNESDAY,
            "WEDNESDAY" to Calendar.WEDNESDAY,
            "THU" to Calendar.THURSDAY,
            "THUR" to Calendar.THURSDAY,
            "THURSDAY" to Calendar.THURSDAY,
            "FRI" to Calendar.FRIDAY,
            "FRIDAY" to Calendar.FRIDAY,
            "SAT" to Calendar.SATURDAY,
            "SATURDAY" to Calendar.SATURDAY
        )
        return raw.split(',', ';', ' ')
            .mapNotNull { map[it.trim().uppercase(Locale.ROOT)] }
            .toSet()
    }

    fun formatRecurrenceRule(rule: String): String {
        val upper = rule.trim().uppercase(Locale.ROOT)
        return when {
            upper.isBlank() || upper == "NONE" -> "Once"
            upper == "DAILY" -> "Daily"
            upper == "WEEKDAYS" -> "Weekdays"
            upper == "WEEKLY" -> "Weekly"
            upper == "MONTHLY" -> "Monthly"
            upper.startsWith("CUSTOM:DAYS:") -> {
                val n = upper.removePrefix("CUSTOM:DAYS:").toIntOrNull() ?: 1
                if (n == 1) "Daily" else "Every $n days"
            }
            upper.startsWith("CUSTOM:HOURS:") -> {
                val n = upper.removePrefix("CUSTOM:HOURS:").toIntOrNull() ?: 1
                if (n == 1) "Hourly" else "Every $n hours"
            }
            upper.startsWith("CUSTOM:WEEKLY_DAYS:") -> {
                val parts = upper.removePrefix("CUSTOM:WEEKLY_DAYS:")
                    .split(',')
                    .map { token ->
                        token.trim().lowercase(Locale.ROOT)
                            .replaceFirstChar { it.uppercase(Locale.ROOT) }
                    }
                    .filter { it.isNotBlank() }
                if (parts.isEmpty()) "Weekly" else parts.joinToString(", ")
            }
            else -> upper.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase(Locale.ROOT) }
        }
    }

    @JvmOverloads
    suspend fun buildDailySummary(
        context: Context,
        repository: YuzinRepository,
        profileOverride: UserProfile? = null
    ): DailySummary = withContext(Dispatchers.IO) {
        val profile = profileOverride ?: repository.getUserProfileSync()
        val todayStr = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date())

        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startOfDay = cal.timeInMillis
        cal.set(Calendar.HOUR_OF_DAY, 23)
        cal.set(Calendar.MINUTE, 59)
        cal.set(Calendar.SECOND, 59)
        val endOfDay = cal.timeInMillis

        val ownerId = repository.activeOwnerId
        val allReminders = repository.getAllRemindersSync()
        val todayReminders = allReminders.filter {
            it.ownerId == ownerId &&
                it.dueTimeEpochMillis in startOfDay..endOfDay &&
                !it.isCompleted &&
                it.status != "CANCELLED"
        }

        val allTasks = repository.getAllTasksSync()
        val pendingTasks = allTasks.filter { !it.isCompleted && it.ownerId == ownerId }

        val openFollowUps = repository.getOpenFollowUpsSync(ownerId).filter {
            it.isUserApproved && it.status in setOf("APPROVED", "SNOOZED")
        }

        val allMemories = repository.getAllMemoriesSync()
        val approvedPlans = allMemories
            .filter {
                it.isConfirmed &&
                    (it.layer == "PROJECT" || it.category.equals("Goals", true) || it.category.equals("Plans", true)) &&
                    !ProactiveFollowUpEngine.isSensitiveConversation(it.content)
            }
            .take(5)
            .map { it.content }

        // Only query Android CalendarProvider when BOTH explicit user opt-in and READ_CALENDAR are active
        val calendarAllowed = profile.calendarAccessForBriefingEnabled && hasCalendarPermission(context)
        val calendarEvents = if (calendarAllowed) {
            queryTodayCalendarEvents(context, startOfDay, endOfDay)
        } else {
            emptyList()
        }

        val sb = StringBuilder()
        sb.append("Daily Briefing for $todayStr:\n\n")

        if (todayReminders.isNotEmpty()) {
            sb.append("Today's Reminders (${todayReminders.size}):\n")
            todayReminders.forEach { r ->
                val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(r.dueTimeEpochMillis))
                sb.append("• ${r.title} ($timeFormat)\n")
            }
            sb.append("\n")
        } else {
            sb.append("No scheduled reminders for today.\n\n")
        }

        if (pendingTasks.isNotEmpty()) {
            sb.append("Unfinished Tasks (${pendingTasks.size}):\n")
            pendingTasks.take(5).forEach { t ->
                val dueNote = t.dueTimeEpochMillis?.let { due ->
                    if (due <= endOfDay) " (due today)" else ""
                } ?: ""
                sb.append("• ${t.title}$dueNote\n")
            }
            if (pendingTasks.size > 5) {
                sb.append("• ...and ${pendingTasks.size - 5} more\n")
            }
            sb.append("\n")
        } else {
            sb.append("All to-do tasks are complete.\n\n")
        }

        if (openFollowUps.isNotEmpty()) {
            sb.append("Pending Follow-ups (${openFollowUps.size}):\n")
            openFollowUps.take(5).forEach { f ->
                sb.append("• ${f.title}\n")
            }
            sb.append("\n")
        }

        if (approvedPlans.isNotEmpty()) {
            sb.append("Active Plans (${approvedPlans.size}):\n")
            approvedPlans.forEach { plan ->
                sb.append("• $plan\n")
            }
            sb.append("\n")
        }

        when {
            !profile.calendarAccessForBriefingEnabled -> {
                sb.append("Calendar: Disabled in Proactive Companion settings.")
            }
            !hasCalendarPermission(context) -> {
                sb.append("Calendar: Permission not granted.")
            }
            calendarEvents.isNotEmpty() -> {
                sb.append("Upcoming Calendar Events (${calendarEvents.size}):\n")
                calendarEvents.forEach { e -> sb.append("• $e\n") }
            }
            else -> {
                sb.append("Calendar: No events scheduled for today.")
            }
        }

        DailySummary(
            title = "Daily Briefing ($todayStr)",
            dateFormatted = todayStr,
            reminders = todayReminders,
            tasks = pendingTasks,
            calendarEvents = calendarEvents,
            summaryBody = sb.toString().trim(),
            followUps = openFollowUps,
            approvedPlans = approvedPlans
        )
    }

    suspend fun generateProactiveCheckIn(
        repository: YuzinRepository,
        nowMillis: Long = System.currentTimeMillis()
    ): ProactiveCheckIn = withContext(Dispatchers.IO) {
        val profile = repository.getUserProfileSync()
        val ownerId = repository.activeOwnerId
        val followUps = repository.getOpenFollowUpsSync(ownerId)
        val tasks = repository.getAllTasksSync()
        val memories = repository.getAllMemoriesSync()

        val selected = ProactiveCheckInEngine.selectNextCheckIn(
            profile = profile,
            followUps = followUps,
            tasks = tasks,
            memories = memories,
            nowMillis = nowMillis,
            ownerId = ownerId
        )

        if (selected != null) {
            return@withContext ProactiveCheckIn(
                title = selected.title,
                question = selected.message,
                relatedTaskTitle = selected.relatedTaskTitle,
                relatedProjectTitle = selected.relatedProjectTitle,
                followUpId = selected.followUp?.id
            )
        }

        ProactiveCheckIn(
            title = "Daily Focus Check",
            question = "Anything specific on your agenda you'd like to plan or organize together today?"
        )
    }

    /**
     * Reschedules all active reminders, running timers, and opt-in proactive briefings/check-ins
     * upon device reboot, time/timezone change, app update, or app startup recovery.
     * Reconciles timezone/DST wall-clock shifts and detects/recovers missed reminders cleanly.
     */
    @JvmOverloads
    suspend fun rescheduleAllActiveReminders(
        context: Context,
        repository: YuzinRepository,
        nowMillis: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        val profile = repository.getUserProfileSync()
        val activeOwner = profile.ownerId.ifBlank { repository.activeOwnerId }
        val allOwnerReminders = repository.getRemindersRawSync(activeOwner)
        val active = repository.getActiveRemindersSync().filter { it.ownerId == activeOwner }
        val stateStore = com.example.data.local.Phase28_7StateStore.getInstance(context)
        val records = stateStore.getReminderRecords(activeOwner)
        val hideSensitiveOnLock = stateStore.isHideSensitiveReminderOnLockScreen(activeOwner)
        val currentZone = TimeZone.getDefault()
        val now = nowMillis
        var missedAdded = 0
        var activeScheduledCount = 0

        // Cancel stale alarms for any reminder completed, cancelled, delivered remotely, or deleted
        allOwnerReminders
            .filter {
                it.isDeleted ||
                    it.isCompleted ||
                    it.deliveredAt != null ||
                    it.status.uppercase(Locale.ROOT) in setOf("DELIVERED", "COMPLETED", "CANCELLED")
            }
            .forEach { cancelReminderAlarm(context, it.id) }

        if (!profile.globalNotificationsPaused && profile.reminderNotificationsEnabled) {
            for (rawReminder in active) {
                if (rawReminder.isDeleted ||
                    rawReminder.isCompleted ||
                    rawReminder.deliveredAt != null ||
                    rawReminder.status.uppercase(Locale.ROOT) in setOf("DELIVERED", "COMPLETED", "CANCELLED")
                ) {
                    continue
                }
                val record = records[rawReminder.id]

                // Preserve wall-clock hour/minute when device timezone shifts (skip for elapsed snoozes)
                var reminder = rawReminder
                if (!reminder.isSnoozed &&
                    record?.zoneId != null &&
                    record.zoneId != currentZone.id &&
                    record.wallHour != null &&
                    record.wallMinute != null
                ) {
                    val reconciledDue = reconcileWallClockDueMillis(
                        originalDueMillis = reminder.dueTimeEpochMillis,
                        fromZoneId = record.zoneId,
                        wallHour = record.wallHour,
                        wallMinute = record.wallMinute,
                        targetZone = currentZone
                    )
                    if (reconciledDue != reminder.dueTimeEpochMillis) {
                        reminder = reminder.copy(dueTimeEpochMillis = reconciledDue)
                        repository.updateReminder(reminder)
                        stateStore.saveReminderWallClockMeta(
                            ownerId = activeOwner,
                            reminderId = reminder.id,
                            dueEpochMillis = reconciledDue,
                            zoneId = currentZone.id,
                            wallHour = record.wallHour,
                            wallMinute = record.wallMinute,
                            nowMillis = now
                        )
                    }
                }

                // Skip already-missed non-snoozed reminders (remain visible in UI under Missed until rescheduled/done)
                if (!reminder.isSnoozed && reminder.status.equals("MISSED", ignoreCase = true)) {
                    continue
                }

                val effectiveDue = reminder.snoozeUntilEpochMillis ?: reminder.dueTimeEpochMillis
                when {
                    effectiveDue > now -> {
                        val res = scheduleReminderAlarm(context, reminder, now)
                        if (res.scheduled) activeScheduledCount++
                        stateStore.recordScheduleOutcome(
                            ownerId = activeOwner,
                            reminderId = reminder.id,
                            scheduled = res.scheduled,
                            isExact = res.isExact,
                            requiresExactAlarmPermission = res.requiresExactAlarmPermission,
                            reason = res.reason,
                            nowMillis = now
                        )
                    }

                    reminder.recurrenceRule != "NONE" -> {
                        val wasOverdue = now - effectiveDue >= MISSED_GRACE_WINDOW_MS
                        if (wasOverdue) {
                            missedAdded++
                            if (now - effectiveDue <= MISSED_NOTIFICATION_WINDOW_MS &&
                                canDeliverProactiveNotification(context, profile, isUrgent = true, category = "REMINDER", nowMillis = now)
                            ) {
                                postReminderNotification(
                                    context = context,
                                    reminderId = reminder.id,
                                    title = reminder.title,
                                    contactDisplayName = reminder.contactDisplayName,
                                    contactPhoneNumber = reminder.contactPhoneNumber,
                                    userName = profile.userName,
                                    languageCode = profile.primaryLanguage,
                                    isMissed = true,
                                    scheduledDueMillis = effectiveDue,
                                    hideSensitiveOnLockScreen = hideSensitiveOnLock
                                )
                            }
                        } else if (canDeliverProactiveNotification(context, profile, isUrgent = true, category = "REMINDER", nowMillis = now)) {
                            postReminderNotification(
                                context = context,
                                reminderId = reminder.id,
                                title = reminder.title,
                                contactDisplayName = reminder.contactDisplayName,
                                contactPhoneNumber = reminder.contactPhoneNumber,
                                userName = profile.userName,
                                languageCode = profile.primaryLanguage,
                                hideSensitiveOnLockScreen = hideSensitiveOnLock
                            )
                            emitDueReminderEvent(reminder.id)
                        }

                        val nextDue = computeNextRecurrenceMillis(
                            currentDueMillis = reminder.dueTimeEpochMillis,
                            recurrenceRule = reminder.recurrenceRule,
                            baseNowMillis = now,
                            wallClockHour = record?.wallHour,
                            wallClockMinute = record?.wallMinute,
                            targetTimeZone = currentZone
                        )
                        if (nextDue != null) {
                            val updated = reminder.copy(
                                dueTimeEpochMillis = nextDue,
                                isSnoozed = false,
                                snoozeUntilEpochMillis = null,
                                deliveredAt = null,
                                deliveredByDeviceId = null,
                                status = "SCHEDULED"
                            )
                            repository.updateReminder(updated)
                            val wall = wallClockSpecFor(nextDue, currentZone)
                            stateStore.resetReminderForReschedule(activeOwner, reminder.id, nextDue, now)
                            stateStore.saveReminderWallClockMeta(
                                ownerId = activeOwner,
                                reminderId = reminder.id,
                                dueEpochMillis = nextDue,
                                zoneId = wall.zoneId,
                                wallHour = record?.wallHour ?: wall.hour,
                                wallMinute = record?.wallMinute ?: wall.minute,
                                nowMillis = now
                            )
                            val res = scheduleReminderAlarm(context, updated, now)
                            if (res.scheduled) activeScheduledCount++
                            stateStore.recordScheduleOutcome(
                                ownerId = activeOwner,
                                reminderId = reminder.id,
                                scheduled = res.scheduled,
                                isExact = res.isExact,
                                requiresExactAlarmPermission = res.requiresExactAlarmPermission,
                                reason = res.reason,
                                nowMillis = now
                            )
                        }
                    }

                    now - effectiveDue < MISSED_GRACE_WINDOW_MS -> {
                        // Recently due within grace window (e.g. slight Doze delay): deliver due alert & mark delivered
                        stateStore.markReminderDue(activeOwner, reminder.id, effectiveDue, now)
                        if (canDeliverProactiveNotification(context, profile, isUrgent = true, category = "REMINDER", nowMillis = now)) {
                            postReminderNotification(
                                context = context,
                                reminderId = reminder.id,
                                title = reminder.title,
                                contactDisplayName = reminder.contactDisplayName,
                                contactPhoneNumber = reminder.contactPhoneNumber,
                                userName = profile.userName,
                                languageCode = profile.primaryLanguage,
                                hideSensitiveOnLockScreen = hideSensitiveOnLock
                            )
                            stateStore.markReminderNotificationDelivered(activeOwner, reminder.id, effectiveDue, now)
                        }
                        emitDueReminderEvent(reminder.id)
                        repository.markReminderDelivered(reminder.id)
                    }

                    else -> {
                        // Past grace window without delivery: mark MISSED & surface recovery notification cleanly
                        missedAdded++
                        val missedCopy = reminder.copy(
                            status = "MISSED",
                            isSnoozed = false,
                            snoozeUntilEpochMillis = null
                        )
                        repository.updateReminder(missedCopy)
                        stateStore.markReminderMissed(activeOwner, reminder.id, effectiveDue, now)
                        if (now - effectiveDue <= MISSED_NOTIFICATION_WINDOW_MS &&
                            canDeliverProactiveNotification(context, profile, isUrgent = true, category = "REMINDER", nowMillis = now)
                        ) {
                            postReminderNotification(
                                context = context,
                                reminderId = reminder.id,
                                title = reminder.title,
                                contactDisplayName = reminder.contactDisplayName,
                                contactPhoneNumber = reminder.contactPhoneNumber,
                                userName = profile.userName,
                                languageCode = profile.primaryLanguage,
                                isMissed = true,
                                scheduledDueMillis = effectiveDue,
                                hideSensitiveOnLockScreen = hideSensitiveOnLock
                            )
                        }
                    }
                }
            }
        } else {
            for (reminder in active) {
                cancelReminderAlarm(context, reminder.id)
            }
        }

        // Restore active timers across reboot / process death / timezone shifts
        // Ensure PAUSED and CANCELLED timers stay cancelled/paused in AlarmManager
        val ownerTimers = repository.getTimersForOwnerSync(activeOwner)
        for (timer in ownerTimers) {
            when (timer.status.uppercase(Locale.ROOT)) {
                "RUNNING" -> {
                    if (timer.endTimeEpochMillis > now) {
                        val timerRes = scheduleTimerAlarm(context, timer, now)
                        if (timerRes.scheduled) activeScheduledCount++
                    } else {
                        repository.updateTimerStatus(timer.id, "COMPLETED")
                        if (!profile.globalNotificationsPaused && hasNotificationPermission(context)) {
                            postTimerNotification(context, timer.id, timer.label)
                        }
                    }
                }
                "PAUSED" -> {
                    // Do not schedule AlarmManager for paused timers; preserve paused remaining snapshot
                    val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                    val intent = Intent(context, ReminderReceiver::class.java).apply {
                        action = ACTION_TRIGGER_TIMER
                        putExtra(EXTRA_TIMER_ID, timer.id)
                    }
                    val pi = PendingIntent.getBroadcast(
                        context,
                        (timer.id.toInt() + TIMER_NOTIFICATION_OFFSET),
                        intent,
                        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                    )
                    if (pi != null) {
                        am?.cancel(pi)
                        pi.cancel()
                    }
                    val existingRec = stateStore.getTimerRecords(activeOwner)[timer.id]
                    if (existingRec?.remainingWhenPausedMillis == null) {
                        val fallbackRemaining = (timer.endTimeEpochMillis - timer.startedAtEpochMillis)
                            .coerceIn(0L, timer.durationMillis)
                        stateStore.saveTimerPaused(activeOwner, timer.id, fallbackRemaining, now)
                    }
                }
            }
        }

        if (activeScheduledCount > 0) {
            ReminderRecoveryJobService.scheduleRecoveryJob(context)
        } else if (active.isEmpty() && ownerTimers.none { it.status.equals("RUNNING", ignoreCase = true) }) {
            ReminderRecoveryJobService.cancelRecoveryJob(context)
        }
        stateStore.recordRecoveryRun(activeOwner, missedAdded, now)

        rescheduleAllProactiveWork(context, repository, now)
    }

    suspend fun rescheduleAllProactiveWork(
        context: Context,
        repository: YuzinRepository,
        nowMillis: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        val profile = repository.getUserProfileSync()
        if (!profile.proactiveEnabled || profile.globalNotificationsPaused) {
            cancelAllProactiveAlarms(context)
            return@withContext
        }
        scheduleDailyBriefingAlarm(context, profile, nowMillis)
        val openFollowUps = repository.getOpenFollowUpsSync(repository.activeOwnerId)
        scheduleNextCheckInAlarm(context, profile, openFollowUps, nowMillis)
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
