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

    val geminiService = GeminiApiService(application)
    private val conversationEngine = ConversationEngine(geminiService, application)

    private val _latestDiagnostic = MutableStateFlow<com.example.domain.ai.AiDiagnostic?>(null)
    val latestDiagnostic: StateFlow<com.example.domain.ai.AiDiagnostic?> = _latestDiagnostic.asStateFlow()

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

    // Notes
    val allNotes: StateFlow<List<com.example.data.model.UserNote>> = repository.allNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Tasks
    val allTasks: StateFlow<List<com.example.data.model.UserTask>> = repository.allTasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Action History
    val actionHistory: StateFlow<List<com.example.data.model.ActionHistoryItem>> = repository.allActionHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Phase 6: Scheduled Reminders
    val allReminders: StateFlow<List<com.example.data.model.ScheduledReminder>> = repository.allReminders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Pending confirmation action
    private val _pendingAction = MutableStateFlow<com.example.domain.action.ActionRequest?>(null)
    val pendingAction: StateFlow<com.example.domain.action.ActionRequest?> = _pendingAction.asStateFlow()

    // Thinking / Generation state
    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    // Message composer text state (persists across speech recognition & editing)
    private val _composerText = MutableStateFlow("")
    val composerText: StateFlow<String> = _composerText.asStateFlow()

    fun updateComposerText(text: String) {
        _composerText.value = text
    }

    fun clearError() {
        _errorMessage.value = null
    }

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
            error != null && !error.contains("catch that", true) && !error.contains("hear any speech", true) && !error.contains("speech", true) && !error.contains("louder", true) -> OrbState.ERROR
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

        // Listen for speech recognition transcript - populates composer for user review and editing
        viewModelScope.launch {
            speechService.state.collect { state ->
                when (state) {
                    is SpeechRecognitionState.Listening -> {
                        if (state.partialText.isNotBlank()) {
                            _composerText.value = state.partialText
                        }
                    }
                    is SpeechRecognitionState.Success -> {
                        _composerText.value = state.transcript
                        speechService.resetState()
                    }
                    is SpeechRecognitionState.Error -> {
                        _errorMessage.value = state.message
                        viewModelScope.launch {
                            kotlinx.coroutines.delay(3500L)
                            if (_errorMessage.value == state.message) {
                                _errorMessage.value = null
                            }
                        }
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

        // Listen for hands-free wake phrase activation events
        viewModelScope.launch {
            com.example.domain.wake.WakePhraseManager.wakeEvents.collect { event ->
                handleWakeActivation(event.trailingCommand)
            }
        }

        // Auto-start wake service if user previously opted in
        viewModelScope.launch {
            val initial = repository.getUserProfileSync()
            if (initial?.wakeWordEnabled == true) {
                com.example.domain.wake.WakePhraseManager.startWakeService(getApplication())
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

            // 1a. Handle response to pending confirmation action
            val currentPending = _pendingAction.value
            if (currentPending != null) {
                val lower = trimmed.lowercase()
                val isConfirm = listOf("confirm", "yes", "proceed", "haan", "theek hai", "करो", "sure", "do it", "ok").any { lower.contains(it) }
                val isCancel = listOf("cancel", "no", "don't", "mat karo", "रद्द करो", "stop", "nevermind").any { lower.contains(it) }

                if (isConfirm) {
                    confirmPendingAction()
                    return@launch
                } else if (isCancel) {
                    cancelPendingAction()
                    return@launch
                }
            }

            // 1b. Check if user prompt is a phone action command
            val actionRequest = com.example.domain.action.ActionParser.parseCommand(trimmed)
            if (actionRequest != null) {
                if (actionRequest.requiresConfirmation) {
                    _pendingAction.value = actionRequest
                    repository.recordAction(
                        com.example.data.model.ActionHistoryItem(
                            id = actionRequest.id,
                            actionType = actionRequest.actionType.name,
                            summary = actionRequest.summary,
                            parametersJson = actionRequest.parameters.toString(),
                            status = com.example.domain.action.ActionStatus.PENDING_CONFIRMATION.name,
                            resultMessage = "Awaiting user confirmation",
                            requiresConfirmation = true
                        )
                    )
                    val confirmPrompt = actionRequest.confirmationMessage ?: "I'm ready to perform this action: ${actionRequest.summary}. Should I proceed?"
                    repository.insertMessage(
                        sessionId = sessionId,
                        sender = "yuzin",
                        text = confirmPrompt
                    )
                    if (profile.spokenResponseEnabled && profile.autoSpeakResponse) {
                        ttsService.speak(
                            text = confirmPrompt,
                            speed = profile.speakingSpeed,
                            pitch = profile.speakingPitch,
                            voiceName = profile.voiceName,
                            voiceGender = profile.voiceGender,
                            languageCode = profile.primaryLanguage
                        )
                    }
                    return@launch
                } else {
                    // Non-destructive action - execute directly with immediate honest feedback
                    val execResult = com.example.domain.action.ActionExecutor.executeAction(
                        getApplication(),
                        actionRequest,
                        repository
                    )
                    val status = if (execResult.isSuccess) com.example.domain.action.ActionStatus.COMPLETED else com.example.domain.action.ActionStatus.FAILED
                    repository.recordAction(
                        com.example.data.model.ActionHistoryItem(
                            id = actionRequest.id,
                            actionType = actionRequest.actionType.name,
                            summary = actionRequest.summary,
                            parametersJson = actionRequest.parameters.toString(),
                            status = status.name,
                            resultMessage = execResult.message,
                            requiresConfirmation = false
                        )
                    )
                    val reply = if (execResult.isSuccess) {
                        execResult.message
                    } else {
                        "Action could not be completed: ${execResult.message}"
                    }
                    repository.insertMessage(
                        sessionId = sessionId,
                        sender = "yuzin",
                        text = reply
                    )
                    if (profile.spokenResponseEnabled && profile.autoSpeakResponse) {
                        ttsService.speak(
                            text = reply,
                            speed = profile.speakingSpeed,
                            pitch = profile.speakingPitch,
                            voiceName = profile.voiceName,
                            voiceGender = profile.voiceGender,
                            languageCode = profile.primaryLanguage
                        )
                    }
                    return@launch
                }
            }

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

            // 2. Intelligent Memory Formation from User Input (Confirmed facts, projects, style preferences)
            if (profile.memoryEnabled) {
                when (val result = com.example.domain.memory.MemoryFormationEngine.extractMemoryFromUserMessage(trimmed, memories.value)) {
                    is com.example.domain.memory.MemoryFormationResult.NewMemory -> {
                        repository.addMemory(result.memory)
                    }
                    is com.example.domain.memory.MemoryFormationResult.UpdateMemory -> {
                        repository.updateMemory(result.updated)
                    }
                    is com.example.domain.memory.MemoryFormationResult.Ignored -> {
                        // No explicit memory formed
                    }
                }
            }

            // 3. Query Conversation Engine with Contextual Memory Retrieval
            _isThinking.value = true
            val currentPersonality = personality.value
            val currentMemories = memories.value
            val recent = repository.getRecentMessagesSync(sessionId)

            val mode = when (profile.researchMode) {
                "ALWAYS" -> com.example.domain.research.ResearchMode.ALWAYS
                "OFF" -> com.example.domain.research.ResearchMode.OFF
                else -> com.example.domain.research.ResearchMode.AUTO
            }

            val aiResponse = conversationEngine.getResponse(
                userMessage = trimmed,
                profile = profile,
                personality = currentPersonality,
                memories = currentMemories,
                recentMessages = recent,
                researchMode = mode
            )

            _isThinking.value = false

            // 4. Save AI reply with research metadata
            val memoryNote = if (aiResponse.extractedMemory != null) {
                "${aiResponse.extractedMemory.first}: ${aiResponse.extractedMemory.second}"
            } else ""

            val sourcesJson = com.example.domain.research.ResearchSource.toJsonArray(aiResponse.sources)

            _latestDiagnostic.value = aiResponse.diagnostic

            repository.insertMessage(
                sessionId = sessionId,
                sender = "yuzin",
                text = aiResponse.replyText,
                memoryExtracted = memoryNote,
                isResearched = aiResponse.isResearched,
                researchSourcesJson = sourcesJson,
                researchStatus = aiResponse.researchStatus.name,
                isLiveGemini = aiResponse.isLiveGemini,
                aiDiagnosticJson = aiResponse.diagnostic.toJson()
            )

            // 5. Save model-inferred memory to Room if safe and enabled
            if (aiResponse.extractedMemory != null && profile.memoryEnabled) {
                val candidateContent = aiResponse.extractedMemory.second
                if (!com.example.domain.memory.MemoryPrivacyFilter.containsSensitiveData(candidateContent)) {
                    repository.addMemory(
                        MemoryItem(
                            category = aiResponse.extractedMemory.first,
                            content = candidateContent,
                            confidence = com.example.data.model.MemoryCertainty.INFERRED.displayName,
                            layer = aiResponse.extractedLayer,
                            sourceContext = "Learned during chat: \"$trimmed\""
                        )
                    )
                }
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
            "hinglish" -> "en-IN"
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

    fun stopSpeech() {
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

    fun handleWakeActivation(trailingCommand: String) {
        if (trailingCommand.isNotBlank()) {
            sendMessage(trailingCommand)
        } else {
            startVoiceInput()
        }
    }

    fun setConversationGear(gear: String) {
        val current = userProfile.value
        updateProfile(current.copy(conversationGear = gear))
    }

    fun setThemeMode(mode: String) {
        val current = userProfile.value
        updateProfile(current.copy(themeMode = mode))
    }

    fun setAiNickname(nickname: String) {
        val current = userProfile.value
        updateProfile(current.copy(aiNickname = nickname.trim()))
    }

    fun setWakeWordPhrase(phrase: String) {
        val current = userProfile.value
        updateProfile(current.copy(wakeWordPhrase = phrase.trim()))
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        val current = userProfile.value
        updateProfile(current.copy(wakeWordEnabled = enabled))
        if (enabled) {
            com.example.domain.wake.WakePhraseManager.startWakeService(getApplication())
        } else {
            com.example.domain.wake.WakePhraseManager.stopWakeService(getApplication())
        }
    }

    fun toggleSpokenResponse(enabled: Boolean) {
        val current = userProfile.value
        updateProfile(current.copy(spokenResponseEnabled = enabled))
        if (!enabled) {
            ttsService.stop()
        }
    }

    fun toggleAutoSpeakResponse(enabled: Boolean) {
        val current = userProfile.value
        updateProfile(current.copy(autoSpeakResponse = enabled))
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

    fun setResearchMode(mode: String) {
        val current = userProfile.value
        updateProfile(current.copy(researchMode = mode))
    }

    fun addMemory(
        category: String,
        content: String,
        confidence: String = "Confirmed",
        layer: String = "SEMANTIC"
    ) {
        viewModelScope.launch {
            if (!com.example.domain.memory.MemoryPrivacyFilter.containsSensitiveData(content)) {
                repository.addMemory(
                    MemoryItem(
                        category = category,
                        content = content,
                        confidence = confidence,
                        layer = layer,
                        sourceContext = "Manually added by user"
                    )
                )
            }
        }
    }

    fun confirmMemory(id: Long) {
        viewModelScope.launch {
            val existing = memories.value.find { it.id == id }
            if (existing != null) {
                repository.updateMemory(
                    existing.copy(
                        confidence = com.example.data.model.MemoryCertainty.CONFIRMED.displayName,
                        sourceContext = "Confirmed by user in Memory settings"
                    )
                )
            }
        }
    }

    fun updateMemory(memory: MemoryItem) {
        viewModelScope.launch {
            if (!com.example.domain.memory.MemoryPrivacyFilter.containsSensitiveData(memory.content)) {
                repository.updateMemory(memory)
            }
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

    // Action Confirmation & Execution
    fun confirmPendingAction() {
        val action = _pendingAction.value ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value

        viewModelScope.launch {
            _pendingAction.value = null
            val execResult = com.example.domain.action.ActionExecutor.executeAction(
                getApplication(),
                action,
                repository
            )
            val status = if (execResult.isSuccess) com.example.domain.action.ActionStatus.COMPLETED else com.example.domain.action.ActionStatus.FAILED
            repository.updateActionStatus(action.id, status.name, execResult.message)

            val reply = if (execResult.isSuccess) {
                "Confirmed! ${execResult.message}"
            } else {
                "Action failed: ${execResult.message}"
            }
            if (sessionId.isNotBlank()) {
                repository.insertMessage(sessionId = sessionId, sender = "yuzin", text = reply)
            }
            if (profile.spokenResponseEnabled && profile.autoSpeakResponse) {
                ttsService.speak(
                    text = reply,
                    speed = profile.speakingSpeed,
                    pitch = profile.speakingPitch,
                    voiceName = profile.voiceName,
                    voiceGender = profile.voiceGender,
                    languageCode = profile.primaryLanguage
                )
            }
        }
    }

    fun cancelPendingAction() {
        val action = _pendingAction.value ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value

        viewModelScope.launch {
            _pendingAction.value = null
            repository.updateActionStatus(
                action.id,
                com.example.domain.action.ActionStatus.CANCELLED.name,
                "Cancelled by user"
            )
            val reply = "Understood, cancelled action: ${action.summary}."
            if (sessionId.isNotBlank()) {
                repository.insertMessage(sessionId = sessionId, sender = "yuzin", text = reply)
            }
            if (profile.spokenResponseEnabled && profile.autoSpeakResponse) {
                ttsService.speak(
                    text = reply,
                    speed = profile.speakingSpeed,
                    pitch = profile.speakingPitch,
                    voiceName = profile.voiceName,
                    voiceGender = profile.voiceGender,
                    languageCode = profile.primaryLanguage
                )
            }
        }
    }

    // Notes
    fun createNote(title: String, content: String) {
        viewModelScope.launch {
            repository.addNote(title, content)
        }
    }

    fun updateNote(note: com.example.data.model.UserNote) {
        viewModelScope.launch {
            repository.updateNote(note)
        }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch {
            repository.deleteNote(id)
        }
    }

    fun clearAllNotes() {
        viewModelScope.launch {
            repository.clearAllNotes()
        }
    }

    // Tasks
    fun addTask(title: String) {
        viewModelScope.launch {
            repository.addTask(title)
        }
    }

    fun toggleTask(id: Long, completed: Boolean) {
        viewModelScope.launch {
            repository.updateTaskStatus(id, completed)
        }
    }

    fun deleteTask(id: Long) {
        viewModelScope.launch {
            repository.deleteTask(id)
        }
    }

    fun clearAllTasks() {
        viewModelScope.launch {
            repository.clearAllTasks()
        }
    }

    fun clearActionHistory() {
        viewModelScope.launch {
            repository.clearActionHistory()
        }
    }

    fun recordAction(
        actionType: String,
        summary: String,
        status: String = "COMPLETED",
        resultMessage: String = ""
    ) {
        viewModelScope.launch {
            repository.recordAction(
                com.example.data.model.ActionHistoryItem(
                    id = java.util.UUID.randomUUID().toString(),
                    actionType = actionType,
                    summary = summary,
                    parametersJson = "{}",
                    status = status,
                    resultMessage = resultMessage,
                    requiresConfirmation = false
                )
            )
        }
    }

    // Phase 6: Scheduled Reminders CRUD & Proactive Automation
    fun createReminder(
        title: String,
        dueTimeEpochMillis: Long,
        description: String = "",
        recurrenceRule: String = "NONE"
    ) {
        viewModelScope.launch {
            val id = repository.addReminder(
                title = title,
                dueTimeEpochMillis = dueTimeEpochMillis,
                description = description,
                recurrenceRule = recurrenceRule
            )
            val reminder = repository.getReminderById(id)
            if (reminder != null) {
                com.example.domain.proactive.ProactiveManager.scheduleReminderAlarm(getApplication(), reminder)
            }
        }
    }

    fun updateReminder(reminder: com.example.data.model.ScheduledReminder) {
        viewModelScope.launch {
            repository.updateReminder(reminder)
            com.example.domain.proactive.ProactiveManager.scheduleReminderAlarm(getApplication(), reminder)
        }
    }

    fun markReminderCompleted(id: Long) {
        viewModelScope.launch {
            repository.markReminderCompleted(id)
            com.example.domain.proactive.ProactiveManager.cancelReminderAlarm(getApplication(), id)
        }
    }

    fun snoozeReminder(id: Long, snoozeMinutes: Int = 15) {
        viewModelScope.launch {
            repository.snoozeReminder(id, snoozeMinutes)
            val updated = repository.getReminderById(id)
            if (updated != null) {
                com.example.domain.proactive.ProactiveManager.scheduleReminderAlarm(getApplication(), updated)
            }
        }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch {
            repository.deleteReminder(id)
            com.example.domain.proactive.ProactiveManager.cancelReminderAlarm(getApplication(), id)
        }
    }

    fun clearAllReminders() {
        viewModelScope.launch {
            repository.clearAllReminders()
        }
    }

    // Proactive Companion & Quiet Hours Controls
    fun setProactiveEnabled(enabled: Boolean) {
        val curr = userProfile.value
        updateProfile(curr.copy(proactiveEnabled = enabled))
    }

    fun setCheckInsEnabled(enabled: Boolean) {
        val curr = userProfile.value
        updateProfile(curr.copy(checkInsEnabled = enabled))
    }

    fun setCheckInFrequency(freq: String) {
        val curr = userProfile.value
        updateProfile(curr.copy(checkInFrequency = freq))
    }

    fun setDailySummaryEnabled(enabled: Boolean) {
        val curr = userProfile.value
        updateProfile(curr.copy(dailySummaryEnabled = enabled))
    }

    fun setDailySummaryPreferences(morningH: Int, morningM: Int, pref: String) {
        val curr = userProfile.value
        updateProfile(
            curr.copy(
                morningSummaryHour = morningH,
                morningSummaryMinute = morningM,
                dailySummaryPreference = pref
            )
        )
    }

    fun setQuietHours(
        enabled: Boolean,
        startH: Int,
        startM: Int,
        endH: Int,
        endM: Int,
        allowUrgent: Boolean
    ) {
        val curr = userProfile.value
        updateProfile(
            curr.copy(
                quietHoursEnabled = enabled,
                quietHoursStartHour = startH,
                quietHoursStartMinute = startM,
                quietHoursEndHour = endH,
                quietHoursEndMinute = endM,
                allowUrgentDuringQuietHours = allowUrgent
            )
        )
    }

    fun setGlobalNotificationsPaused(paused: Boolean) {
        val curr = userProfile.value
        updateProfile(curr.copy(globalNotificationsPaused = paused))
    }

    fun recordNotificationPermissionStatus(denied: Boolean) {
        val curr = userProfile.value
        updateProfile(
            curr.copy(
                hasRequestedNotificationPermission = true,
                notificationPermissionDenied = denied
            )
        )
    }

    private val _dailySummaryPreview = MutableStateFlow<com.example.domain.proactive.DailySummary?>(null)
    val dailySummaryPreview: StateFlow<com.example.domain.proactive.DailySummary?> = _dailySummaryPreview.asStateFlow()

    fun loadDailySummaryPreview() {
        viewModelScope.launch {
            val summary = com.example.domain.proactive.ProactiveManager.buildDailySummary(
                getApplication(),
                repository
            )
            _dailySummaryPreview.value = summary
        }
    }

    fun triggerCheckInNow() {
        viewModelScope.launch {
            val checkIn = com.example.domain.proactive.ProactiveManager.generateProactiveCheckIn(repository)
            val sessionId = _currentSessionId.value
            if (sessionId.isNotBlank()) {
                repository.insertMessage(
                    sessionId = sessionId,
                    sender = "yuzin",
                    text = checkIn.question
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        speechService.stopListening()
        ttsService.shutdown()
    }
}
