package com.example.domain.wake

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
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
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.domain.action.ActionParser
import com.example.domain.action.ActionType
import com.example.domain.action.AppLauncherHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class WakePhraseService : Service() {

    companion object {
        const val CHANNEL_ID = "yuzin_wake_channel"
        const val NOTIFICATION_ID = 4040
        const val ACTION_START_LISTENING = "com.example.yuzin.ACTION_START_WAKE_LISTENING"
        const val ACTION_STOP_LISTENING = "com.example.yuzin.ACTION_STOP_WAKE_LISTENING"
        const val ACTION_WAKE_ACTIVATED = "com.example.yuzin.ACTION_WAKE_ACTIVATED"
        const val EXTRA_TRAILING_COMMAND = "extra_trailing_command"
        const val EXTRA_START_LISTENING = "extra_start_listening"

        val isServiceRunning = AtomicBoolean(false)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var isRunning = false
    private var profileObserveJob: Job? = null
    private var cachedNickname = "Yuzin"
    private var cachedWakePhrase = "Hey Yuzin"

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        observeWakeConfiguration()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP_LISTENING) {
            stopAndRemoveService()
            WakePhraseManager.updateStatus(WakeServiceStatus.DISABLED)
            return START_NOT_STICKY
        }

        if (!WakePhraseManager.hasRecordAudioPermission(this)) {
            stopAndRemoveService()
            WakePhraseManager.updateStatus(WakeServiceStatus.PERMISSION_MISSING)
            return START_NOT_STICKY
        }

        if (WakePhraseManager.isUserExplicitlyStopped(this)) {
            stopAndRemoveService()
            WakePhraseManager.updateStatus(WakeServiceStatus.DISABLED)
            return START_NOT_STICKY
        }

        isServiceRunning.set(true)
        QuickActivationHelper.cancelShortcutNotification(this)

        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        startListeningLoop()
        WakePhraseManager.requestTileRefresh(this)
        return START_NOT_STICKY
    }

    private fun stopAndRemoveService() {
        isServiceRunning.set(false)
        stopListeningLoop()
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        try {
            stopSelf()
        } catch (_: Exception) {
        }
        WakePhraseManager.requestTileRefresh(this)
    }

    private fun observeWakeConfiguration() {
        if (profileObserveJob?.isActive == true) return
        profileObserveJob = scope.launch(Dispatchers.IO) {
            try {
                val db = AppDatabase.getInstance(applicationContext)
                db.userProfileDao().getUserProfile().collect { profile ->
                    if (profile != null) {
                        val newNick = profile.aiNickname.ifBlank { "Yuzin" }
                        val newPhrase = profile.wakeWordPhrase.ifBlank { "Hey Yuzin" }
                        val changed = newNick != cachedNickname || newPhrase != cachedWakePhrase
                        cachedNickname = newNick
                        cachedWakePhrase = newPhrase

                        if (isServiceRunning.get() && (!profile.backgroundListeningEnabled || !profile.wakeWordEnabled)) {
                            mainHandler.post {
                                stopAndRemoveService()
                                WakePhraseManager.updateStatus(WakeServiceStatus.DISABLED)
                            }
                        } else if (changed && isServiceRunning.get()) {
                            mainHandler.post {
                                val nm = getSystemService(NotificationManager::class.java)
                                nm?.notify(NOTIFICATION_ID, buildForegroundNotification())
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Yuzin Microphone & Wake Listening",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shown whenever Yuzin is actively using the microphone in the background"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    internal fun buildForegroundNotification(): Notification {
        val talkPendingIntent = PendingIntent.getActivity(
            this,
            0,
            QuickActivationHelper.createTalkToYuzinIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openChatPendingIntent = PendingIntent.getActivity(
            this,
            2,
            QuickActivationHelper.createOpenChatIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPendingIntent = PendingIntent.getBroadcast(
            this,
            1,
            QuickActivationHelper.createStopListeningBroadcastIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val phraseLabel = WakePhraseDetector.primaryDisplayPhrase(cachedNickname, cachedWakePhrase)
        val contentText = "Microphone active for \"$phraseLabel\" (continuous SpeechRecognizer). Tap Stop Listening anytime."

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Yuzin is using the microphone")
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setSmallIcon(R.drawable.ic_shortcut_voice)
            .setContentIntent(openChatPendingIntent)
            .addAction(R.drawable.ic_shortcut_voice, "Talk to Yuzin", talkPendingIntent)
            .addAction(R.drawable.ic_chat_shortcut, "Open Chat", openChatPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Listening", stopPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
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
        if (!isRunning || WakePhraseManager.isUserExplicitlyStopped(this)) return

        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                speechRecognizer = null

                if (!WakePhraseManager.hasRecordAudioPermission(this)) {
                    WakePhraseManager.updateStatus(WakeServiceStatus.PERMISSION_MISSING)
                    stopAndRemoveService()
                    return@post
                }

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
                            if (isRunning && !WakePhraseManager.isUserExplicitlyStopped(this@WakePhraseService)) {
                                mainHandler.postDelayed({ restartRecognizer() }, 800L)
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            handleRecognitionCandidates(matches)
                            if (isRunning && !WakePhraseManager.isUserExplicitlyStopped(this@WakePhraseService)) {
                                mainHandler.postDelayed({ restartRecognizer() }, 350L)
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
                if (isRunning && !WakePhraseManager.isUserExplicitlyStopped(this)) {
                    mainHandler.postDelayed({ restartRecognizer() }, 1200L)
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
        val trimmedCommand = trailingCommand.trim()
        val isForeground = QuickActivationHelper.isAppInForeground()

        // If triggered while Yuzin is already in the foreground, deliver directly via broadcast
        // so the active ViewModel executes the command or opens listening once without relaunching UI.
        if (isForeground) {
            val broadcastIntent = Intent(ACTION_WAKE_ACTIVATED).apply {
                setPackage(packageName)
                putExtra(EXTRA_TRAILING_COMMAND, trimmedCommand)
            }
            sendBroadcast(broadcastIntent)
            return
        }

        // Handle direct voice app-launch commands cleanly while respecting Android BAL restrictions.
        if (trimmedCommand.isNotBlank()) {
            val parsed = ActionParser.parseCommand(trimmedCommand)
            if (parsed?.actionType == ActionType.OPEN_APP) {
                val appName = parsed.parameters["appName"].orEmpty()
                val result = AppLauncherHelper.executeAppLaunch(
                    context = this,
                    rawAppName = appName,
                    isForeground = false
                )
                if (!result.isSuccess) {
                    QuickActivationHelper.postWakeHandoffNotification(
                        context = this,
                        title = "App not opened",
                        body = result.message,
                        trailingCommand = trimmedCommand
                    )
                }
                return
            }
        }

        // Background wake activation: post compliant user-tappable handoff notification and
        // only attempt direct activity launch inside a guarded try/catch.
        val handoffTitle = if (trimmedCommand.isNotBlank()) {
            "Yuzin heard a request"
        } else {
            "Yuzin is listening"
        }
        val handoffBody = if (trimmedCommand.isNotBlank()) {
            "Tap to continue: \"$trimmedCommand\""
        } else {
            "Tap to finish your voice request with Yuzin."
        }
        QuickActivationHelper.postWakeHandoffNotification(
            context = this,
            title = handoffTitle,
            body = handoffBody,
            trailingCommand = trimmedCommand
        )

        val intent = Intent(this, MainActivity::class.java).apply {
            action = QuickActivationHelper.ACTION_TALK_TO_YUZIN
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_START_LISTENING, trimmedCommand.isBlank())
            putExtra(EXTRA_TRAILING_COMMAND, trimmedCommand)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            // Android 10+ may block background activity launches; handoff notification remains visible.
        }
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
        isServiceRunning.set(false)
        profileObserveJob?.cancel()
        stopListeningLoop()
        scope.cancel()
        if (WakePhraseManager.status.value != WakeServiceStatus.PERMISSION_MISSING) {
            WakePhraseManager.updateStatus(WakeServiceStatus.DISABLED)
        }
        WakePhraseManager.requestTileRefresh(this)
        super.onDestroy()
    }
}
