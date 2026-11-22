package com.example.domain.wake

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.proactive.ProactiveManager

/**
 * Coordinates Home Screen Shortcuts ("Talk to Yuzin"), optional Persistent Notification
 * actions, Quick Settings tile placement, and Android 14+ compliant device-reboot handling.
 */
object QuickActivationHelper {

    const val ACTION_TALK_TO_YUZIN = "com.example.yuzin.ACTION_TALK_TO_YUZIN"
    const val ACTION_OPEN_CHAT = "com.example.yuzin.ACTION_OPEN_CHAT"
    const val ACTION_STOP_ALL_LISTENING = "com.example.yuzin.ACTION_STOP_ALL_LISTENING"
    const val ACTION_HIDE_SHORTCUT_NOTIFICATION = "com.example.yuzin.ACTION_HIDE_SHORTCUT_NOTIFICATION"

    const val SHORTCUT_ID_TALK = "talk_to_yuzin"
    const val SHORTCUT_CHANNEL_ID = "yuzin_quick_shortcut_channel"
    const val SHORTCUT_NOTIFICATION_ID = 4041
    const val APP_LAUNCH_CHANNEL_ID = "yuzin_app_launch_channel"
    const val APP_LAUNCH_NOTIFICATION_ID = 4042
    const val WAKE_HANDOFF_NOTIFICATION_ID = 4043

    @Volatile
    private var appInForeground: Boolean = false

    fun isAppInForeground(): Boolean = appInForeground

    fun setAppForegrounded(foreground: Boolean) {
        appInForeground = foreground
    }

