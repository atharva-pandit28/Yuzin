package com.example.domain.wake

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class WakeServiceStatus {
    DISABLED,
    STARTING,
    LISTENING,
    ACTIVATED,
    PERMISSION_MISSING,
    BATTERY_OPTIMIZATION_RESTRICTED,
    REQUIRES_FOREGROUND_RESUME,
    ERROR
}

data class WakeEvent(
    val detectedPhrase: String,
    val trailingCommand: String,
    val timestamp: Long = System.currentTimeMillis()
)

object WakePhraseManager {

    private const val PREFS_NAME = "yuzin_wake_prefs"
    private const val KEY_USER_EXPLICITLY_STOPPED = "user_explicitly_stopped"

    private val _status = MutableStateFlow(WakeServiceStatus.DISABLED)
    val status: StateFlow<WakeServiceStatus> = _status.asStateFlow()

    private val _wakeEvents = MutableSharedFlow<WakeEvent>(extraBufferCapacity = 5)
    val wakeEvents: SharedFlow<WakeEvent> = _wakeEvents.asSharedFlow()

    private val _stopListeningSignals = MutableSharedFlow<Unit>(extraBufferCapacity = 5)
    val stopListeningSignals: SharedFlow<Unit> = _stopListeningSignals.asSharedFlow()

    private var lastActivationTimestamp = 0L
    private const val ACTIVATION_COOLDOWN_MS = 3500L

    fun updateStatus(newStatus: WakeServiceStatus) {
        _status.value = newStatus
    }

    fun hasRecordAudioPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isUserExplicitlyStopped(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_USER_EXPLICITLY_STOPPED, false)
    }

    fun setUserExplicitlyStopped(context: Context, stopped: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_USER_EXPLICITLY_STOPPED, stopped)
            .apply()
    }

    fun isActivelyListening(): Boolean {
        return WakePhraseService.isServiceRunning.get() ||
            _status.value == WakeServiceStatus.LISTENING ||
            _status.value == WakeServiceStatus.STARTING ||
            _status.value == WakeServiceStatus.ACTIVATED
    }

    fun emitStopListeningSignal() {
        _stopListeningSignals.tryEmit(Unit)
    }

    /**
     * Called when the detection pipeline recognises the wake trigger.
     * Enforces cooldown to prevent duplicate triggers.
     */
    fun onWakeDetected(
        context: Context,
        rawTranscript: String,
        nickname: String,
        customPhrase: String
    ): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastActivationTimestamp < ACTIVATION_COOLDOWN_MS) {
            return false
        }
        lastActivationTimestamp = now
        _status.value = WakeServiceStatus.ACTIVATED

        val trailingCommand = WakePhraseDetector.extractTrailingCommand(rawTranscript, nickname, customPhrase)
        _wakeEvents.tryEmit(
            WakeEvent(
                detectedPhrase = rawTranscript,
                trailingCommand = trailingCommand
            )
        )
        return true
    }

    /**
     * Checks if battery optimization is currently ignoring this app.
     */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true
        } else {
            true
        }
    }

    /**
     * Starts the foreground WakePhraseService if permissions allow and no duplicate instance is active.
     * Never bypasses explicit user stop unless [userInitiated] is true.
     *
     * @return true if the service was started or is already running.
     */
    @JvmOverloads
    fun startWakeService(context: Context, userInitiated: Boolean = false): Boolean {
        if (!hasRecordAudioPermission(context)) {
            _status.value = WakeServiceStatus.PERMISSION_MISSING
            requestTileRefresh(context)
            return false
        }

        if (!userInitiated && isUserExplicitlyStopped(context)) {
            _status.value = WakeServiceStatus.DISABLED
            requestTileRefresh(context)
            return false
        }

        if (userInitiated) {
            setUserExplicitlyStopped(context, false)
        }

        // Duplicate service prevention: if service is already running, do not launch another instance
        if (WakePhraseService.isServiceRunning.get()) {
            if (_status.value == WakeServiceStatus.DISABLED) {
                _status.value = WakeServiceStatus.LISTENING
            }
            requestTileRefresh(context)
            return true
        }

        return try {
            val intent = Intent(context, WakePhraseService::class.java).apply {
                action = WakePhraseService.ACTION_START_LISTENING
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
            _status.value = WakeServiceStatus.STARTING
            requestTileRefresh(context)
            true
        } catch (_: Exception) {
            // Android 12+/14+ throws ForegroundServiceStartNotAllowedException if called from background
            _status.value = WakeServiceStatus.REQUIRES_FOREGROUND_RESUME
            requestTileRefresh(context)
            false
        }
    }

    /**
     * Stops the foreground WakePhraseService immediately and records explicit user stop if requested.
     */
    @JvmOverloads
    fun stopWakeService(context: Context, explicitUserStop: Boolean = true) {
        if (explicitUserStop) {
            setUserExplicitlyStopped(context, true)
        }
        WakePhraseService.isServiceRunning.set(false)
        try {
            val intent = Intent(context, WakePhraseService::class.java)
            context.stopService(intent)
        } catch (_: Exception) {}
        _status.value = WakeServiceStatus.DISABLED
        if (explicitUserStop) {
            emitStopListeningSignal()
        }
        requestTileRefresh(context)
    }

    fun requestTileRefresh(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                TileService.requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, YuzinQuickTileService::class.java)
                )
            } catch (_: Exception) {
                // Safe no-op in unit tests or unsupported launchers
            }
        }
    }

    internal fun resetForTest(context: Context) {
        lastActivationTimestamp = 0L
        WakePhraseService.isServiceRunning.set(false)
        setUserExplicitlyStopped(context, false)
        _status.value = WakeServiceStatus.DISABLED
    }
}
