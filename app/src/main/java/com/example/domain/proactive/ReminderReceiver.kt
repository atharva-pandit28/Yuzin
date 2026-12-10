package com.example.domain.proactive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.AppDatabase
import com.example.data.repository.YuzinRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {

    companion object {
        internal suspend fun handleSystemBroadcast(
            context: Context,
            repository: YuzinRepository,
            action: String
        ) {
            when (action) {
                Intent.ACTION_BOOT_COMPLETED -> {
                    ProactiveManager.rescheduleAllActiveReminders(context, repository)
                    com.example.domain.wake.QuickActivationHelper.onDeviceBootCompleted(context, repository)
                }
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED -> {
                    ProactiveManager.rescheduleAllActiveReminders(context, repository)
                }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pendingResult: PendingResult? = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val database = AppDatabase.getInstance(context)
                val repository = YuzinRepository(database)
                val stateStore = com.example.data.local.Phase28_7StateStore.getInstance(context)
                val profile = repository.getUserProfileSync()
                val activeOwner = profile.ownerId.ifBlank { repository.activeOwnerId }
                val now = System.currentTimeMillis()

                when (action) {
                    ProactiveManager.ACTION_TRIGGER_REMINDER -> {
                        val reminderId = intent.getLongExtra(ProactiveManager.EXTRA_REMINDER_ID, -1L)
                        val title = intent.getStringExtra(ProactiveManager.EXTRA_REMINDER_TITLE) ?: "Reminder"
                        if (reminderId > 0) {
                            val reminder = repository.getReminderById(reminderId)
                            if (reminder != null &&
                                reminder.ownerId == activeOwner &&
                                !reminder.isDeleted &&
                                !reminder.isCompleted &&
                                reminder.status != "CANCELLED"
                            ) {
                                val isContactLinked = !reminder.contactPhoneNumber.isNullOrBlank() ||
                                    !reminder.contactLookupUri.isNullOrBlank() ||
                                    !reminder.contactDisplayName.isNullOrBlank()
                                val verifiedName = if (isContactLinked) {
                                    reminder.contactDisplayName?.takeIf { it.isNotBlank() } ?: reminder.title.ifBlank { title }
                                } else null
                                val verifiedPhone = if (isContactLinked) {
                                    when (val check = com.example.domain.contacts.ContactLookupService.verifyContactStillAvailable(context, reminder)) {
                                        is com.example.domain.contacts.ContactVerificationResult.Verified -> check.phoneNumber
                                        else -> null
                                    }
                                } else null

                                val effectiveDue = reminder.snoozeUntilEpochMillis ?: reminder.dueTimeEpochMillis
                                stateStore.markReminderDue(activeOwner, reminderId, effectiveDue, now)

                                if (ProactiveManager.canDeliverProactiveNotification(
                                        context = context,
                                        profile = profile,
                                        isUrgent = true,
                                        category = "REMINDER",
                                        nowMillis = now
                                    )
                                ) {
                                    ProactiveManager.postReminderNotification(
                                        context = context,
                                        reminderId = reminderId,
                                        title = reminder.title.ifBlank { title },
                                        contactDisplayName = verifiedName,
                                        contactPhoneNumber = verifiedPhone,
                                        userName = profile.userName,
                                        languageCode = profile.primaryLanguage
                                    )
                                    stateStore.markReminderNotificationDelivered(activeOwner, reminderId, effectiveDue, now)
                                }
                                ProactiveManager.emitDueReminderEvent(reminderId)
                                if (reminder.recurrenceRule != "NONE") {
                                    val nextDue = ProactiveManager.computeNextRecurrenceMillis(
                                        currentDueMillis = reminder.dueTimeEpochMillis,
                                        recurrenceRule = reminder.recurrenceRule
                                    )
                                    if (nextDue != null) {
                                        val nextReminder = reminder.copy(
                                            dueTimeEpochMillis = nextDue,
                                            isSnoozed = false,
                                            snoozeUntilEpochMillis = null,
                                            deliveredAt = now,
                                            status = "SCHEDULED"
                                        )
                                        repository.updateReminder(nextReminder)
                                        ProactiveManager.scheduleReminderAlarm(context, nextReminder)
                                        stateStore.resetReminderForReschedule(activeOwner, reminderId, nextDue, now)
                                    } else {
                                        repository.markReminderDelivered(reminderId)
                                    }
                                } else {
                                    repository.markReminderDelivered(reminderId)
                                }
                            } else if (reminder != null && (reminder.ownerId != activeOwner || reminder.isDeleted)) {
                                ProactiveManager.cancelReminderAlarm(context, reminderId)
                            }
                        }
                    }

                    ProactiveManager.ACTION_SNOOZE_REMINDER -> {
                        val reminderId = intent.getLongExtra(ProactiveManager.EXTRA_REMINDER_ID, -1L)
                        if (reminderId > 0) {
                            ProactiveManager.dismissReminderNotification(context, reminderId)
                            val reminder = repository.getReminderById(reminderId)
                            if (reminder != null && reminder.ownerId == activeOwner && !reminder.isDeleted) {
                                repository.snoozeReminder(reminderId, snoozeMinutes = 15, baseTimeMillis = now)
                                val updated = repository.getReminderById(reminderId)
                                if (updated != null && !updated.isDeleted) {
                                    ProactiveManager.scheduleReminderAlarm(context, updated, now)
                                    stateStore.resetReminderForReschedule(
                                        activeOwner,
                                        reminderId,
                                        updated.snoozeUntilEpochMillis ?: updated.dueTimeEpochMillis,
                                        now
                                    )
                                }
                            }
                        }
                    }

                    ProactiveManager.ACTION_COMPLETE_REMINDER,
                    ProactiveManager.ACTION_DISMISS_REMINDER -> {
                        val reminderId = intent.getLongExtra(ProactiveManager.EXTRA_REMINDER_ID, -1L)
                        if (reminderId > 0) {
                            ProactiveManager.dismissReminderNotification(context, reminderId)
                            val reminder = repository.getReminderById(reminderId)
                            if (reminder != null && reminder.ownerId == activeOwner && !reminder.isDeleted) {
                                repository.markReminderCompleted(reminderId)
                                val terminal = if (action == ProactiveManager.ACTION_COMPLETE_REMINDER) {
                                    com.example.data.local.AnnouncementDeliveryState.COMPLETED
                                } else {
                                    com.example.data.local.AnnouncementDeliveryState.DISMISSED
                                }
                                stateStore.markReminderTerminal(activeOwner, reminderId, terminal, now)
                            }
                            ProactiveManager.cancelReminderAlarm(context, reminderId)
                        }
                    }

                    ProactiveManager.ACTION_TRIGGER_TIMER -> {
                        val timerId = intent.getLongExtra(ProactiveManager.EXTRA_TIMER_ID, -1L)
                        val label = intent.getStringExtra(ProactiveManager.EXTRA_TIMER_LABEL) ?: "Yuzin Timer"
                        if (timerId > 0) {
                            val timer = repository.getTimerById(timerId)
                            if (timer != null && timer.ownerId == activeOwner && timer.status == "RUNNING") {
                                if (!profile.globalNotificationsPaused && ProactiveManager.hasNotificationPermission(context)) {
                                    ProactiveManager.postTimerNotification(context, timerId, timer.label.ifBlank { label })
                                }
                                repository.updateTimerStatus(timerId, "COMPLETED")
                                ProactiveManager.emitDueTimerEvent(timerId)
                            } else if (timer == null || timer.ownerId != activeOwner) {
                                ProactiveManager.cancelTimerAlarm(context, timerId)
                            }
                        }
                    }

                    ProactiveManager.ACTION_DISMISS_TIMER -> {
                        val timerId = intent.getLongExtra(ProactiveManager.EXTRA_TIMER_ID, -1L)
                        if (timerId > 0) {
                            ProactiveManager.dismissTimerNotification(context, timerId)
                            val timer = repository.getTimerById(timerId)
                            if (timer != null && timer.ownerId == activeOwner && timer.status == "RUNNING") {
                                repository.updateTimerStatus(timerId, "COMPLETED")
                            }
                            stateStore.dismissCompletedTimer(activeOwner, timerId, now)
                            ProactiveManager.cancelTimerAlarm(context, timerId)
                        }
                    }

                    ProactiveManager.ACTION_TRIGGER_DAILY_BRIEFING,
                    ProactiveManager.ACTION_TRIGGER_SUMMARY -> {
                        val todayKey = ProactiveManager.dateKeyFor(now)
                        val alreadySentToday = profile.lastDailyBriefingDeliveredDateKey == todayKey
                        if (!alreadySentToday &&
                            ProactiveManager.canDeliverProactiveNotification(
                                context = context,
                                profile = profile,
                                isUrgent = false,
                                category = "BRIEFING",
                                nowMillis = now
                            )
                        ) {
                            val summary = ProactiveManager.buildDailySummary(context, repository, profile)
                            ProactiveManager.postDailyBriefingNotification(context, summary)
                            repository.saveUserProfile(
                                profile.copy(lastDailyBriefingDeliveredDateKey = todayKey)
                            )
                        }
                        ProactiveManager.scheduleDailyBriefingAlarm(
                            context,
                            repository.getUserProfileSync(),
                            now + 60_000L
                        )
                    }

                    ProactiveManager.ACTION_DISMISS_BRIEFING -> {
                        ProactiveManager.dismissProactiveNotifications(
                            context,
                            ProactiveManager.BRIEFING_NOTIFICATION_ID
                        )
                    }

                    ProactiveManager.ACTION_TRIGGER_CHECKIN -> {
                        if (ProactiveCheckInEngine.canDeliverCheckInNow(profile, now) &&
                            ProactiveManager.canDeliverProactiveNotification(
                                context = context,
                                profile = profile,
                                isUrgent = false,
                                category = "CHECKIN",
                                nowMillis = now
                            )
                        ) {
                            val ownerId = activeOwner
                            val openFollowUps = repository.getOpenFollowUpsSync(ownerId)
                            val tasks = repository.getAllTasksSync()
                            val memories = repository.getAllMemoriesSync()
                            val selected = ProactiveCheckInEngine.selectNextCheckIn(
                                profile = profile,
                                followUps = openFollowUps,
                                tasks = tasks,
                                memories = memories,
                                nowMillis = now,
                                ownerId = ownerId
                            )
                            if (selected != null) {
                                ProactiveManager.postCheckInNotification(context, selected)
                                selected.followUp?.let { item ->
                                    repository.markFollowUpFollowedUp(item.id, now)
                                }
                                repository.saveUserProfile(
                                    profile.copy(lastCheckInDeliveredEpochMillis = now)
                                )
                            }
                        }
                        val refreshed = repository.getUserProfileSync()
                        val openFollowUps = repository.getOpenFollowUpsSync(activeOwner)
                        ProactiveManager.scheduleNextCheckInAlarm(context, refreshed, openFollowUps, now)
                    }

                    ProactiveManager.ACTION_COMPLETE_FOLLOWUP -> {
                        val followUpId = intent.getLongExtra(ProactiveManager.EXTRA_FOLLOWUP_ID, -1L)
                        if (followUpId > 0L) {
                            val existing = repository.getFollowUpById(followUpId)
                            if (existing != null && existing.ownerId == activeOwner && !existing.isDeleted) {
                                repository.completeFollowUp(followUpId)
                            }
                        }
                        ProactiveManager.dismissProactiveNotifications(
                            context,
                            ProactiveManager.CHECKIN_NOTIFICATION_ID
                        )
                    }

                    ProactiveManager.ACTION_POSTPONE_FOLLOWUP -> {
                        val followUpId = intent.getLongExtra(ProactiveManager.EXTRA_FOLLOWUP_ID, -1L)
                        if (followUpId > 0L) {
                            val existing = repository.getFollowUpById(followUpId)
                            if (existing != null && existing.ownerId == activeOwner && !existing.isDeleted) {
                                val postponeTarget = ProactiveManager.adjustOutOfQuietHours(
                                    candidateMillis = now + 2L * 3600_000L,
                                    profile = profile
                                )
                                repository.postponeFollowUp(followUpId, postponeTarget)
                                val openFollowUps = repository.getOpenFollowUpsSync(activeOwner)
                                ProactiveManager.scheduleNextCheckInAlarm(context, profile, openFollowUps, now)
                            }
                        }
                        ProactiveManager.dismissProactiveNotifications(
                            context,
                            ProactiveManager.CHECKIN_NOTIFICATION_ID
                        )
                    }

                    ProactiveManager.ACTION_DISMISS_FOLLOWUP -> {
                        val followUpId = intent.getLongExtra(ProactiveManager.EXTRA_FOLLOWUP_ID, -1L)
                        if (followUpId > 0L) {
                            val existing = repository.getFollowUpById(followUpId)
                            if (existing != null && existing.ownerId == activeOwner && !existing.isDeleted) {
                                repository.dismissFollowUp(followUpId)
                            }
                        }
                        ProactiveManager.dismissProactiveNotifications(
                            context,
                            ProactiveManager.CHECKIN_NOTIFICATION_ID
                        )
                    }

                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_MY_PACKAGE_REPLACED -> {
                        handleSystemBroadcast(context, repository, action)
                    }
                }
            } catch (_: Exception) {
                // Prevent unhandled receiver crash
            } finally {
                pendingResult?.finish()
            }
        }
    }
}
