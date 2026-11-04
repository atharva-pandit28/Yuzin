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

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val database = AppDatabase.getInstance(context)
                val repository = YuzinRepository(database)
                val profile = repository.getUserProfileSync()

                when (action) {
                    ProactiveManager.ACTION_TRIGGER_REMINDER -> {
                        val reminderId = intent.getLongExtra(ProactiveManager.EXTRA_REMINDER_ID, -1L)
                        val title = intent.getStringExtra(ProactiveManager.EXTRA_REMINDER_TITLE) ?: "Reminder"
                        if (reminderId > 0) {
                            val reminder = repository.getReminderById(reminderId)
                            if (reminder != null && !reminder.isCompleted) {
                                if (ProactiveManager.canDeliverProactiveNotification(context, profile, isUrgent = true)) {
                                    ProactiveManager.postReminderNotification(context, reminderId, title)
                                }
                                repository.markReminderDelivered(reminderId)
                            }
                        }
                    }

                    ProactiveManager.ACTION_SNOOZE_REMINDER -> {
                        val reminderId = intent.getLongExtra(ProactiveManager.EXTRA_REMINDER_ID, -1L)
                        if (reminderId > 0) {
                            repository.snoozeReminder(reminderId, snoozeMinutes = 15)
                            val updated = repository.getReminderById(reminderId)
                            if (updated != null) {
                                ProactiveManager.scheduleReminderAlarm(context, updated)
                            }
                        }
                    }

                    ProactiveManager.ACTION_COMPLETE_REMINDER -> {
                        val reminderId = intent.getLongExtra(ProactiveManager.EXTRA_REMINDER_ID, -1L)
                        if (reminderId > 0) {
                            repository.markReminderCompleted(reminderId)
                            ProactiveManager.cancelReminderAlarm(context, reminderId)
                        }
                    }

                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_TIME_CHANGED -> {
                        ProactiveManager.rescheduleAllActiveReminders(context, repository)
                    }
                }
            } catch (_: Exception) {
                // Prevent unhandled receiver crash
            } finally {
                pendingResult.finish()
            }
        }
    }
}
