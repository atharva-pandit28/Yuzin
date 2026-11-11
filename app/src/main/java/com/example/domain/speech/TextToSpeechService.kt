package com.example.domain.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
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

    private val _lastPlaybackStatus = MutableStateFlow("Ready for voice output")
    val lastPlaybackStatus: StateFlow<String> = _lastPlaybackStatus.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null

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

    // Queue for speech requested before initialization finishes
    private data class QueuedSpeech(
        val text: String,
        val speed: Float,
        val pitch: Float,
        val voiceName: String,
        val voiceGender: String,
        val languageCode: String,
        val onStart: (() -> Unit)?,
        val onDone: (() -> Unit)?,
        val onError: ((String) -> Unit)?
    )
    private var pendingSpeechItem: QueuedSpeech? = null

    init {
        initializeTts()
    }

    fun setEngineMode(mode: TtsEngineMode) {
        _engineMode.value = mode
    }

    fun clearStatusNotice() {
        _statusNotice.value = null
    }

    fun hasNeuralApiKey(): Boolean = hasNeuralApiKeyStatic()

    companion object {
        fun hasNeuralApiKeyStatic(): Boolean {
            val key = getTtsApiKeyStatic()
            return key.isNotBlank() && key != "MY_GOOGLE_CLOUD_TTS_API_KEY" && key.length >= 30 && key.startsWith("AIza")
        }

        fun getTtsApiKeyStatic(): String {
            return try {
                val dedicatedField = try {
                    BuildConfig::class.java.getField("GOOGLE_CLOUD_TTS_API_KEY").get(null) as? String
                } catch (_: Exception) { null }

                val dedicatedKey = dedicatedField?.trim().orEmpty()
                if (dedicatedKey.isNotBlank() && dedicatedKey != "MY_GOOGLE_CLOUD_TTS_API_KEY" && dedicatedKey.length >= 30 && dedicatedKey.startsWith("AIza")) {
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

    /**
     * Initializes TextToSpeech using an asynchronous, fault-tolerant pattern.
     */
    fun initializeTts() {
        try {
            _engineInitState.value = TtsInitState.INITIALIZING
            _lastPlaybackStatus.value = "Initializing Android TextToSpeech..."

            tts = TextToSpeech(context) { status ->
                mainHandler.post {
                    if (status == TextToSpeech.SUCCESS) {
                        isInitialized = true
                        _engineInitState.value = TtsInitState.READY

                        try {
                            val def = tts?.defaultEngine ?: "Default"
                            _defaultEngine.value = def
                            val engines = tts?.engines?.map { it.name }.orEmpty()
                            _installedEngines.value = engines
                        } catch (_: Exception) {}

                        // Configure modern audio attributes using USAGE_MEDIA so playback uses standard phone speaker/media volume
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                            val audioAttributes = AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                            tts?.setAudioAttributes(audioAttributes)
                        }

                        // Check Indian English and Hindi support
                        checkHindiAvailability()
                        loadVoices()
                        setupListener()
                        _lastPlaybackStatus.value = "Device TTS ready (${_defaultEngine.value})"
                        onInitComplete?.invoke()

                        // Drain queued speech if user sent message during startup
                        pendingSpeechItem?.let { queued ->
                            pendingSpeechItem = null
                            speakDevice(
                                speechText = queued.text,
                                speed = queued.speed,
                                pitch = queued.pitch,
                                voiceName = queued.voiceName,
                                voiceGender = queued.voiceGender,
                                languageCode = queued.languageCode,
                                onStart = queued.onStart,
                                onDone = queued.onDone,
                                onError = queued.onError
                            )
                        }
                    } else {
                        isInitialized = false
                        _engineInitState.value = TtsInitState.FAILED
                        _lastPlaybackStatus.value = "Device TTS initialization error ($status)"
                        _statusNotice.value = "Android TextToSpeech engine returned status $status. Check device speech settings."
                        pendingSpeechItem?.onError?.invoke("TTS initialization failed ($status)")
                        pendingSpeechItem = null
                    }
                }
            }
        } catch (e: Exception) {
            isInitialized = false
            _engineInitState.value = TtsInitState.FAILED
            _lastPlaybackStatus.value = "Initialization exception: ${e.message}"
            _statusNotice.value = "TTS startup exception: ${e.message}"
            pendingSpeechItem?.onError?.invoke(e.message ?: "TTS exception")
            pendingSpeechItem = null
        }
    }

    private fun setupListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                mainHandler.post {
                    _deviceIsSpeaking.value = true
                    _lastPlaybackStatus.value = "Yuzin is speaking..."
                    utteranceId?.let { utteranceCallbacks[it]?.onStart?.invoke() }
                }
            }

            override fun onDone(utteranceId: String?) {
                mainHandler.post {
                    _deviceIsSpeaking.value = false
                    _lastPlaybackStatus.value = "Finished speaking"
                    abandonAudioFocus()
                    utteranceId?.let { id ->
                        val cb = utteranceCallbacks.remove(id)
                        cb?.watchdog?.let { mainHandler.removeCallbacks(it) }
                        cb?.onDone?.invoke()
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post {
                    _deviceIsSpeaking.value = false
                    _lastPlaybackStatus.value = "Playback error"
                    abandonAudioFocus()
                    utteranceId?.let { id ->
                        val cb = utteranceCallbacks.remove(id)
                        cb?.watchdog?.let { mainHandler.removeCallbacks(it) }
                        cb?.onError?.invoke("Playback error")
                    }
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                mainHandler.post {
                    _deviceIsSpeaking.value = false
                    val errorMsg = when (errorCode) {
                        TextToSpeech.ERROR_SYNTHESIS -> "Synthesis error"
                        TextToSpeech.ERROR_SERVICE -> "Service error"
                        TextToSpeech.ERROR_OUTPUT -> "Audio output error"
                        TextToSpeech.ERROR_NETWORK -> "Network required for high-quality voice"
                        TextToSpeech.ERROR_NETWORK_TIMEOUT -> "Network timeout"
                        TextToSpeech.ERROR_INVALID_REQUEST -> "Invalid speech request"
                        TextToSpeech.ERROR_NOT_INSTALLED_YET -> "Voice data not yet installed on device"
                        else -> "Playback error (code $errorCode)"
                    }
                    _lastPlaybackStatus.value = errorMsg
                    abandonAudioFocus()
                    utteranceId?.let { id ->
                        val cb = utteranceCallbacks.remove(id)
                        cb?.watchdog?.let { mainHandler.removeCallbacks(it) }
                        cb?.onError?.invoke(errorMsg)
                    }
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
                val nameLower = v.name.lowercase(Locale.ROOT)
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
            }.sortedWith(compareBy({ it.locale.language != "hi" && it.locale.country != "IN" }, { it.name }))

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

    /**
     * Sanitizes response text for natural speech cadence:
     * - Strips memory tags [MEMORY: ...]
     * - Strips markdown formatting (headers, bold, italics, bullets, code)
     * - Strips emojis and URLs
     * - Preserves punctuation for speech pacing
     */
    fun cleanTextForSpeech(raw: String): String {
        var text = raw

        // Remove memory tags [MEMORY: ...]
        text = text.replace(Regex("""\[MEMORY:\s*[^\]]+\]""", RegexOption.IGNORE_CASE), "")

        // Remove code blocks
        text = text.replace(Regex("""```[\s\S]*?```"""), "")

        // Remove inline code
        text = text.replace(Regex("""`([^`]+)`"""), "$1")

        // Remove markdown bold and italics: **text**, *text*, __text__, _text_
        text = text.replace(Regex("""\*{1,3}([^*]+)\*{1,3}"""), "$1")
        text = text.replace(Regex("""_{1,3}([^_]+)_{1,3}"""), "$1")

        // Remove markdown headers: # Header -> Header
        text = text.replace(Regex("""(?m)^#{1,6}\s*"""), "")

        // Remove bullet markers and list numbers
        text = text.replace(Regex("""(?m)^\s*[\*\-\•]\s+"""), "")
        text = text.replace(Regex("""(?m)^\s*\d+\.\s+"""), "")

        // Remove URLs
        text = text.replace(Regex("""https?://\S+"""), "")

        // Strip emojis
        text = text.replace(Regex("[\uD83C-\uDBFF\uDC00-\uDFFF]+"), "")

        // Collapse excess whitespace
        text = text.replace(Regex("""\s+"""), " ").trim()

        return text
    }

    fun hasDevanagari(text: String): Boolean {
        return text.any { it in '\u0900'..'\u097F' }
    }

    /**
     * Speaks the given text using the active voice engine.
     */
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
        if (speechText.isBlank()) {
            onError?.invoke("Empty speech text")
            return
        }

        // Stop any currently playing audio before beginning new utterance
        stop()

        val mode = forceEngineMode ?: _engineMode.value

        if (mode == TtsEngineMode.NEURAL_CLOUD && hasNeuralApiKey()) {
            scope.launch {
                _lastPlaybackStatus.value = "Requesting Cloud Neural2 voice..."
                neuralProvider.speak(
                    text = speechText,
                    voiceId = voiceName,
                    gender = voiceGender,
                    language = languageCode,
                    speakingRate = speed,
                    pitch = pitch,
                    onStart = {
                        _statusNotice.value = null
                        _lastPlaybackStatus.value = "Playing Neural2 audio"
                        onStart?.invoke()
                    },
                    onDone = {
                        _statusNotice.value = null
                        _lastPlaybackStatus.value = "Playback finished"
                        onDone?.invoke()
                    },
                    onError = { err ->
                        _statusNotice.value = "$err. Using device voice."
                        _lastPlaybackStatus.value = "Cloud voice unavailable, falling back to device"
                        speakDevice(speechText, speed, pitch, voiceName, voiceGender, languageCode, onStart, onDone, onError)
                    }
                )
            }
        } else {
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
        // If TTS is still initializing, queue this request so it speaks the moment it binds
        if (!isInitialized || tts == null) {
            _lastPlaybackStatus.value = "Queueing speech while TTS service binds..."
            pendingSpeechItem = QueuedSpeech(
                text = speechText,
                speed = speed,
                pitch = pitch,
                voiceName = voiceName,
                voiceGender = voiceGender,
                languageCode = languageCode,
                onStart = onStart,
                onDone = onDone,
                onError = onError
            )
            // If failed, trigger re-init attempt
            if (_engineInitState.value == TtsInitState.FAILED) {
                initializeTts()
            }
            return
        }

        try {
            requestAudioFocus()

            val targetLocale = resolveOptimalLocale(speechText, languageCode)

            val langAvailability = tts?.isLanguageAvailable(targetLocale)
            if (langAvailability != null && langAvailability >= TextToSpeech.LANG_AVAILABLE) {
                tts?.language = targetLocale
            } else {
                val langOnly = Locale.forLanguageTag(targetLocale.language)
                val langOnlyAvail = tts?.isLanguageAvailable(langOnly)
                if (langOnlyAvail != null && langOnlyAvail >= TextToSpeech.LANG_AVAILABLE) {
                    tts?.language = langOnly
                } else {
                    // Fall back to Indian English if Hindi is missing, or US English
                    val indianEnglish = Locale.forLanguageTag("en-IN")
                    val inAvail = tts?.isLanguageAvailable(indianEnglish)
                    if (inAvail != null && inAvail >= TextToSpeech.LANG_AVAILABLE) {
                        tts?.language = indianEnglish
                    } else {
                        tts?.language = Locale.US
                    }
                    if (targetLocale.language == "hi") {
                        _statusNotice.value = "Hindi voice pack not installed on this device. Speaking in English fallback."
                    }
                }
            }

            // Ensure media stream volume is audible on physical devices
            try {
                val cur = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                val max = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
                if (cur == 0 && max > 0) {
                    val target = (max * 0.75f).toInt().coerceAtLeast(2)
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                }
            } catch (_: Exception) {}

            // Select best matching voice, prioritizing locally installed voices
            var selectedVoice: Voice? = null
            val voices = tts?.voices ?: emptySet()
            val availableVoices = voices.filter { v ->
                !v.isNetworkConnectionRequired &&
                !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) ?: false)
            }.ifEmpty { voices.toList() }

            if (voiceName.isNotBlank()) {
                selectedVoice = availableVoices.find { it.name == voiceName }
            }

            if (selectedVoice == null) {
                val localeVoices = availableVoices.filter { it.locale.language == targetLocale.language }
                if (localeVoices.isNotEmpty()) {
                    selectedVoice = when (voiceGender) {
                        "Masculine" -> localeVoices.find { v ->
                            val n = v.name.lowercase(Locale.ROOT)
                            n.contains("male") || n.contains("#m") || n.contains("-hid-") || n.contains("-hia-")
                        } ?: localeVoices.firstOrNull()

                        "Feminine" -> localeVoices.find { v ->
                            val n = v.name.lowercase(Locale.ROOT)
                            n.contains("female") || n.contains("fem") || n.contains("#f") || n.contains("-hie-") || n.contains("-hic-")
                        } ?: localeVoices.firstOrNull()

                        else -> localeVoices.firstOrNull()
                    }
                }
            }

            if (selectedVoice != null) {
                try {
                    tts?.voice = selectedVoice
                } catch (_: Exception) {}
            }

            val finalPitch = pitch.coerceIn(0.6f, 1.6f)
            val finalSpeed = speed.coerceIn(0.6f, 1.6f)

            tts?.setSpeechRate(finalSpeed)
            tts?.setPitch(finalPitch)

            val utteranceId = "yuzin_${System.currentTimeMillis()}"
            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }

            // Generous fallback watchdog (e.g. 800ms per word + 15 seconds) so long answers are never cut off
            val wordCount = speechText.split(" ").size
            val expectedDurationMs = (wordCount * 800L) + 15000L

            val watchdog = Runnable {
                val cb = utteranceCallbacks.remove(utteranceId)
                if (cb != null) {
                    _deviceIsSpeaking.value = false
                    _lastPlaybackStatus.value = "Playback completed"
                    abandonAudioFocus()
                    cb.onDone?.invoke()
                }
            }

            utteranceCallbacks[utteranceId] = UtteranceCallbacks(onStart, onDone, onError, watchdog)

            val result = tts?.speak(speechText, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            if (result == TextToSpeech.SUCCESS) {
                _deviceIsSpeaking.value = true
                _lastPlaybackStatus.value = "Speaking: \"${speechText.take(40)}...\""
                mainHandler.postDelayed(watchdog, expectedDurationMs)
            } else {
                // If customized voice failed, attempt immediate retry with system default voice
                var recovered = false
                try {
                    tts?.voice = null
                    tts?.language = targetLocale
                    val retryResult = tts?.speak(speechText, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
                    if (retryResult == TextToSpeech.SUCCESS) {
                        recovered = true
                        _deviceIsSpeaking.value = true
                        _lastPlaybackStatus.value = "Speaking (system default): \"${speechText.take(40)}...\""
                        mainHandler.postDelayed(watchdog, expectedDurationMs)
                    }
                } catch (_: Exception) {}

                if (!recovered) {
                    _deviceIsSpeaking.value = false
                    abandonAudioFocus()
                    utteranceCallbacks.remove(utteranceId)
                    val failMsg = "Device TTS returned code $result"
                    _lastPlaybackStatus.value = failMsg
                    onError?.invoke(failMsg)
                }
            }
        } catch (e: Exception) {
            _deviceIsSpeaking.value = false
            abandonAudioFocus()
            val failMsg = "Device TTS exception: ${e.message}"
            _lastPlaybackStatus.value = failMsg
            onError?.invoke(failMsg)
        }
    }

    private fun resolveOptimalLocale(text: String, languageCode: String): Locale {
        // If the generated text contains Devanagari script, force Hindi locale
        if (hasDevanagari(text)) {
            return Locale.forLanguageTag("hi-IN")
        }

        return when (languageCode.lowercase(Locale.ROOT)) {
            "hindi", "hi" -> Locale.forLanguageTag("hi-IN")
            "hinglish" -> {
                // For Hinglish written in Latin characters, Indian English voice reads it far more naturally
                val indianEnglish = Locale.forLanguageTag("en-IN")
                val avail = tts?.isLanguageAvailable(indianEnglish)
                if (avail != null && avail >= TextToSpeech.LANG_AVAILABLE) {
                    indianEnglish
                } else {
                    Locale.forLanguageTag("hi-IN")
                }
            }
            "spanish", "es" -> Locale.forLanguageTag("es-ES")
            "french", "fr" -> Locale.FRENCH
            "german", "de" -> Locale.GERMAN
            "japanese", "ja" -> Locale.JAPANESE
            else -> {
                // Default English: prefer Indian English for authentic Indian companion cadence if available
                val indianEnglish = Locale.forLanguageTag("en-IN")
                if (tts?.isLanguageAvailable(indianEnglish) == TextToSpeech.LANG_AVAILABLE) {
                    indianEnglish
                } else {
                    Locale.US
                }
            }
        }
    }

    private fun requestAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val playbackAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(playbackAttributes)
                    .setOnAudioFocusChangeListener { focusChange ->
                        if (focusChange == AudioManager.AUDIOFOCUS_LOSS ||
                            focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            stop()
                        }
                    }
                    .build()
                audioFocusRequest?.let { audioManager?.requestAudioFocus(it) }
            } else {
                @Suppress("DEPRECATION")
                audioManager?.requestAudioFocus(
                    { focusChange ->
                        if (focusChange == AudioManager.AUDIOFOCUS_LOSS ||
                            focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            stop()
                        }
                    },
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (_: Exception) {}
    }

    private fun abandonAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager?.abandonAudioFocus(null)
            }
        } catch (_: Exception) {}
    }

    fun stop() {
        mainHandler.post {
            try {
                neuralProvider.stop()
                tts?.stop()
            } catch (_: Exception) {}
            _deviceIsSpeaking.value = false
            abandonAudioFocus()
            utteranceCallbacks.values.forEach { it.watchdog?.let { w -> mainHandler.removeCallbacks(w) } }
            utteranceCallbacks.clear()
        }
    }

    fun shutdown() {
        try {
            stop()
            neuralProvider.shutdown()
            tts?.shutdown()
        } catch (_: Exception) {}
        tts = null
        isInitialized = false
    }
}
