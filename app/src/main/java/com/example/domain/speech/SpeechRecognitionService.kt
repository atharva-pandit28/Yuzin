package com.example.domain.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class SpeechRecognitionState {
    object Idle : SpeechRecognitionState()
    data class Listening(val rmsDb: Float = 0f, val partialText: String = "") : SpeechRecognitionState()
    object Processing : SpeechRecognitionState()
    data class Success(val transcript: String) : SpeechRecognitionState()
    data class Error(val message: String) : SpeechRecognitionState()
}

class SpeechRecognitionService(private val context: Context) {
    private var speechRecognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var processingTimeoutRunnable: Runnable? = null

    private fun cancelProcessingTimeout() {
        processingTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        processingTimeoutRunnable = null
    }

    private val _state = MutableStateFlow<SpeechRecognitionState>(SpeechRecognitionState.Idle)
    val state: StateFlow<SpeechRecognitionState> = _state.asStateFlow()

    fun isAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(context)
    }

    fun startListening(languageLocale: String = "en-US") {
        mainHandler.post {
            if (!isAvailable()) {
                _state.value = SpeechRecognitionState.Error(
                    "Speech recognition not available on this device/emulator. Please use keyboard text input or install Google Speech Services."
                )
                return@post
            }

            stopListeningInternal()

            try {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            _state.value = SpeechRecognitionState.Listening(0f)
                        }

                        override fun onBeginningOfSpeech() {
                            _state.value = SpeechRecognitionState.Listening(1f)
                        }

                        override fun onRmsChanged(rmsdB: Float) {
                            val current = _state.value
                            if (current is SpeechRecognitionState.Listening) {
                                _state.value = SpeechRecognitionState.Listening(rmsdB.coerceAtLeast(0f), current.partialText)
                            }
                        }

                        override fun onBufferReceived(buffer: ByteArray?) {}

                        override fun onEndOfSpeech() {
                            cancelProcessingTimeout()
                            _state.value = SpeechRecognitionState.Processing
                            processingTimeoutRunnable = Runnable {
                                if (_state.value is SpeechRecognitionState.Processing) {
                                    _state.value = SpeechRecognitionState.Error("Speech processing timed out in preview. Please tap mic or type message.")
                                }
                            }
                            mainHandler.postDelayed(processingTimeoutRunnable!!, 5000L)
                        }

                        override fun onError(error: Int) {
                            cancelProcessingTimeout()
                            val message = when (error) {
                                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check mic permissions."
                                SpeechRecognizer.ERROR_CLIENT -> "Speech recognition client error."
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                                SpeechRecognizer.ERROR_NETWORK -> "Network required for speech recognition."
                                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition network timeout."
                                SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap mic and try again."
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy. Retrying..."
                                SpeechRecognizer.ERROR_SERVER -> "Speech server error."
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't hear any speech. Tap mic and speak."
                                else -> "Speech recognition error ($error)"
                            }
                            _state.value = SpeechRecognitionState.Error(message)
                            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                                mainHandler.postDelayed({
                                    if (_state.value is SpeechRecognitionState.Error) {
                                        _state.value = SpeechRecognitionState.Idle
                                    }
                                }, 3000L)
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            cancelProcessingTimeout()
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val text = matches?.firstOrNull().orEmpty().trim()
                            if (text.isNotEmpty()) {
                                _state.value = SpeechRecognitionState.Success(text)
                            } else {
                                _state.value = SpeechRecognitionState.Error("No words detected. Try again.")
                                mainHandler.postDelayed({
                                    if (_state.value is SpeechRecognitionState.Error) {
                                        _state.value = SpeechRecognitionState.Idle
                                    }
                                }, 3000L)
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val partial = matches?.firstOrNull().orEmpty().trim()
                            if (partial.isNotEmpty()) {
                                _state.value = SpeechRecognitionState.Listening(2f, partial)
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageLocale)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageLocale)
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2000L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
                    if (languageLocale.startsWith("hi", ignoreCase = true) || languageLocale.equals("en-IN", ignoreCase = true)) {
                        putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf("en-IN", "hi-IN"))
                    }
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }

                speechRecognizer?.startListening(intent)
                _state.value = SpeechRecognitionState.Listening(0f)
            } catch (e: Exception) {
                _state.value = SpeechRecognitionState.Error(e.localizedMessage ?: "Failed to start speech recognition")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            stopListeningInternal()
            if (_state.value !is SpeechRecognitionState.Success && _state.value !is SpeechRecognitionState.Error) {
                _state.value = SpeechRecognitionState.Idle
            }
        }
    }

    private fun stopListeningInternal() {
        cancelProcessingTimeout()
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {}
        speechRecognizer = null
    }

    fun resetState() {
        cancelProcessingTimeout()
        _state.value = SpeechRecognitionState.Idle
    }
}
