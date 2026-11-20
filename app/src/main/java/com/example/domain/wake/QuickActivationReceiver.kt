package com.example.domain.wake

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.AppDatabase
import com.example.data.repository.YuzinRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles explicit user quick-activation notification actions cleanly off-main,
 * ensuring stopping listening disables background wake/mic immediately and never silently restarts.
 */
class QuickActivationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pendingResult: PendingResult? = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val database = AppDatabase.getInstance(context)
                val repository = YuzinRepository(database)
                val current = repository.getUserProfileSync()

                when (action) {
                    QuickActivationHelper.ACTION_STOP_ALL_LISTENING -> {
                        val wasMicActive = WakePhraseManager.isActivelyListening() ||
                            current.backgroundListeningEnabled ||
                            current.wakeWordEnabled

                        WakePhraseManager.stopWakeService(context, explicitUserStop = true)

                        val updated = if (wasMicActive) {
                            current.copy(
                                wakeWordEnabled = false,
                                backgroundListeningEnabled = false
                            )
                        } else {
                            // If mic was already off on the shortcut notification, tapping Stop/Disable turns off the shortcut too
                            current.copy(
                                wakeWordEnabled = false,
                                backgroundListeningEnabled = false,
                                notificationShortcutEnabled = false
                            )
                        }
                        repository.saveUserProfile(updated)
                        QuickActivationHelper.syncShortcutNotification(context, updated)
                        WakePhraseManager.requestTileRefresh(context)
                    }

                    QuickActivationHelper.ACTION_HIDE_SHORTCUT_NOTIFICATION -> {
                        val updated = current.copy(notificationShortcutEnabled = false)
                        repository.saveUserProfile(updated)
                        QuickActivationHelper.cancelShortcutNotification(context)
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
