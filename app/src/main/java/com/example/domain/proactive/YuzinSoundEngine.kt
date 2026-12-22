package com.example.domain.proactive

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ReminderTone(
    val id: String,
    val displayName: String,
    val description: String,
    val rawResName: String?
) {
    CHIME(
        id = "chime",
        displayName = "Yuzin Chime",
        description = "Warm ascending 3-note chime",
        rawResName = "yuzin_reminder_chime"
    ),
    SOFT(
        id = "soft",
        displayName = "Soft Pulse",
        description = "Subtle warm double pulse",
        rawResName = "yuzin_reminder_soft"
    ),
    SYSTEM(
        id = "system",
        displayName = "System Default",
        description = "Device notification sound",
        rawResName = null
    ),
    SILENT(
        id = "silent",
        displayName = "Silent",
        description = "Visual alert without sound",
        rawResName = null
    );

    companion object {
        fun fromId(id: String?): ReminderTone =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: CHIME
    }
}

enum class AlarmTone(
    val id: String,
    val displayName: String,
    val description: String,
    val rawResName: String?
) {
    YUZIN_TUNE(
        id = "yuzin_tune",
        displayName = "Yuzin Alarm Tune",
        description = "Clear melodic rising alarm loop",
        rawResName = "yuzin_alarm_tune"
    ),
    CLASSIC_BELL(
        id = "classic_bell",
        displayName = "Classic Bell",
        description = "Crisp twin-tone bell cadence",
        rawResName = "yuzin_alarm_classic"
    ),
    SYSTEM(
        id = "system",
        displayName = "System Default",
        description = "Device alarm sound",
        rawResName = null
    ),
    SILENT(
        id = "silent",
        displayName = "Silent",
        description = "Vibration and visual alert only",
        rawResName = null
    );

    companion object {
        fun fromId(id: String?): AlarmTone =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: YUZIN_TUNE
    }
}

enum class RingKind {
    REMINDER,
    ALARM_TIMER,
    PREVIEW
}

data class ClockSoundSettings(
    val reminderTone: ReminderTone = ReminderTone.CHIME,
    val alarmTone: AlarmTone = AlarmTone.YUZIN_TUNE,
    val reminderSoundEnabled: Boolean = true,
    val alarmSoundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true
)

data class ActiveRingState(
    val kind: RingKind,
    val label: String,
    val toneId: String,
    val targetId: Long,
    val startedAtMillis: Long,
    val isPreview: Boolean
)

/**
 * Single centralized audio & vibration engine for Yuzin reminders, timers, alarms, and tone previews.
 * - Uses bundled original WAV resources in res/raw/ (no copyrighted assets, zero network calls).
 * - Respects Android Do Not Disturb, ringer mode, and user sound/vibration preferences.
 * - Prevents duplicate overlapping playback and exposes live ringing state for Stop/Dismiss UI.
 * - Auto-stops looping alarms after a safety timeout so missed alerts cannot drain battery.
 */
object YuzinSoundEngine {
    private const val TAG = "YuzinSoundEngine"
    private const val PREFS_NAME = "yuzin_clock_sound_prefs_v1"
    private const val KEY_REMINDER_TONE = "reminder_tone_id"
    private const val KEY_ALARM_TONE = "alarm_tone_id"
    private const val KEY_REMINDER_SOUND = "reminder_sound_enabled"
    private const val KEY_ALARM_SOUND = "alarm_sound_enabled"
    private const val KEY_VIBRATION = "vibration_enabled"
    private const val ALARM_AUTO_STOP_MS = 90_000L
    private const val PREVIEW_AUTO_STOP_MS = 4_000L

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var autoStopRunnable: Runnable? = null
    private var lastLoadedContextPkg: String? = null

    private val _settings = MutableStateFlow(ClockSoundSettings())
    val settings: StateFlow<ClockSoundSettings> = _settings.asStateFlow()

    private val _activeRinging = MutableStateFlow<ActiveRingState?>(null)
    val activeRinging: StateFlow<ActiveRingState?> = _activeRinging.asStateFlow()

