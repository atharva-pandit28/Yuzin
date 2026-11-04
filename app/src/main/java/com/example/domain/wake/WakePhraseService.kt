package com.example.domain.wake

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WakePhraseService : Service() {

    companion object {
        const val CHANNEL_ID = "yuzin_wake_channel"
        const val NOTIFICATION_ID = 4040
        const val ACTION_START_LISTENING = "com.example.yuzin.ACTION_START_WAKE_LISTENING"
        const val ACTION_STOP_LISTENING = "com.example.yuzin.ACTION_STOP_WAKE_LISTENING"
        const val ACTION_WAKE_ACTIVATED = "com.example.yuzin.ACTION_WAKE_ACTIVATED"
        const val EXTRA_TRAILING_COMMAND = "extra_trailing_command"
        const val EXTRA_START_LISTENING = "extra_start_listening"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var isRunning = false
    private var cachedNickname = "Yuzin"
    private var cachedWakePhrase = "Hey Yuzin"

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        loadWakeConfiguration()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_LISTENING) {
            stopListeningLoop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            WakePhraseManager.updateStatus(WakeServiceStatus.DISABLED)
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildForegroundNotification())
        startListeningLoop()
        return START_STICKY
    }

    private fun loadWakeConfiguration() {
        scope.launch(Dispatchers.IO) {
            try {
                val db = AppDatabase.getInstance(applicationContext)
                val profile = db.userProfileDao().getUserProfileSync()
                if (profile != null) {
                    cachedNickname = profile.aiNickname.ifBlank { "Yuzin" }
                    cachedWakePhrase = profile.wakeWordPhrase.ifBlank { "Hey Yuzin" }
                }
            } catch (_: Exception) {}
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Yuzin Wake Phrase Detection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Monitors for wake phrase ('Hey Yuzin' or your custom nickname) to activate hands-free"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildForegroundNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseIntent = Intent(this, WakePhraseService::class.java).apply {
            action = ACTION_STOP_LISTENING
        }
        val pausePendingIntent = PendingIntent.getService(
            this,
            1,
            pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Yuzin is listening")
            .setContentText("Say \"Hey Yuzin\" or \"$cachedNickname\" to activate")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pendingIntent)
            .addAction(R.mipmap.ic_launcher, "Pause", pausePendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun startListeningLoop() {
        if (isRunning) return
        isRunning = true
        WakePhraseManager.updateStatus(WakeServiceStatus.LISTENING)
        restartRecognizer()
    }

    private fun restartRecognizer() {
        if (!isRunning) return

        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                speechRecognizer = null

                if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                    WakePhraseManager.updateStatus(WakeServiceStatus.ERROR)
                    return@post
                }

                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {}
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {}

                        override fun onError(error: Int) {
                            // On timeouts or no match, schedule immediate restart to keep listening
                            if (isRunning) {
                                mainHandler.postDelayed({ restartRecognizer() }, 500L)
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            handleRecognitionCandidates(matches)
                            if (isRunning) {
                                mainHandler.postDelayed({ restartRecognizer() }, 300L)
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val partialMatches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            handleRecognitionCandidates(partialMatches)
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }

                speechRecognizer?.startListening(intent)
            } catch (_: Exception) {
                if (isRunning) {
                    mainHandler.postDelayed({ restartRecognizer() }, 1000L)
                }
            }
        }
    }

    private fun handleRecognitionCandidates(candidates: List<String>?) {
        if (candidates.isNullOrEmpty()) return

        for (candidate in candidates) {
            val isMatch = WakePhraseDetector.isWakePhraseMatch(
                input = candidate,
                nickname = cachedNickname,
                customWakePhrase = cachedWakePhrase
            )

            if (isMatch) {
                val wasTriggered = WakePhraseManager.onWakeDetected(
                    context = this,
                    rawTranscript = candidate,
                    nickname = cachedNickname,
                    customPhrase = cachedWakePhrase
                )

                if (wasTriggered) {
                    val trailing = WakePhraseDetector.extractTrailingCommand(
                        input = candidate,
                        nickname = cachedNickname,
                        customWakePhrase = cachedWakePhrase
                    )
                    vibrateFeedback()
                    launchMainActivity(trailing)
                    break
                }
            }
        }
    }

    private fun vibrateFeedback() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(120)
                }
            }
        } catch (_: Exception) {}
    }

    private fun launchMainActivity(trailingCommand: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_START_LISTENING, true)
            putExtra(EXTRA_TRAILING_COMMAND, trailingCommand)
        }
        startActivity(intent)

        // Also broadcast for active activity
        val broadcastIntent = Intent(ACTION_WAKE_ACTIVATED).apply {
            setPackage(packageName)
            putExtra(EXTRA_TRAILING_COMMAND, trailingCommand)
        }
        sendBroadcast(broadcastIntent)
    }

    private fun stopListeningLoop() {
        isRunning = false
        mainHandler.removeCallbacksAndMessages(null)
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {}
        speechRecognizer = null
    }

    override fun onDestroy() {
        stopListeningLoop()
        scope.cancel()
        super.onDestroy()
    }
}
