package com.example.domain.speech

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

sealed class SpeechRecognitionState {
    object Idle : SpeechRecognitionState()
    object Starting : SpeechRecognitionState()
    data class Listening(val rmsDb: Float = 0f, val partialText: String = "") : SpeechRecognitionState()
    data class Processing(val partialText: String = "") : SpeechRecognitionState()
    data class Success(val transcript: String, val utteranceToken: Long = System.nanoTime()) : SpeechRecognitionState()
    data class Error(
        val message: String,
        val errorCode: Int = -1,
        val isPermissionError: Boolean = false
    ) : SpeechRecognitionState()
}

interface SpeechRecognizerAdapter {
    fun isRecognitionAvailable(): Boolean
    fun hasRecordAudioPermission(): Boolean
    fun createRecognizer(listener: RecognitionListener): RecognizerHandle
}

interface RecognizerHandle {
    fun startListening(intent: Intent)
    fun stopListening()
    fun cancel()
    fun destroy()
}

class AndroidSpeechRecognizerAdapter(private val context: Context) : SpeechRecognizerAdapter {
    override fun isRecognitionAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(context)
    }

    override fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun createRecognizer(listener: RecognitionListener): RecognizerHandle {
        val sr = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(listener)
        }
        return object : RecognizerHandle {
            override fun startListening(intent: Intent) = sr.startListening(intent)
            override fun stopListening() = sr.stopListening()
            override fun cancel() = sr.cancel()
            override fun destroy() = sr.destroy()
        }
    }
}

