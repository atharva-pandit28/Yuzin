package com.example.domain.proactive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.AppDatabase
import com.example.data.repository.YuzinRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Dedicated exported BroadcastReceiver strictly scoped to OS boot, time/timezone changes,
 * and app replacement broadcasts. Internal notification and alarm intents are routed through
 * non-exported [ReminderReceiver] to prevent third-party intent spoofing.
 */
class BootAndTimeReceiver : BroadcastReceiver() {

    companion object {
        val ALLOWED_SYSTEM_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in ALLOWED_SYSTEM_ACTIONS) return

        val pendingResult: PendingResult? = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val database = AppDatabase.getInstance(context)
                val repository = YuzinRepository(database)
                // Ensure repository syncs activeOwnerId from stored profile before rescheduling
                repository.getUserProfileSync()
                ReminderReceiver.handleSystemBroadcast(context, repository, action)
            } catch (_: Exception) {
                // Prevent unhandled receiver crash
            } finally {
                pendingResult?.finish()
            }
        }
    }
}