    fun createTalkToYuzinIntent(context: Context): Intent {
        return Intent(context, MainActivity::class.java).apply {
            action = ACTION_TALK_TO_YUZIN
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
    }

    fun createOpenChatIntent(context: Context): Intent {
        return Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_CHAT
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
    }

    fun createStopListeningBroadcastIntent(context: Context): Intent {
        return Intent(context, QuickActivationReceiver::class.java).apply {
            action = ACTION_STOP_ALL_LISTENING
        }
    }

    fun buildTalkShortcutInfo(context: Context): ShortcutInfoCompat {
        return ShortcutInfoCompat.Builder(context, SHORTCUT_ID_TALK)
            .setShortLabel(context.getString(R.string.shortcut_talk_to_yuzin_short))
            .setLongLabel(context.getString(R.string.shortcut_talk_to_yuzin_long))
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_voice))
            .setIntent(createTalkToYuzinIntent(context))
            .build()
    }

    fun publishDynamicTalkShortcut(context: Context) {
        try {
            ShortcutManagerCompat.pushDynamicShortcut(context, buildTalkShortcutInfo(context))
        } catch (_: Exception) {
            // Safe no-op in headless/test environments without ShortcutService
        }
    }

    fun requestPinTalkShortcut(context: Context): Boolean {
        return try {
            if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
                return false
            }
            val info = buildTalkShortcutInfo(context)
            ShortcutManagerCompat.requestPinShortcut(context, info, null)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Prompts the system dialog (Android 13+) to add the Yuzin Quick Settings tile.
     */
    fun requestAddQuickSettingsTile(
        context: Context,
        onResult: (Int) -> Unit = {}
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return try {
            val sbm = context.getSystemService(StatusBarManager::class.java) ?: return false
            sbm.requestAddTileService(
                ComponentName(context.applicationContext, YuzinQuickTileService::class.java),
                context.getString(R.string.tile_talk_to_yuzin),
                Icon.createWithResource(context, R.drawable.ic_shortcut_voice),
                context.mainExecutor
            ) { resultCode ->
                onResult(resultCode)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun ensureShortcutChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = nm.getNotificationChannel(SHORTCUT_CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    SHORTCUT_CHANNEL_ID,
                    "Yuzin Quick Activation",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Optional quick actions for Talk to Yuzin, Open Chat, and Stop Listening"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun ensureAppLaunchChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(APP_LAUNCH_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    APP_LAUNCH_CHANNEL_ID,
                    "Yuzin App & Voice Handoff",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "One-tap handoff notifications when Yuzin is activated in the background"
                    setShowBadge(true)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    /**
     * Posts a BAL-compliant user-tappable notification launching [launchIntent] directly.
     */
    fun postAppLaunchHandoffNotification(
        context: Context,
        appName: String,
        launchIntent: Intent
    ): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        ensureAppLaunchChannel(context)
        val launchPi = PendingIntent.getActivity(
            context,
            4201,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openYuzinPi = PendingIntent.getActivity(
            context,
            4202,
            createOpenChatIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, APP_LAUNCH_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shortcut_voice)
            .setContentTitle("Open $appName")
            .setContentText("Tap to launch $appName via Yuzin")
            .setContentIntent(launchPi)
            .addAction(R.drawable.ic_shortcut_voice, "Open $appName", launchPi)
            .addAction(R.drawable.ic_chat_shortcut, "Yuzin Chat", openYuzinPi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        return try {
            nm.notify(APP_LAUNCH_NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Posts a BAL-compliant notification when wake phrase fires while Yuzin is backgrounded,
     * either reporting why an app launch failed or letting the user tap to continue voice chat.
     */
    fun postWakeHandoffNotification(
        context: Context,
        title: String,
        body: String,
        trailingCommand: String = ""
    ): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        ensureAppLaunchChannel(context)
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            action = if (trailingCommand.isBlank()) ACTION_TALK_TO_YUZIN else ACTION_OPEN_CHAT
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(WakePhraseService.EXTRA_START_LISTENING, trailingCommand.isBlank())
            putExtra(WakePhraseService.EXTRA_TRAILING_COMMAND, trailingCommand)
        }
        val pi = PendingIntent.getActivity(
            context,
            4203,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, APP_LAUNCH_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shortcut_voice)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        return try {
            nm.notify(WAKE_HANDOFF_NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun buildQuickShortcutNotification(
        context: Context,
        requiresForegroundResume: Boolean = false
    ): Notification {
        ensureShortcutChannel(context)

        val talkPendingIntent = PendingIntent.getActivity(
            context,
            4101,
            createTalkToYuzinIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openChatPendingIntent = PendingIntent.getActivity(
            context,
            4102,
            createOpenChatIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPendingIntent = PendingIntent.getBroadcast(
            context,
            4103,
            createStopListeningBroadcastIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (requiresForegroundResume) {
            "Yuzin Quick Access (Tap to resume mic)"
        } else {
            "Yuzin Quick Access (Microphone Off)"
        }
        val body = if (requiresForegroundResume) {
            "Device restarted. Android requires opening Yuzin before resuming background microphone listening."
        } else {
            "Microphone is currently off. Tap Talk to Yuzin to start voice chat."
        }

        return NotificationCompat.Builder(context, SHORTCUT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shortcut_voice)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openChatPendingIntent)
            .addAction(R.drawable.ic_shortcut_voice, "Talk to Yuzin", talkPendingIntent)
            .addAction(R.drawable.ic_chat_shortcut, "Open Chat", openChatPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Listening", stopPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    /**
     * Synchronizes the optional persistent shortcut notification with user settings,
     * notification permission, and active foreground-service state.
     *
     * When [WakePhraseService] is actively running its microphone foreground service notification,
     * the duplicate passive shortcut notification is cancelled cleanly.
     */
    fun syncShortcutNotification(
        context: Context,
        profile: UserProfile,
        requiresForegroundResume: Boolean = false
    ): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false

        if (WakePhraseService.isServiceRunning.get()) {
            nm.cancel(SHORTCUT_NOTIFICATION_ID)
            return false
        }

        if (!profile.notificationShortcutEnabled) {
            nm.cancel(SHORTCUT_NOTIFICATION_ID)
            return false
        }

        if (!ProactiveManager.hasNotificationPermission(context)) {
            nm.cancel(SHORTCUT_NOTIFICATION_ID)
            return false
        }

        val notification = buildQuickShortcutNotification(
            context = context,
            requiresForegroundResume = requiresForegroundResume
        )
        nm.notify(SHORTCUT_NOTIFICATION_ID, notification)
        return true
    }

    fun cancelShortcutNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(SHORTCUT_NOTIFICATION_ID)
    }

    /**
     * Handles device reboot cleanly:
     * - Restores the non-microphone Quick Access notification if enabled and permitted.
     * - Respects Android 14+ restriction prohibiting launching a `microphone` foreground service
     *   from a BOOT_COMPLETED receiver (`ForegroundServiceStartNotAllowedException`), and never
     *   re-enables listening if the user explicitly stopped it.
     */
    suspend fun onDeviceBootCompleted(
        context: Context,
        repository: YuzinRepository
    ) {
        val profile = repository.getUserProfileSync()
        val explicitlyStopped = WakePhraseManager.isUserExplicitlyStopped(context)
        val shouldResumeWake = !explicitlyStopped &&
            profile.wakeWordEnabled &&
            profile.backgroundListeningEnabled &&
            WakePhraseManager.hasRecordAudioPermission(context)

        if (shouldResumeWake) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // Android 14+ prohibits starting microphone FGS from BOOT_COMPLETED
                syncShortcutNotification(
                    context = context,
                    profile = profile,
                    requiresForegroundResume = true
                )
                WakePhraseManager.updateStatus(WakeServiceStatus.REQUIRES_FOREGROUND_RESUME)
            } else {
                val started = WakePhraseManager.startWakeService(context, userInitiated = false)
                if (!started) {
                    syncShortcutNotification(context = context, profile = profile)
                }
            }
        } else {
            WakePhraseManager.updateStatus(WakeServiceStatus.DISABLED)
            syncShortcutNotification(context = context, profile = profile)
        }
        WakePhraseManager.requestTileRefresh(context)
    }
}