    fun ensureLoaded(context: Context): ClockSoundSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val loaded = ClockSoundSettings(
            reminderTone = ReminderTone.fromId(prefs.getString(KEY_REMINDER_TONE, ReminderTone.CHIME.id)),
            alarmTone = AlarmTone.fromId(prefs.getString(KEY_ALARM_TONE, AlarmTone.YUZIN_TUNE.id)),
            reminderSoundEnabled = prefs.getBoolean(KEY_REMINDER_SOUND, true),
            alarmSoundEnabled = prefs.getBoolean(KEY_ALARM_SOUND, true),
            vibrationEnabled = prefs.getBoolean(KEY_VIBRATION, true)
        )
        _settings.value = loaded
        lastLoadedContextPkg = context.packageName
        return loaded
    }

    private fun persist(context: Context, updated: ClockSoundSettings) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_REMINDER_TONE, updated.reminderTone.id)
            .putString(KEY_ALARM_TONE, updated.alarmTone.id)
            .putBoolean(KEY_REMINDER_SOUND, updated.reminderSoundEnabled)
            .putBoolean(KEY_ALARM_SOUND, updated.alarmSoundEnabled)
            .putBoolean(KEY_VIBRATION, updated.vibrationEnabled)
            .apply()
        _settings.value = updated
    }

    fun setReminderTone(context: Context, tone: ReminderTone) {
        val current = ensureLoaded(context)
        persist(context, current.copy(reminderTone = tone))
    }

    fun setAlarmTone(context: Context, tone: AlarmTone) {
        val current = ensureLoaded(context)
        persist(context, current.copy(alarmTone = tone))
    }

    fun setReminderSoundEnabled(context: Context, enabled: Boolean) {
        val current = ensureLoaded(context)
        persist(context, current.copy(reminderSoundEnabled = enabled))
        if (!enabled && _activeRinging.value?.kind == RingKind.REMINDER) {
            stopActiveAlert(context)
        }
    }

    fun setAlarmSoundEnabled(context: Context, enabled: Boolean) {
        val current = ensureLoaded(context)
        persist(context, current.copy(alarmSoundEnabled = enabled))
        if (!enabled && _activeRinging.value?.kind == RingKind.ALARM_TIMER) {
            stopActiveAlert(context)
        }
    }

    fun setVibrationEnabled(context: Context, enabled: Boolean) {
        val current = ensureLoaded(context)
        persist(context, current.copy(vibrationEnabled = enabled))
        if (!enabled) {
            cancelVibration(context)
        }
    }

    fun rawResourceUri(context: Context, rawResName: String): Uri? {
        val resId = context.resources.getIdentifier(rawResName, "raw", context.packageName)
        if (resId == 0) return null
        return Uri.parse("android.resource://${context.packageName}/$resId")
    }

    fun resolveReminderToneUri(
        context: Context,
        tone: ReminderTone = ensureLoaded(context).reminderTone
    ): Uri? {
        return when (tone) {
            ReminderTone.CHIME, ReminderTone.SOFT -> {
                tone.rawResName?.let { rawResourceUri(context, it) }
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            }
            ReminderTone.SYSTEM -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ReminderTone.SILENT -> null
        }
    }

    fun resolveAlarmToneUri(
        context: Context,
        tone: AlarmTone = ensureLoaded(context).alarmTone
    ): Uri? {
        return when (tone) {
            AlarmTone.YUZIN_TUNE, AlarmTone.CLASSIC_BELL -> {
                tone.rawResName?.let { rawResourceUri(context, it) }
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            }
            AlarmTone.SYSTEM -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            AlarmTone.SILENT -> null
        }
    }

    fun isTotalSilenceDnd(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE
    }

    fun isNotificationDndActive(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    fun previewReminderTone(context: Context, tone: ReminderTone): Boolean {
        stopActiveAlert(context)
        if (tone == ReminderTone.SILENT) return false
        val uri = resolveReminderToneUri(context, tone) ?: return false
        return startPlayback(
            context = context,
            uri = uri,
            kind = RingKind.PREVIEW,
            label = tone.displayName,
            toneId = tone.id,
            targetId = -1L,
            looping = false,
            isAlarmUsage = false,
            isPreview = true,
            autoStopMs = PREVIEW_AUTO_STOP_MS,
            vibrate = false
        )
    }

    fun previewAlarmTone(context: Context, tone: AlarmTone): Boolean {
        stopActiveAlert(context)
        if (tone == AlarmTone.SILENT) return false
        val uri = resolveAlarmToneUri(context, tone) ?: return false
        return startPlayback(
            context = context,
            uri = uri,
            kind = RingKind.PREVIEW,
            label = tone.displayName,
            toneId = tone.id,
            targetId = -2L,
            looping = false,
            isAlarmUsage = true,
            isPreview = true,
            autoStopMs = PREVIEW_AUTO_STOP_MS,
            vibrate = false
        )
    }

    fun playReminderAlert(context: Context, reminderId: Long, title: String): Boolean {
        val cfg = ensureLoaded(context)
        if (isNotificationDndActive(context)) return false
        val existing = _activeRinging.value
        if (existing != null && !existing.isPreview && existing.kind == RingKind.REMINDER && existing.targetId == reminderId) {
            return false // Prevent duplicate overlapping playback for the same reminder
        }
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val ringerAllowsSound = audioManager == null || audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL
        if (cfg.vibrationEnabled && audioManager?.ringerMode != AudioManager.RINGER_MODE_SILENT) {
            triggerVibration(context, repeat = false)
        }
        if (!cfg.reminderSoundEnabled || cfg.reminderTone == ReminderTone.SILENT || !ringerAllowsSound) {
            return false
        }
        val uri = resolveReminderToneUri(context, cfg.reminderTone) ?: return false
        return startPlayback(
            context = context,
            uri = uri,
            kind = RingKind.REMINDER,
            label = title.ifBlank { "Reminder" },
            toneId = cfg.reminderTone.id,
            targetId = reminderId,
            looping = false,
            isAlarmUsage = false,
            isPreview = false,
            autoStopMs = 10_000L,
            vibrate = false
        )
    }

    fun playAlarmLoop(context: Context, targetId: Long, label: String): Boolean {
        val cfg = ensureLoaded(context)
        if (isTotalSilenceDnd(context)) return false
        val existing = _activeRinging.value
        if (existing != null && !existing.isPreview && existing.kind == RingKind.ALARM_TIMER && existing.targetId == targetId) {
            return false // Prevent duplicate ringing for the same timer/alarm
        }
        stopActiveAlert(context)
        val shouldPlaySound = cfg.alarmSoundEnabled && cfg.alarmTone != AlarmTone.SILENT
        val uri = if (shouldPlaySound) resolveAlarmToneUri(context, cfg.alarmTone) else null

        if (cfg.vibrationEnabled) {
            triggerVibration(context, repeat = true)
        }
        if (uri == null) {
            // Track silent/vibrate-only active alarm so Stop Alarm button can silence vibration
            if (cfg.vibrationEnabled) {
                val now = System.currentTimeMillis()
                _activeRinging.value = ActiveRingState(
                    kind = RingKind.ALARM_TIMER,
                    label = label.ifBlank { "Alarm" },
                    toneId = cfg.alarmTone.id,
                    targetId = targetId,
                    startedAtMillis = now,
                    isPreview = false
                )
                scheduleAutoStop(context.applicationContext, ALARM_AUTO_STOP_MS)
                return true
            }
            return false
        }

        return startPlayback(
            context = context,
            uri = uri,
            kind = RingKind.ALARM_TIMER,
            label = label.ifBlank { "Yuzin Timer" },
            toneId = cfg.alarmTone.id,
            targetId = targetId,
            looping = true,
            isAlarmUsage = true,
            isPreview = false,
            autoStopMs = ALARM_AUTO_STOP_MS,
            vibrate = false
        )
    }

    fun stopActiveAlert(context: Context? = null): Boolean {
        val hadActive = synchronized(lock) {
            val active = _activeRinging.value != null || mediaPlayer != null
            autoStopRunnable?.let { mainHandler.removeCallbacks(it) }
            autoStopRunnable = null
            try {
                mediaPlayer?.let { player ->
                    if (player.isPlaying) {
                        player.stop()
                    }
                    player.reset()
                    player.release()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Safe release warning while stopping alert: ${e.message}")
            } finally {
                mediaPlayer = null
            }
            _activeRinging.value = null
            active
        }
        if (context != null) {
            cancelVibration(context)
        }
        return hadActive
    }

    private fun startPlayback(
        context: Context,
        uri: Uri,
        kind: RingKind,
        label: String,
        toneId: String,
        targetId: Long,
        looping: Boolean,
        isAlarmUsage: Boolean,
        isPreview: Boolean,
        autoStopMs: Long,
        vibrate: Boolean
    ): Boolean {
        val appCtx = context.applicationContext ?: context
        return synchronized(lock) {
            stopActiveAlertInternal()
            try {
                val attrs = AudioAttributes.Builder()
                    .setUsage(
                        if (isAlarmUsage) AudioAttributes.USAGE_ALARM
                        else AudioAttributes.USAGE_NOTIFICATION_EVENT
                    )
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()

                val player = MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(appCtx, uri)
                    isLooping = looping
                    setOnCompletionListener {
                        if (!looping) {
                            stopActiveAlert(appCtx)
                        }
                    }
                    setOnErrorListener { _, what, extra ->
                        Log.w(TAG, "MediaPlayer error what=$what extra=$extra for tone=$toneId")
                        stopActiveAlert(appCtx)
                        true
                    }
                    prepare()
                    start()
                }
                mediaPlayer = player
                _activeRinging.value = ActiveRingState(
                    kind = kind,
                    label = label,
                    toneId = toneId,
                    targetId = targetId,
                    startedAtMillis = System.currentTimeMillis(),
                    isPreview = isPreview
                )
                if (vibrate) {
                    triggerVibration(appCtx, repeat = looping)
                }
                scheduleAutoStop(appCtx, autoStopMs)
                true
            } catch (e: Exception) {
                Log.w(TAG, "Unable to play tone '$toneId': ${e.message}")
                stopActiveAlertInternal()
                false
            }
        }
    }

    private fun stopActiveAlertInternal() {
        autoStopRunnable?.let { mainHandler.removeCallbacks(it) }
        autoStopRunnable = null
        try {
            mediaPlayer?.let { player ->
                if (player.isPlaying) {
                    player.stop()
                }
                player.reset()
                player.release()
            }
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
        }
        _activeRinging.value = null
    }

    private fun scheduleAutoStop(appCtx: Context, delayMs: Long) {
        autoStopRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { stopActiveAlert(appCtx) }
        autoStopRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun triggerVibration(context: Context, repeat: Boolean) {
        try {
            val vibrator = resolveVibrator(context) ?: return
            if (!vibrator.hasVibrator()) return
            val pattern = if (repeat) longArrayOf(0, 450, 350, 450, 650) else longArrayOf(0, 180, 100, 180)
            val repeatIndex = if (repeat) 0 else -1
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, repeatIndex))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, repeatIndex)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Vibration warning: ${e.message}")
        }
    }

    private fun cancelVibration(context: Context) {
        try {
            resolveVibrator(context)?.cancel()
        } catch (_: Exception) {
        }
    }

    /**
     * Pure helper for testing & diagnostics: reports the expected notification channel ID
     * without requiring Android OS audio playback.
     */
    fun reminderChannelIdFor(settings: ClockSoundSettings): String {
        if (!settings.reminderSoundEnabled || settings.reminderTone == ReminderTone.SILENT) {
            return ProactiveManager.CHANNEL_REMINDERS_SILENT
        }
        return when (settings.reminderTone) {
            ReminderTone.CHIME -> ProactiveManager.CHANNEL_REMINDERS_CHIME
            ReminderTone.SOFT -> ProactiveManager.CHANNEL_REMINDERS_SOFT
            ReminderTone.SYSTEM -> ProactiveManager.CHANNEL_REMINDERS
            ReminderTone.SILENT -> ProactiveManager.CHANNEL_REMINDERS_SILENT
        }
    }

    fun timerChannelIdFor(settings: ClockSoundSettings): String {
        if (!settings.alarmSoundEnabled || settings.alarmTone == AlarmTone.SILENT) {
            return ProactiveManager.CHANNEL_TIMERS_SILENT
        }
        return when (settings.alarmTone) {
            AlarmTone.YUZIN_TUNE -> ProactiveManager.CHANNEL_TIMERS_TUNE
            AlarmTone.CLASSIC_BELL -> ProactiveManager.CHANNEL_TIMERS_CLASSIC
            AlarmTone.SYSTEM -> ProactiveManager.CHANNEL_TIMERS
            AlarmTone.SILENT -> ProactiveManager.CHANNEL_TIMERS_SILENT
        }
    }
}
