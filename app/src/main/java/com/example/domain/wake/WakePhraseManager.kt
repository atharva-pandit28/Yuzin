package com.example.domain.wake

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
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
    ERROR
}

data class WakeEvent(
    val detectedPhrase: String,
    val trailingCommand: String,
    val timestamp: Long = System.currentTimeMillis()
)

object WakePhraseManager {

    private val _status = MutableStateFlow(WakeServiceStatus.DISABLED)
    val status: StateFlow<WakeServiceStatus> = _status.asStateFlow()

    private val _wakeEvents = MutableSharedFlow<WakeEvent>(extraBufferCapacity = 5)
    val wakeEvents: SharedFlow<WakeEvent> = _wakeEvents.asSharedFlow()

    private var lastActivationTimestamp = 0L
    private const val ACTIVATION_COOLDOWN_MS = 3500L

    fun updateStatus(newStatus: WakeServiceStatus) {
        _status.value = newStatus
    }

    /**
     * Called when the detection pipeline recognises the wake trigger.
     * Enforces cooldown to prevent duplicate triggers.
     */
    fun onWakeDetected(context: Context, rawTranscript: String, nickname: String, customPhrase: String): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastActivationTimestamp < ACTIVATION_COOLDOWN_MS) {
            return false // In cooldown period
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
     * Starts the foreground WakePhraseService if enabled and permissions exist.
     */
    fun startWakeService(context: Context) {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        if (!hasMic) {
            _status.value = WakeServiceStatus.PERMISSION_MISSING
            return
        }

        try {
            val intent = Intent(context, WakePhraseService::class.java).apply {
                action = WakePhraseService.ACTION_START_LISTENING
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
            _status.value = WakeServiceStatus.STARTING
        } catch (_: Exception) {
            _status.value = WakeServiceStatus.ERROR
        }
    }

    /**
     * Stops the foreground WakePhraseService.
     */
    fun stopWakeService(context: Context) {
        try {
            val intent = Intent(context, WakePhraseService::class.java).apply {
                action = WakePhraseService.ACTION_STOP_LISTENING
            }
            context.stopService(intent)
        } catch (_: Exception) {}
        _status.value = WakeServiceStatus.DISABLED
    }
}
