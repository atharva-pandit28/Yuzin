package com.example.domain.speech

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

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

interface TtsEngineAdapter {
    fun setAudioAttributes(attributes: AudioAttributes): Int
    fun setOnUtteranceProgressListener(listener: UtteranceProgressListener): Int
    fun isLanguageAvailable(locale: Locale): Int
    fun setLanguage(locale: Locale): Int
    fun getVoices(): Set<Voice>?
    fun setVoice(voice: Voice?): Int
    fun setSpeechRate(rate: Float): Int
    fun setPitch(pitch: Float): Int
    fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int
    fun isSpeaking(): Boolean
    fun stop(): Int
    fun shutdown()
    fun getDefaultEngine(): String?
    fun getEngines(): List<TextToSpeech.EngineInfo>
}

class AndroidTtsEngineAdapter(
    context: Context,
    listener: TextToSpeech.OnInitListener
) : TtsEngineAdapter {
    private val tts = TextToSpeech(context.applicationContext, listener)

    override fun setAudioAttributes(attributes: AudioAttributes): Int = tts.setAudioAttributes(attributes)
    override fun setOnUtteranceProgressListener(listener: UtteranceProgressListener): Int =
        tts.setOnUtteranceProgressListener(listener)

    override fun isLanguageAvailable(locale: Locale): Int = tts.isLanguageAvailable(locale)
    override fun setLanguage(locale: Locale): Int = tts.setLanguage(locale)
    override fun getVoices(): Set<Voice>? = try { tts.voices } catch (_: Exception) { null }
    override fun setVoice(voice: Voice?): Int {
        return if (voice != null) tts.setVoice(voice) else TextToSpeech.ERROR
    }

    override fun setSpeechRate(rate: Float): Int = tts.setSpeechRate(rate)
    override fun setPitch(pitch: Float): Int = tts.setPitch(pitch)
    override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int =
        tts.speak(text, queueMode, params, utteranceId)

    override fun isSpeaking(): Boolean = try { tts.isSpeaking } catch (_: Exception) { false }
    override fun stop(): Int = tts.stop()
    override fun shutdown() = tts.shutdown()
    override fun getDefaultEngine(): String? = try { tts.defaultEngine } catch (_: Exception) { null }
    override fun getEngines(): List<TextToSpeech.EngineInfo> = try { tts.engines ?: emptyList() } catch (_: Exception) { emptyList() }
}