class SpeechRecognitionService(
    private val context: Context,
    private val adapter: SpeechRecognizerAdapter = AndroidSpeechRecognizerAdapter(context)
) {
    private var activeRecognizer: RecognizerHandle? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var processingTimeoutRunnable: Runnable? = null
    private var autoResetRunnable: Runnable? = null
    private var retryRunnable: Runnable? = null

    private val sessionGenerator = AtomicLong(0L)
    private val utteranceTokenGenerator = AtomicLong(0L)
    private var activeSessionId: Long = 0L

    private val _state = MutableStateFlow<SpeechRecognitionState>(SpeechRecognitionState.Idle)
    val state: StateFlow<SpeechRecognitionState> = _state.asStateFlow()

    private fun runOnMainImmediate(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun cancelTimers() {
        processingTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        processingTimeoutRunnable = null
        autoResetRunnable?.let { mainHandler.removeCallbacks(it) }
        autoResetRunnable = null
        retryRunnable?.let { mainHandler.removeCallbacks(it) }
        retryRunnable = null
    }

    fun isAvailable(): Boolean = adapter.isRecognitionAvailable()

    fun hasRecordAudioPermission(): Boolean = adapter.hasRecordAudioPermission()

    fun startListening(languageLocale: String = "en-IN") {
        startListeningInternal(languageLocale = languageLocale, retryCount = 0)
    }

    private fun startListeningInternal(languageLocale: String, retryCount: Int) {
        runOnMainImmediate {
            cancelTimers()

            if (!adapter.hasRecordAudioPermission()) {
                releaseRecognizerOnly()
                _state.value = SpeechRecognitionState.Error(
                    message = "Microphone permission is required for voice input.",
                    errorCode = SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                    isPermissionError = true
                )
                return@runOnMainImmediate
            }

            if (!adapter.isRecognitionAvailable()) {
                releaseRecognizerOnly()
                _state.value = SpeechRecognitionState.Error(
                    message = "Speech recognition service is unavailable on this device. Please install or enable Google Speech Services, or use keyboard input.",
                    errorCode = SpeechRecognizer.ERROR_CLIENT
                )
                return@runOnMainImmediate
            }

            // Release any prior recognizer cleanly before creating a fresh session
            releaseRecognizerOnly()

            val sessionId = sessionGenerator.incrementAndGet()
            activeSessionId = sessionId
            // Never pretend microphone is listening until onReadyForSpeech fires
            _state.value = SpeechRecognitionState.Starting

            var terminalDelivered = false

            try {
                val listener = object : RecognitionListener {
                    private fun isStale(): Boolean = sessionId != activeSessionId || terminalDelivered

                    override fun onReadyForSpeech(params: Bundle?) {
                        if (isStale()) return
                        _state.value = SpeechRecognitionState.Listening(rmsDb = 0f, partialText = "")
                    }

                    override fun onBeginningOfSpeech() {
                        if (isStale()) return
                        val currentPartial = (_state.value as? SpeechRecognitionState.Listening)?.partialText.orEmpty()
                        _state.value = SpeechRecognitionState.Listening(rmsDb = 1f, partialText = currentPartial)
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        if (isStale()) return
                        val current = _state.value
                        if (current is SpeechRecognitionState.Listening) {
                            _state.value = current.copy(rmsDb = rmsdB.coerceAtLeast(0f))
                        }
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        if (isStale()) return
                        cancelTimers()
                        val partial = (_state.value as? SpeechRecognitionState.Listening)?.partialText.orEmpty()
                        _state.value = SpeechRecognitionState.Processing(partialText = partial)
                        processingTimeoutRunnable = Runnable {
                            if (sessionId == activeSessionId && !terminalDelivered && _state.value is SpeechRecognitionState.Processing) {
                                terminalDelivered = true
                                releaseRecognizerOnly()
                                _state.value = SpeechRecognitionState.Error(
                                    message = "Speech processing timed out. Tap mic to try again.",
                                    errorCode = SpeechRecognizer.ERROR_NETWORK_TIMEOUT
                                )
                            }
                        }
                        mainHandler.postDelayed(processingTimeoutRunnable!!, 8000L)
                    }

                    override fun onError(error: Int) {
                        if (isStale()) return
                        terminalDelivered = true
                        cancelTimers()
                        releaseRecognizerOnly()

                        // Handle transient recognizer busy by retrying once cleanly
                        if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && retryCount == 0) {
                            _state.value = SpeechRecognitionState.Starting
                            retryRunnable = Runnable {
                                startListeningInternal(languageLocale, retryCount + 1)
                            }
                            mainHandler.postDelayed(retryRunnable!!, 250L)
                            return
                        }

                        // Fallback to en-US if en-IN/hi-IN language pack is unavailable on device
                        val isLangUnsupported = error == 12 /* ERROR_LANGUAGE_NOT_SUPPORTED */ ||
                            error == 13 /* ERROR_LANGUAGE_UNAVAILABLE */
                        if (isLangUnsupported && !languageLocale.equals("en-US", ignoreCase = true) && retryCount == 0) {
                            _state.value = SpeechRecognitionState.Starting
                            retryRunnable = Runnable {
                                startListeningInternal("en-US", retryCount + 1)
                            }
                            mainHandler.postDelayed(retryRunnable!!, 150L)
                            return
                        }

                        val isPerm = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                        val message = when (error) {
                            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone access."
                            SpeechRecognizer.ERROR_CLIENT -> "Speech service could not start. Please try again."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                            SpeechRecognizer.ERROR_NETWORK -> "Network connection required for speech recognition."
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition timed out. Check connection."
                            SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap mic and try again."
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Wait a moment and tap mic."
                            SpeechRecognizer.ERROR_SERVER -> "Speech server unavailable. Try again."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard. Tap mic and speak clearly."
                            12, 13 -> "Selected speech language pack unavailable on device."
                            else -> "Speech recognition error ($error)."
                        }
                        _state.value = SpeechRecognitionState.Error(
                            message = message,
                            errorCode = error,
                            isPermissionError = isPerm
                        )

                        if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                            scheduleAutoResetToIdle(sessionId)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        if (isStale()) return
                        terminalDelivered = true
                        cancelTimers()
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                        releaseRecognizerOnly()

                        if (text.isNotEmpty()) {
                            _state.value = SpeechRecognitionState.Success(
                                transcript = text,
                                utteranceToken = utteranceTokenGenerator.incrementAndGet()
                            )
                        } else {
                            _state.value = SpeechRecognitionState.Error(
                                message = "No words detected. Tap mic and speak clearly.",
                                errorCode = SpeechRecognizer.ERROR_NO_MATCH
                            )
                            scheduleAutoResetToIdle(sessionId)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (isStale()) return
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val partial = matches?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                        if (partial.isNotEmpty()) {
                            val currentRms = (_state.value as? SpeechRecognitionState.Listening)?.rmsDb ?: 2f
                            _state.value = SpeechRecognitionState.Listening(rmsDb = currentRms, partialText = partial)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                }

                val handle = adapter.createRecognizer(listener)
                activeRecognizer = handle
                val intent = buildRecognizerIntent(languageLocale)
                handle.startListening(intent)
            } catch (e: Exception) {
                terminalDelivered = true
                releaseRecognizerOnly()
                _state.value = SpeechRecognitionState.Error(
                    message = e.localizedMessage ?: "Failed to start speech recognition",
                    errorCode = SpeechRecognizer.ERROR_CLIENT
                )
            }
        }
    }

    private fun scheduleAutoResetToIdle(sessionId: Long) {
        autoResetRunnable = Runnable {
            if (sessionId == activeSessionId && _state.value is SpeechRecognitionState.Error) {
                _state.value = SpeechRecognitionState.Idle
            }
        }
        mainHandler.postDelayed(autoResetRunnable!!, 3500L)
    }

    fun buildRecognizerIntent(languageLocale: String): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageLocale)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageLocale)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            if (languageLocale.startsWith("hi", ignoreCase = true) || languageLocale.equals("en-IN", ignoreCase = true)) {
                putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf("en-IN", "hi-IN"))
            }
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
    }

    /**
     * Stops active audio capture cleanly. If currently listening, allows recognizer
     * to finalize the utterance; otherwise cancels and returns to Idle.
     */
    fun stopListening() {
        runOnMainImmediate {
            val current = _state.value
            if (current is SpeechRecognitionState.Listening && activeRecognizer != null) {
                try {
                    activeRecognizer?.stopListening()
                } catch (_: Exception) {
                    cancelListeningInternal()
                }
            } else {
                cancelListeningInternal()
            }
        }
    }

    /**
     * Immediately cancels active recognition without submitting any partial transcript,
     * releases SpeechRecognizer resources, and resets state to Idle.
     */
    fun cancelListening() {
        runOnMainImmediate {
            cancelListeningInternal()
        }
    }

    private fun cancelListeningInternal() {
        activeSessionId = sessionGenerator.incrementAndGet()
        cancelTimers()
        releaseRecognizerOnly()
        _state.value = SpeechRecognitionState.Idle
    }

    private fun releaseRecognizerOnly() {
        val current = activeRecognizer
        activeRecognizer = null
        if (current != null) {
            try {
                current.cancel()
            } catch (_: Exception) {}
            try {
                current.destroy()
            } catch (_: Exception) {}
        }
    }

    fun resetState() {
        runOnMainImmediate {
            cancelTimers()
            if (_state.value !is SpeechRecognitionState.Listening && _state.value !is SpeechRecognitionState.Starting) {
                _state.value = SpeechRecognitionState.Idle
            }
        }
    }

    fun shutdown() {
        runOnMainImmediate {
            cancelListeningInternal()
            mainHandler.removeCallbacksAndMessages(null)
        }
    }
}
