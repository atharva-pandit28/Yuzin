package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.MemoryItem
import com.example.data.model.PersonalityProfile
import com.example.data.model.Preset
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.speech.SpeechRecognitionService
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.TextToSpeechService
import com.example.domain.speech.TtsEngineMode
import com.example.ui.components.OrbState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TestButtonPhase {
    IDLE,
    REQUESTING,
    STARTED,
    DONE,
    ERROR
}

data class ButtonTestStatus(
    val phase: TestButtonPhase = TestButtonPhase.IDLE,
    val message: String = ""
)

@OptIn(ExperimentalCoroutinesApi::class)
class YuzinViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    val repository = YuzinRepository(database)

    val geminiService = GeminiApiService()
    private val conversationEngine = ConversationEngine(geminiService)

    val speechService = SpeechRecognitionService(application)
    val ttsService = TextToSpeechService(application)

    // User Profile
    val userProfile: StateFlow<UserProfile> = repository.userProfile
        .map { it ?: UserProfile() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserProfile())

    // Personality (derived from profile)
    val personality: StateFlow<PersonalityProfile> = userProfile
        .map { it.toPersonalityProfile() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PersonalityProfile())

    // Active session
    private val _currentSessionId = MutableStateFlow<String>("")
    val currentSessionId: StateFlow<String> = _currentSessionId.asStateFlow()

    // Sessions list
    val allSessions: StateFlow<List<ConversationSession>> = repository.allSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Messages for current session
    val messages: StateFlow<List<ConversationMessage>> = _currentSessionId
        .flatMapLatest { sessionId ->
            if (sessionId.isBlank()) flowOf(emptyList())
            else repository.getMessagesForSession(sessionId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Memories
    val memories: StateFlow<List<MemoryItem>> = repository.allMemories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Thinking / Generation state
    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    // Audio level
    val audioLevel = speechService.state.map {
        if (it is SpeechRecognitionState.Listening) it.rmsDb else 0f
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0f)

    // Orb State (calculated)
    val orbState: StateFlow<OrbState> = combine(
        speechService.state,
        _isThinking,
        ttsService.isSpeaking,
        _errorMessage
    ) { speechState, thinking, speaking, error ->
        when {
            speechState is SpeechRecognitionState.Listening -> OrbState.LISTENING
            thinking -> OrbState.THINKING
            speaking -> OrbState.SPEAKING
            error != null -> OrbState.ERROR
            else -> OrbState.IDLE
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, OrbState.IDLE)

    init {
        // Initialize default session and first profile
        viewModelScope.launch {
            repository.getUserProfileSync()
            val sessions = repository.allSessions.first()
            if (sessions.isNotEmpty()) {
                _currentSessionId.value = sessions.first().sessionId
            } else {
                val newId = repository.createNewSession("First Conversation")
                _currentSessionId.value = newId
            }
        }

        // Listen for speech recognition transcript
        viewModelScope.launch {
            speechService.state.collect { state ->
                when (state) {
                    is SpeechRecognitionState.Success -> {
                        sendMessage(state.transcript)
                        speechService.resetState()
                    }
                    is SpeechRecognitionState.Error -> {
                        _errorMessage.value = state.message
                    }
                    else -> {}
                }
            }
        }

        // Sync TTS engine mode with user profile
        viewModelScope.launch {
            userProfile.collect { profile ->
                val mode = if (profile.ttsEngineMode == "DEVICE_SYSTEM") {
                    TtsEngineMode.DEVICE_SYSTEM
                } else {
                    TtsEngineMode.NEURAL_CLOUD
                }
                ttsService.setEngineMode(mode)
            }
        }
    }

    fun sendMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        val sessionId = _currentSessionId.value.ifBlank { return }

        viewModelScope.launch {
            _errorMessage.value = null
            // Interrupt if currently speaking
            ttsService.stop()

            // 1. Save user message to database
            repository.insertMessage(sessionId = sessionId, sender = "user", text = trimmed)

            val profile = userProfile.value

            // Pattern learning: update adaptive message counters and pacing silently
            val wordCount = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }.size
            var shortCount = profile.inferredShortMessageCount
            var longCount = profile.inferredLongMessageCount
            var hindiCount = profile.inferredHindiCount
            var englishCount = profile.inferredEnglishCount
            var newPacing = profile.adaptivePacing

            if (wordCount <= 5) {
                shortCount++
            } else if (wordCount >= 20) {
                longCount++
            }

            val hasHindiChars = trimmed.any { it in '\u0900'..'\u097F' }
            if (hasHindiChars) {
                hindiCount++
            } else {
                englishCount++
            }

            if (shortCount >= 5 && newPacing != "Concise") {
                newPacing = "Concise"
            } else if (longCount >= 5 && newPacing != "In-Depth") {
                newPacing = "In-Depth"
            }

            if (shortCount != profile.inferredShortMessageCount ||
                longCount != profile.inferredLongMessageCount ||
                hindiCount != profile.inferredHindiCount ||
                englishCount != profile.inferredEnglishCount ||
                newPacing != profile.adaptivePacing
            ) {
                repository.saveUserProfile(
                    profile.copy(
                        inferredShortMessageCount = shortCount,
                        inferredLongMessageCount = longCount,
                        inferredHindiCount = hindiCount,
                        inferredEnglishCount = englishCount,
                        adaptivePacing = newPacing
                    )
                )
            }

            // 2. Query Conversation Engine
            _isThinking.value = true
            val currentPersonality = personality.value
            val currentMemories = memories.value
            val recent = repository.getRecentMessagesSync(sessionId)

            val aiResponse = conversationEngine.getResponse(
                userMessage = trimmed,
                profile = profile,
                personality = currentPersonality,
                memories = currentMemories,
                recentMessages = recent
            )

            _isThinking.value = false

            // 3. Save AI reply
            val memoryNote = if (aiResponse.extractedMemory != null) {
                "${aiResponse.extractedMemory.first}: ${aiResponse.extractedMemory.second}"
            } else ""

            repository.insertMessage(
                sessionId = sessionId,
                sender = "yuzin",
                text = aiResponse.replyText,
                memoryExtracted = memoryNote
            )

            // 4. Save learned memory to Room
            if (aiResponse.extractedMemory != null && profile.memoryEnabled) {
                repository.addMemory(
                    MemoryItem(
                        category = aiResponse.extractedMemory.first,
                        content = aiResponse.extractedMemory.second,
                        confidence = "Inferred",
                        sourceContext = "Learned during chat: \"$trimmed\""
                    )
                )
            }

            // 5. Spoken response playback
            if (profile.spokenResponseEnabled && profile.autoSpeakResponse) {
                ttsService.speak(
                    text = aiResponse.replyText,
                    speed = profile.speakingSpeed,
                    pitch = profile.speakingPitch,
                    voiceName = profile.voiceName,
                    voiceGender = profile.voiceGender,
                    languageCode = profile.primaryLanguage
                )
            }
        }
    }

    fun resolveLanguageLocaleCode(lang: String): String {
        return when (lang.lowercase()) {
            "hindi", "hi" -> "hi-IN"
            "hinglish" -> "hi-IN"
            "spanish", "es" -> "es-ES"
            "french", "fr" -> "fr-FR"
            "german", "de" -> "de-DE"
            "japanese", "ja" -> "ja-JP"
            else -> "en-US"
        }
    }

    fun startVoiceInput() {
        _errorMessage.value = null
        if (ttsService.isSpeaking.value && userProfile.value.interruptWhileSpeaking) {
            ttsService.stop()
        }
        val localeCode = resolveLanguageLocaleCode(userProfile.value.primaryLanguage)
        speechService.startListening(languageLocale = localeCode)
    }

    fun stopVoiceInput() {
        speechService.stopListening()
    }

    fun toggleVoiceInput() {
        if (speechService.state.value is SpeechRecognitionState.Listening) {
            stopVoiceInput()
        } else if (ttsService.isSpeaking.value) {
            interruptSpeaking()
        } else {
            startVoiceInput()
        }
    }

    fun interruptSpeaking() {
        ttsService.stop()
    }

    fun replaySpeech(text: String) {
        val profile = userProfile.value
        ttsService.speak(
            text = text,
            speed = profile.speakingSpeed,
            pitch = profile.speakingPitch,
            voiceName = profile.voiceName,
            voiceGender = profile.voiceGender,
            languageCode = profile.primaryLanguage
        )
    }

    fun setTtsEngineMode(mode: TtsEngineMode) {
        ttsService.setEngineMode(mode)
        val current = userProfile.value
        updateProfile(current.copy(ttsEngineMode = mode.name))
    }

    private val _buttonTestStatuses = MutableStateFlow<Map<String, ButtonTestStatus>>(emptyMap())
    val buttonTestStatuses: StateFlow<Map<String, ButtonTestStatus>> = _buttonTestStatuses.asStateFlow()

    fun testAuditionButton(buttonId: String, text: String, forceEngineMode: TtsEngineMode) {
        val profile = userProfile.value
        _buttonTestStatuses.update {
            it + (buttonId to ButtonTestStatus(TestButtonPhase.REQUESTING, "Processing..."))
        }

        ttsService.speak(
            text = text,
            speed = profile.speakingSpeed,
            pitch = profile.speakingPitch,
            voiceName = profile.voiceName,
            voiceGender = profile.voiceGender,
            languageCode = profile.primaryLanguage,
            forceEngineMode = forceEngineMode,
            onStart = {
                _buttonTestStatuses.update {
                    it + (buttonId to ButtonTestStatus(TestButtonPhase.STARTED, "Speech started"))
                }
            },
            onDone = {
                _buttonTestStatuses.update {
                    it + (buttonId to ButtonTestStatus(TestButtonPhase.DONE, "Speech ended"))
                }
            },
            onError = { err ->
                _buttonTestStatuses.update {
                    it + (buttonId to ButtonTestStatus(TestButtonPhase.ERROR, err))
                }
            }
        )

        // Safety timeout watchdog to guarantee the UI never gets stuck on Processing
        viewModelScope.launch {
            kotlinx.coroutines.delay(6000L)
            val current = _buttonTestStatuses.value[buttonId]
            if (current != null && (current.phase == TestButtonPhase.REQUESTING || current.phase == TestButtonPhase.STARTED)) {
                _buttonTestStatuses.update {
                    it + (buttonId to ButtonTestStatus(TestButtonPhase.DONE, "Speech ended"))
                }
            }
        }
    }

    fun testVoice(sampleText: String? = null, forceEngineMode: TtsEngineMode? = null) {
        val profile = userProfile.value
        val yuzin = profile.aiNickname.ifBlank { "Yuzin" }
        val text = sampleText ?: "Hey, I'm $yuzin. This is my voice. What's on your mind?"
        testAuditionButton(
            buttonId = "onboarding_preview",
            text = text,
            forceEngineMode = forceEngineMode ?: ttsService.engineMode.value
        )
    }

    fun updateProfile(newProfile: UserProfile) {
        viewModelScope.launch {
            repository.saveUserProfile(newProfile)
        }
    }

    fun selectVoicePresentation(gender: String) {
        val current = userProfile.value
        val recommendedPitch = when (gender) {
            "Masculine" -> 0.85f
            "Feminine" -> 1.25f
            else -> 1.0f
        }
        val updated = current.copy(
            voiceGender = gender,
            speakingPitch = recommendedPitch
        )
        updateProfile(updated)
        testAuditionButton(
            buttonId = "onboarding_preview",
            text = "Voice updated to $gender presentation.",
            forceEngineMode = TtsEngineMode.DEVICE_SYSTEM
        )
    }

    fun selectSpecificVoice(voiceId: String, presentation: String) {
        val current = userProfile.value
        val updated = current.copy(
            voiceName = voiceId,
            voiceGender = presentation
        )
        updateProfile(updated)
        testVoice("Testing voice $presentation.")
    }

    fun selectLanguage(languageName: String) {
        val current = userProfile.value
        val updated = current.copy(primaryLanguage = languageName)
        updateProfile(updated)
    }

    fun applyPreset(preset: Preset) {
        val current = userProfile.value
        val p = preset.profile
        val updated = current.copy(
            currentPresetName = preset.name,
            humor = p.humor,
            sarcasm = p.sarcasm,
            darkHumor = p.darkHumor,
            directness = p.directness,
            debate = p.debate,
            emotionalSupport = p.emotionalSupport,
            verbosity = p.verbosity,
            formality = p.formality,
            curiosity = p.curiosity
        )
        updateProfile(updated)
    }

    fun updatePersonalitySlider(key: String, value: Float) {
        val current = userProfile.value
        val updated = when (key) {
            "humor" -> current.copy(humor = value, currentPresetName = "Custom Personality")
            "sarcasm" -> current.copy(sarcasm = value, currentPresetName = "Custom Personality")
            "darkHumor" -> current.copy(darkHumor = value, currentPresetName = "Custom Personality")
            "directness" -> current.copy(directness = value, currentPresetName = "Custom Personality")
            "debate" -> current.copy(debate = value, currentPresetName = "Custom Personality")
            "emotionalSupport" -> current.copy(emotionalSupport = value, currentPresetName = "Custom Personality")
            "verbosity" -> current.copy(verbosity = value, currentPresetName = "Custom Personality")
            "formality" -> current.copy(formality = value, currentPresetName = "Custom Personality")
            "curiosity" -> current.copy(curiosity = value, currentPresetName = "Custom Personality")
            else -> current
        }
        updateProfile(updated)
    }

    fun setAdaptivePacing(pacing: String) {
        val current = userProfile.value
        updateProfile(current.copy(adaptivePacing = pacing))
    }

    fun setConversationTone(tone: String) {
        val current = userProfile.value
        updateProfile(current.copy(conversationTone = tone))
    }

    fun setCodeSwitchingStyle(style: String) {
        val current = userProfile.value
        updateProfile(current.copy(codeSwitchingStyle = style))
    }

    fun addMemory(category: String, content: String, confidence: String = "Confirmed") {
        viewModelScope.launch {
            repository.addMemory(
                MemoryItem(
                    category = category,
                    content = content,
                    confidence = confidence,
                    sourceContext = "Manually added by user"
                )
            )
        }
    }

    fun updateMemory(memory: MemoryItem) {
        viewModelScope.launch {
            repository.updateMemory(memory)
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch {
            repository.deleteMemory(id)
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            repository.clearAllMemories()
        }
    }

    fun startNewChat(title: String = "New Conversation") {
        viewModelScope.launch {
            val newId = repository.createNewSession(title)
            _currentSessionId.value = newId
        }
    }

    fun selectSession(sessionId: String) {
        _currentSessionId.value = sessionId
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
            if (_currentSessionId.value == sessionId) {
                val remaining = repository.allSessions.first()
                if (remaining.isNotEmpty()) {
                    _currentSessionId.value = remaining.first().sessionId
                } else {
                    val newId = repository.createNewSession()
                    _currentSessionId.value = newId
                }
            }
        }
    }

    fun clearCurrentChat() {
        val sessionId = _currentSessionId.value
        if (sessionId.isNotBlank()) {
            viewModelScope.launch {
                repository.clearCurrentSessionMessages(sessionId)
            }
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            repository.clearAllData()
            val newId = repository.createNewSession()
            _currentSessionId.value = newId
        }
    }

    fun completeOnboarding() {
        updateProfile(userProfile.value.copy(isOnboardingCompleted = true))
    }

    fun clearErrorMessage() {
        _errorMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        speechService.stopListening()
        ttsService.shutdown()
    }
}