class TextToSpeechService(
    private val context: Context,
    private val onInitComplete: (() -> Unit)? = null,
    private val ttsFactory: (Context, TextToSpeech.OnInitListener) -> TtsEngineAdapter = { ctx, listener ->
        AndroidTtsEngineAdapter(ctx, listener)
    }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tts: TtsEngineAdapter? = null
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

    private val _audioOutputRoute = MutableStateFlow("Phone Speaker")
    val audioOutputRoute: StateFlow<String> = _audioOutputRoute.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var initTimeoutRunnable: Runnable? = null
    private val initGeneration = AtomicLong(0L)
    private val utteranceCounter = AtomicLong(0L)
    private val speakSessionGenerator = AtomicLong(0L)
    @Volatile
    private var activeSpeakSessionId: Long = 0L

    private val _audioFocusState = MutableStateFlow("IDLE")
    val audioFocusState: StateFlow<String> = _audioFocusState.asStateFlow()

    private val _playbackTelemetry = MutableStateFlow(TtsPlaybackTelemetry())
    val playbackTelemetry: StateFlow<TtsPlaybackTelemetry> = _playbackTelemetry.asStateFlow()

    private var lastAutoSpokenKey: String? = null
    private var lastAutoSpokenAtMs: Long = 0L

    @Volatile
    var lastSpeechEndedAtMs: Long = 0L
        private set

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                _audioFocusState.value = "LOST"
                runOnMainImmediate {
                    _lastPlaybackStatus.value = "Speech paused by audio interruption"
                    stopInternal(clearPending = true, notifyDone = true, wasInterrupted = true)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (_deviceIsSpeaking.value || neuralProvider.isSpeaking.value) {
                    _audioFocusState.value = "SPEECH_TRANSIENT_FOCUS"
                }
            }
        }
    }

    private var noisyReceiverRegistered = false
    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                runOnMainImmediate {
                    if (_deviceIsSpeaking.value || neuralProvider.isSpeaking.value) {
                        _lastPlaybackStatus.value = "Headset disconnected — speech stopped"
                        stopInternal(clearPending = true, notifyDone = true, wasInterrupted = true)
                    }
                }
            }
        }
    }

    data class UtteranceCallbacks(
        val sessionId: Long = 0L,
        val isFirstChunk: Boolean = true,
        val isFinalChunk: Boolean = true,
        val onStart: (() -> Unit)? = null,
        val onDone: (() -> Unit)? = null,
        val onError: ((String) -> Unit)? = null,
        val startWatchdog: Runnable? = null,
        val completionWatchdog: Runnable? = null,
        var started: Boolean = false
    )

    private data class ActiveChunkSession(
        val sessionId: Long,
        val remainingChunks: ArrayDeque<String>,
        val targetLocale: Locale,
        val speed: Float,
        val pitch: Float,
        val totalChunks: Int,
        val onStart: (() -> Unit)?,
        val onDone: (() -> Unit)?,
        val onError: ((String) -> Unit)?
    )

    private var activeChunkSession: ActiveChunkSession? = null
    private val utteranceCallbacks = ConcurrentHashMap<String, UtteranceCallbacks>()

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

    private val _activeVoiceQualityLabel = MutableStateFlow("Auto (Best Available)")
    val activeVoiceQualityLabel: StateFlow<String> = _activeVoiceQualityLabel.asStateFlow()

    private data class QueuedSpeech(
        val text: String,
        val speed: Float,
        val pitch: Float,
        val voiceName: String,
        val voiceGender: String,
        val languageCode: String,
        val dedupeKey: String? = null,
        val onStart: (() -> Unit)?,
        val onDone: (() -> Unit)?,
        val onError: ((String) -> Unit)?
    )
    private var pendingSpeechItem: QueuedSpeech? = null

    init {
        registerNoisyReceiverSafely()
        initializeTts()
    }

    private fun runOnMainImmediate(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun registerNoisyReceiverSafely() {
        if (noisyReceiverRegistered) return
        try {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            ContextCompat.registerReceiver(
                context.applicationContext,
                becomingNoisyReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            noisyReceiverRegistered = true
        } catch (_: Exception) {}
    }

    private fun unregisterNoisyReceiverSafely() {
        if (!noisyReceiverRegistered) return
        try {
            context.applicationContext.unregisterReceiver(becomingNoisyReceiver)
        } catch (_: Exception) {}
        noisyReceiverRegistered = false
    }

    fun setEngineMode(mode: TtsEngineMode) {
        _engineMode.value = mode
    }

    fun clearStatusNotice() {
        _statusNotice.value = null
    }

    fun hasNeuralApiKey(): Boolean = hasNeuralApiKeyStatic()

    companion object {
        private val SPEECH_AUDIO_ATTRIBUTES: AudioAttributes by lazy {
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        }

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

        /**
         * Scores a system TTS voice by naturalness, fidelity, and local reliability.
         * Penalizes legacy/robotic engines (eSpeak, Pico, compact) and rewards neural/high-quality voices.
         */
        fun scoreVoiceNaturalness(voice: Voice): Int {
            var score = 0
            val nameLower = voice.name.lowercase(Locale.ROOT)

            score += when {
                voice.quality >= Voice.QUALITY_VERY_HIGH -> 120
                voice.quality >= Voice.QUALITY_HIGH -> 80
                voice.quality >= Voice.QUALITY_NORMAL -> 30
                else -> -40
            }

            if (nameLower.contains("neural") || nameLower.contains("wavenet") ||
                nameLower.contains("studio") || nameLower.contains("natural") ||
                nameLower.contains("journey")
            ) {
                score += 90
            }

            // Modern Google TTS parametric/neural identifiers (e.g. en-in-x-ena-local)
            if (nameLower.contains("-x-")) {
                score += 45
            }

            if (!voice.isNetworkConnectionRequired) {
                score += 60
            }

            if (nameLower.contains("espeak") || nameLower.contains("pico") ||
                nameLower.contains("compact") || nameLower.contains("robot") ||
                nameLower.contains("flite") || nameLower.contains("legacy")
            ) {
                score -= 150
            }

            return score
        }

        fun formatVoiceQualityLabel(voice: Voice?): String {
            if (voice == null) return "System Default"
            val nameLower = voice.name.lowercase(Locale.ROOT)
            val tier = when {
                nameLower.contains("neural") || nameLower.contains("wavenet") ||
                    nameLower.contains("studio") || nameLower.contains("natural") -> "Neural"
                voice.quality >= Voice.QUALITY_VERY_HIGH -> "Studio High"
                voice.quality >= Voice.QUALITY_HIGH -> "High Quality"
                voice.quality >= Voice.QUALITY_NORMAL -> "Standard"
                else -> "Basic"
            }
            val connectivity = if (voice.isNetworkConnectionRequired) "Network" else "Offline"
            val localeTag = voice.locale.toLanguageTag()
            return "$tier • $connectivity ($localeTag)"
        }

        /**
         * Splits long explanations into natural sentence/paragraph speech chunks for responsive
         * pacing when exceeding Android TTS input bounds.
         */
        fun splitIntoNaturalSpeechChunks(speechText: String, maxChunkChars: Int = 240): List<String> {
            val trimmed = speechText.trim()
            if (trimmed.isEmpty()) return emptyList()
            if (trimmed.length <= maxChunkChars) return listOf(trimmed)

            val chunks = mutableListOf<String>()
            val sentences = trimmed.split(Regex("""(?<=[.!?।])\s+"""))
            val current = StringBuilder()

            for (sentence in sentences) {
                val s = sentence.trim()
                if (s.isEmpty()) continue
                if (current.isEmpty()) {
                    if (s.length <= maxChunkChars) {
                        current.append(s)
                    } else {
                        // Break long single sentence at commas/clauses cleanly
                        val clauses = s.split(Regex("""(?<=[,;:])\s+"""))
                        for (clause in clauses) {
                            if (current.isEmpty()) {
                                current.append(clause)
                            } else if (current.length + 1 + clause.length <= maxChunkChars) {
                                current.append(' ').append(clause)
                            } else {
                                chunks.add(current.toString().trim())
                                current.setLength(0)
                                current.append(clause)
                            }
                        }
                    }
                } else if (current.length + 1 + s.length <= maxChunkChars) {
                    current.append(' ').append(s)
                } else {
                    chunks.add(current.toString().trim())
                    current.setLength(0)
                    current.append(s)
                }
            }
            if (current.isNotEmpty()) {
                chunks.add(current.toString().trim())
            }
            return chunks
        }

        /**
         * Selects the best available voice from a set of voices, preferring:
         * 1. Exact user-requested voice ID (if installed).
         * 2. Exact language + country match (e.g., en-IN over en-US).
         * 3. High-quality natural / neural / local voices ranked via [scoreVoiceNaturalness].
         * 4. Requested gender presentation (Masculine / Feminine / Neutral).
         */
        fun selectBestVoice(
            voices: Collection<Voice>,
            targetLocale: Locale,
            requestedVoiceName: String = "",
            voiceGender: String = "Neutral"
        ): Voice? {
            if (voices.isEmpty()) return null

            val installedVoices = voices.filter { v ->
                !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) ?: false)
            }.ifEmpty { voices.toList() }

            if (requestedVoiceName.isNotBlank()) {
                installedVoices.find { it.name == requestedVoiceName }?.let { return it }
            }

            val sameLanguage = installedVoices.filter {
                it.locale.language.equals(targetLocale.language, ignoreCase = true)
            }
            if (sameLanguage.isEmpty()) return null

            val exactCountry = if (targetLocale.country.isNotBlank()) {
                sameLanguage.filter { it.locale.country.equals(targetLocale.country, ignoreCase = true) }
                    .ifEmpty { sameLanguage }
            } else {
                sameLanguage
            }

            fun isMasculine(v: Voice): Boolean {
                val n = v.name.lowercase(Locale.ROOT)
                return (n.contains("male") && !n.contains("female")) ||
                    n.contains("#m") || n.contains("-hid-") || n.contains("-hia-") ||
                    n.contains("en-in-x-enc") || n.contains("en-in-x-ene")
            }

            fun isFeminine(v: Voice): Boolean {
                val n = v.name.lowercase(Locale.ROOT)
                return n.contains("female") || n.contains("fem") || n.contains("#f") ||
                    n.contains("-hie-") || n.contains("-hic-") ||
                    n.contains("en-in-x-ena") || n.contains("en-in-x-end")
            }

            val genderFiltered = when (voiceGender) {
                "Masculine" -> exactCountry.filter { isMasculine(it) }.ifEmpty { exactCountry }
                "Feminine" -> exactCountry.filter { isFeminine(it) }.ifEmpty { exactCountry }
                else -> exactCountry
            }

            return genderFiltered.sortedWith(
                compareByDescending<Voice> { scoreVoiceNaturalness(it) }
                    .thenBy { it.latency }
            ).firstOrNull()
        }
    }

    fun getTtsApiKey(): String = getTtsApiKeyStatic()

    /**
     * Initializes TextToSpeech using an asynchronous, fault-tolerant pattern.
     */
    fun initializeTts() {
        runOnMainImmediate {
            cancelInitTimeout()
            val gen = initGeneration.incrementAndGet()
            _engineInitState.value = TtsInitState.INITIALIZING
            _lastPlaybackStatus.value = "Initializing Android TextToSpeech..."

            // Clean up any previous instance
            try {
                tts?.shutdown()
            } catch (_: Exception) {}
            tts = null
            isInitialized = false

            // Timeout guard so a missing/broken system TTS binding never leaves pending speech stuck forever
            val timeout = Runnable {
                if (gen == initGeneration.get() && _engineInitState.value == TtsInitState.INITIALIZING) {
                    isInitialized = false
                    _engineInitState.value = TtsInitState.FAILED
                    _deviceIsSpeaking.value = false
                    _lastPlaybackStatus.value = "Device TTS initialization timed out"
                    _statusNotice.value = "Speech engine took too long to respond. Check Android Text-to-Speech settings."
                    val pending = pendingSpeechItem
                    pendingSpeechItem = null
                    pending?.onError?.invoke("TTS initialization timed out")
                }
            }
            initTimeoutRunnable = timeout
            mainHandler.postDelayed(timeout, 6000L)

            try {
                var createdAdapter: TtsEngineAdapter? = null
                var isConstructing = true

                fun completeInit(status: Int) {
                    runOnMainImmediate {
                        if (gen != initGeneration.get()) return@runOnMainImmediate
                        if (tts == null && createdAdapter != null) {
                            tts = createdAdapter
                        }
                        cancelInitTimeout()

                        if (status == TextToSpeech.SUCCESS) {
                            isInitialized = true
                            _engineInitState.value = TtsInitState.READY

                            try {
                                val def = tts?.getDefaultEngine() ?: "Default"
                                _defaultEngine.value = def
                                val engines = tts?.getEngines()?.map { it.name }.orEmpty()
                                _installedEngines.value = engines
                            } catch (_: Exception) {}

                            tts?.setAudioAttributes(SPEECH_AUDIO_ATTRIBUTES)

                            checkHindiAvailability()
                            loadVoices()
                            setupListener()
                            _lastPlaybackStatus.value = "Device TTS ready (${_defaultEngine.value})"
                            onInitComplete?.invoke()

                            val queued = pendingSpeechItem
                            pendingSpeechItem = null
                            if (queued != null) {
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
                            _deviceIsSpeaking.value = false
                            _lastPlaybackStatus.value = "Device TTS initialization error ($status)"
                            _statusNotice.value = "Speech engine failed to initialize (status $status). Check Android Text-to-Speech settings."
                            val pending = pendingSpeechItem
                            pendingSpeechItem = null
                            pending?.onError?.invoke("TTS initialization failed ($status)")
                        }
                    }
                }

                createdAdapter = ttsFactory(context) { status ->
                    if (isConstructing) {
                        mainHandler.post { completeInit(status) }
                    } else {
                        completeInit(status)
                    }
                }
                isConstructing = false
                if (tts == null) {
                    tts = createdAdapter
                }
            } catch (e: Exception) {
                cancelInitTimeout()
                isInitialized = false
                _engineInitState.value = TtsInitState.FAILED
                _deviceIsSpeaking.value = false
                _lastPlaybackStatus.value = "Initialization exception: ${e.message}"
                _statusNotice.value = "TTS startup error: ${e.message ?: "Unavailable"}"
                val pending = pendingSpeechItem
                pendingSpeechItem = null
                pending?.onError?.invoke(e.message ?: "TTS exception")
            }
        }
    }

    private fun cancelInitTimeout() {
        initTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        initTimeoutRunnable = null
    }

    private fun setupListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                runOnMainImmediate {
                    val cb = utteranceId?.let { utteranceCallbacks[it] } ?: return@runOnMainImmediate
                    if (cb.sessionId != activeSpeakSessionId) return@runOnMainImmediate
                    cb.started = true
                    cb.startWatchdog?.let { mainHandler.removeCallbacks(it) }
                    _deviceIsSpeaking.value = true
                    _lastPlaybackStatus.value = "Yuzin is speaking (${_audioOutputRoute.value})..."
                    if (cb.isFirstChunk) {
                        cb.onStart?.invoke()
                    }
                }
            }

            override fun onDone(utteranceId: String?) {
                runOnMainImmediate {
                    val cb = utteranceId?.let { utteranceCallbacks.remove(it) } ?: return@runOnMainImmediate
                    cb.startWatchdog?.let { mainHandler.removeCallbacks(it) }
                    cb.completionWatchdog?.let { mainHandler.removeCallbacks(it) }
                    if (cb.sessionId != activeSpeakSessionId) return@runOnMainImmediate

                    val session = activeChunkSession
                    if (!cb.isFinalChunk && session != null && session.sessionId == cb.sessionId && session.remainingChunks.isNotEmpty()) {
                        dispatchNextDeviceChunk(session)
                        return@runOnMainImmediate
                    }

                    activeChunkSession = null
                    _deviceIsSpeaking.value = false
                    _lastPlaybackStatus.value = "Finished speaking"
                    _playbackTelemetry.value = _playbackTelemetry.value.copy(
                        wasInterrupted = false,
                        lastOutcome = "COMPLETED"
                    )
                    abandonAudioFocus()
                    cb.onDone?.invoke()
                }
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                runOnMainImmediate {
                    val cb = utteranceId?.let { utteranceCallbacks.remove(it) } ?: return@runOnMainImmediate
                    cb.startWatchdog?.let { mainHandler.removeCallbacks(it) }
                    cb.completionWatchdog?.let { mainHandler.removeCallbacks(it) }
                    if (cb.sessionId != activeSpeakSessionId) return@runOnMainImmediate

                    activeChunkSession = null
                    _deviceIsSpeaking.value = false
                    _lastPlaybackStatus.value = if (interrupted) "Speech interrupted" else "Speech stopped"
                    _playbackTelemetry.value = _playbackTelemetry.value.copy(
                        wasInterrupted = interrupted,
                        lastOutcome = if (interrupted) "INTERRUPTED" else "STOPPED"
                    )
                    abandonAudioFocus()
                    cb.onDone?.invoke()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                runOnMainImmediate {
                    val cb = utteranceId?.let { utteranceCallbacks.remove(it) } ?: return@runOnMainImmediate
                    cb.startWatchdog?.let { mainHandler.removeCallbacks(it) }
                    cb.completionWatchdog?.let { mainHandler.removeCallbacks(it) }
                    if (cb.sessionId != activeSpeakSessionId) return@runOnMainImmediate

                    activeChunkSession = null
                    _deviceIsSpeaking.value = false
                    _lastPlaybackStatus.value = "Playback error"
                    _playbackTelemetry.value = _playbackTelemetry.value.copy(
                        wasInterrupted = false,
                        lastOutcome = "ERROR"
                    )
                    abandonAudioFocus()
                    cb.onError?.invoke("Playback error")
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                runOnMainImmediate {
                    val cb = utteranceId?.let { utteranceCallbacks.remove(it) } ?: return@runOnMainImmediate
                    cb.startWatchdog?.let { mainHandler.removeCallbacks(it) }
                    cb.completionWatchdog?.let { mainHandler.removeCallbacks(it) }
                    if (cb.sessionId != activeSpeakSessionId) return@runOnMainImmediate

                    activeChunkSession = null
                    _deviceIsSpeaking.value = false
                    val errorMsg = when (errorCode) {
                        TextToSpeech.ERROR_SYNTHESIS -> "Speech synthesis error"
                        TextToSpeech.ERROR_SERVICE -> "Speech service disconnected"
                        TextToSpeech.ERROR_OUTPUT -> "Audio output error"
                        TextToSpeech.ERROR_NETWORK -> "Network required for selected network voice"
                        TextToSpeech.ERROR_NETWORK_TIMEOUT -> "Network voice timeout"
                        TextToSpeech.ERROR_INVALID_REQUEST -> "Invalid speech request"
                        TextToSpeech.ERROR_NOT_INSTALLED_YET -> "Voice data not yet installed on device"
                        else -> "Playback error (code $errorCode)"
                    }
                    _lastPlaybackStatus.value = errorMsg
                    if (errorCode == TextToSpeech.ERROR_NOT_INSTALLED_YET) {
                        _statusNotice.value = "Voice data not yet installed. Download voice data in Android TTS settings."
                    }
                    _playbackTelemetry.value = _playbackTelemetry.value.copy(
                        wasInterrupted = false,
                        lastOutcome = "ERROR_$errorCode"
                    )
                    abandonAudioFocus()
                    cb.onError?.invoke(errorMsg)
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
            val voices = tts?.getVoices() ?: emptySet()
            val list = voices.filter { v ->
                !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) ?: false)
            }.map { v ->
                val nameLower = v.name.lowercase(Locale.ROOT)
                val presentation = when {
                    nameLower.contains("female") || nameLower.contains("fem") || nameLower.contains("#f") || nameLower.contains("-hie-") || nameLower.contains("-hic-") || nameLower.contains("en-in-x-ena") || nameLower.contains("en-in-x-end") -> "Feminine"
                    (nameLower.contains("male") && !nameLower.contains("female")) || nameLower.contains("#m") || nameLower.contains("-hid-") || nameLower.contains("-hia-") || nameLower.contains("en-in-x-enc") || nameLower.contains("en-in-x-ene") -> "Masculine"
                    else -> "Neutral"
                }
                val quality = when {
                    nameLower.contains("neural") || nameLower.contains("wavenet") || nameLower.contains("natural") -> "Neural"
                    v.quality >= Voice.QUALITY_VERY_HIGH -> "Studio"
                    v.quality >= Voice.QUALITY_HIGH || nameLower.contains("-x-") || nameLower.contains("high") -> "High"
                    else -> "Standard"
                }
                AvailableVoice(
                    id = v.name,
                    name = cleanVoiceDisplayName(v.name, v.locale, quality),
                    locale = v.locale,
                    presentation = presentation,
                    isNetworkRequired = v.isNetworkConnectionRequired,
                    quality = quality
                )
            }.sortedWith(
                compareBy<AvailableVoice> { it.locale.language != "en" && it.locale.language != "hi" }
                    .thenBy { it.locale.country != "IN" }
                    .thenByDescending { it.quality == "Neural" || it.quality == "Studio" }
                    .thenByDescending { it.quality == "High" }
                    .thenBy { it.name }
            )

            _availableVoices.value = list
            selectBestVoice(voices, Locale.forLanguageTag("en-IN"))?.let { best ->
                _activeVoiceQualityLabel.value = formatVoiceQualityLabel(best)
            }
        } catch (_: Exception) {}
    }

    private fun cleanVoiceDisplayName(rawName: String, locale: Locale, quality: String = "Standard"): String {
        val langName = locale.displayLanguage.ifBlank { locale.language }
        val country = locale.displayCountry
        val base = if (country.isNotBlank()) "$langName ($country)" else langName
        val shortId = rawName.substringAfterLast(":").substringAfterLast("#").take(10)
        return "$base • $quality ($shortId)"
    }

    /**
     * Sanitizes response text for natural speech cadence:
     * - Strips memory/system tags and URLs cleanly
     * - Converts headings and list lines into natural spoken pauses instead of run-on sentences
     * - Expands common spoken abbreviations & symbols (%, &, °C, km/s, e.g., i.e.)
     * - Preserves sentence and clause punctuation for natural TTS prosody
     */
    fun cleanTextForSpeech(raw: String): String {
        var text = raw.replace("\r\n", "\n")
        text = text.replace(Regex("""\[MEMORY:\s*[^\]]+\]""", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("""\[Research Notice:\s*[^\]]+\]""", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("""\[Verification Caveat:\s*[^\]]+\]""", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("""\[Note:\s*[^\]]+\]""", RegexOption.IGNORE_CASE), "")
        // Strip citation indices / academic markers like [1], [2, 3], [Source 1], [Doc 2], 【1】
        text = text.replace(Regex("""\[\s*(?:(?:source|ref|citation|doc)\s*)?\d+(?:\s*,\s*\d+)*\s*]""", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("""【[^】]+】"""), "")
        text = text.replace(Regex("""```[\s\S]*?```"""), " Code snippet omitted. ")
        text = text.replace(Regex("""`([^`]+)`"""), "$1")
        text = text.replace(Regex("""\[([^\]]+)\]\((https?://[^\)]+)\)"""), "$1")
        text = text.replace(Regex("""~~([^~]+)~~"""), "$1")
        text = text.replace(Regex("""\*{1,3}([^*]+)\*{1,3}"""), "$1")
        text = text.replace(Regex("""_{1,3}([^_]+)_{1,3}"""), "$1")
        text = text.replace(Regex("""(?m)^>\s*"""), "")
        text = text.replace(Regex("""(?m)^[-*_]{3,}\s*$"""), "")
        text = text.replace(Regex("""(?m)^#{1,6}\s*(.+)$""")) { m ->
            val line = m.groupValues[1].trim()
            if (line.endsWith(".") || line.endsWith(":") || line.endsWith("?") || line.endsWith("!")) line else "$line."
        }
        text = text.replace(Regex("""(?m)^\s*[\*\-\•]\s+"""), "")
        text = text.replace(Regex("""(?m)^\s*\d+\.\s+"""), "")
        text = text.replace(Regex("""https?://\S+"""), "")
        text = text.replace(Regex("""\bwww\.\S+""", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("""\s*\|\s*"""), ", ")
        text = text.replace(Regex("[\uD83C-\uDBFF\uDC00-\uDFFF]+"), "")

        // Expand common written symbols and abbreviations for spoken naturalness
        text = text.replace(Regex("""\be\.g\.?,?\s*""", RegexOption.IGNORE_CASE), "for example, ")
        text = text.replace(Regex("""\bi\.e\.?,?\s*""", RegexOption.IGNORE_CASE), "that is, ")
        text = text.replace(Regex("""\bvs\.?\b""", RegexOption.IGNORE_CASE), "versus")
        text = text.replace(Regex("""\bapprox\.?\b""", RegexOption.IGNORE_CASE), "approximately")
        text = text.replace(Regex("""\betc\.?\b""", RegexOption.IGNORE_CASE), "etcetera")
        text = text.replace("°C", " degrees Celsius")
        text = text.replace("°F", " degrees Fahrenheit")
        text = text.replace(Regex("""(\d)\s*%"""), "$1 percent")
        text = text.replace(Regex("""₹\s*(\d+(?:[.,]\d+)?)"""), "$1 rupees")
        text = text.replace(Regex("""\s+&\s+"""), " and ")
        text = text.replace("km/h", "kilometers per hour")
        text = text.replace("km/s", "kilometers per second")

        // Preserve natural pauses at line breaks rather than smashing lines together
        text = text.replace(Regex("""([.!?।:])\s*\n+"""), "$1 ")
        text = text.replace(Regex("""\n{2,}"""), ". ")
        text = text.replace(Regex("""\n+"""), ", ")
        text = text.replace(Regex("""\s*,\s*\."""), ".")
        text = text.replace(Regex("""\s{2,}"""), " ").trim()
        return text
    }

    fun hasDevanagari(text: String): Boolean {
        return text.any { it in '\u0900'..'\u097F' }
    }

    /**
     * Speaks the given text using the active voice engine.
     * Runs synchronously on the main thread when already on it so stopping prior playback
     * never races with starting the new utterance.
     */
    fun speak(
        text: String,
        speed: Float = 1.0f,
        pitch: Float = 1.0f,
        voiceName: String = "",
        voiceGender: String = "Neutral",
        languageCode: String = "English",
        forceEngineMode: TtsEngineMode? = null,
        dedupeKey: String? = null,
        onStart: (() -> Unit)? = null,
        onDone: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        val speechText = cleanTextForSpeech(text)
        if (speechText.isBlank()) {
            _deviceIsSpeaking.value = false
            onError?.invoke("Empty speech text")
            return
        }

        runOnMainImmediate {
            val nowMs = android.os.SystemClock.elapsedRealtime()
            if (dedupeKey != null &&
                dedupeKey == lastAutoSpokenKey &&
                (nowMs - lastAutoSpokenAtMs) in 0L..4000L
            ) {
                return@runOnMainImmediate
            }
            if (dedupeKey != null) {
                lastAutoSpokenKey = dedupeKey
                lastAutoSpokenAtMs = nowMs
            }

            // Synchronously halt any previous playback BEFORE starting the new utterance
            stopInternal(clearPending = true, notifyDone = false)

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
                            _playbackTelemetry.value = TtsPlaybackTelemetry(
                                lastLocale = languageCode,
                                chunkCount = 1,
                                wasInterrupted = false,
                                lastOutcome = "SPEAKING"
                            )
                            onStart?.invoke()
                        },
                        onDone = {
                            _statusNotice.value = null
                            _lastPlaybackStatus.value = "Playback finished"
                            _playbackTelemetry.value = _playbackTelemetry.value.copy(
                                wasInterrupted = false,
                                lastOutcome = "COMPLETED"
                            )
                            onDone?.invoke()
                        },
                        onError = { err ->
                            _statusNotice.value = "$err. Using device voice."
                            _lastPlaybackStatus.value = "Cloud voice unavailable, using device voice"
                            speakDevice(speechText, speed, pitch, voiceName, voiceGender, languageCode, onStart, onDone, onError)
                        }
                    )
                }
            } else {
                speakDevice(speechText, speed, pitch, voiceName, voiceGender, languageCode, onStart, onDone, onError)
            }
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
        if (!isInitialized || tts == null) {
            if (_engineInitState.value == TtsInitState.FAILED) {
                _lastPlaybackStatus.value = "Retrying TTS initialization..."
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
                initializeTts()
            } else {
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
            }
            return
        }

        try {
            updateAudioOutputRoute()
            requestAudioFocus()

            val targetLocale = resolveOptimalLocale(speechText, languageCode)
            val langResult = applyLanguageWithFallback(targetLocale)
            if (!langResult) {
                _deviceIsSpeaking.value = false
                abandonAudioFocus()
                val msg = "No compatible speech voice data installed on this device."
                _lastPlaybackStatus.value = msg
                _statusNotice.value = "$msg Open Android TTS settings to download voice data."
                _playbackTelemetry.value = TtsPlaybackTelemetry(
                    lastLocale = targetLocale.toLanguageTag(),
                    chunkCount = 0,
                    wasInterrupted = false,
                    lastOutcome = "LANG_UNAVAILABLE"
                )
                onError?.invoke(msg)
                return
            }

            // Warn politely without forcibly overriding user's muted media volume
            try {
                val cur = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 1
                if (cur == 0) {
                    _statusNotice.value = "Media volume is muted. Raise volume to hear Yuzin speak."
                }
            } catch (_: Exception) {}

            val voices = tts?.getVoices() ?: emptySet()
            val selectedVoice = selectBestVoice(
                voices = voices,
                targetLocale = targetLocale,
                requestedVoiceName = voiceName,
                voiceGender = voiceGender
            )
            if (selectedVoice != null) {
                try {
                    tts?.setVoice(selectedVoice)
                } catch (_: Exception) {}
                _activeVoiceQualityLabel.value = formatVoiceQualityLabel(selectedVoice)
            } else {
                _activeVoiceQualityLabel.value = "System Default (${targetLocale.toLanguageTag()})"
            }

            // Constrain pitch tightly to natural human range (avoid robotic formant shifting)
            val finalPitch = pitch.coerceIn(0.90f, 1.12f)
            val finalSpeed = speed.coerceIn(0.70f, 1.50f)
            tts?.setSpeechRate(finalSpeed)
            tts?.setPitch(finalPitch)

            val chunks = splitIntoNaturalSpeechChunks(speechText, maxChunkChars = 320)
                .ifEmpty { listOf(speechText) }
            val sessionId = speakSessionGenerator.incrementAndGet()
            activeSpeakSessionId = sessionId

            val session = ActiveChunkSession(
                sessionId = sessionId,
                remainingChunks = ArrayDeque(chunks),
                targetLocale = targetLocale,
                speed = finalSpeed,
                pitch = finalPitch,
                totalChunks = chunks.size,
                onStart = onStart,
                onDone = onDone,
                onError = onError
            )
            activeChunkSession = session
            _playbackTelemetry.value = TtsPlaybackTelemetry(
                lastLocale = targetLocale.toLanguageTag(),
                chunkCount = chunks.size,
                wasInterrupted = false,
                lastOutcome = "SPEAKING"
            )
            dispatchNextDeviceChunk(session, isFirstChunk = true)
        } catch (e: Exception) {
            activeChunkSession = null
            _deviceIsSpeaking.value = false
            abandonAudioFocus()
            val failMsg = "Device TTS exception: ${e.message}"
            _lastPlaybackStatus.value = failMsg
            _playbackTelemetry.value = _playbackTelemetry.value.copy(lastOutcome = "EXCEPTION")
            onError?.invoke(failMsg)
        }
    }

    private fun dispatchNextDeviceChunk(session: ActiveChunkSession, isFirstChunk: Boolean = false) {
        if (session.sessionId != activeSpeakSessionId || session.remainingChunks.isEmpty()) {
            return
        }
        val chunkText = session.remainingChunks.removeFirst()
        val isFinalChunk = session.remainingChunks.isEmpty()
        val utteranceId = "yuzin_${utteranceCounter.incrementAndGet()}"
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }

        val wordCount = chunkText.split(" ").size.coerceAtLeast(1)
        val expectedDurationMs = (wordCount * 850L) + 15000L

        val startWatchdog = Runnable {
            val cb = utteranceCallbacks[utteranceId]
            if (cb != null && cb.sessionId == activeSpeakSessionId && !cb.started && tts?.isSpeaking() != true) {
                utteranceCallbacks.remove(utteranceId)
                cb.completionWatchdog?.let { mainHandler.removeCallbacks(it) }
                activeChunkSession = null
                _deviceIsSpeaking.value = false
                abandonAudioFocus()
                val msg = "Speech engine did not start audio playback."
                _lastPlaybackStatus.value = msg
                _playbackTelemetry.value = _playbackTelemetry.value.copy(lastOutcome = "START_TIMEOUT")
                cb.onError?.invoke(msg)
            }
        }

        val completionWatchdog = Runnable {
            val cb = utteranceCallbacks.remove(utteranceId)
            if (cb != null && cb.sessionId == activeSpeakSessionId) {
                cb.startWatchdog?.let { mainHandler.removeCallbacks(it) }
                if (!cb.isFinalChunk && session.remainingChunks.isNotEmpty()) {
                    dispatchNextDeviceChunk(session, isFirstChunk = false)
                } else {
                    activeChunkSession = null
                    _deviceIsSpeaking.value = false
                    _lastPlaybackStatus.value = "Playback completed"
                    _playbackTelemetry.value = _playbackTelemetry.value.copy(lastOutcome = "COMPLETED")
                    abandonAudioFocus()
                    cb.onDone?.invoke()
                }
            }
        }

        utteranceCallbacks[utteranceId] = UtteranceCallbacks(
            sessionId = session.sessionId,
            isFirstChunk = isFirstChunk,
            isFinalChunk = isFinalChunk,
            onStart = session.onStart,
            onDone = session.onDone,
            onError = session.onError,
            startWatchdog = startWatchdog,
            completionWatchdog = completionWatchdog
        )

        val queueMode = if (isFirstChunk) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val result = tts?.speak(chunkText, queueMode, params, utteranceId)
        if (result == TextToSpeech.SUCCESS) {
            _deviceIsSpeaking.value = true
            _lastPlaybackStatus.value = "Speaking (${_audioOutputRoute.value}): \"${chunkText.take(40)}...\""
            mainHandler.postDelayed(startWatchdog, 4500L)
            mainHandler.postDelayed(completionWatchdog, expectedDurationMs)
        } else {
            // Retry once with engine default voice for the target locale
            var recovered = false
            try {
                tts?.setLanguage(session.targetLocale)
                val retryResult = tts?.speak(chunkText, queueMode, params, utteranceId)
                if (retryResult == TextToSpeech.SUCCESS) {
                    recovered = true
                    _deviceIsSpeaking.value = true
                    _lastPlaybackStatus.value = "Speaking: \"${chunkText.take(40)}...\""
                    mainHandler.postDelayed(startWatchdog, 4500L)
                    mainHandler.postDelayed(completionWatchdog, expectedDurationMs)
                }
            } catch (_: Exception) {}

            if (!recovered) {
                val cb = utteranceCallbacks.remove(utteranceId)
                cb?.startWatchdog?.let { mainHandler.removeCallbacks(it) }
                cb?.completionWatchdog?.let { mainHandler.removeCallbacks(it) }
                activeChunkSession = null
                _deviceIsSpeaking.value = false
                abandonAudioFocus()
                val failMsg = "Device TTS returned error code $result"
                _lastPlaybackStatus.value = failMsg
                _playbackTelemetry.value = _playbackTelemetry.value.copy(lastOutcome = "ERROR_$result")
                session.onError?.invoke(failMsg)
            }
        }
    }

    private fun applyLanguageWithFallback(targetLocale: Locale): Boolean {
        val engine = tts ?: return false
        val primaryAvail = engine.isLanguageAvailable(targetLocale)
        if (primaryAvail >= TextToSpeech.LANG_AVAILABLE) {
            engine.setLanguage(targetLocale)
            return true
        }

        val langOnly = Locale.forLanguageTag(targetLocale.language)
        if (engine.isLanguageAvailable(langOnly) >= TextToSpeech.LANG_AVAILABLE) {
            engine.setLanguage(langOnly)
            return true
        }

        if (targetLocale.language == "hi") {
            _hindiVoiceStatus.value = if (primaryAvail == TextToSpeech.LANG_MISSING_DATA) {
                HindiVoiceAvailability.MISSING_DATA
            } else {
                HindiVoiceAvailability.NOT_SUPPORTED
            }
            _statusNotice.value = "Hindi voice pack is missing on this device. Falling back to English voice."
        }

        val indianEnglish = Locale.forLanguageTag("en-IN")
        if (engine.isLanguageAvailable(indianEnglish) >= TextToSpeech.LANG_AVAILABLE) {
            engine.setLanguage(indianEnglish)
            return true
        }

        if (engine.isLanguageAvailable(Locale.US) >= TextToSpeech.LANG_AVAILABLE) {
            engine.setLanguage(Locale.US)
            return true
        }

        if (engine.isLanguageAvailable(Locale.ENGLISH) >= TextToSpeech.LANG_AVAILABLE) {
            engine.setLanguage(Locale.ENGLISH)
            return true
        }

        return false
    }

    fun resolveOptimalLocale(text: String, languageCode: String): Locale {
        if (hasDevanagari(text)) {
            return Locale.forLanguageTag("hi-IN")
        }

        val indianEnglish = Locale.forLanguageTag("en-IN")
        val hasIndianEnglish = (tts?.isLanguageAvailable(indianEnglish) ?: TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE

        return when (languageCode.lowercase(Locale.ROOT)) {
            "hindi", "hi" -> Locale.forLanguageTag("hi-IN")
            "hinglish" -> if (hasIndianEnglish) indianEnglish else Locale.forLanguageTag("hi-IN")
            "spanish", "es" -> Locale.forLanguageTag("es-ES")
            "french", "fr" -> Locale.FRENCH
            "german", "de" -> Locale.GERMAN
            "japanese", "ja" -> Locale.JAPANESE
            else -> if (hasIndianEnglish) indianEnglish else Locale.US
        }
    }

    private fun updateAudioOutputRoute() {
        try {
            val devices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
            val route = when {
                devices.any {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
                } -> "Bluetooth Audio"
                devices.any {
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                } -> "Wired Headset"
                else -> "Phone Speaker"
            }
            _audioOutputRoute.value = route
        } catch (_: Exception) {
            _audioOutputRoute.value = "Phone Speaker"
        }
    }

    private fun requestAudioFocus() {
        try {
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(SPEECH_AUDIO_ATTRIBUTES)
                    .setOnAudioFocusChangeListener(focusChangeListener)
                    .build()
                audioFocusRequest = request
                audioManager?.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                audioManager?.requestAudioFocus(
                    focusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
            _audioFocusState.value = if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                "SPEECH_TRANSIENT_FOCUS"
            } else {
                "FOCUS_DENIED"
            }
        } catch (_: Exception) {}
    }

    private fun abandonAudioFocus() {
        try {
            if (_audioFocusState.value == "SPEECH_TRANSIENT_FOCUS" || _deviceIsSpeaking.value) {
                lastSpeechEndedAtMs = android.os.SystemClock.elapsedRealtime()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager?.abandonAudioFocus(focusChangeListener)
            }
            if (_audioFocusState.value != "IDLE") {
                _audioFocusState.value = "ABANDONED"
            }
        } catch (_: Exception) {}
    }

    fun stop() {
        runOnMainImmediate {
            stopInternal(clearPending = true, notifyDone = true, wasInterrupted = true)
        }
    }

    private fun stopInternal(clearPending: Boolean, notifyDone: Boolean, wasInterrupted: Boolean = false) {
        activeSpeakSessionId = speakSessionGenerator.incrementAndGet()
        activeChunkSession = null
        if (clearPending) {
            pendingSpeechItem = null
        }
        try {
            neuralProvider.stop()
            tts?.stop()
        } catch (_: Exception) {}
        if (_deviceIsSpeaking.value || neuralProvider.isSpeaking.value) {
            lastSpeechEndedAtMs = android.os.SystemClock.elapsedRealtime()
            if (wasInterrupted) {
                _playbackTelemetry.value = _playbackTelemetry.value.copy(
                    wasInterrupted = true,
                    lastOutcome = "INTERRUPTED"
                )
            }
        }
        _deviceIsSpeaking.value = false
        abandonAudioFocus()

        val callbacks = utteranceCallbacks.values.toList()
        utteranceCallbacks.clear()
        callbacks.forEach { cb ->
            cb.startWatchdog?.let { mainHandler.removeCallbacks(it) }
            cb.completionWatchdog?.let { mainHandler.removeCallbacks(it) }
            if (notifyDone) {
                cb.onDone?.invoke()
            }
        }
    }

    fun shutdown() {
        runOnMainImmediate {
            cancelInitTimeout()
            stopInternal(clearPending = true, notifyDone = false)
            unregisterNoisyReceiverSafely()
            try {
                neuralProvider.shutdown()
                tts?.shutdown()
            } catch (_: Exception) {}
            tts = null
            isInitialized = false
            scope.cancel()
        }
    }
}
