package com.example.domain.speech

import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

enum class TtsInitState {
    INITIALIZING,
    READY,
    FAILED
}

data class AvailableVoice(
    val id: String,
    val name: String,
    val locale: Locale,
    val presentation: String, // "Masculine", "Feminine", "Neutral"
    val isNetworkRequired: Boolean,
    val quality: String = "Standard"
)

class TextToSpeechService(
    private val context: Context,
    private val onInitComplete: (() -> Unit)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tts: TextToSpeech? = null
    var isInitialized = false
        private set

    private val _engineInitState = MutableStateFlow(TtsInitState.INITIALIZING)
    val engineInitState: StateFlow<TtsInitState> = _engineInitState.asStateFlow()

    private val _installedEngines = MutableStateFlow<List<String>>(emptyList())
    val installedEngines: StateFlow<List<String>> = _installedEngines.asStateFlow()

    private val _defaultEngine = MutableStateFlow("Detecting...")
    val defaultEngine: StateFlow<String> = _defaultEngine.asStateFlow()

    private val _lastPlaybackStatus = MutableStateFlow("Ready for voice preview")
    val lastPlaybackStatus: StateFlow<String> = _lastPlaybackStatus.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var initTimeoutRunnable: Runnable? = null

    data class UtteranceCallbacks(
        val onStart: (() -> Unit)? = null,
        val onDone: (() -> Unit)? = null,
        val onError: ((String) -> Unit)? = null,
        val watchdog: Runnable? = null
    )

    private val utteranceCallbacks = java.util.concurrent.ConcurrentHashMap<String, UtteranceCallbacks>()

    // Device TTS state
    private val _deviceIsSpeaking = MutableStateFlow(false)

    // Neural Cloud TTS Provider
    val neuralProvider = NeuralCloudTtsProvider(context) { getTtsApiKey() }

    // Unified isSpeaking combining both providers
    val isSpeaking: StateFlow<Boolean> = combine(
        _deviceIsSpeaking,
        neuralProvider.isSpeaking
    ) { device, neural -> device || neural }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val _engineMode = MutableStateFlow(
        if (hasNeuralApiKeyStatic()) TtsEngineMode.NEURAL_CLOUD else TtsEngineMode.DEVICE_SYSTEM
    )
    val engineMode: StateFlow<TtsEngineMode> = _engineMode.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<AvailableVoice>>(emptyList())
    val availableVoices: StateFlow<List<AvailableVoice>> = _availableVoices.asStateFlow()

    private val _hindiVoiceStatus = MutableStateFlow(HindiVoiceAvailability.CHECKING)
    val hindiVoiceStatus: StateFlow<HindiVoiceAvailability> = _hindiVoiceStatus.asStateFlow()

    private val _statusNotice = MutableStateFlow<String?>(null)
    val statusNotice: StateFlow<String?> = _statusNotice.asStateFlow()

    private var pendingSpeechAction: (() -> Unit)? = null

    init {
        initializeTts()
    }

    fun setEngineMode(mode: TtsEngineMode) {
        _engineMode.value = mode
    }

    fun clearStatusNotice() {
        _statusNotice.value = null
    }

    fun hasNeuralApiKey(): Boolean {
        return hasNeuralApiKeyStatic()
    }

    companion object {
        fun hasNeuralApiKeyStatic(): Boolean {
            val key = getTtsApiKeyStatic()
            return key.isNotBlank() && key != "MY_GOOGLE_CLOUD_TTS_API_KEY"
        }

        fun getTtsApiKeyStatic(): String {
            return try {
                val dedicatedField = try {
                    BuildConfig::class.java.getField("GOOGLE_CLOUD_TTS_API_KEY").get(null) as? String
                } catch (_: Exception) { null }

                val dedicatedKey = dedicatedField?.trim().orEmpty()
                if (dedicatedKey.isNotBlank() && dedicatedKey != "MY_GOOGLE_CLOUD_TTS_API_KEY") {
                    dedicatedKey
                } else {
                    ""
                }
            } catch (_: Exception) {
                ""
            }
        }
    }

    fun getTtsApiKey(): String = getTtsApiKeyStatic()

    private fun initializeTts() {
        try {
            initTimeoutRunnable = Runnable {
                if (!isInitialized && _engineInitState.value == TtsInitState.INITIALIZING) {
                    _engineInitState.value = TtsInitState.FAILED
                    _lastPlaybackStatus.value = "TTS initialization timed out in preview container"
                    _statusNotice.value = "Android TextToSpeech did not respond. The container environment lacks an active speech service."
                    val pending = pendingSpeechAction
                    pendingSpeechAction = null
                    pending?.invoke()
                }
            }
            mainHandler.postDelayed(initTimeoutRunnable!!, 3500L)

            tts = TextToSpeech(context.applicationContext) { status ->
                initTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                initTimeoutRunnable = null

                if (status == TextToSpeech.SUCCESS) {
                    isInitialized = true
                    _engineInitState.value = TtsInitState.READY
                    try {
                        val def = tts?.defaultEngine ?: "Default"
                        _defaultEngine.value = def
                        val engines = tts?.engines?.map { it.name }.orEmpty()
                        _installedEngines.value = engines
                    } catch (_: Exception) {}

                    tts?.language = Locale.US
                    checkHindiAvailability()
                    loadVoices()
                    setupListener()
                    _lastPlaybackStatus.value = "Device TTS ready (${_defaultEngine.value})"
                    onInitComplete?.invoke()

                    pendingSpeechAction?.let { action ->
                        mainHandler.post(action)
                        pendingSpeechAction = null
                    }
                } else {
                    isInitialized = false
                    _engineInitState.value = TtsInitState.FAILED
                    _lastPlaybackStatus.value = "Initialization failed (status: $status). No active TTS engine in environment."
                    _statusNotice.value = "Android TextToSpeech initialization failed (status: $status). The emulator/container may lack an installed TTS engine."
                    val pending = pendingSpeechAction
                    pendingSpeechAction = null
                    pending?.invoke()
                }
            }
        } catch (e: Exception) {
            initTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            initTimeoutRunnable = null
            isInitialized = false
            _engineInitState.value = TtsInitState.FAILED
            _lastPlaybackStatus.value = "Initialization exception: ${e.message}"
            _statusNotice.value = "Device TTS initialization error: ${e.message}"
            val pending = pendingSpeechAction
            pendingSpeechAction = null
            pending?.invoke()
        }
    }

    private fun setupListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _deviceIsSpeaking.value = true
                _lastPlaybackStatus.value = "Audio playing (utterance: $utteranceId)"
                utteranceId?.let { utteranceCallbacks[it]?.onStart?.invoke() }
            }

            override fun onDone(utteranceId: String?) {
                _deviceIsSpeaking.value = false
                _lastPlaybackStatus.value = "Finished speaking successfully"
                utteranceId?.let { id ->
                    val cb = utteranceCallbacks.remove(id)
                    cb?.watchdog?.let { mainHandler.removeCallbacks(it) }
                    cb?.onDone?.invoke()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _deviceIsSpeaking.value = false
                _lastPlaybackStatus.value = "Playback error for $utteranceId"
                utteranceId?.let { id ->
                    val cb = utteranceCallbacks.remove(id)
                    cb?.watchdog?.let { mainHandler.removeCallbacks(it) }
                    cb?.onError?.invoke("Playback error")
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _deviceIsSpeaking.value = false
                val errorMsg = when (errorCode) {
                    TextToSpeech.ERROR_SYNTHESIS -> "Synthesis error"
                    TextToSpeech.ERROR_SERVICE -> "Service error"
                    TextToSpeech.ERROR_OUTPUT -> "Audio output error"
                    TextToSpeech.ERROR_NETWORK -> "Network error"
                    TextToSpeech.ERROR_NETWORK_TIMEOUT -> "Network timeout"
                    TextToSpeech.ERROR_INVALID_REQUEST -> "Invalid request"
                    TextToSpeech.ERROR_NOT_INSTALLED_YET -> "Voice data not installed yet"
                    else -> "Error code $errorCode"
                }
                _lastPlaybackStatus.value = "Playback error for $utteranceId: $errorMsg (code: $errorCode)"
                _statusNotice.value = "Device playback error code: $errorCode"
                utteranceId?.let { id ->
                    val cb = utteranceCallbacks.remove(id)
                    cb?.watchdog?.let { mainHandler.removeCallbacks(it) }
                    cb?.onError?.invoke(errorMsg)
                }
            }
        })
    }

    private fun checkHindiAvailability() {
        val hindiLocale = Locale.forLanguageTag("hi-IN")
        val avail = tts?.isLanguageAvailable(hindiLocale) ?: TextToSpeech.LANG_NOT_SUPPORTED
        _hindiVoiceStatus.value = when (avail) {
            TextToSpeech.LANG_AVAILABLE,
            TextToSpeech.LANG_COUNTRY_AVAILABLE,
            TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE -> HindiVoiceAvailability.AVAILABLE
            TextToSpeech.LANG_MISSING_DATA -> HindiVoiceAvailability.MISSING_DATA
            else -> HindiVoiceAvailability.NOT_SUPPORTED
        }
    }

    fun loadVoices() {
        try {
            val voices = tts?.voices ?: emptySet()
            val list = voices.map { v ->
                val nameLower = v.name.lowercase()
                val presentation = when {
                    nameLower.contains("female") || nameLower.contains("fem") || nameLower.contains("#f") || nameLower.contains("-hie-") || nameLower.contains("-hic-") -> "Feminine"
                    nameLower.contains("male") || nameLower.contains("#m") || nameLower.contains("-hid-") || nameLower.contains("-hia-") -> "Masculine"
                    else -> "Neutral"
                }
                val quality = when {
                    nameLower.contains("network") || nameLower.contains("neural") -> "Neural"
                    nameLower.contains("local") || nameLower.contains("high") -> "High"
                    else -> "Standard"
                }
                AvailableVoice(
                    id = v.name,
                    name = cleanVoiceDisplayName(v.name, v.locale),
                    locale = v.locale,
                    presentation = presentation,
                    isNetworkRequired = v.isNetworkConnectionRequired,
                    quality = quality
                )
            }.sortedWith(compareBy({ it.locale.language != "hi" }, { it.name }))

            _availableVoices.value = list
        } catch (_: Exception) {}
    }

    private fun cleanVoiceDisplayName(rawName: String, locale: Locale): String {
        val langName = locale.displayLanguage.ifBlank { locale.language }
        val country = locale.displayCountry
        val base = if (country.isNotBlank()) "$langName ($country)" else langName
        val shortId = rawName.substringAfterLast(":").substringAfterLast("#").take(8)
        return "$base • $shortId"
    }

    fun cleanTextForSpeech(raw: String): String {
        var text = raw

        // Remove memory tags [MEMORY: ...]
        text = text.replace(Regex("""\[MEMORY:\s*[^\]]+\]""", RegexOption.IGNORE_CASE), "")

        // Remove code blocks
        text = text.replace(Regex("""```[\s\S]*?```"""), "")

        // Remove inline code backticks
        text = text.replace(Regex("""`([^`]+)`"""), "$1")

        // Remove markdown bold / italic asterisks and underscores: **text**, *text*, __text__, _text_
        text = text.replace(Regex("""\*{1,3}([^*]+)\*{1,3}"""), "$1")
        text = text.replace(Regex("""_{1,3}([^_]+)_{1,3}"""), "$1")

        // Remove markdown headers: # Header -> Header
        text = text.replace(Regex("""(?m)^#{1,6}\s*"""), "")

        // Remove bullet markers and list numbers: "* ", "- ", "1. "
        text = text.replace(Regex("""(?m)^\s*[\*\-\•]\s+"""), "")
        text = text.replace(Regex("""(?m)^\s*\d+\.\s+"""), "")

        // Remove URLs
        text = text.replace(Regex("""https?://\S+"""), "")

        // Strip emojis
        text = text.replace(Regex("[\uD83C-\uDBFF\uDC00-\uDFFF]+"), "")

        // Clean up punctuation spacing for natural pauses
        text = text.replace(Regex("""\s+"""), " ").trim()

        return text
    }

    fun hasDevanagari(text: String): Boolean {
        return text.any { it in '\u0900'..'\u097F' }
    }

    fun speak(
        text: String,
        speed: Float = 1.0f,
        pitch: Float = 1.0f,
        voiceName: String = "",
        voiceGender: String = "Neutral",
        languageCode: String = "English",
        forceEngineMode: TtsEngineMode? = null,
        onStart: (() -> Unit)? = null,
        onDone: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        val speechText = cleanTextForSpeech(text)
        if (speechText.isEmpty()) {
            onError?.invoke("Empty speech text")
            return
        }

        stop()

        val mode = forceEngineMode ?: _engineMode.value

        if (mode == TtsEngineMode.NEURAL_CLOUD && hasNeuralApiKey()) {
            scope.launch {
                _lastPlaybackStatus.value = "Requesting Google Cloud Neural2 speech..."
                neuralProvider.speak(
                    text = speechText,
                    voiceId = voiceName,
                    gender = voiceGender,
                    language = languageCode,
                    speakingRate = speed,
                    pitch = pitch,
                    onStart = {
                        _statusNotice.value = null
                        _lastPlaybackStatus.value = "Playing Neural2 audio via MediaPlayer"
                        onStart?.invoke()
                    },
                    onDone = {
                        _statusNotice.value = null
                        _lastPlaybackStatus.value = "Neural2 audio playback finished"
                        onDone?.invoke()
                    },
                    onError = { err ->
                        _statusNotice.value = "$err. Using device voice."
                        _lastPlaybackStatus.value = "Neural2 error ($err), falling back to device"
                        // Fallback seamlessly to device TTS with same callbacks
                        speakDevice(speechText, speed, pitch, voiceName, voiceGender, languageCode, onStart, onDone, onError)
                    }
                )
            }
        } else {
            if (mode == TtsEngineMode.NEURAL_CLOUD && !hasNeuralApiKey()) {
                _statusNotice.value = "Cloud TTS credential unconfigured. Using Device TTS."
            }
            speakDevice(speechText, speed, pitch, voiceName, voiceGender, languageCode, onStart, onDone, onError)
        }
    }

    private fun speakDevice(
        speechText: String,
        speed: Float,
        pitch: Float,
        voiceName: String,
        voiceGender: String,
        languageCode: String,
        onStart: (() -> Unit)? = null,
        onDone: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        if (_engineInitState.value == TtsInitState.FAILED) {
            val failMsg = "No Android TTS engine available in container"
            _statusNotice.value = "Device TTS engine is unavailable in this cloud preview container. Test on a physical Android device or Android Studio emulator."
            _lastPlaybackStatus.value = "Failed: $failMsg"
            onError?.invoke(failMsg)
            return
        }

        if (!isInitialized || tts == null) {
            _lastPlaybackStatus.value = "Waiting for TTS initialization..."
            pendingSpeechAction = {
                speakDevice(speechText, speed, pitch, voiceName, voiceGender, languageCode, onStart, onDone, onError)
            }
            return
        }

        try {
            val targetLocale = resolveOptimalLocale(speechText, languageCode)

            val langAvailability = tts?.isLanguageAvailable(targetLocale)
            if (langAvailability == TextToSpeech.LANG_AVAILABLE ||
                langAvailability == TextToSpeech.LANG_COUNTRY_AVAILABLE ||
                langAvailability == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE
            ) {
                tts?.language = targetLocale
            } else {
                val langOnly = Locale.forLanguageTag(targetLocale.language)
                if (tts?.isLanguageAvailable(langOnly) == TextToSpeech.LANG_AVAILABLE) {
                    tts?.language = langOnly
                } else {
                    tts?.language = Locale.US
                }
            }

            var selectedVoice: Voice? = null
            val voices = tts?.voices ?: emptySet()

            if (voiceName.isNotBlank()) {
                selectedVoice = voices.find { it.name == voiceName }
            }

            if (selectedVoice == null) {
                val localeVoices = voices.filter { it.locale.language == targetLocale.language }
                if (localeVoices.isNotEmpty()) {
                    selectedVoice = when (voiceGender) {
                        "Masculine" -> localeVoices.find { v ->
                            val n = v.name.lowercase()
                            n.contains("male") || n.contains("#m") || n.contains("-hid-") || n.contains("-hia-")
                        } ?: localeVoices.firstOrNull()

                        "Feminine" -> localeVoices.find { v ->
                            val n = v.name.lowercase()
                            n.contains("female") || n.contains("fem") || n.contains("#f") || n.contains("-hie-") || n.contains("-hic-")
                        } ?: localeVoices.firstOrNull()

                        else -> localeVoices.firstOrNull()
                    }
                }
            }

            if (selectedVoice != null) {
                tts?.voice = selectedVoice
            }

            val conservativePitchMultiplier = when (voiceGender) {
                "Masculine" -> 0.85f
                "Feminine" -> 1.25f
                else -> 1.0f
            }
            val conservativeSpeedMultiplier = when (voiceGender) {
                "Masculine" -> 0.95f
                "Feminine" -> 1.05f
                else -> 1.0f
            }
            val finalPitch = (pitch * conservativePitchMultiplier).coerceIn(0.6f, 1.6f)
            val finalSpeed = (speed * conservativeSpeedMultiplier).coerceIn(0.6f, 1.6f)

            tts?.setSpeechRate(finalSpeed)
            tts?.setPitch(finalPitch)

            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            }
            val utteranceId = "yuzin_${System.currentTimeMillis()}"
            val expectedDurationMs = (speechText.split(" ").size * 420L).coerceIn(2500L, 6500L)

            val watchdog = Runnable {
                val cb = utteranceCallbacks.remove(utteranceId)
                if (cb != null) {
                    _deviceIsSpeaking.value = false
                    _lastPlaybackStatus.value = "Playback completed for $utteranceId"
                    cb.onDone?.invoke()
                }
            }

            if (onStart != null || onDone != null || onError != null) {
                utteranceCallbacks[utteranceId] = UtteranceCallbacks(onStart, onDone, onError, watchdog)
            }

            val result = tts?.speak(speechText, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            if (result == TextToSpeech.SUCCESS) {
                _deviceIsSpeaking.value = true
                _lastPlaybackStatus.value = "Synthesizing audio: \"$speechText\""
                // Arm watchdog so playback never stays stuck if system TTS audio callbacks are missing in cloud emulator
                mainHandler.postDelayed(watchdog, expectedDurationMs)
            } else {
                _deviceIsSpeaking.value = false
                utteranceCallbacks.remove(utteranceId)
                val failMsg = "Device TTS returned ERROR ($result)"
                _lastPlaybackStatus.value = failMsg
                _statusNotice.value = "Android TTS rejected playback (code: $result)"
                onError?.invoke(failMsg)
            }
        } catch (e: Exception) {
            _deviceIsSpeaking.value = false
            val failMsg = "Device TTS exception: ${e.message}"
            _lastPlaybackStatus.value = failMsg
            onError?.invoke(failMsg)
        }
    }

    private fun resolveOptimalLocale(text: String, languageCode: String): Locale {
        if (hasDevanagari(text)) {
            return Locale.forLanguageTag("hi-IN")
        }

        return when (languageCode.lowercase()) {
            "hindi", "hi" -> Locale.forLanguageTag("hi-IN")
            "hinglish" -> {
                val indianEnglish = Locale.forLanguageTag("en-IN")
                if (tts?.isLanguageAvailable(indianEnglish) == TextToSpeech.LANG_AVAILABLE) {
                    indianEnglish
                } else {
                    Locale.forLanguageTag("hi-IN")
                }
            }
            "spanish", "es" -> Locale.forLanguageTag("es-ES")
            "french", "fr" -> Locale.FRENCH
            "german", "de" -> Locale.GERMAN
            "japanese", "ja" -> Locale.JAPANESE
            else -> Locale.US
        }
    }

    fun stop() {
        mainHandler.post {
            try {
                neuralProvider.stop()
                tts?.stop()
            } catch (_: Exception) {}
            _deviceIsSpeaking.value = false
            utteranceCallbacks.values.forEach { it.watchdog?.let { w -> mainHandler.removeCallbacks(w) } }
            utteranceCallbacks.clear()
        }
    }

    fun shutdown() {
        try {
            initTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            initTimeoutRunnable = null
            stop()
            neuralProvider.shutdown()
            tts?.shutdown()
        } catch (_: Exception) {}
        tts = null
        isInitialized = false
    }
}
