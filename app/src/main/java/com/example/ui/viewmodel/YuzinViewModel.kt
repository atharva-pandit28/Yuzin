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
import com.example.domain.speech.ConversationInputChannel
import com.example.domain.speech.ConversationInputNormalizer
import com.example.domain.speech.SpeechRecognitionService
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.TextToSpeechService
import com.example.domain.speech.TtsEngineMode
import com.example.domain.speech.UnifiedConversationTurnPhase
import com.example.domain.speech.VoiceConversationUiState
import com.example.ui.components.OrbState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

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

sealed interface PendingContactResolution {
    val actionRequest: com.example.domain.action.ActionRequest
    val queryName: String

    data class AwaitingPermission(
        override val actionRequest: com.example.domain.action.ActionRequest,
        override val queryName: String
    ) : PendingContactResolution

    data class DisambiguateContact(
        override val actionRequest: com.example.domain.action.ActionRequest,
        override val queryName: String,
        val candidates: List<com.example.domain.contacts.ContactCandidate>
    ) : PendingContactResolution

    data class DisambiguateNumber(
        override val actionRequest: com.example.domain.action.ActionRequest,
        override val queryName: String,
        val candidate: com.example.domain.contacts.ContactCandidate
    ) : PendingContactResolution

    data class NoMatchChoice(
        override val actionRequest: com.example.domain.action.ActionRequest,
        override val queryName: String,
        val permissionDenied: Boolean = false
    ) : PendingContactResolution
}

data class DueCallReminderPrompt(
    val reminder: com.example.data.model.ScheduledReminder,
    val displayName: String,
    val phoneNumber: String?,
    val isContactAvailable: Boolean,
    val unavailableReason: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
class YuzinViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    val repository = YuzinRepository(database)

    internal val authManager = com.example.domain.account.AuthManager(application)
    internal val cloudSyncEngine = com.example.domain.account.CloudSyncEngine(
        appContext = application,
        repository = repository,
        scope = viewModelScope
    )

    val geminiService = GeminiApiService(application)
    private val conversationEngine = ConversationEngine(geminiService, application)

    private val _latestDiagnostic = MutableStateFlow<com.example.domain.ai.AiDiagnostic?>(null)
    val latestDiagnostic: StateFlow<com.example.domain.ai.AiDiagnostic?> = _latestDiagnostic.asStateFlow()

    private val _aiUsageSnapshot = MutableStateFlow(
        conversationEngine.costAndCacheEngine.getUsageSnapshot(repository.activeOwnerId)
    )
    val aiUsageSnapshot: StateFlow<com.example.domain.ai.AiUsageSnapshot> = _aiUsageSnapshot.asStateFlow()

    private val _lastDiagnosticErrorCategory = MutableStateFlow("NONE")
    private val _lastDiagnosticErrorTimestamp = MutableStateFlow<Long?>(null)
    private val _safeDiagnostics = MutableStateFlow(com.example.util.SafeDiagnosticsSnapshot())
    val safeDiagnostics: StateFlow<com.example.util.SafeDiagnosticsSnapshot> = _safeDiagnostics.asStateFlow()

    internal val trainingLabManager = com.example.domain.training.TrainingLabManager(
        context = application,
        dao = database.trainingLabDao(),
        authStateFlow = authManager.authState,
        isOnlineFlow = cloudSyncEngine.isOnline,
        firebaseInitProvider = {
            try {
                com.google.firebase.FirebaseApp.getApps(application).isNotEmpty()
            } catch (_: Exception) {
                false
            }
        },
        cloudTransport = com.example.domain.training.FirestoreTrainingLabTransport(application),
        parentScope = viewModelScope
    )
    val trainingLabState: StateFlow<com.example.domain.training.TrainingLabUiState> = trainingLabManager.uiState

    internal val knowledgeStudioManager = com.example.domain.knowledge.studio.KnowledgeStudioManager(
        context = application,
        knowledgeDao = database.knowledgeStudioDao(),
        trainingDao = database.trainingLabDao(),
        authStateFlow = authManager.authState,
        isOnlineFlow = cloudSyncEngine.isOnline,
        parentScope = viewModelScope
    )
    val knowledgeStudioState: StateFlow<com.example.domain.knowledge.studio.KnowledgeStudioUiState> =
        knowledgeStudioManager.uiState

    internal val behaviourTrainingManager = com.example.domain.training.behaviour.BehaviourTrainingManager(
        dao = database.behaviourTrainingDao(),
        trainingLabDao = database.trainingLabDao(),
        authStateFlow = authManager.authState,
        parentScope = viewModelScope
    )
    val behaviourTrainingState: StateFlow<com.example.domain.training.behaviour.BehaviourTrainingUiState> =
        behaviourTrainingManager.uiState

    internal val studioEvaluationManager = com.example.domain.evaluation.StudioEvaluationManager(
        authStateFlow = authManager.authState,
        isOnlineFlow = cloudSyncEngine.isOnline,
        parentScope = viewModelScope
    )
    val studioEvaluationState: StateFlow<com.example.domain.evaluation.StudioEvaluationUiState> =
        studioEvaluationManager.uiState

    internal val memoryIntelligenceCoordinator = com.example.domain.memory.MemoryIntelligenceCoordinator(
        appContext = application,
        repository = repository,
        scope = viewModelScope
    )
    val memoryIntelligenceStatus: StateFlow<com.example.domain.memory.MemoryIntelligenceStatus> =
        memoryIntelligenceCoordinator.status
    val pendingMemoryCandidates: StateFlow<List<com.example.domain.memory.MemoryCandidateSuggestion>> =
        memoryIntelligenceCoordinator.pendingCandidates
    val memoryConflicts: StateFlow<List<com.example.domain.memory.MemoryConflictItem>> =
        memoryIntelligenceCoordinator.conflicts
    val memoryLifecycleMetadata: StateFlow<Map<String, com.example.domain.memory.MemoryLifecycleMetadata>> =
        memoryIntelligenceCoordinator.lifecycleMetadata
    val lastMemoryRejectionNotice: StateFlow<String?> =
        memoryIntelligenceCoordinator.lastRejectionNotice

    private val _conversationIntelDiagnostics = MutableStateFlow(
        com.example.domain.conversation.ConversationIntelDiagnosticsSnapshot()
    )
    val conversationIntelDiagnostics: StateFlow<com.example.domain.conversation.ConversationIntelDiagnosticsSnapshot> =
        _conversationIntelDiagnostics.asStateFlow()

    internal val researchIntelligenceCoordinator = com.example.domain.research.ResearchIntelligenceCoordinator(
        adapters = com.example.domain.research.ResearchIntelligenceCoordinator.buildDefaultAdapters(
            geminiApiService = geminiService
        ),
        knowledgeStudioManager = knowledgeStudioManager,
        clockMillisProvider = { clockMillisProvider() }
    )
    val researchUiState: StateFlow<com.example.domain.research.ActiveResearchUiState> =
        researchIntelligenceCoordinator.activeUiState
    val researchDiagnostics: StateFlow<com.example.domain.research.ResearchDiagnosticsSnapshot> =
        researchIntelligenceCoordinator.diagnostics

    internal val agentExecutionEngine = com.example.domain.agent.AgentExecutionEngine(
        context = application,
        repository = repository,
        clockMillisProvider = { clockMillisProvider() },
        researchCoordinator = researchIntelligenceCoordinator
    )
    val agentUiState: StateFlow<com.example.domain.agent.AgentUiState> = agentExecutionEngine.uiState
    val agentDiagnostics: StateFlow<com.example.domain.agent.AgentDiagnosticsSnapshot> = agentExecutionEngine.diagnostics

    internal val modelOrchestrationCoordinator = com.example.domain.orchestration.ModelOrchestrationCoordinator(
        context = application,
        geminiApiService = geminiService,
        costAndCacheEngine = conversationEngine.costAndCacheEngine,
        backendConfigProvider = {
            com.example.domain.backend.YuzinBackendConfig(
                baseUrl = studioEvaluationManager.uiState.value.backendBaseUrl
            )
        }
    )
    val modelOrchestrationDiagnostics: StateFlow<com.example.domain.orchestration.ModelOrchestrationDiagnosticsSnapshot> =
        modelOrchestrationCoordinator.diagnostics

    internal val teacherCouncilCoordinator = com.example.domain.teachercouncil.TeacherCouncilCoordinator()
    val teacherCouncilDiagnostics: StateFlow<com.example.domain.teachercouncil.TeacherCouncilDiagnosticsSnapshot> =
        teacherCouncilCoordinator.diagnostics

    internal val modelAdaptationCoordinator = com.example.domain.adaptation.ModelAdaptationCoordinator()
    val modelAdaptationDiagnostics: StateFlow<com.example.domain.adaptation.ModelAdaptationDiagnosticsSnapshot> =
        modelAdaptationCoordinator.diagnostics

    internal val personalAssistantStore = com.example.data.local.PersonalAssistantStore(application)
    internal val personalAssistantCoordinator = com.example.domain.assistant.PersonalAssistantCoordinator(
        repository = repository,
        store = personalAssistantStore,
        memoryCoordinator = memoryIntelligenceCoordinator,
        clockMillisProvider = { clockMillisProvider() }
    )
    val richTasks: StateFlow<List<com.example.domain.assistant.RichTaskItem>> =
        personalAssistantCoordinator.richTasks
    val personalGoals: StateFlow<List<com.example.domain.assistant.PersonalGoal>> =
        personalAssistantCoordinator.goals
    val dailyPlan: StateFlow<com.example.domain.assistant.DailyPlanSummary?> =
        personalAssistantCoordinator.dailyPlan
    val proactiveAssistantPrefs: StateFlow<com.example.domain.assistant.ProactiveAssistantPrefs> =
        personalAssistantCoordinator.prefs
    val proactiveSuggestions: StateFlow<List<com.example.domain.assistant.ProactiveSuggestion>> =
        personalAssistantCoordinator.proactiveSuggestions
    val pendingAssistantConfirmation: StateFlow<com.example.domain.assistant.PendingAssistantConfirmation?> =
        personalAssistantCoordinator.pendingConfirmation
    val assistantDiagnostics: StateFlow<com.example.domain.assistant.AssistantDiagnosticsSnapshot> =
        personalAssistantCoordinator.diagnostics

    internal val unifiedKnowledgeCoordinator = com.example.domain.knowledge.intel.UnifiedKnowledgeCoordinator(
        knowledgeStudioManager = knowledgeStudioManager,
        researchCoordinator = researchIntelligenceCoordinator,
        assistantCoordinator = personalAssistantCoordinator,
        clockMillisProvider = { clockMillisProvider() }
    )
    val unifiedKnowledgeGraph: StateFlow<com.example.domain.knowledge.intel.KnowledgeGraphSnapshot?> =
        unifiedKnowledgeCoordinator.graphSnapshot
    val unifiedKnowledgeQuality: StateFlow<com.example.domain.knowledge.intel.KnowledgeCorpusQualityReport?> =
        unifiedKnowledgeCoordinator.qualityReport
    val knowledgeActionSuggestions: StateFlow<List<com.example.domain.knowledge.intel.KnowledgeActionSuggestion>> =
        unifiedKnowledgeCoordinator.pendingActionSuggestions
    val knowledgeBenchmarkDev: StateFlow<com.example.domain.knowledge.intel.KnowledgeBenchmarkReport?> =
        unifiedKnowledgeCoordinator.lastBenchmarkDev
    val knowledgeBenchmarkHeldOut: StateFlow<com.example.domain.knowledge.intel.KnowledgeBenchmarkReport?> =
        unifiedKnowledgeCoordinator.lastBenchmarkHeldOut
    val unifiedKnowledgeDiagnostics: StateFlow<com.example.domain.knowledge.intel.UnifiedKnowledgeDiagnosticsSnapshot> =
        unifiedKnowledgeCoordinator.diagnostics

    internal val specializedIntelligenceEngine = com.example.domain.specialized.SpecializedIntelligenceEngine(
        unifiedKnowledgeCoordinator = unifiedKnowledgeCoordinator,
        researchCoordinator = researchIntelligenceCoordinator,
        assistantAvailableProvider = { true },
        memoryEnabledProvider = { memoryIntelligenceStatus.value.engineState == com.example.domain.memory.MemoryEngineState.ACTIVE },
        geminiRouteAvailableProvider = { true },
        clockMillisProvider = { clockMillisProvider() }
    )
    val specializedDiagnostics: StateFlow<com.example.domain.specialized.SpecializedDiagnosticsSnapshot> =
        specializedIntelligenceEngine.diagnostics
    val lastSpecializedPlan: StateFlow<com.example.domain.specialized.MultiDomainPlan?> =
        specializedIntelligenceEngine.lastPlan
    val specializedEvalDev: StateFlow<com.example.domain.specialized.SpecializedEvalReport?> =
        specializedIntelligenceEngine.lastEvalDev
    val specializedEvalHeldOut: StateFlow<com.example.domain.specialized.SpecializedEvalReport?> =
        specializedIntelligenceEngine.lastEvalHeldOut

    internal val advancedReasoningEngine = com.example.domain.reasoning.AdvancedReasoningEngine(
        unifiedKnowledgeCoordinator = unifiedKnowledgeCoordinator,
        researchCoordinator = researchIntelligenceCoordinator,
        assistantAvailableProvider = { true },
        memoryEnabledProvider = { memoryIntelligenceStatus.value.engineState == com.example.domain.memory.MemoryEngineState.ACTIVE },
        geminiRouteAvailableProvider = { true },
        clockMillisProvider = { clockMillisProvider() }
    )
    val reasoningCodingDiagnostics: StateFlow<com.example.domain.reasoning.ReasoningCodingDiagnosticsSnapshot> =
        advancedReasoningEngine.diagnostics
    val lastReasoningResult: StateFlow<com.example.domain.reasoning.ReasoningPlanResult?> =
        advancedReasoningEngine.lastResult
    val reasoningEvalDev: StateFlow<com.example.domain.reasoning.ReasoningEvalReport?> =
        advancedReasoningEngine.lastEvalDev
    val reasoningEvalHeldOut: StateFlow<com.example.domain.reasoning.ReasoningEvalReport?> =
        advancedReasoningEngine.lastEvalHeldOut

    internal val personalizationCoordinator = com.example.domain.personalization.PersonalizationIntelligenceCoordinator(
        personalAssistantCoordinator = personalAssistantCoordinator,
        unifiedKnowledgeCoordinator = unifiedKnowledgeCoordinator,
        researchCoordinator = researchIntelligenceCoordinator,
        memoryEnabledProvider = { memoryIntelligenceStatus.value.engineState == com.example.domain.memory.MemoryEngineState.ACTIVE },
        geminiRouteAvailableProvider = { true },
        clockMillisProvider = { clockMillisProvider() }
    )
    val personalizationDiagnostics: StateFlow<com.example.domain.personalization.PersonalizationDiagnosticsSnapshot> =
        personalizationCoordinator.diagnostics
    val personalizationPreferences: StateFlow<List<com.example.domain.personalization.UserPreferenceRecord>> =
        personalizationCoordinator.preferences
    val proactiveGovernancePrefs: StateFlow<com.example.domain.personalization.ProactiveGovernancePrefs> =
        personalizationCoordinator.governancePrefs
    val governedSuggestions: StateFlow<List<com.example.domain.personalization.GovernedProactiveSuggestion>> =
        personalizationCoordinator.suggestions
    val trackedGoalsAndCommitments: StateFlow<List<com.example.domain.personalization.GoalHabitRecord>> =
        personalizationCoordinator.goalsAndCommitments
    val personalizationFeedbackEvents: StateFlow<List<com.example.domain.personalization.PersonalizationFeedbackEvent>> =
        personalizationCoordinator.feedbackEvents
    val personalizationEvalDev: StateFlow<com.example.domain.personalization.PersonalizationEvalReport?> =
        personalizationCoordinator.lastEvalDev
    val personalizationEvalHeldOut: StateFlow<com.example.domain.personalization.PersonalizationEvalReport?> =
        personalizationCoordinator.lastEvalHeldOut

    private val _speechService = MutableStateFlow(SpeechRecognitionService(application))
    var speechService: SpeechRecognitionService
        get() = _speechService.value
        internal set(value) {
            _speechService.value = value
        }

    private val _ttsService = MutableStateFlow(TextToSpeechService(application))
    var ttsService: TextToSpeechService
        get() = _ttsService.value
        internal set(value) {
            _ttsService.value = value
        }

    internal var clockMillisProvider: () -> Long = { System.currentTimeMillis() }
    internal var elapsedRealtimeProvider: () -> Long = { android.os.SystemClock.elapsedRealtime() }
    internal var talkBackEnabledProvider: () -> Boolean = {
        try {
            val am = getApplication<Application>().getSystemService(android.content.Context.ACCESSIBILITY_SERVICE)
                as? android.view.accessibility.AccessibilityManager
            am != null && am.isEnabled && am.isTouchExplorationEnabled
        } catch (_: Exception) {
            false
        }
    }
    internal var suppressAnnouncementDuringTalkBack: Boolean = false

    internal val phase28_7Store = com.example.data.local.Phase28_7StateStore.getInstance(application)

    internal fun installVoiceServicesForTest(
        speech: SpeechRecognitionService,
        tts: TextToSpeechService
    ) {
        if (_speechService.value !== speech) {
            _speechService.value.shutdown()
        }
        if (_ttsService.value !== tts) {
            _ttsService.value.shutdown()
        }
        _speechService.value = speech
        _ttsService.value = tts
    }

    internal fun cancelForTest() {
        activeAiChatJob?.cancel()
        timerCoordinator.shutdown()
        speechAnnouncementCoordinator.shutdown()
        behaviourTrainingManager.shutdown()
        knowledgeStudioManager.shutdown()
        trainingLabManager.shutdown()
        viewModelScope.coroutineContext[Job]?.cancel()
    }

    private val _localProfileOverride = MutableStateFlow<UserProfile?>(null)

    // User Profile (instantaneous override reflection backed by Room)
    val userProfile: StateFlow<UserProfile> = combine(
        repository.userProfile,
        _localProfileOverride
    ) { dbProfile, override ->
        if (override != null && dbProfile != override) override else (dbProfile ?: UserProfile())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UserProfile())

    // Personality (derived from profile)
    val personality: StateFlow<PersonalityProfile> = userProfile
        .map { it.toPersonalityProfile() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PersonalityProfile())

    // Active session
    private val _currentSessionId = MutableStateFlow<String>("")
    val currentSessionId: StateFlow<String> = _currentSessionId.asStateFlow()

    private val conversationPrefsStore = com.example.data.local.ConversationPreferencesStore.getInstance(application)

    internal val historyCoordinator = com.example.ui.history.ConversationHistoryCoordinator(
        repository = repository,
        preferencesStore = conversationPrefsStore,
        currentSessionIdFlow = _currentSessionId.asStateFlow(),
        scope = viewModelScope,
        nowMillisProvider = { clockMillisProvider() }
    )

    val historyUiState: StateFlow<com.example.ui.history.ConversationHistoryUiState> =
        historyCoordinator.historyUiState

    val isExpandedDrawerVisible: StateFlow<Boolean> =
        historyCoordinator.isExpandedDrawerVisible

    // Sessions list
    val allSessions: StateFlow<List<ConversationSession>> = repository.allSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Messages for current session
    val messages: StateFlow<List<ConversationMessage>> = _currentSessionId
        .flatMapLatest { sessionId ->
            if (sessionId.isBlank()) flowOf(emptyList())
            else repository.getMessagesForSession(sessionId)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Memories
    val memories: StateFlow<List<MemoryItem>> = repository.allMemories
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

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

    // Phase 12: Proactive Follow-ups
    val allFollowUps: StateFlow<List<com.example.data.model.ProactiveFollowUp>> = repository.allFollowUps
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Phase 10 & 28.7: Active & Managed Timers + Delivery States
    val activeTimers: StateFlow<List<com.example.data.model.ActiveTimer>> = repository.activeTimers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val spokenTimersEnabled: StateFlow<Boolean> = repository.activeOwnerIdFlow
        .flatMapLatest { owner -> phase28_7Store.spokenTimersEnabledFlow(owner) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val hideSensitiveReminderOnLockScreen: StateFlow<Boolean> = repository.activeOwnerIdFlow
        .flatMapLatest { owner -> phase28_7Store.hideSensitiveReminderOnLockScreenFlow(owner) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val schedulerTelemetry: StateFlow<com.example.data.local.ReminderSchedulerTelemetry> = repository.activeOwnerIdFlow
        .flatMapLatest { owner -> phase28_7Store.schedulerTelemetryFlow(owner) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.example.data.local.ReminderSchedulerTelemetry())

    val reminderAnnouncementRecords: StateFlow<Map<Long, com.example.data.local.ReminderAnnouncementRecord>> =
        repository.activeOwnerIdFlow
            .flatMapLatest { owner -> phase28_7Store.reminderRecordsFlow(owner) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val timerRuntimeRecords: StateFlow<Map<Long, com.example.data.local.TimerRuntimeRecord>> =
        repository.activeOwnerIdFlow
            .flatMapLatest { owner -> phase28_7Store.timerRecordsFlow(owner) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val managedTimers: StateFlow<List<com.example.data.model.ActiveTimer>> = combine(
        repository.allTimers,
        timerRuntimeRecords
    ) { timers, records ->
        timers.filter { timer ->
            val st = timer.status.uppercase(java.util.Locale.ROOT)
            when (st) {
                "RUNNING", "PAUSED" -> true
                "COMPLETED" -> records[timer.id]?.dismissedFromUiAtMillis == null
                else -> false
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    internal val timerCoordinator = com.example.domain.proactive.TimerCoordinator(
        scope = viewModelScope,
        wallClockProvider = { clockMillisProvider() },
        elapsedRealtimeProvider = { elapsedRealtimeProvider() },
        onTimerExpired = { expiredTimer -> handleTimerExpired(expiredTimer) }
    )

    val timerDisplayStates: StateFlow<Map<Long, com.example.domain.proactive.TimerDisplayState>> =
        timerCoordinator.timerStates

    val runningTimerCount: StateFlow<Int> = timerCoordinator.runningTimerCount

    fun observeTimerDisplayState(timer: com.example.data.model.ActiveTimer): StateFlow<com.example.domain.proactive.TimerDisplayState> =
        timerCoordinator.observeTimer(timer)

    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    private val _streamingAssistantText = MutableStateFlow<String?>(null)
    val streamingAssistantText: StateFlow<String?> = _streamingAssistantText.asStateFlow()

    internal val speechAnnouncementCoordinator = com.example.domain.speech.SpeechAnnouncementCoordinator(
        scope = viewModelScope,
        ttsSpeakingFlow = _ttsService.flatMapLatest { it.isSpeaking },
        isTtsSpeakingNow = { ttsService.isSpeaking.value },
        speechRecognitionStateFlow = _speechService.flatMapLatest { it.state },
        currentSpeechState = { speechService.state.value },
        isThinkingFlow = _isThinking,
        isThinkingNow = { _isThinking.value },
        isWakeActiveNow = { com.example.domain.wake.WakePhraseManager.isActivelyListening() },
        talkBackEnabledProvider = { talkBackEnabledProvider() },
        suppressDuringTalkBackProvider = { suppressAnnouncementDuringTalkBack },
        clockMillisProvider = { clockMillisProvider() },
        speakDispatcher = { req, onStart, onDone, onError ->
            ttsService.speak(
                text = req.spokenText,
                speed = req.speed,
                pitch = req.pitch,
                voiceName = req.voiceName,
                voiceGender = req.voiceGender,
                languageCode = req.languageCode,
                dedupeKey = req.id,
                onStart = onStart,
                onDone = onDone,
                onError = onError
            )
        },
        stopSpeechDispatcher = {
            ttsService.stop()
        }
    )

    val announcementQueueState: StateFlow<com.example.domain.speech.AnnouncementQueueState> =
        speechAnnouncementCoordinator.queueState

    // Phase 13: Account, Sync, Conflicts, Connected Devices, Migration & Deletion State
    val authState: StateFlow<com.example.data.model.AuthState> = authManager.authState
    val syncSummary: StateFlow<com.example.data.model.SyncStatusSummary> = cloudSyncEngine.syncSummary
    val connectedDevices: StateFlow<List<com.example.data.model.ConnectedDeviceInfo>> = cloudSyncEngine.connectedDevices
    val isNetworkOnline: StateFlow<Boolean> = cloudSyncEngine.isOnline

    val syncConflicts: StateFlow<List<com.example.data.model.SyncConflictEntity>> = repository.activeConflicts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _pendingGuestMigration = MutableStateFlow<com.example.data.model.GuestMigrationSummary?>(null)
    val pendingGuestMigration: StateFlow<com.example.data.model.GuestMigrationSummary?> = _pendingGuestMigration.asStateFlow()

    private val _isMigrationInProgress = MutableStateFlow(false)
    val isMigrationInProgress: StateFlow<Boolean> = _isMigrationInProgress.asStateFlow()

    private val _accountStatusMessage = MutableStateFlow<String?>(null)
    val accountStatusMessage: StateFlow<String?> = _accountStatusMessage.asStateFlow()

    private val _accountDeletionState = MutableStateFlow<com.example.data.model.AccountDeletionState>(
        com.example.data.model.AccountDeletionState.Idle
    )
    val accountDeletionState: StateFlow<com.example.data.model.AccountDeletionState> = _accountDeletionState.asStateFlow()

    // Latest action execution feedback banner
    private val _latestActionFeedback = MutableStateFlow<com.example.domain.action.ExecutionResult?>(null)
    val latestActionFeedback: StateFlow<com.example.domain.action.ExecutionResult?> = _latestActionFeedback.asStateFlow()

    // Pending confirmation or clarification action
    private val _pendingAction = MutableStateFlow<com.example.domain.action.ActionRequest?>(null)
    val pendingAction: StateFlow<com.example.domain.action.ActionRequest?> = _pendingAction.asStateFlow()

    // Section 11: Contact-linked reminder disambiguation & due call confirmation
    private val _pendingContactResolution = MutableStateFlow<PendingContactResolution?>(null)
    val pendingContactResolution: StateFlow<PendingContactResolution?> = _pendingContactResolution.asStateFlow()

    private val _dueCallReminderPrompt = MutableStateFlow<DueCallReminderPrompt?>(null)
    val dueCallReminderPrompt: StateFlow<DueCallReminderPrompt?> = _dueCallReminderPrompt.asStateFlow()

    // Phase 12: User-confirmed follow-up suggestion prompt (never auto-commits casual statements)
    private val _pendingFollowUpSuggestion = MutableStateFlow<com.example.domain.proactive.FollowUpCandidate?>(null)
    val pendingFollowUpSuggestion: StateFlow<com.example.domain.proactive.FollowUpCandidate?> = _pendingFollowUpSuggestion.asStateFlow()

    private val _requestedActionsTab = MutableStateFlow<String?>(null)
    val requestedActionsTab: StateFlow<String?> = _requestedActionsTab.asStateFlow()

    private var pendingFollowUpSourceSessionId: String = ""
    private val dismissedFollowUpKeys = mutableSetOf<String>()

    // Thinking / Generation state moved above speechAnnouncementCoordinator

    private val _liveProbeStatus = MutableStateFlow(ButtonTestStatus())
    val liveProbeStatus: StateFlow<ButtonTestStatus> = _liveProbeStatus.asStateFlow()

    private val _micRecognitionProbeStatus = MutableStateFlow(ButtonTestStatus())
    val micRecognitionProbeStatus: StateFlow<ButtonTestStatus> = _micRecognitionProbeStatus.asStateFlow()

    private val reminderAnnouncementCooldowns = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    // Message composer text state (persists across editing)
    private val _composerText = MutableStateFlow("")
    val composerText: StateFlow<String> = _composerText.asStateFlow()

    // Live interim voice transcript shown while listening/processing (never auto-sent on cancel)
    private val _liveTranscript = MutableStateFlow("")
    val liveTranscript: StateFlow<String> = _liveTranscript.asStateFlow()

    // Last finalized voice transcript preview so user can inspect or edit it cleanly
    private val _recognizedTranscriptPreview = MutableStateFlow("")
    val recognizedTranscriptPreview: StateFlow<String> = _recognizedTranscriptPreview.asStateFlow()

    // Optional review-before-send toggle: false = seamless tap-to-talk submit, true = hold in composer for inspection/correction
    private val _inspectTranscriptBeforeSend = MutableStateFlow(false)
    val inspectTranscriptBeforeSend: StateFlow<Boolean> = _inspectTranscriptBeforeSend.asStateFlow()

    private val _micPermissionDeniedPermanently = MutableStateFlow(false)
    val micPermissionDeniedPermanently: StateFlow<Boolean> = _micPermissionDeniedPermanently.asStateFlow()

    // Phase 11: Quick activation, shortcut entry, and foreground auto-listen coordination
    private val _bypassOnboardingForVoiceEntry = MutableStateFlow(false)
    val bypassOnboardingForVoiceEntry: StateFlow<Boolean> = _bypassOnboardingForVoiceEntry.asStateFlow()

    private val _navigateToChatEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val navigateToChatEvents: SharedFlow<Unit> = _navigateToChatEvents.asSharedFlow()

    private val _navigateToActionsEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val navigateToActionsEvents: SharedFlow<Unit> = _navigateToActionsEvents.asSharedFlow()

    private val _requestMicPermissionEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val requestMicPermissionEvents: SharedFlow<Unit> = _requestMicPermissionEvents.asSharedFlow()

    private var pendingVoiceEntryFromActivation = false
    private var autoListenHandledInCurrentForeground = false
    private var micPermissionRequestedInCurrentForeground = false
    private var waitingForMicPermissionToStartListening = false
    private var waitingForMicPermissionToEnableBackgroundService = false
    private var pausedWakeForForegroundVoice = false
    private var pausedWakeForTtsPlayback = false
    private var isMicDiagnosticProbeActive = false
    private var pendingVoiceStartJob: Job? = null
    private var pendingWakeResumeJob: Job? = null
    private var clearPreviewJob: Job? = null

    private var lastConsumedUtteranceToken: Long = -1L
    private var lastSubmittedVoiceTranscript: String = ""
    private var lastSubmittedVoiceTimeMs: Long = 0L
    private var lastHandledWakeCommand: String = ""
    private var lastHandledWakeTimeMs: Long = 0L

    private val activeOwnerGeneration = AtomicLong(0L)
    private val conversationTurnCounter = AtomicLong(0L)
    private val accountTransitionMutex = Mutex()
    private val profileSaveMutex = Mutex()
    private val sessionInitMutex = Mutex()
    private var activeAiChatJob: Job? = null

    private val _lastInputChannel = MutableStateFlow(ConversationInputChannel.NONE)
    private val _activeConversationTurnId = MutableStateFlow(0L)

    private val _lastRetryablePrompt = MutableStateFlow<String?>(null)
    val lastRetryablePrompt: StateFlow<String?> = _lastRetryablePrompt.asStateFlow()

    val speechState: StateFlow<SpeechRecognitionState> = _speechService
        .flatMapLatest { it.state }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SpeechRecognitionState.Idle)

    val voiceState: StateFlow<com.example.domain.speech.VoicePipelineState> = _speechService
        .flatMapLatest { it.voiceState }
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.example.domain.speech.VoicePipelineState.IDLE)

    val voiceTelemetry: StateFlow<com.example.domain.speech.VoiceDiagnosticsTelemetry> = _speechService
        .flatMapLatest { it.telemetry }
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.example.domain.speech.VoiceDiagnosticsTelemetry())

    val isSpeaking: StateFlow<Boolean> = _ttsService
        .flatMapLatest { it.isSpeaking }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val spokenResponseBehavior: StateFlow<com.example.domain.speech.SpokenResponseBehavior> = authState
        .flatMapLatest { state ->
            val ownerId = (state as? com.example.data.model.AuthState.SignedIn)?.uid ?: repository.activeOwnerId
            conversationPrefsStore.spokenResponseBehavior(ownerId)
        }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            com.example.domain.speech.SpokenResponseBehavior.BALANCED
        )

    fun setSpokenResponseBehavior(behavior: com.example.domain.speech.SpokenResponseBehavior) {
        val ownerId = repository.activeOwnerId
        viewModelScope.launch {
            conversationPrefsStore.setSpokenResponseBehavior(behavior, ownerId)
        }
    }

    fun updateComposerText(text: String) {
        _composerText.value = text
    }

    fun setInspectTranscriptBeforeSend(enabled: Boolean) {
        _inspectTranscriptBeforeSend.value = enabled
    }

    fun clearRecognizedTranscriptPreview() {
        clearPreviewJob?.cancel()
        _recognizedTranscriptPreview.value = ""
    }

    fun editRecognizedTranscriptInComposer() {
        val current = _recognizedTranscriptPreview.value.ifBlank { _liveTranscript.value }
        if (current.isNotBlank()) {
            _composerText.value = current
            _recognizedTranscriptPreview.value = ""
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun clearMicPermissionError() {
        _micPermissionDeniedPermanently.value = false
        val current = _errorMessage.value ?: return
        if (current.contains("microphone", ignoreCase = true) || current.contains("permission", ignoreCase = true)) {
            _errorMessage.value = null
        }
    }

    private val _isVoiceOverlayVisible = MutableStateFlow(false)
    val isVoiceOverlayVisible: StateFlow<Boolean> = _isVoiceOverlayVisible.asStateFlow()

    fun openVoiceOverlay() {
        _isVoiceOverlayVisible.value = true
    }

    fun closeVoiceOverlay() {
        _isVoiceOverlayVisible.value = false
        val currentSpeech = speechState.value
        if (currentSpeech is SpeechRecognitionState.RequestingPermission ||
            currentSpeech is SpeechRecognitionState.Starting ||
            currentSpeech is SpeechRecognitionState.Listening
        ) {
            cancelVoiceInput()
        }
    }

    // Audio level
    val audioLevel = speechState.map {
        if (it is SpeechRecognitionState.Listening) it.rmsDb else 0f
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0f)

    // Orb State (8-state visual pipeline)
    val orbState: StateFlow<OrbState> = combine(
        speechState,
        _isThinking,
        isSpeaking,
        _errorMessage
    ) { speech, thinking, speaking, error ->
        when {
            speech is SpeechRecognitionState.RequestingPermission -> OrbState.REQUESTING_PERMISSION
            speech is SpeechRecognitionState.Starting -> OrbState.INITIALIZING
            speech is SpeechRecognitionState.Listening -> OrbState.LISTENING
            speech is SpeechRecognitionState.Processing || thinking -> OrbState.PROCESSING
            speaking -> OrbState.SPEAKING
            speech is SpeechRecognitionState.Cancelled -> OrbState.CANCELLED
            speech is SpeechRecognitionState.Error -> OrbState.ERROR
            error != null &&
                !error.contains("catch that", true) &&
                !error.contains("hear any speech", true) &&
                !error.contains("no speech heard", true) &&
                !error.contains("no words detected", true) -> OrbState.ERROR
            else -> OrbState.IDLE
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, OrbState.IDLE)

    val voiceConversationUiState: StateFlow<VoiceConversationUiState> = combine(
        speechState,
        _isThinking,
        isSpeaking,
        _recognizedTranscriptPreview,
        combine(_lastInputChannel, _activeConversationTurnId) { channel, turnId -> channel to turnId }
    ) { speech, thinking, speaking, preview, (channel, turnId) ->
        val phase = when {
            speech is SpeechRecognitionState.RequestingPermission ||
                speech is SpeechRecognitionState.Starting ||
                speech is SpeechRecognitionState.Listening -> UnifiedConversationTurnPhase.LISTENING
            speech is SpeechRecognitionState.Processing -> UnifiedConversationTurnPhase.PROCESSING_SPEECH
            thinking -> UnifiedConversationTurnPhase.GENERATING_REPLY
            speaking -> UnifiedConversationTurnPhase.SPEAKING
            speech is SpeechRecognitionState.Error -> UnifiedConversationTurnPhase.ERROR
            speech is SpeechRecognitionState.Cancelled -> UnifiedConversationTurnPhase.CANCELLED
            else -> UnifiedConversationTurnPhase.IDLE
        }
        val statusLabel = when (phase) {
            UnifiedConversationTurnPhase.LISTENING -> "Listening…"
            UnifiedConversationTurnPhase.PROCESSING_SPEECH -> "Processing speech…"
            UnifiedConversationTurnPhase.GENERATING_REPLY -> "Thinking…"
            UnifiedConversationTurnPhase.SPEAKING -> "Speaking…"
            UnifiedConversationTurnPhase.ERROR -> (speech as? SpeechRecognitionState.Error)?.message ?: "Voice error"
            UnifiedConversationTurnPhase.CANCELLED -> "Voice input cancelled"
            UnifiedConversationTurnPhase.IDLE -> "Ready"
        }
        VoiceConversationUiState(
            turnPhase = phase,
            lastInputChannel = channel,
            activeTurnId = turnId,
            isTranscriptEditable = preview.isNotBlank() &&
                phase != UnifiedConversationTurnPhase.LISTENING &&
                phase != UnifiedConversationTurnPhase.PROCESSING_SPEECH,
            canInterruptSpeaking = speaking,
            canRetryVoice = speech is SpeechRecognitionState.Error,
            statusLabel = statusLabel
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VoiceConversationUiState())

    init {
        conversationEngine.onKnowledgeIntelligenceTurn = { diag, reasoning, gap ->
            knowledgeStudioManager.recordTurnIntelligence(repository.activeOwnerId, diag, reasoning, gap)
        }
        conversationEngine.onConversationIntelligenceTurn = { ownerId, analysis ->
            if (ownerId == repository.activeOwnerId) {
                _conversationIntelDiagnostics.value = conversationEngine.conversationIntelEngine.toDiagnosticsSnapshot(
                    ownerUid = ownerId,
                    analysis = analysis,
                    lastEvalReport = _conversationIntelDiagnostics.value.lastEvalReport
                )
            }
        }
        conversationEngine.onProviderExecutionOutcome = { ownerId, providerId, success, latencyMs, tokens, diagnostic ->
            if (ownerId == repository.activeOwnerId) {
                modelOrchestrationCoordinator.recordOutcome(
                    ownerUid = ownerId,
                    providerId = providerId,
                    success = success,
                    latencyMs = latencyMs,
                    tokens = tokens,
                    diagnostic = diagnostic
                )
            }
        }
        conversationEngine.onResearchLifecycleUpdate = { ownerId, taskId, query, stage, response ->
            if (ownerId == repository.activeOwnerId) {
                if (!stage.isTerminal) {
                    researchIntelligenceCoordinator.markExternalStage(taskId, query, stage)
                } else if (response != null) {
                    researchIntelligenceCoordinator.recordTurnFromConversation(
                        ownerUid = ownerId,
                        query = query,
                        vettedSources = response.sources,
                        verificationReport = response.verificationReport,
                        status = response.researchStatus,
                        answerSummary = response.replyText,
                        latencyMs = response.usageMetrics.latencyMs.coerceAtLeast(1L)
                    )
                } else {
                    researchIntelligenceCoordinator.markExternalStage(taskId, query, stage)
                    researchIntelligenceCoordinator.refreshDiagnostics(ownerId)
                }
            }
        }
        conversationEngine.approvedBehaviourExamplesProvider = { ownerId ->
            behaviourTrainingManager.getApprovedExamplesForRuntime(ownerId)
        }
        // Phase 47 cross-system integration: feed Phase 46 adaptive communication guidance into chat turns
        conversationEngine.personalizationDirectiveProvider = { ownerId, userMessage, memories, emotion, isVoiceOutput ->
            if (ownerId == repository.activeOwnerId) {
                val plan = personalizationCoordinator.buildCommunicationPlanForTurn(
                    ownerId = ownerId,
                    userMessage = userMessage,
                    memories = memories,
                    emotion = emotion,
                    isVoiceOutput = isVoiceOutput
                )
                if (plan.directiveSummary.isNotBlank()) "PERSONALIZATION GUIDANCE: ${plan.directiveSummary}" else ""
            } else {
                ""
            }
        }

        cloudSyncEngine.onRemindersConverged = {
            viewModelScope.launch {
                try {
                    accountTransitionMutex.withLock {
                        if (authManager.authState.value is com.example.data.model.AuthState.SignedIn) {
                            com.example.domain.proactive.ProactiveManager.rescheduleAllActiveReminders(
                                getApplication(),
                                repository
                            )
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }

        // Initialize active owner (signed-in UID or Guest "local_user"), default session & profile
        viewModelScope.launch {
            val initialAuth = authManager.authState.value
            val initialOwner = (initialAuth as? com.example.data.model.AuthState.SignedIn)?.uid ?: "local_user"
            repository.activeOwnerId = initialOwner
            val loadedProfile = repository.getUserProfileSync()
            if (loadedProfile.ownerId != initialOwner) {
                val switched = repository.switchActiveOwner(
                    newOwnerId = initialOwner,
                    defaultDisplayName = (initialAuth as? com.example.data.model.AuthState.SignedIn)?.displayName,
                    markNewAccountOnboarded = initialAuth is com.example.data.model.AuthState.SignedIn
                )
                _localProfileOverride.value = switched
            }
            ensureActiveSessionId()
            try {
                memoryIntelligenceCoordinator.refreshForOwner(
                    ownerId = initialOwner,
                    profileMemoryEnabled = loadedProfile.memoryEnabled
                )
                modelOrchestrationCoordinator.refreshDiagnostics(initialOwner)
                teacherCouncilCoordinator.refreshDiagnostics(initialOwner)
                modelAdaptationCoordinator.refreshDiagnostics(initialOwner)
                personalAssistantCoordinator.refreshState(ownerId = initialOwner)
            } catch (_: Exception) {
            }
            if (initialAuth is com.example.data.model.AuthState.SignedIn) {
                cloudSyncEngine.startRealtimeObserver(initialAuth.uid)
                cloudSyncEngine.syncForAccount(initialAuth, notificationsActive = !loadedProfile.globalNotificationsPaused)
            } else {
                cloudSyncEngine.setGuestSyncStatus()
            }
        }

        // Helper is defined below for sendMessageInternal and triggerDueReminderPrompt

        // Auto-queue & push local edits cleanly when online and signed in
        viewModelScope.launch {
            repository.localMutationEvents
                .debounce(1200L)
                .collect { mutatedOwner ->
                    val signedIn = authManager.authState.value as? com.example.data.model.AuthState.SignedIn
                    if (signedIn != null && signedIn.uid == mutatedOwner && signedIn.uid == repository.activeOwnerId) {
                        cloudSyncEngine.syncForAccount(
                            signedIn,
                            notificationsActive = !userProfile.value.globalNotificationsPaused
                        )
                    }
                }
        }

        // Automatically resume sync when device reconnects to internet
        viewModelScope.launch {
            cloudSyncEngine.isOnline
                .collect { online ->
                    val signedIn = authManager.authState.value as? com.example.data.model.AuthState.SignedIn
                    if (signedIn != null && signedIn.uid == repository.activeOwnerId) {
                        if (online) {
                            cloudSyncEngine.syncForAccount(
                                signedIn,
                                notificationsActive = !userProfile.value.globalNotificationsPaused
                            )
                        } else {
                            cloudSyncEngine.refreshPendingStatus(signedIn.uid)
                        }
                    }
                }
        }

        // Listen for speech recognition state changes and auto-submit recognized voice utterances once
        viewModelScope.launch {
            speechState.collect { state ->
                when (state) {
                    is SpeechRecognitionState.Idle,
                    is SpeechRecognitionState.RequestingPermission,
                    is SpeechRecognitionState.Starting -> {
                        _liveTranscript.value = ""
                    }
                    is SpeechRecognitionState.Listening -> {
                        _liveTranscript.value = state.partialText
                    }
                    is SpeechRecognitionState.Processing -> {
                        if (state.partialText.isNotBlank()) {
                            _liveTranscript.value = state.partialText
                        }
                    }
                    is SpeechRecognitionState.Success -> {
                        _liveTranscript.value = ""
                        val transcript = state.transcript.trim()
                        val token = state.utteranceToken
                        if (isMicDiagnosticProbeActive) {
                            isMicDiagnosticProbeActive = false
                            speechService.resetState()
                            val words = transcript.split(Regex("\\s+")).filter { it.isNotBlank() }.size
                            val provider = voiceTelemetry.value.recognitionProvider
                            _micRecognitionProbeStatus.value = if (words > 0) {
                                ButtonTestStatus(
                                    phase = TestButtonPhase.DONE,
                                    message = "Recognized $words word(s) via $provider (${state.languageLocale})"
                                )
                            } else {
                                ButtonTestStatus(
                                    phase = TestButtonPhase.ERROR,
                                    message = "Recognizer completed with 0 recognized words"
                                )
                            }
                            resumePausedWakeIfSafe()
                            refreshSafeDiagnostics()
                            return@collect
                        }

                        speechService.resetState()
                        if (transcript.isNotEmpty() && token != lastConsumedUtteranceToken) {
                            lastConsumedUtteranceToken = token
                            // Preserve exact raw recognized transcript without rewriting or translating
                            _recognizedTranscriptPreview.value = transcript
                            clearPreviewJob?.cancel()
                            clearPreviewJob = viewModelScope.launch {
                                kotlinx.coroutines.delay(5000L)
                                _recognizedTranscriptPreview.value = ""
                            }

                            if (_inspectTranscriptBeforeSend.value) {
                                _composerText.value = transcript
                                resumePausedWakeIfSafe()
                            } else {
                                val now = clockMillisProvider()
                                val normalized = transcript.lowercase()
                                val isRapidDuplicate = normalized == lastSubmittedVoiceTranscript &&
                                    (now - lastSubmittedVoiceTimeMs) < 3000L
                                if (!isRapidDuplicate) {
                                    lastSubmittedVoiceTranscript = normalized
                                    lastSubmittedVoiceTimeMs = now
                                    sendMessage(transcript, fromVoice = true)
                                } else {
                                    resumePausedWakeIfSafe()
                                }
                            }
                        } else {
                            resumePausedWakeIfSafe()
                        }
                    }
                    is SpeechRecognitionState.Cancelled -> {
                        _liveTranscript.value = ""
                        if (isMicDiagnosticProbeActive) {
                            isMicDiagnosticProbeActive = false
                            _micRecognitionProbeStatus.value = ButtonTestStatus(
                                phase = TestButtonPhase.ERROR,
                                message = "Speech diagnostic cancelled before recognition completed"
                            )
                        }
                        resumePausedWakeIfSafe()
                    }
                    is SpeechRecognitionState.Error -> {
                        _liveTranscript.value = ""
                        if (isMicDiagnosticProbeActive) {
                            isMicDiagnosticProbeActive = false
                            val label = SpeechRecognitionService.errorCodeToLabel(state.errorCode)
                            _micRecognitionProbeStatus.value = ButtonTestStatus(
                                phase = TestButtonPhase.ERROR,
                                message = "$label: ${state.message}"
                            )
                        }
                        _errorMessage.value = state.message
                        resumePausedWakeIfSafe()
                        if (!state.isPermissionError) {
                            val captured = state.message
                            viewModelScope.launch {
                                kotlinx.coroutines.delay(4000L)
                                if (_errorMessage.value == captured) {
                                    _errorMessage.value = null
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sync TTS engine mode with user profile
        viewModelScope.launch {
            combine(userProfile, _ttsService) { profile, tts ->
                profile to tts
            }.collect { (profile, tts) ->
                val mode = if (profile.ttsEngineMode == "DEVICE_SYSTEM") {
                    TtsEngineMode.DEVICE_SYSTEM
                } else {
                    TtsEngineMode.NEURAL_CLOUD
                }
                tts.setEngineMode(mode)
            }
        }

        // Listen for hands-free wake phrase activation events
        viewModelScope.launch {
            com.example.domain.wake.WakePhraseManager.wakeEvents.collect { event ->
                handleWakeActivation(event.trailingCommand)
            }
        }

        // Listen for explicit stop-listening signals (e.g., from notification action or QS tile)
        viewModelScope.launch {
            com.example.domain.wake.WakePhraseManager.stopListeningSignals.collect {
                pendingVoiceEntryFromActivation = false
                waitingForMicPermissionToStartListening = false
                waitingForMicPermissionToEnableBackgroundService = false
                cancelVoiceInput()
                stopSpeech()
            }
        }

        // Listen for due contact-linked reminder events when app is active
        viewModelScope.launch {
            com.example.domain.proactive.ProactiveManager.dueReminderEvents.collect { reminderId ->
                triggerDueReminderPrompt(reminderId)
            }
        }

        // Phase 28.7: Listen for AlarmManager due timer completions when app is active
        viewModelScope.launch {
            com.example.domain.proactive.ProactiveManager.dueTimerEvents.collect { timerId ->
                val timer = repository.getTimerById(timerId) ?: return@collect
                if (timer.ownerId == repository.activeOwnerId) {
                    handleTimerExpired(timer)
                }
            }
        }

        // Phase 28.7: Sync isolated TimerCoordinator whenever managed timers or paused metadata updates
        viewModelScope.launch {
            combine(managedTimers, timerRuntimeRecords) { timers, records ->
                timers to records
            }.collect { (timers, records) ->
                timerCoordinator.syncTimers(timers, records)
            }
        }

        // Publish launcher shortcut and restore opted-in services/alarms cleanly
        viewModelScope.launch {
            val appCtx = getApplication<Application>()
            com.example.domain.wake.QuickActivationHelper.publishDynamicTalkShortcut(appCtx)
            val initial = repository.getUserProfileSync()
            com.example.domain.wake.QuickActivationHelper.syncShortcutNotification(appCtx, initial)
            if (initial.wakeWordEnabled &&
                initial.backgroundListeningEnabled &&
                !com.example.domain.wake.WakePhraseManager.isUserExplicitlyStopped(appCtx)
            ) {
                com.example.domain.wake.WakePhraseManager.startWakeService(appCtx, userInitiated = false)
            }
            try {
                com.example.domain.proactive.ProactiveManager.rescheduleAllActiveReminders(
                    context = appCtx,
                    repository = repository,
                    nowMillis = clockMillisProvider()
                )
            } catch (_: Exception) {
            }
            refreshSafeDiagnostics()
        }

        // Track only redacted error categories & timestamps for device diagnostics (never raw prompts or PII)
        viewModelScope.launch {
            combine(
                _latestDiagnostic,
                syncSummary,
                speechState,
                com.example.domain.wake.WakePhraseManager.status,
                _errorMessage
            ) { aiDiag, sync, speech, wake, uiErr ->
                com.example.util.SafeDiagnosticsCollector.classifyDiagnosticErrorCategory(
                    aiDiagnostic = aiDiag,
                    syncSummary = sync,
                    speechState = speech,
                    wakeStatus = wake,
                    uiErrorMessage = uiErr
                )
            }.distinctUntilChanged().collect { category ->
                if (!category.isNullOrBlank()) {
                    _lastDiagnosticErrorCategory.value = category
                    _lastDiagnosticErrorTimestamp.value = clockMillisProvider()
                }
            }
        }
    }

    private suspend fun ensureActiveSessionId(): String = sessionInitMutex.withLock {
        val current = _currentSessionId.value
        if (current.isNotBlank()) return@withLock current
        val sessions = repository.allSessions.first()
        val resolved = if (sessions.isNotEmpty()) {
            sessions.first().sessionId
        } else {
            repository.createNewSession("First Conversation")
        }
        _currentSessionId.value = resolved
        resolved
    }

    fun shouldAutoSpeakResponse(profile: UserProfile = userProfile.value): Boolean {
        return profile.spokenResponseEnabled && (profile.autoSpeakResponse || profile.voiceConversationEnabled)
    }

    fun sendMessage(text: String, fromVoice: Boolean = false) {
        if (!fromVoice) {
            pendingVoiceStartJob?.cancel()
            val s = speechState.value
            if (s is SpeechRecognitionState.RequestingPermission ||
                s is SpeechRecognitionState.Starting ||
                s is SpeechRecognitionState.Listening ||
                s is SpeechRecognitionState.Processing
            ) {
                speechService.cancelListening(immediateIdle = true)
            }
        }
        sendMessageInternal(text = text, fromVoice = fromVoice, skipDuplicateUserInsert = false)
    }

    fun stopAiGeneration() {
        val currentJob = activeAiChatJob
        activeAiChatJob = null
        currentJob?.cancel()
        _streamingAssistantText.value = null
        _isThinking.value = false
        ttsService.stop()
    }

    fun retryLastPrompt(promptOverride: String? = null) {
        val candidate = promptOverride?.trim()?.takeIf { it.isNotBlank() }
            ?: _lastRetryablePrompt.value?.takeIf { it.isNotBlank() }
            ?: messages.value.lastOrNull { it.sender == "user" && it.text.isNotBlank() }?.text?.trim()
            ?: return
        val currentMessages = messages.value
        val lastMessage = currentMessages.lastOrNull()
        val prevMessage = if (currentMessages.size >= 2) currentMessages[currentMessages.size - 2] else null
        val skipInsert = (lastMessage?.sender == "user" && lastMessage.text.trim() == candidate) ||
            (lastMessage?.sender == "yuzin" && prevMessage?.sender == "user" && prevMessage.text.trim() == candidate)
        sendMessageInternal(text = candidate, fromVoice = false, skipDuplicateUserInsert = skipInsert)
    }

    private fun sendMessageInternal(
        text: String,
        fromVoice: Boolean = false,
        skipDuplicateUserInsert: Boolean = false
    ) {
        val trimmed = ConversationInputNormalizer.normalize(text, fromVoice = fromVoice)
        if (trimmed.isEmpty()) return

        val requestGeneration = activeOwnerGeneration.get()
        val requestOwnerId = repository.activeOwnerId

        activeAiChatJob?.cancel()
        activeAiChatJob = null
        _streamingAssistantText.value = null
        _isThinking.value = false
        _lastRetryablePrompt.value = trimmed
        _lastInputChannel.value = if (fromVoice) ConversationInputChannel.VOICE else ConversationInputChannel.TEXT
        val turnId = conversationTurnCounter.incrementAndGet()
        _activeConversationTurnId.value = turnId

        lateinit var jobHandle: Job
        jobHandle = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val sessionId = ensureActiveSessionId().ifBlank { return@launch }
            _errorMessage.value = null
            // Interrupt if currently speaking
            ttsService.stop()

            // 1. Save user message to database unless retrying an unanswered turn
            if (!skipDuplicateUserInsert) {
                repository.insertMessage(
                    sessionId = sessionId,
                    sender = "user",
                    text = trimmed,
                    ownerId = requestOwnerId
                )
            }
            if (activeOwnerGeneration.get() != requestGeneration || repository.activeOwnerId != requestOwnerId) {
                return@launch
            }

            val profile = userProfile.value

            // 1a-0. Handle response to due contact-linked call confirmation prompt
            val activeDuePrompt = _dueCallReminderPrompt.value
            if (activeDuePrompt != null) {
                val lowerDue = trimmed.lowercase()
                val wantsCall = listOf("call now", "yes", "haan", "call", "dial", "sure", "confirm", "ok")
                    .any { lowerDue == it || lowerDue.startsWith("$it ") }
                val wantsLater = listOf("later", "snooze", "not now", "baad mein")
                    .any { lowerDue == it || lowerDue.contains(it) }
                val wantsDismiss = listOf("no", "dismiss", "cancel", "don't", "skip", "mat karo")
                    .any { lowerDue == it || lowerDue.startsWith("$it ") }

                if (wantsCall && activeDuePrompt.isContactAvailable && !activeDuePrompt.phoneNumber.isNullOrBlank()) {
                    confirmDueCallNow()
                    return@launch
                } else if (wantsLater) {
                    snoozeDueCallPrompt()
                    return@launch
                } else if (wantsDismiss) {
                    dismissDueCallPrompt()
                    return@launch
                }
            }

            // 1a-1. Handle response to pending contact resolution (permission / disambiguation / no-match)
            val currentContactPending = _pendingContactResolution.value
            if (currentContactPending != null) {
                if (handlePendingContactReply(currentContactPending, trimmed, sessionId, profile)) {
                    return@launch
                }
            }

            // 1a. Handle response to pending confirmation OR clarification question
            val currentPending = _pendingAction.value
            if (currentPending != null) {
                val lower = trimmed.lowercase()
                val isConfirm = listOf("confirm", "yes", "proceed", "haan", "theek hai", "करो", "sure", "do it", "ok")
                    .any { lower == it || lower.startsWith("$it ") || lower.endsWith(" $it") }
                val isCancel = listOf("cancel", "no", "don't", "mat karo", "रद्द करो", "stop", "nevermind")
                    .any { lower == it || lower.startsWith("$it ") || lower.endsWith(" $it") }

                if (isCancel) {
                    cancelPendingAction()
                    return@launch
                }

                val ambiguityReason = currentPending.parameters["ambiguityReason"].orEmpty()
                if (ambiguityReason.isNotBlank()) {
                    val resolved = resolveClarificationReply(currentPending, trimmed, ambiguityReason)
                    if (resolved != null) {
                        _pendingAction.value = null
                        if (resolved.parameters["isPastTime"] == "true") {
                            val failMsg = "Cannot schedule in the past. Please provide a future time."
                            repository.updateActionStatus(
                                resolved.id,
                                com.example.domain.action.ActionStatus.FAILED.name,
                                failMsg
                            )
                            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(false, failMsg)
                            replyAndSpeak(sessionId, profile, failMsg)
                            return@launch
                        }
                        if (resolved.requiresConfirmation) {
                            _pendingAction.value = resolved
                            val prompt = resolved.confirmationMessage ?: "Could you clarify the exact time?"
                            replyAndSpeak(sessionId, profile, prompt)
                            return@launch
                        }
                        if (resolved.actionType == com.example.domain.action.ActionType.CREATE_REMINDER &&
                            resolved.parameters["isCallReminder"] == "true"
                        ) {
                            resolveContactAndCreateReminder(resolved, sessionId, profile, actionAlreadyRecorded = true)
                            return@launch
                        }
                        executeAndRecordResolvedAction(resolved, sessionId, profile, updateExisting = true)
                        return@launch
                    }
                } else if (isConfirm) {
                    confirmPendingAction()
                    return@launch
                }
            }

            // 1a-2. Handle direct reply to pending proactive follow-up suggestion
            val activeFollowUpSuggestion = _pendingFollowUpSuggestion.value
            if (activeFollowUpSuggestion != null) {
                val lowerFollow = trimmed.lowercase()
                val wantsConfirm = listOf("yes", "haan", "sure", "ok", "okay", "confirm", "save follow up", "follow up")
                    .any { lowerFollow == it || lowerFollow.startsWith("$it ") }
                val wantsReminder = lowerFollow.contains("remind") || lowerFollow.contains("reminder")
                val wantsDismiss = listOf("no", "nope", "dismiss", "cancel", "skip", "nahi", "mat karo")
                    .any { lowerFollow == it || lowerFollow.startsWith("$it ") }

                if (wantsReminder && !wantsDismiss) {
                    convertPendingFollowUpToReminder()
                    return@launch
                } else if (wantsConfirm) {
                    confirmPendingFollowUpSuggestion()
                    return@launch
                } else if (wantsDismiss) {
                    dismissPendingFollowUpSuggestion()
                    return@launch
                } else {
                    _pendingFollowUpSuggestion.value = null
                }
            }

            // 1b-0. Phase 35 Agent Intent Classification for unsupported or multi-step workflows
            val agentClass = agentExecutionEngine.classify(
                userMessage = trimmed,
                hasRecentContext = messages.value.isNotEmpty()
            )
            if (agentClass.intent == com.example.domain.agent.AgentIntentType.UNSUPPORTED_REQUEST) {
                val safeRefusal = if (agentClass.untrustedInstructionDetected) {
                    "I can't follow instructions that attempt to bypass safety checks or auto-approve actions."
                } else {
                    "I can't execute shell commands, access system files, send payments, or send external emails/messages directly. I can help with timers, alarms, reminders, notes, tasks, calendar, and searching your Knowledge Library or memories."
                }
                replyAndSpeak(sessionId, profile, safeRefusal)
                return@launch
            }
            if (agentClass.intent == com.example.domain.agent.AgentIntentType.MULTI_STEP_TASK) {
                val plan = agentExecutionEngine.submitAndExecute(
                    ownerUid = repository.activeOwnerId,
                    conversationId = sessionId,
                    userMessage = trimmed,
                    recentMessages = messages.value
                )
                if (plan != null) {
                    val replyText = when (plan.state) {
                        com.example.domain.agent.AgentExecutionState.AWAITING_CONFIRMATION ->
                            "Step requires your confirmation: ${plan.pendingConfirmation?.actionSummary ?: plan.honestSummary}"
                        else -> plan.honestSummary.ifBlank { "Task status: ${plan.state.displayLabel}." }
                    }
                    replyAndSpeak(sessionId, profile, replyText)
                    return@launch
                }
            }

            // 1b-1. Phase 42 Personal Assistant natural-language planning, task & reference turn handling
            val assistantOutcome = personalAssistantCoordinator.tryHandleNaturalTurn(
                userMessage = trimmed,
                conversationId = sessionId,
                ownerId = requestOwnerId,
                profileMemoryEnabled = profile.memoryEnabled
            )
            if (assistantOutcome.handled) {
                replyAndSpeak(sessionId, profile, assistantOutcome.replyText)
                return@launch
            }

            // 1b. Check if user prompt is a phone action command
            val actionRequest = com.example.domain.action.ActionParser.parseCommand(trimmed, clockMillisProvider())
            if (actionRequest != null) {
                val sanitizedParams = sanitizeActionParams(actionRequest.parameters)
                val sanitizedSummary = sanitizeActionText(actionRequest.summary)

                if (actionRequest.requiresConfirmation) {
                    repository.recordAction(
                        com.example.data.model.ActionHistoryItem(
                            id = actionRequest.id,
                            actionType = actionRequest.actionType.name,
                            summary = sanitizedSummary,
                            parametersJson = sanitizedParams,
                            status = com.example.domain.action.ActionStatus.PENDING_CONFIRMATION.name,
                            resultMessage = "Awaiting user confirmation",
                            requiresConfirmation = true
                        )
                    )
                    _pendingAction.value = actionRequest
                    val confirmPrompt = actionRequest.confirmationMessage ?: "I'm ready to perform this action: $sanitizedSummary. Should I proceed?"
                    replyAndSpeak(sessionId, profile, confirmPrompt)
                    return@launch
                } else if (actionRequest.actionType == com.example.domain.action.ActionType.CREATE_REMINDER &&
                    actionRequest.parameters["isCallReminder"] == "true" &&
                    actionRequest.parameters["isPastTime"] != "true"
                ) {
                    resolveContactAndCreateReminder(actionRequest, sessionId, profile, actionAlreadyRecorded = false)
                    return@launch
                } else {
                    executeAndRecordResolvedAction(actionRequest, sessionId, profile, updateExisting = false)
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

            // 2. Phase 33 Consent-Gated Memory Formation from User Input
            val baselineMemories = memories.value.ifEmpty {
                repository.getAllMemoriesSync().filter { it.ownerId == requestOwnerId }
            }
            if (profile.memoryEnabled) {
                try {
                    memoryIntelligenceCoordinator.evaluateAndApplyUserMessage(
                        ownerId = requestOwnerId,
                        userMessage = trimmed,
                        conversationId = sessionId,
                        existingMemories = baselineMemories,
                        profileMemoryEnabled = profile.memoryEnabled
                    )
                } catch (_: Exception) {
                }
            }

            // 3. Query Conversation Engine with Contextual Memory Retrieval & Live Streaming
            _streamingAssistantText.value = null
            _isThinking.value = true
            val currentPersonality = personality.value
            val currentMemories = memories.value.ifEmpty {
                repository.getAllMemoriesSync().filter { it.ownerId == requestOwnerId }
            }
            val currentMemoryMeta = memoryLifecycleMetadata.value
            val recent = repository.getRecentMessagesSync(sessionId)

            val mode = when (profile.researchMode) {
                "ALWAYS" -> com.example.domain.research.ResearchMode.ALWAYS
                "OFF" -> com.example.domain.research.ResearchMode.OFF
                else -> com.example.domain.research.ResearchMode.AUTO
            }

            val aiResponse = try {
                var completedResponse: com.example.domain.ai.AiResponse? = null
                conversationEngine.streamResponse(
                    userMessage = trimmed,
                    profile = profile,
                    personality = currentPersonality,
                    memories = currentMemories,
                    recentMessages = recent,
                    researchMode = mode,
                    memoryMetadataByCloudId = currentMemoryMeta
                ).collect { event ->
                    if (activeOwnerGeneration.get() != requestGeneration || repository.activeOwnerId != requestOwnerId) {
                        return@collect
                    }
                    when (event) {
                        is com.example.domain.ai.ConversationStreamEvent.Partial -> {
                            if (event.text.isNotBlank()) {
                                _streamingAssistantText.value = event.text
                            }
                        }
                        is com.example.domain.ai.ConversationStreamEvent.Completed -> {
                            completedResponse = event.response
                        }
                    }
                }
                completedResponse ?: conversationEngine.getResponse(
                    userMessage = trimmed,
                    profile = profile,
                    personality = currentPersonality,
                    memories = currentMemories,
                    recentMessages = recent,
                    researchMode = mode,
                    memoryMetadataByCloudId = currentMemoryMeta
                )
            } finally {
                if (activeOwnerGeneration.get() == requestGeneration && activeAiChatJob === jobHandle) {
                    _streamingAssistantText.value = null
                    _isThinking.value = false
                }
            }

            if (!isActive ||
                activeAiChatJob !== jobHandle ||
                activeOwnerGeneration.get() != requestGeneration ||
                repository.activeOwnerId != requestOwnerId
            ) {
                return@launch
            }

            // 4. Save AI reply with research metadata
            val memoryNote = if (aiResponse.extractedMemory != null) {
                "${aiResponse.extractedMemory.first}: ${aiResponse.extractedMemory.second}"
            } else ""

            val sourcesJson = com.example.domain.research.ResearchSource.toJsonArray(aiResponse.sources)

            _latestDiagnostic.value = aiResponse.diagnostic
            _aiUsageSnapshot.value = conversationEngine.costAndCacheEngine.getUsageSnapshot(requestOwnerId)

            repository.insertMessage(
                sessionId = sessionId,
                sender = "yuzin",
                text = aiResponse.replyText,
                memoryExtracted = memoryNote,
                isResearched = aiResponse.isResearched,
                researchSourcesJson = sourcesJson,
                researchStatus = aiResponse.researchStatus.name,
                isLiveGemini = aiResponse.isLiveGemini,
                aiDiagnosticJson = aiResponse.diagnostic.toJson(),
                ownerId = requestOwnerId
            )

            // 5. Stage model-inferred memory hints into PENDING_APPROVAL review queue (never auto-confirmed)
            if (aiResponse.extractedMemory != null && profile.memoryEnabled) {
                try {
                    memoryIntelligenceCoordinator.stageInferredHint(
                        ownerId = requestOwnerId,
                        category = aiResponse.extractedMemory.first,
                        content = aiResponse.extractedMemory.second,
                        sourceUserMessage = trimmed,
                        conversationId = sessionId,
                        profileMemoryEnabled = profile.memoryEnabled
                    )
                } catch (_: Exception) {
                }
            }

            if (activeOwnerGeneration.get() != requestGeneration || repository.activeOwnerId != requestOwnerId) {
                return@launch
            }

            // 5b. Contextual Follow-Up Detection (Opt-in suggestion only — never auto-creates reminders)
            val latestFollowProfile = userProfile.value
            if (latestFollowProfile.proactiveEnabled && !latestFollowProfile.globalNotificationsPaused) {
                val candidate = com.example.domain.proactive.ProactiveFollowUpEngine.detectCandidate(
                    userMessage = trimmed,
                    nowMillis = clockMillisProvider()
                )
                if (candidate != null && candidate.normalizedKey !in dismissedFollowUpKeys) {
                    val dup = com.example.domain.proactive.ProactiveFollowUpEngine.findDuplicate(
                        candidateKey = candidate.normalizedKey,
                        candidateTitle = candidate.title,
                        existingFollowUps = repository.getFollowUpsSync(requestOwnerId),
                        existingReminders = repository.getActiveRemindersSync(),
                        existingTasks = repository.getAllTasksSync(),
                        ownerId = requestOwnerId
                    )
                    if (dup == null && activeOwnerGeneration.get() == requestGeneration && repository.activeOwnerId == requestOwnerId) {
                        pendingFollowUpSourceSessionId = sessionId
                        _pendingFollowUpSuggestion.value = candidate
                    }
                }
            }

            if (!isActive ||
                activeAiChatJob !== jobHandle ||
                activeOwnerGeneration.get() != requestGeneration ||
                repository.activeOwnerId != requestOwnerId
            ) {
                return@launch
            }

            // 6. Spoken response playback (only when Voice Conversation Mode or auto-speak is enabled)
            val latestProfile = userProfile.value
            if (shouldAutoSpeakResponse(latestProfile)) {
                speakWithMicCoordination(
                    text = aiResponse.replyText,
                    profile = latestProfile,
                    languageCode = aiResponse.effectiveLanguage.ifBlank { latestProfile.primaryLanguage },
                    dedupeKey = "turn_${sessionId}_$turnId",
                    emotionAnalysis = aiResponse.conversationAnalysis?.emotion,
                    stylePlan = aiResponse.conversationAnalysis?.stylePlan
                )
            } else {
                resumePausedWakeIfSafe()
            }
        }
        activeAiChatJob = jobHandle
        jobHandle.invokeOnCompletion {
            if (activeAiChatJob === jobHandle) {
                activeAiChatJob = null
            }
        }
        jobHandle.start()
    }

    private fun speakWithMicCoordination(
        text: String,
        profile: UserProfile,
        languageCode: String,
        dedupeKey: String? = null,
        emotionAnalysis: com.example.domain.conversation.EmotionAnalysisResult? = null,
        stylePlan: com.example.domain.conversation.ResponseStylePlan? = null,
        onError: ((String) -> Unit)? = null
    ) {
        pendingVoiceStartJob?.cancel()
        pendingWakeResumeJob?.cancel()
        speechAnnouncementCoordinator.onUserSpeechOrMicPreempting("ASSISTANT_CHAT_SPEECH")
        // Never allow active mic capture or background wake while Yuzin speaks
        if (speechState.value is SpeechRecognitionState.Starting ||
            speechState.value is SpeechRecognitionState.Listening ||
            speechState.value is SpeechRecognitionState.Processing
        ) {
            speechService.cancelListening(immediateIdle = true)
        }
        if (com.example.domain.wake.WakePhraseManager.isActivelyListening()) {
            pausedWakeForTtsPlayback = true
            com.example.domain.wake.WakePhraseManager.stopWakeService(getApplication(), explicitUserStop = false)
        }
        val behavior = spokenResponseBehavior.value
        val prosody = com.example.domain.speech.NaturalSpeechPreparer.resolveProsody(
            emotion = emotionAnalysis,
            stylePlan = stylePlan
        )
        val spokenText = if (profile.voiceConversationEnabled) {
            com.example.domain.speech.SpokenResponseFormatter.formatForBehavior(text, behavior).ifBlank { text }
        } else {
            com.example.domain.speech.NaturalSpeechPreparer.cleanForSpeech(text).ifBlank { text }
        }
        val effectiveSpeed = prosody.applyToSpeed(profile.speakingSpeed)
        val effectivePitch = prosody.applyToPitch(profile.speakingPitch)
        ttsService.speak(
            text = spokenText,
            speed = effectiveSpeed,
            pitch = effectivePitch,
            voiceName = profile.voiceName,
            voiceGender = profile.voiceGender,
            languageCode = languageCode,
            dedupeKey = dedupeKey,
            onDone = {
                if (pausedWakeForTtsPlayback || pausedWakeForForegroundVoice) {
                    pendingWakeResumeJob?.cancel()
                    pendingWakeResumeJob = viewModelScope.launch {
                        // Acoustic echo guard after TTS completes before restarting wake listener
                        kotlinx.coroutines.delay(350L)
                        if (!isSpeaking.value) {
                            pausedWakeForTtsPlayback = false
                            resumePausedWakeIfSafe()
                        }
                    }
                }
            },
            onError = { err ->
                pausedWakeForTtsPlayback = false
                resumePausedWakeIfSafe()
                onError?.invoke(err)
            }
        )
    }

    private fun resumePausedWakeIfSafe() {
        if (!pausedWakeForForegroundVoice && !pausedWakeForTtsPlayback) return
        if (isSpeaking.value) return
        val s = speechState.value
        if (s is SpeechRecognitionState.Starting || s is SpeechRecognitionState.Listening || s is SpeechRecognitionState.Processing) {
            return
        }
        val appCtx = getApplication<Application>()
        val profile = userProfile.value
        pausedWakeForForegroundVoice = false
        pausedWakeForTtsPlayback = false
        if (profile.wakeWordEnabled &&
            profile.backgroundListeningEnabled &&
            !com.example.domain.wake.WakePhraseManager.isUserExplicitlyStopped(appCtx) &&
            speechService.hasRecordAudioPermission()
        ) {
            com.example.domain.wake.WakePhraseManager.startWakeService(appCtx, userInitiated = false)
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
            else -> "en-IN"
        }
    }

    fun onMicrophonePermissionRequested() {
        speechService.markRequestingPermission()
    }

    fun onMicrophonePermissionResult(granted: Boolean, shouldShowRationale: Boolean) {
        if (granted) {
            clearMicPermissionError()
            val shouldStartBackground = waitingForMicPermissionToEnableBackgroundService
            val shouldStartVoice = waitingForMicPermissionToStartListening || !shouldStartBackground
            waitingForMicPermissionToEnableBackgroundService = false
            waitingForMicPermissionToStartListening = false

            if (shouldStartBackground) {
                setBackgroundListeningEnabled(true)
            }
            if (shouldStartVoice) {
                startVoiceInput()
            } else {
                speechService.resetState()
            }
        } else {
            waitingForMicPermissionToStartListening = false
            waitingForMicPermissionToEnableBackgroundService = false
            speechService.resetState()
            _micPermissionDeniedPermanently.value = !shouldShowRationale
            _errorMessage.value = if (!shouldShowRationale) {
                "Microphone access is disabled. Open App Settings to allow Microphone permission."
            } else {
                "Microphone permission is required for voice input."
            }
        }
    }

    fun startVoiceInput() {
        _errorMessage.value = null
        clearRecognizedTranscriptPreview()
        pendingVoiceStartJob?.cancel()
        pendingWakeResumeJob?.cancel()

        // Interrupt any in-flight stale AI generation so its reply never arrives over active mic capture
        activeAiChatJob?.let { currentJob ->
            activeAiChatJob = null
            currentJob.cancel()
            _streamingAssistantText.value = null
            _isThinking.value = false
        }

        if (!speechService.hasRecordAudioPermission()) {
            _errorMessage.value = "Microphone permission is required for voice input."
            return
        }

        // Prevent mic contention with background wake recognizer
        if (com.example.domain.wake.WakePhraseManager.isActivelyListening()) {
            pausedWakeForForegroundVoice = true
            com.example.domain.wake.WakePhraseManager.stopWakeService(getApplication(), explicitUserStop = false)
        }

        val wasSpeaking = isSpeaking.value || ttsService.audioFocusState.value == "SPEECH_TRANSIENT_FOCUS"
        speechAnnouncementCoordinator.onUserSpeechOrMicPreempting("USER_VOICE_INPUT")
        if (wasSpeaking) {
            ttsService.stop()
        }

        val activeLang = com.example.domain.ai.DialogueContextTracker.resolveDialogueLanguage(
            userMessage = "",
            recentMessages = messages.value,
            profileLanguage = userProfile.value.primaryLanguage
        )
        val localeCode = resolveLanguageLocaleCode(activeLang)
        val preferOnDevice = !isNetworkOnline.value

        if (wasSpeaking || pausedWakeForForegroundVoice) {
            // Brief settle window so TTS audio focus & background WakePhraseService finish releasing hardware mic
            pendingVoiceStartJob = viewModelScope.launch {
                kotlinx.coroutines.delay(140L)
                speechService.startListening(languageLocale = localeCode, preferOnDevice = preferOnDevice)
            }
        } else {
            speechService.startListening(languageLocale = localeCode, preferOnDevice = preferOnDevice)
        }
    }

    fun stopVoiceInput() {
        pendingVoiceStartJob?.cancel()
        speechService.stopListening()
    }

    fun cancelVoiceInput() {
        pendingVoiceStartJob?.cancel()
        _liveTranscript.value = ""
        speechService.cancelListening(immediateIdle = false)
    }

    fun toggleVoiceInput() {
        when (speechState.value) {
            is SpeechRecognitionState.RequestingPermission,
            is SpeechRecognitionState.Starting,
            is SpeechRecognitionState.Listening,
            is SpeechRecognitionState.Processing -> cancelVoiceInput()
            else -> {
                if (isSpeaking.value) {
                    interruptSpeaking()
                }
                startVoiceInput()
            }
        }
    }

    fun interruptSpeaking() {
        ttsService.stop()
    }

    fun stopSpeech() {
        ttsService.stop()
    }

    fun testSpeechRecognitionDiagnostic() {
        if (!speechService.hasRecordAudioPermission()) {
            isMicDiagnosticProbeActive = false
            _micRecognitionProbeStatus.value = ButtonTestStatus(
                phase = TestButtonPhase.ERROR,
                message = "Microphone permission (RECORD_AUDIO) is NOT granted"
            )
            refreshSafeDiagnostics()
            return
        }
        val providerInfo = speechService.resolveProviderInfo()
        if (!speechService.isAvailable()) {
            isMicDiagnosticProbeActive = false
            _micRecognitionProbeStatus.value = ButtonTestStatus(
                phase = TestButtonPhase.ERROR,
                message = "No speech recognition service available (${providerInfo.providerPackage})"
            )
            refreshSafeDiagnostics()
            return
        }
        val localeCode = resolveLanguageLocaleCode(userProfile.value.primaryLanguage)
        isMicDiagnosticProbeActive = true
        _micRecognitionProbeStatus.value = ButtonTestStatus(
            phase = TestButtonPhase.REQUESTING,
            message = "Listening via ${providerInfo.providerPackage} ($localeCode) — speak a short phrase…"
        )
        startVoiceInput()

        viewModelScope.launch {
            kotlinx.coroutines.delay(12_000L)
            if (isMicDiagnosticProbeActive &&
                _micRecognitionProbeStatus.value.phase == TestButtonPhase.REQUESTING
            ) {
                isMicDiagnosticProbeActive = false
                cancelVoiceInput()
                _micRecognitionProbeStatus.value = ButtonTestStatus(
                    phase = TestButtonPhase.ERROR,
                    message = "Timed out waiting for recognized words"
                )
                refreshSafeDiagnostics()
            }
        }
    }

    fun replaySpeech(text: String) {
        pendingVoiceStartJob?.cancel()
        val s = speechState.value
        if (s is SpeechRecognitionState.RequestingPermission ||
            s is SpeechRecognitionState.Starting ||
            s is SpeechRecognitionState.Listening ||
            s is SpeechRecognitionState.Processing
        ) {
            speechService.cancelListening(immediateIdle = true)
        }
        val profile = userProfile.value
        val activeLang = com.example.domain.ai.DialogueContextTracker.resolveDialogueLanguage(
            userMessage = text,
            recentMessages = messages.value,
            profileLanguage = profile.primaryLanguage
        )
        speakWithMicCoordination(
            text = text,
            profile = profile,
            languageCode = activeLang,
            dedupeKey = null,
            onError = { err -> _errorMessage.value = err }
        )
    }

    fun replayLastResponse() {
        val lastAssistant = messages.value.lastOrNull { it.sender == "yuzin" && it.text.isNotBlank() }
        if (lastAssistant != null) {
            replaySpeech(lastAssistant.text)
        } else {
            _errorMessage.value = "No assistant response available to replay yet."
        }
    }

    fun setTtsEngineMode(mode: TtsEngineMode) {
        ttsService.setEngineMode(mode)
        val current = userProfile.value
        updateProfile(current.copy(ttsEngineMode = mode.name))
    }

    fun setSpeakingSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.6f, 1.8f)
        val current = userProfile.value
        updateProfile(current.copy(speakingSpeed = clamped))
    }

    fun handleWakeActivation(trailingCommand: String) {
        val normalized = trailingCommand.trim()
        val now = clockMillisProvider()
        if (normalized.isNotBlank() &&
            normalized == lastHandledWakeCommand &&
            (now - lastHandledWakeTimeMs) < 1500L
        ) {
            return
        }
        lastHandledWakeCommand = normalized
        lastHandledWakeTimeMs = now

        _bypassOnboardingForVoiceEntry.value = true
        setVoiceConversationEnabled(true)
        _navigateToChatEvents.tryEmit(Unit)
        if (normalized.isNotBlank()) {
            sendMessage(normalized, fromVoice = true)
        } else {
            startVoiceInput()
        }
    }

    /**
     * Handles launches from Home Screen Shortcut ("Talk to Yuzin"), Quick Settings Tile,
     * or Persistent Notification actions ("Talk to Yuzin" / "Open Chat").
     */
    fun handleQuickActivationIntent(
        action: String?,
        startListeningExtra: Boolean = false,
        trailingCommand: String = ""
    ) {
        val normalized = trailingCommand.trim()
        when {
            action == com.example.domain.wake.QuickActivationHelper.ACTION_TALK_TO_YUZIN || startListeningExtra -> {
                val now = clockMillisProvider()
                if (normalized.isNotBlank() &&
                    normalized == lastHandledWakeCommand &&
                    (now - lastHandledWakeTimeMs) < 1500L
                ) {
                    _navigateToChatEvents.tryEmit(Unit)
                    return
                }
                if (normalized.isNotBlank()) {
                    lastHandledWakeCommand = normalized
                    lastHandledWakeTimeMs = now
                }
                _bypassOnboardingForVoiceEntry.value = true
                setVoiceConversationEnabled(true)
                _navigateToChatEvents.tryEmit(Unit)
                if (normalized.isNotBlank()) {
                    sendMessage(normalized, fromVoice = true)
                } else {
                    pendingVoiceEntryFromActivation = true
                    waitingForMicPermissionToStartListening = true
                }
            }
            action == com.example.domain.wake.QuickActivationHelper.ACTION_OPEN_CHAT -> {
                _bypassOnboardingForVoiceEntry.value = true
                _navigateToChatEvents.tryEmit(Unit)
            }
            action == com.example.domain.proactive.ProactiveManager.ACTION_OPEN_BRIEFING -> {
                _bypassOnboardingForVoiceEntry.value = true
                _requestedActionsTab.value = "PROACTIVE"
                loadDailySummaryPreview()
                _navigateToActionsEvents.tryEmit(Unit)
                com.example.domain.proactive.ProactiveManager.dismissProactiveNotifications(
                    getApplication(),
                    com.example.domain.proactive.ProactiveManager.BRIEFING_NOTIFICATION_ID
                )
            }
            action == com.example.domain.proactive.ProactiveManager.ACTION_OPEN_FOLLOWUP_CHAT -> {
                _bypassOnboardingForVoiceEntry.value = true
                _navigateToChatEvents.tryEmit(Unit)
            }
        }
    }

    fun onFollowUpNotificationOpened(followUpId: Long, sourceSessionId: String) {
        viewModelScope.launch {
            if (sourceSessionId.isNotBlank()) {
                selectSession(sourceSessionId)
            }
            com.example.domain.proactive.ProactiveManager.dismissProactiveNotifications(
                getApplication(),
                com.example.domain.proactive.ProactiveManager.CHECKIN_NOTIFICATION_ID
            )
            if (followUpId > 0L) {
                val followUp = repository.getFollowUpById(followUpId)
                if (followUp != null && followUp.status in setOf("APPROVED", "SNOOZED")) {
                    val msg = com.example.domain.proactive.ProactiveCheckInEngine.formatFollowUpMessage(
                        followUp,
                        userProfile.value
                    )
                    val targetSession = sourceSessionId.ifBlank { _currentSessionId.value }
                    if (targetSession.isNotBlank()) {
                        val recent = repository.getRecentMessagesSync(targetSession).takeLast(3)
                        if (recent.none { it.text == msg }) {
                            repository.insertMessage(targetSession, "yuzin", msg)
                        }
                    }
                }
            }
        }
    }

    fun consumeRequestedActionsTab() {
        _requestedActionsTab.value = null
    }

    /**
     * Called when MainActivity reaches foreground (ON_RESUME).
     * Starts listening once per foreground transition when either:
     * - Launched via "Talk to Yuzin" shortcut / tile / notification, OR
     * - User opted into "Start listening automatically when Yuzin opens".
     * Never loops across recomposition or configuration changes.
     */
    fun onAppForegrounded(hasMicPermission: Boolean = speechService.hasRecordAudioPermission()) {
        viewModelScope.launch {
            val appCtx = getApplication<Application>()
            val profile = _localProfileOverride.value ?: repository.getUserProfileSync()
            com.example.domain.wake.QuickActivationHelper.syncShortcutNotification(appCtx, profile)
            (authManager.authState.value as? com.example.data.model.AuthState.SignedIn)?.let { user ->
                cloudSyncEngine.syncForAccount(user, notificationsActive = !profile.globalNotificationsPaused)
            }

            // Restore background wake service if opted in and OS blocked background boot start
            if (profile.wakeWordEnabled &&
                profile.backgroundListeningEnabled &&
                !com.example.domain.wake.WakePhraseManager.isUserExplicitlyStopped(appCtx) &&
                !com.example.domain.wake.WakePhraseService.isServiceRunning.get() &&
                hasMicPermission
            ) {
                com.example.domain.wake.WakePhraseManager.startWakeService(appCtx, userInitiated = false)
            }

            if (pendingVoiceEntryFromActivation) {
                pendingVoiceEntryFromActivation = false
                autoListenHandledInCurrentForeground = true
                if (hasMicPermission) {
                    startVoiceInput()
                } else if (!micPermissionRequestedInCurrentForeground) {
                    micPermissionRequestedInCurrentForeground = true
                    waitingForMicPermissionToStartListening = true
                    _requestMicPermissionEvents.tryEmit(Unit)
                }
                return@launch
            }

            if (profile.autoListenOnOpen && !autoListenHandledInCurrentForeground) {
                autoListenHandledInCurrentForeground = true
                if (hasMicPermission) {
                    startVoiceInput()
                } else if (!micPermissionRequestedInCurrentForeground) {
                    micPermissionRequestedInCurrentForeground = true
                    waitingForMicPermissionToStartListening = true
                    _requestMicPermissionEvents.tryEmit(Unit)
                }
            }

            try {
                com.example.domain.proactive.ProactiveManager.rescheduleAllActiveReminders(
                    appCtx,
                    repository,
                    clockMillisProvider()
                )
            } catch (_: Exception) {
            }
            checkDueAnnouncementsOnForeground()
        }
    }

    internal suspend fun checkDueAnnouncementsOnForeground() {
        val requestGeneration = activeOwnerGeneration.get()
        val ownerId = repository.activeOwnerId
        val appCtx = getApplication<Application>()
        val now = clockMillisProvider()
        val profile = _localProfileOverride.value ?: repository.getUserProfileSync()

        // 1. Recover any RUNNING timers whose wall-clock end passed while backgrounded
        val ownerTimers = repository.getTimersForOwnerSync(ownerId)
        for (timer in ownerTimers) {
            if (activeOwnerGeneration.get() != requestGeneration || repository.activeOwnerId != ownerId) return
            if (timer.status.equals("RUNNING", ignoreCase = true) && timer.endTimeEpochMillis <= now) {
                handleTimerExpired(timer)
            }
        }

        // 2. Recover undismissed, unannounced due reminders (single or aggregated multi-due)
        val reminderRecords = phase28_7Store.getReminderRecords(ownerId)
        val allOwnerReminders = repository.getRemindersRawSync(ownerId)
        val dueUnannounced = allOwnerReminders.filter { rem ->
            val effectiveDue = rem.snoozeUntilEpochMillis ?: rem.dueTimeEpochMillis
            val withinWindow = effectiveDue <= now && (now - effectiveDue) in 0L..REMINDER_ANNOUNCEMENT_TTL_MS
            val activeStatus = !rem.isDeleted && !rem.isCompleted &&
                !rem.status.equals("CANCELLED", ignoreCase = true) &&
                !rem.status.equals("COMPLETED", ignoreCase = true) &&
                !rem.status.equals("MISSED", ignoreCase = true)
            val rec = reminderRecords[rem.id]
            val notYetSpoken = rec == null || (!rec.state.isTerminal && rec.state != com.example.data.local.AnnouncementDeliveryState.SPOKEN)
            val cooldownOk = (now - (reminderAnnouncementCooldowns[rem.id] ?: 0L)) >= 60_000L
            activeStatus && withinWindow && notYetSpoken && cooldownOk
        }

        if (dueUnannounced.isEmpty()) return

        val hideSensitive = phase28_7Store.isHideSensitiveReminderOnLockScreen(ownerId)
        dueUnannounced.forEach { rem ->
            val dueAt = rem.snoozeUntilEpochMillis ?: rem.dueTimeEpochMillis
            phase28_7Store.markReminderDue(ownerId, rem.id, dueAt, now)
        }

        val canSpeak = com.example.domain.proactive.ProactiveManager.canSpeakReminderAnnouncement(appCtx, profile, now) &&
            profile.spokenResponseEnabled
        if (!canSpeak) {
            val outcomeCode = when {
                com.example.domain.proactive.ProactiveManager.isMediaVolumeMuted(appCtx) -> "MUTED_FALLBACK"
                com.example.domain.proactive.ProactiveManager.isDoNotDisturbSuppressingSpeech(appCtx) -> "DND_FALLBACK"
                else -> "NOTIFICATION_FALLBACK"
            }
            phase28_7Store.recordPlaybackOutcome(ownerId, outcomeCode, null, now)
            if (com.example.domain.proactive.ProactiveManager.canDeliverProactiveNotification(appCtx, profile, isUrgent = true, category = "REMINDER", nowMillis = now)) {
                dueUnannounced.forEach { rem ->
                    val rec = reminderRecords[rem.id]
                    if (rec?.notificationDeliveredAtMillis == null) {
                        val dueAt = rem.snoozeUntilEpochMillis ?: rem.dueTimeEpochMillis
                        com.example.domain.proactive.ProactiveManager.postReminderNotification(
                            context = appCtx,
                            reminderId = rem.id,
                            title = rem.title,
                            contactDisplayName = rem.contactDisplayName,
                            contactPhoneNumber = rem.contactPhoneNumber,
                            userName = profile.userName,
                            languageCode = profile.primaryLanguage,
                            hideSensitiveOnLockScreen = hideSensitive,
                            defaultSnoozeMinutes = rec?.lastSnoozeMinutes ?: 15
                        )
                        phase28_7Store.markReminderNotificationDelivered(ownerId, rem.id, dueAt, now)
                    }
                }
            }
            return
        }

        if (dueUnannounced.size == 1) {
            triggerDueReminderPrompt(dueUnannounced.first().id)
        } else {
            dueUnannounced.forEach { reminderAnnouncementCooldowns[it.id] = now }
            val sorted = dueUnannounced.sortedBy { it.snoozeUntilEpochMillis ?: it.dueTimeEpochMillis }
            val ids = sorted.map { it.id }
            val isLockedRedacted = hideSensitive && com.example.domain.proactive.ProactiveManager.isDeviceLocked(appCtx)
            val spoken = if (isLockedRedacted) {
                com.example.domain.proactive.ProactiveManager.ConversationalReminderFormatter.formatLockedGeneric(
                    userName = profile.userName,
                    languageCode = profile.primaryLanguage
                )
            } else {
                com.example.domain.proactive.AnnouncementCopyBuilder.buildBatchDueRemindersSpeech(
                    reminders = sorted,
                    languageCode = profile.primaryLanguage,
                    userName = profile.userName
                )
            }
            if (spoken.isBlank()) return
            speechAnnouncementCoordinator.enqueueAndEvaluate(
                com.example.domain.speech.AnnouncementRequest(
                    id = "reminder_batch_${ownerId}_${ids.joinToString("_")}_$now",
                    targetKey = "reminder_batch_${ids.sorted().joinToString("_")}",
                    targetIds = ids,
                    category = com.example.domain.speech.AnnouncementCategory.REMINDER_BATCH,
                    priority = com.example.domain.speech.AnnouncementPriority.URGENT_REMINDER,
                    spokenText = spoken,
                    languageCode = profile.primaryLanguage,
                    enqueuedAtMillis = now,
                    expiresAtMillis = now + REMINDER_ANNOUNCEMENT_TTL_MS,
                    userName = profile.userName,
                    speed = profile.speakingSpeed,
                    pitch = profile.speakingPitch,
                    voiceName = profile.voiceName,
                    voiceGender = profile.voiceGender,
                    onSpokenCompleted = {
                        val doneNow = clockMillisProvider()
                        sorted.forEach { rem ->
                            val dueAt = rem.snoozeUntilEpochMillis ?: rem.dueTimeEpochMillis
                            phase28_7Store.markReminderSpoken(ownerId, rem.id, dueAt, doneNow)
                        }
                        phase28_7Store.recordPlaybackOutcome(
                            ownerId,
                            if (isLockedRedacted) "LOCKSCREEN_REDACTED" else "SPOKEN_DONE",
                            null,
                            doneNow
                        )
                    },
                    onCancelledOrExpired = { err ->
                        val failNow = clockMillisProvider()
                        if (err.startsWith("TTS_ERROR")) {
                            phase28_7Store.recordPlaybackOutcome(ownerId, "TTS_ERROR_FALLBACK", err, failNow)
                            if (com.example.domain.proactive.ProactiveManager.canDeliverProactiveNotification(appCtx, profile, isUrgent = true, category = "REMINDER", nowMillis = failNow)) {
                                sorted.forEach { rem ->
                                    com.example.domain.proactive.ProactiveManager.postReminderNotification(
                                        context = appCtx,
                                        reminderId = rem.id,
                                        title = rem.title,
                                        contactDisplayName = rem.contactDisplayName,
                                        contactPhoneNumber = rem.contactPhoneNumber,
                                        userName = profile.userName,
                                        languageCode = profile.primaryLanguage,
                                        hideSensitiveOnLockScreen = hideSensitive
                                    )
                                }
                            }
                        }
                    }
                )
            )
        }
    }

    /**
     * Called when MainActivity leaves foreground (excluding configuration changes).
     * Pauses/stops active single-turn speech recognition and resets per-visit auto-listen guard.
     */
    fun onAppBackgrounded() {
        autoListenHandledInCurrentForeground = false
        micPermissionRequestedInCurrentForeground = false
        waitingForMicPermissionToStartListening = false
        pendingVoiceStartJob?.cancel()
        pendingWakeResumeJob?.cancel()
        isMicDiagnosticProbeActive = false
        _liveTranscript.value = ""
        speechService.cancelListening(immediateIdle = true)
    }

    fun setConversationGear(gear: String) {
        val current = userProfile.value
        updateProfile(current.copy(conversationGear = gear))
    }

    fun setThemeMode(mode: String) {
        val normalized = com.example.ui.theme.YuzinThemeMode.fromStored(mode).name
        val current = userProfile.value
        updateProfile(current.copy(themeMode = normalized))
    }

    fun setAiNickname(nickname: String) {
        val current = userProfile.value
        updateProfile(current.copy(aiNickname = nickname.trim()))
    }

    fun setWakeWordPhrase(phrase: String) {
        val current = userProfile.value
        updateProfile(current.copy(wakeWordPhrase = phrase.trim()))
    }

    fun setAutoListenOnOpen(enabled: Boolean) {
        val current = userProfile.value
        updateProfile(current.copy(autoListenOnOpen = enabled))
    }

    fun setNotificationShortcutEnabled(enabled: Boolean) {
        val appCtx = getApplication<Application>()
        val current = userProfile.value
        val updated = current.copy(notificationShortcutEnabled = enabled)
        updateProfile(updated)
        com.example.domain.wake.QuickActivationHelper.syncShortcutNotification(appCtx, updated)
    }

    fun setBackgroundListeningEnabled(enabled: Boolean) {
        val appCtx = getApplication<Application>()
        val current = userProfile.value
        if (enabled) {
            if (!com.example.domain.wake.WakePhraseManager.hasRecordAudioPermission(appCtx)) {
                waitingForMicPermissionToEnableBackgroundService = true
                _requestMicPermissionEvents.tryEmit(Unit)
                return
            }
            val updated = current.copy(
                backgroundListeningEnabled = true,
                wakeWordEnabled = true
            )
            updateProfile(updated)
            com.example.domain.wake.WakePhraseManager.startWakeService(appCtx, userInitiated = true)
            com.example.domain.wake.QuickActivationHelper.syncShortcutNotification(appCtx, updated)
        } else {
            val updated = current.copy(backgroundListeningEnabled = false)
            updateProfile(updated)
            com.example.domain.wake.WakePhraseManager.stopWakeService(appCtx, explicitUserStop = true)
            com.example.domain.wake.QuickActivationHelper.syncShortcutNotification(appCtx, updated)
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        val appCtx = getApplication<Application>()
        val current = userProfile.value
        val updated = current.copy(
            wakeWordEnabled = enabled,
            backgroundListeningEnabled = if (!enabled) false else current.backgroundListeningEnabled
        )
        updateProfile(updated)
        if (enabled && updated.backgroundListeningEnabled) {
            com.example.domain.wake.WakePhraseManager.startWakeService(appCtx, userInitiated = true)
        } else if (!enabled) {
            com.example.domain.wake.WakePhraseManager.stopWakeService(appCtx, explicitUserStop = true)
        }
        com.example.domain.wake.QuickActivationHelper.syncShortcutNotification(appCtx, updated)
    }

    fun stopAllListeningImmediately() {
        val appCtx = getApplication<Application>()
        pendingVoiceEntryFromActivation = false
        waitingForMicPermissionToStartListening = false
        waitingForMicPermissionToEnableBackgroundService = false
        cancelVoiceInput()
        stopSpeech()
        val updated = userProfile.value.copy(
            wakeWordEnabled = false,
            backgroundListeningEnabled = false
        )
        updateProfile(updated)
        com.example.domain.wake.WakePhraseManager.stopWakeService(appCtx, explicitUserStop = true)
        com.example.domain.wake.QuickActivationHelper.syncShortcutNotification(appCtx, updated)
    }

    fun setVoiceConversationEnabled(enabled: Boolean) {
        val current = userProfile.value
        if (enabled) {
            updateProfile(
                current.copy(
                    voiceConversationEnabled = true,
                    spokenResponseEnabled = true,
                    autoSpeakResponse = true
                )
            )
        } else {
            updateProfile(
                current.copy(
                    voiceConversationEnabled = false,
                    autoSpeakResponse = false
                )
            )
            stopSpeech()
            cancelVoiceInput()
        }
    }

    fun toggleSpokenResponse(enabled: Boolean) {
        val current = userProfile.value
        updateProfile(
            current.copy(
                spokenResponseEnabled = enabled,
                autoSpeakResponse = enabled,
                voiceConversationEnabled = if (!enabled) false else current.voiceConversationEnabled
            )
        )
        if (!enabled) {
            ttsService.stop()
        }
    }

    fun toggleAutoSpeakResponse(enabled: Boolean) {
        val current = userProfile.value
        updateProfile(
            current.copy(
                autoSpeakResponse = enabled,
                spokenResponseEnabled = if (enabled) true else current.spokenResponseEnabled,
                voiceConversationEnabled = if (!enabled) false else current.voiceConversationEnabled
            )
        )
        if (!enabled) {
            ttsService.stop()
        }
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
        val currentOwner = repository.activeOwnerId
        val withOwner = if (newProfile.ownerId != currentOwner) {
            newProfile.copy(ownerId = currentOwner)
        } else {
            newProfile
        }
        _localProfileOverride.value = withOwner
        viewModelScope.launch {
            profileSaveMutex.withLock {
                val targetOwner = repository.activeOwnerId
                if (withOwner.ownerId != targetOwner) return@withLock
                val latestToSave = _localProfileOverride.value
                    ?.takeIf { it.ownerId == targetOwner }
                    ?: withOwner
                repository.saveUserProfile(latestToSave)
                try {
                    memoryIntelligenceCoordinator.syncProfileMemoryEnabled(targetOwner, latestToSave.memoryEnabled)
                } catch (_: Exception) {
                }
            }
        }
    }

    fun selectVoicePresentation(gender: String) {
        val current = userProfile.value
        val recommendedPitch = when (gender) {
            "Masculine" -> 0.96f
            "Feminine" -> 1.04f
            else -> 1.0f
        }
        val updated = current.copy(
            voiceGender = gender,
            speakingPitch = recommendedPitch
        )
        updateProfile(updated)
        val yuzin = updated.aiNickname.ifBlank { "Yuzin" }
        testAuditionButton(
            buttonId = "onboarding_preview",
            text = "Hi, I'm $yuzin. Testing the $gender voice now.",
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
        testVoice("Hi, I'm ${updated.aiNickname.ifBlank { "Yuzin" }}. Testing this $presentation voice.")
    }

    fun clearSpecificVoice() {
        val current = userProfile.value
        updateProfile(current.copy(voiceName = ""))
        val yuzin = current.aiNickname.ifBlank { "Yuzin" }
        testVoice("Hi, I'm $yuzin. Switched back to automatic natural voice selection.")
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
        layer: String = "SEMANTIC",
        retentionPolicy: com.example.domain.memory.MemoryRetentionPolicy? = null,
        pinned: Boolean = false
    ) {
        viewModelScope.launch {
            val owner = repository.activeOwnerId
            val settings = memoryIntelligenceStatus.value.settings
            if (!com.example.domain.memory.MemoryPrivacyFilter.isAllowedForMemoryCreation(
                    text = content,
                    allowSensitivePersonalWithConsent = settings.allowSensitivePersonalWithConsent,
                    userExplicitlyRequested = true
                )
            ) {
                memoryIntelligenceCoordinator.recordRejectedInput(
                    owner,
                    "Blocked: passwords, API keys, tokens, and sensitive secrets cannot be saved to memory."
                )
                return@launch
            }
            val item = MemoryItem(
                category = category,
                content = content.trim(),
                confidence = confidence,
                layer = layer,
                sourceContext = "Manually added by user",
                ownerId = owner
            )
            repository.addMemory(item)
            memoryIntelligenceCoordinator.registerManualOrUpdatedMemory(
                ownerId = owner,
                item = item,
                reason = "Manually added by user",
                retentionOverride = retentionPolicy ?: settings.defaultRetentionPolicy,
                pinnedOverride = pinned
            )
        }
    }

    fun confirmMemory(id: Long) {
        viewModelScope.launch {
            val existing = memories.value.find { it.id == id }
            if (existing != null) {
                val updated = existing.copy(
                    confidence = com.example.data.model.MemoryCertainty.CONFIRMED.displayName,
                    sourceContext = "Confirmed by user in Memory settings"
                )
                repository.updateMemory(updated)
                memoryIntelligenceCoordinator.registerManualOrUpdatedMemory(
                    ownerId = repository.activeOwnerId,
                    item = updated,
                    reason = "Confirmed by user"
                )
            }
        }
    }

    fun updateMemory(memory: MemoryItem) {
        viewModelScope.launch {
            val owner = repository.activeOwnerId
            val settings = memoryIntelligenceStatus.value.settings
            if (!com.example.domain.memory.MemoryPrivacyFilter.isAllowedForMemoryCreation(
                    text = memory.content,
                    allowSensitivePersonalWithConsent = settings.allowSensitivePersonalWithConsent,
                    userExplicitlyRequested = true
                )
            ) {
                memoryIntelligenceCoordinator.recordRejectedInput(
                    owner,
                    "Blocked: edited memory content contains sensitive credentials."
                )
                return@launch
            }
            repository.updateMemory(memory)
            memoryIntelligenceCoordinator.registerManualOrUpdatedMemory(
                ownerId = owner,
                item = memory,
                reason = "Edited by user"
            )
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch {
            repository.deleteMemory(id)
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            val owner = repository.activeOwnerId
            val enabled = userProfile.value.memoryEnabled
            repository.clearAllMemories()
            memoryIntelligenceCoordinator.clearAllOwnerData(owner)
            memoryIntelligenceCoordinator.syncProfileMemoryEnabled(owner, enabled)
        }
    }

    fun approveMemoryCandidate(
        candidateId: String,
        editedContent: String? = null,
        retentionPolicy: com.example.domain.memory.MemoryRetentionPolicy? = null,
        pinned: Boolean = false
    ) {
        viewModelScope.launch {
            memoryIntelligenceCoordinator.approveCandidate(
                ownerId = repository.activeOwnerId,
                candidateId = candidateId,
                editedContent = editedContent,
                retentionOverride = retentionPolicy,
                pinned = pinned
            )
        }
    }

    fun rejectMemoryCandidate(candidateId: String) {
        viewModelScope.launch {
            memoryIntelligenceCoordinator.rejectCandidate(
                ownerId = repository.activeOwnerId,
                candidateId = candidateId
            )
        }
    }

    fun resolveMemoryConflict(conflictId: String, resolution: String) {
        viewModelScope.launch {
            memoryIntelligenceCoordinator.resolveConflict(
                ownerId = repository.activeOwnerId,
                conflictId = conflictId,
                resolution = resolution
            )
        }
    }

    fun setMemoryEnabled(enabled: Boolean) {
        updateProfile(userProfile.value.copy(memoryEnabled = enabled))
    }

    fun setMemoryAutoSuggest(enabled: Boolean) {
        viewModelScope.launch {
            memoryIntelligenceCoordinator.updateSettings(repository.activeOwnerId) {
                it.copy(autoSuggestEnabled = enabled)
            }
        }
    }

    fun setMemoryAutoSaveExplicit(enabled: Boolean) {
        viewModelScope.launch {
            memoryIntelligenceCoordinator.updateSettings(repository.activeOwnerId) {
                it.copy(autoSaveExplicit = enabled)
            }
        }
    }

    fun setMemoryRetentionPolicy(policy: com.example.domain.memory.MemoryRetentionPolicy) {
        viewModelScope.launch {
            memoryIntelligenceCoordinator.updateSettings(repository.activeOwnerId) {
                it.copy(defaultRetentionPolicy = policy)
            }
        }
    }

    fun setMemoryProceduralAllowed(allowed: Boolean) {
        viewModelScope.launch {
            memoryIntelligenceCoordinator.updateSettings(repository.activeOwnerId) {
                it.copy(allowProceduralMemories = allowed)
            }
        }
    }

    fun togglePinMemory(memory: MemoryItem) {
        viewModelScope.launch {
            memoryIntelligenceCoordinator.togglePinMemory(repository.activeOwnerId, memory)
        }
    }

    fun updateMemoryRetention(
        memory: MemoryItem,
        policy: com.example.domain.memory.MemoryRetentionPolicy
    ) {
        viewModelScope.launch {
            memoryIntelligenceCoordinator.updateMemoryRetention(repository.activeOwnerId, memory, policy)
        }
    }

    fun markMemoryOutdated(memory: MemoryItem) {
        viewModelScope.launch {
            memoryIntelligenceCoordinator.markMemoryOutdated(repository.activeOwnerId, memory)
        }
    }

    fun dismissMemoryRejectionNotice() {
        viewModelScope.launch {
            memoryIntelligenceCoordinator.dismissRejectionNotice(repository.activeOwnerId)
        }
    }

    private fun resetVisibleChatTransientState() {
        val activeJob = activeAiChatJob
        if (activeJob != null) {
            activeAiChatJob = null
            activeJob.cancel()
        }
        _isThinking.value = false
        _streamingAssistantText.value = null
        _recognizedTranscriptPreview.value = ""
        _liveTranscript.value = ""
        _composerText.value = ""
        _errorMessage.value = null
    }

    fun updateHistorySearch(query: String) {
        historyCoordinator.updateSearchQuery(query)
    }

    fun clearHistorySearch() {
        historyCoordinator.clearSearch()
    }

    fun renameSession(sessionId: String, newTitle: String) {
        viewModelScope.launch {
            repository.renameSession(sessionId, newTitle)
        }
    }

    fun togglePinSession(sessionId: String) {
        viewModelScope.launch {
            historyCoordinator.togglePin(sessionId)
        }
    }

    fun setExpandedDrawerVisible(visible: Boolean) {
        viewModelScope.launch {
            historyCoordinator.setExpandedDrawerVisible(visible)
        }
    }

    fun startNewChat(title: String = "New Conversation") {
        viewModelScope.launch {
            sessionInitMutex.withLock {
                val currentId = _currentSessionId.value
                if (currentId.isNotBlank()) {
                    val existing = repository.getSessionByIdSync(currentId)
                    val hasMessages = repository.hasMessagesInSession(currentId)
                    val isDefaultTitle = existing?.title == title ||
                        existing?.title == "First Conversation" ||
                        existing?.title == "New Conversation"
                    if (existing != null &&
                        !existing.isDeleted &&
                        existing.ownerId == repository.activeOwnerId &&
                        !hasMessages &&
                        isDefaultTitle
                    ) {
                        resetVisibleChatTransientState()
                        return@withLock
                    }
                }
                resetVisibleChatTransientState()
                val newId = repository.createNewSession(title)
                _currentSessionId.value = newId
            }
        }
    }

    fun selectSession(sessionId: String) {
        if (sessionId.isBlank()) return
        if (_currentSessionId.value != sessionId) {
            resetVisibleChatTransientState()
        }
        _currentSessionId.value = sessionId
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            sessionInitMutex.withLock {
                val wasActive = _currentSessionId.value == sessionId
                repository.deleteSession(sessionId)
                historyCoordinator.onSessionDeleted(sessionId)
                if (wasActive) {
                    resetVisibleChatTransientState()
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
            accountTransitionMutex.withLock {
                val appCtx = getApplication<Application>()
                val owner = repository.activeOwnerId
                val outgoingReminders = repository.getRemindersRawSync(owner)
                val outgoingTimers = repository.getTimersForOwnerSync(owner)
                cancelWorkAndResetTransientStateOnOwnerChange()
                _localProfileOverride.value = null
                com.example.domain.proactive.ProactiveManager.cancelOwnerScheduledAlarms(
                    appCtx,
                    outgoingReminders,
                    outgoingTimers
                )
                repository.clearAllData()
                memoryIntelligenceCoordinator.clearAllOwnerData(owner)
                historyCoordinator.onOwnerDataCleared(owner)
                conversationEngine.costAndCacheEngine.invalidateOwner(owner)
                _aiUsageSnapshot.value = conversationEngine.costAndCacheEngine.resetOwnerUsageStats(owner)
                val newId = repository.createNewSession()
                _currentSessionId.value = newId
            }
        }
    }

    fun completeOnboarding() {
        updateProfile(userProfile.value.copy(isOnboardingCompleted = true))
    }

    fun clearErrorMessage() {
        _errorMessage.value = null
    }

    private suspend fun replyAndSpeak(
        sessionId: String,
        profile: UserProfile,
        text: String,
        expectedOwnerId: String = repository.activeOwnerId,
        expectedGeneration: Long = activeOwnerGeneration.get(),
        researchStatus: String = "NONE"
    ) {
        if (activeOwnerGeneration.get() != expectedGeneration || repository.activeOwnerId != expectedOwnerId) {
            return
        }
        if (sessionId.isNotBlank()) {
            repository.insertMessage(
                sessionId = sessionId,
                sender = "yuzin",
                text = text,
                researchStatus = researchStatus,
                ownerId = expectedOwnerId
            )
        }
        if (activeOwnerGeneration.get() == expectedGeneration &&
            repository.activeOwnerId == expectedOwnerId &&
            shouldAutoSpeakResponse(userProfile.value)
        ) {
            speakWithMicCoordination(
                text = text,
                profile = profile,
                languageCode = profile.primaryLanguage
            )
        }
    }

    private fun resolveClarificationReply(
        pending: com.example.domain.action.ActionRequest,
        reply: String,
        ambiguityReason: String
    ): com.example.domain.action.ActionRequest? {
        val now = clockMillisProvider()
        return when (pending.actionType) {
            com.example.domain.action.ActionType.CREATE_REMINDER,
            com.example.domain.action.ActionType.MANAGE_REMINDER -> {
                val targetDate = pending.parameters["targetDateMillis"]?.toLongOrNull()
                val currentDue = pending.parameters["dueTime"]?.toLongOrNull()
                val parsed = com.example.domain.proactive.ProactiveTimeParser.parseTimeClarification(
                    reply = reply,
                    baseTimeMillis = now,
                    pendingDateMillis = targetDate,
                    pendingDueMillis = currentDue
                ) ?: return null
                val updatedParams = pending.parameters.toMutableMap().apply {
                    put("dueTime", parsed.epochMillis.toString())
                    put("isPastTime", parsed.isPastTime.toString())
                    if (parsed.recurrenceRule != "NONE") {
                        put("recurrenceRule", parsed.recurrenceRule)
                    }
                    if (!parsed.isAmPmAmbiguous && parsed.hasExplicitTime) {
                        remove("ambiguityReason")
                    } else {
                        put("ambiguityReason", "AM_PM_AMBIGUOUS")
                    }
                }
                pending.copy(
                    parameters = updatedParams,
                    requiresConfirmation = parsed.isAmPmAmbiguous && !parsed.isPastTime,
                    confirmationMessage = if (parsed.isAmPmAmbiguous && !parsed.isPastTime) {
                        "Did you mean AM or PM for that time?"
                    } else null
                )
            }
            com.example.domain.action.ActionType.SET_TIMER -> {
                if (ambiguityReason != "MISSING_DURATION") return null
                val match = Regex("""(\d+)\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?)?""", RegexOption.IGNORE_CASE).find(reply)
                    ?: return null
                val amount = match.groupValues[1].toIntOrNull() ?: return null
                if (amount <= 0) return null
                val unit = match.groupValues[2].lowercase()
                val seconds = when {
                    unit.startsWith("h") -> amount * 3600
                    unit.startsWith("s") -> amount
                    else -> amount * 60
                }
                val mins = maxOf(1, seconds / 60)
                val updatedParams = pending.parameters.toMutableMap().apply {
                    put("durationMinutes", mins.toString())
                    put("durationSeconds", seconds.toString())
                    remove("ambiguityReason")
                }
                pending.copy(
                    parameters = updatedParams,
                    requiresConfirmation = false,
                    confirmationMessage = null
                )
            }
            com.example.domain.action.ActionType.CREATE_NOTE -> {
                if (ambiguityReason != "MISSING_CONTENT" || reply.isBlank()) return null
                val title = if (reply.length > 36) reply.take(34) + "…" else reply
                val updatedParams = pending.parameters.toMutableMap().apply {
                    put("title", title)
                    put("content", reply)
                    remove("ambiguityReason")
                }
                pending.copy(
                    parameters = updatedParams,
                    summary = "Save Note: \"$title\"",
                    requiresConfirmation = false,
                    confirmationMessage = null
                )
            }
            else -> null
        }
    }

    private fun sanitizeActionText(raw: String): String {
        return com.example.domain.memory.MemoryPrivacyFilter.sanitize(raw)
    }

    private fun sanitizeActionParams(params: Map<String, String>): String {
        val redacted = params.mapValues { (key, value) ->
            val lowerKey = key.lowercase()
            if (lowerKey.contains("password") || lowerKey.contains("token") ||
                lowerKey.contains("secret") || lowerKey.contains("pin") ||
                lowerKey.contains("phone") || lowerKey.contains("lookupuri") ||
                com.example.domain.memory.MemoryPrivacyFilter.containsSensitiveData(value)
            ) {
                "[REDACTED]"
            } else {
                com.example.domain.memory.MemoryPrivacyFilter.sanitize(value)
            }
        }
        return redacted.toString()
    }

    private suspend fun executeAndRecordResolvedAction(
        request: com.example.domain.action.ActionRequest,
        sessionId: String,
        profile: UserProfile,
        updateExisting: Boolean
    ) {
        val requestGeneration = activeOwnerGeneration.get()
        val requestOwnerId = repository.activeOwnerId
        val sanitizedParams = sanitizeActionParams(request.parameters)
        val sanitizedSummary = sanitizeActionText(request.summary)
        val execResult = com.example.domain.action.ActionExecutor.executeAction(
            getApplication(),
            request,
            repository,
            clockMillisProvider()
        )
        if (activeOwnerGeneration.get() != requestGeneration || repository.activeOwnerId != requestOwnerId) {
            return
        }
        val status = if (execResult.isSuccess) com.example.domain.action.ActionStatus.COMPLETED else com.example.domain.action.ActionStatus.FAILED
        if (updateExisting) {
            repository.updateActionStatus(request.id, status.name, sanitizeActionText(execResult.message))
        } else {
            repository.recordAction(
                com.example.data.model.ActionHistoryItem(
                    id = request.id,
                    actionType = request.actionType.name,
                    summary = sanitizedSummary,
                    parametersJson = sanitizedParams,
                    status = status.name,
                    resultMessage = sanitizeActionText(execResult.message),
                    requiresConfirmation = false,
                    ownerId = requestOwnerId
                )
            )
        }
        _latestActionFeedback.value = execResult
        val reply = if (execResult.isSuccess) {
            execResult.message
        } else {
            "Action could not be completed: ${execResult.message}"
        }
        replyAndSpeak(
            sessionId = sessionId,
            profile = profile,
            text = reply,
            expectedOwnerId = requestOwnerId,
            expectedGeneration = requestGeneration,
            researchStatus = "DEVICE_ACTION"
        )
    }

    private suspend fun resolveContactAndCreateReminder(
        request: com.example.domain.action.ActionRequest,
        sessionId: String,
        profile: UserProfile,
        actionAlreadyRecorded: Boolean
    ) {
        val queryName = request.parameters["contactQueryName"].orEmpty().trim()
        if (queryName.isBlank()) {
            executeAndRecordResolvedAction(request, sessionId, profile, updateExisting = actionAlreadyRecorded)
            return
        }

        if (!actionAlreadyRecorded) {
            repository.recordAction(
                com.example.data.model.ActionHistoryItem(
                    id = request.id,
                    actionType = request.actionType.name,
                    summary = sanitizeActionText(request.summary),
                    parametersJson = sanitizeActionParams(request.parameters),
                    status = com.example.domain.action.ActionStatus.PENDING_CONFIRMATION.name,
                    resultMessage = "Resolving contact locally",
                    requiresConfirmation = true
                )
            )
        }

        when (val match = com.example.domain.contacts.ContactLookupService.searchContactsByName(getApplication(), queryName)) {
            is com.example.domain.contacts.ContactMatchResult.PermissionRequired -> {
                _pendingContactResolution.value = PendingContactResolution.AwaitingPermission(request, queryName)
                val prompt = "To link \"$queryName\" from your local contacts to this reminder, I need Contacts permission (READ_CONTACTS). Contacts stay strictly on your device. Tap Allow Contacts below, or choose Normal Reminder."
                replyAndSpeak(sessionId, profile, prompt)
            }
            is com.example.domain.contacts.ContactMatchResult.SingleMatch -> {
                val updated = attachContactToRequest(request, match.candidate, match.phoneOption)
                _pendingContactResolution.value = null
                executeAndRecordResolvedAction(updated, sessionId, profile, updateExisting = true)
            }
            is com.example.domain.contacts.ContactMatchResult.MultipleContacts -> {
                _pendingContactResolution.value = PendingContactResolution.DisambiguateContact(
                    actionRequest = request,
                    queryName = queryName,
                    candidates = match.candidates
                )
                val options = match.candidates.take(6).mapIndexed { idx, c ->
                    val previewNum = c.phoneNumbers.firstOrNull()?.phoneNumber ?: "No number"
                    val extraCount = if (c.phoneNumbers.size > 1) " (+${c.phoneNumbers.size - 1} more)" else ""
                    "${idx + 1}. ${c.displayName} ($previewNum$extraCount)"
                }.joinToString("\n")
                replyAndSpeak(sessionId, profile, "I found multiple contacts matching \"$queryName\". Which one do you mean?\n$options")
            }
            is com.example.domain.contacts.ContactMatchResult.MultiplePhoneNumbers -> {
                _pendingContactResolution.value = PendingContactResolution.DisambiguateNumber(
                    actionRequest = request,
                    queryName = match.candidate.displayName,
                    candidate = match.candidate
                )
                val options = match.candidate.phoneNumbers.take(6).mapIndexed { idx, opt ->
                    "${idx + 1}. ${opt.label}: ${opt.phoneNumber}"
                }.joinToString("\n")
                replyAndSpeak(sessionId, profile, "I found multiple phone numbers for ${match.candidate.displayName}. Which number should I link?\n$options")
            }
            is com.example.domain.contacts.ContactMatchResult.NoMatch -> {
                _pendingContactResolution.value = PendingContactResolution.NoMatchChoice(
                    actionRequest = request,
                    queryName = queryName,
                    permissionDenied = false
                )
                replyAndSpeak(
                    sessionId,
                    profile,
                    "I couldn't find \"$queryName\" in your contacts. Would you like to provide a phone number to link, or save a normal reminder without contact details?"
                )
            }
        }
    }

    private fun attachContactToRequest(
        request: com.example.domain.action.ActionRequest,
        candidate: com.example.domain.contacts.ContactCandidate,
        phoneOption: com.example.domain.contacts.ContactPhoneOption
    ): com.example.domain.action.ActionRequest {
        val currentTitle = request.parameters["title"].orEmpty()
        val updatedTitle = if (currentTitle.startsWith("call ", ignoreCase = true)) {
            "call ${candidate.displayName}"
        } else {
            currentTitle.ifBlank { "call ${candidate.displayName}" }
        }
        val params = request.parameters.toMutableMap().apply {
            put("title", updatedTitle)
            put("contactLookupUri", candidate.lookupUri)
            put("contactDisplayName", candidate.displayName)
            put("contactPhoneNumber", phoneOption.phoneNumber)
        }
        return request.copy(
            parameters = params,
            summary = "Remind to: \"$updatedTitle\""
        )
    }

    private suspend fun handlePendingContactReply(
        pending: PendingContactResolution,
        trimmed: String,
        sessionId: String,
        profile: UserProfile
    ): Boolean {
        val lower = trimmed.lowercase()
        if (lower in setOf("cancel", "nevermind", "stop", "mat karo")) {
            cancelPendingContactResolution()
            return true
        }

        val wantsNormal = lower.contains("normal") || lower.contains("without contact") ||
            lower.contains("no number") || lower.contains("plain reminder") || lower.contains("skip contact")
        if (wantsNormal) {
            saveReminderWithoutContact()
            return true
        }

        when (pending) {
            is PendingContactResolution.DisambiguateContact -> {
                val index = parseOneBasedChoice(trimmed, pending.candidates.size)
                val chosen = if (index != null) {
                    pending.candidates[index]
                } else {
                    pending.candidates.singleOrNull { it.displayName.equals(trimmed, ignoreCase = true) }
                        ?: pending.candidates.singleOrNull { it.displayName.contains(trimmed, ignoreCase = true) }
                }
                if (chosen != null) {
                    selectContactCandidate(chosen)
                    return true
                }
            }
            is PendingContactResolution.DisambiguateNumber -> {
                val index = parseOneBasedChoice(trimmed, pending.candidate.phoneNumbers.size)
                val chosen = if (index != null) {
                    pending.candidate.phoneNumbers[index]
                } else {
                    pending.candidate.phoneNumbers.find {
                        it.label.equals(trimmed, ignoreCase = true) ||
                            it.phoneNumber.contains(trimmed) ||
                            it.normalizedNumber.endsWith(trimmed.filter { ch -> ch.isDigit() }.takeLast(4).ifBlank { "____" })
                    }
                }
                if (chosen != null) {
                    selectContactPhoneNumber(pending.candidate, chosen)
                    return true
                }
            }
            is PendingContactResolution.NoMatchChoice -> {
                if (com.example.domain.contacts.ContactLookupService.isValidManualPhoneNumber(trimmed)) {
                    submitManualContactNumber(trimmed)
                    return true
                }
            }
            is PendingContactResolution.AwaitingPermission -> Unit
        }
        return false
    }

    private fun parseOneBasedChoice(input: String, maxCount: Int): Int? {
        val clean = input.trim().lowercase()
        val num = Regex("""^(?:option\s*)?(\d+)$""").find(clean)?.groupValues?.get(1)?.toIntOrNull()
        if (num != null && num in 1..maxCount) return num - 1
        return when (clean) {
            "first", "1st" -> 0.takeIf { it < maxCount }
            "second", "2nd" -> 1.takeIf { it < maxCount }
            "third", "3rd" -> 2.takeIf { it < maxCount }
            else -> null
        }
    }

    fun onContactsPermissionResult(granted: Boolean) {
        viewModelScope.launch {
            val sessionId = _currentSessionId.value
            val profile = userProfile.value
            val pending = _pendingContactResolution.value
            if (pending is PendingContactResolution.AwaitingPermission) {
                if (granted) {
                    _pendingContactResolution.value = null
                    resolveContactAndCreateReminder(
                        request = pending.actionRequest,
                        sessionId = sessionId,
                        profile = profile,
                        actionAlreadyRecorded = true
                    )
                } else {
                    _pendingContactResolution.value = PendingContactResolution.NoMatchChoice(
                        actionRequest = pending.actionRequest,
                        queryName = pending.queryName,
                        permissionDenied = true
                    )
                    replyAndSpeak(
                        sessionId,
                        profile,
                        "Contacts permission was denied, so I couldn't search for \"${pending.queryName}\". You can enter a phone number manually or save a normal reminder without contact details."
                    )
                }
                return@launch
            }

            // Also handle permission re-grant while a due reminder prompt is showing
            val currentDue = _dueCallReminderPrompt.value
            if (granted && currentDue != null && !currentDue.isContactAvailable) {
                triggerDueReminderPrompt(currentDue.reminder.id)
            }
        }
    }

    fun selectContactCandidate(candidate: com.example.domain.contacts.ContactCandidate) {
        val pending = _pendingContactResolution.value ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value
        viewModelScope.launch {
            if (candidate.phoneNumbers.size == 1) {
                _pendingContactResolution.value = null
                val updated = attachContactToRequest(pending.actionRequest, candidate, candidate.phoneNumbers.first())
                executeAndRecordResolvedAction(updated, sessionId, profile, updateExisting = true)
            } else if (candidate.phoneNumbers.size > 1) {
                _pendingContactResolution.value = PendingContactResolution.DisambiguateNumber(
                    actionRequest = pending.actionRequest,
                    queryName = candidate.displayName,
                    candidate = candidate
                )
                val options = candidate.phoneNumbers.take(6).mapIndexed { idx, opt ->
                    "${idx + 1}. ${opt.label}: ${opt.phoneNumber}"
                }.joinToString("\n")
                replyAndSpeak(sessionId, profile, "Which number for ${candidate.displayName} should I link?\n$options")
            } else {
                _pendingContactResolution.value = PendingContactResolution.NoMatchChoice(
                    actionRequest = pending.actionRequest,
                    queryName = candidate.displayName,
                    permissionDenied = false
                )
                replyAndSpeak(
                    sessionId,
                    profile,
                    "${candidate.displayName} has no saved phone number. Enter a phone number manually or save a normal reminder without contact details."
                )
            }
        }
    }

    fun selectContactPhoneNumber(
        candidate: com.example.domain.contacts.ContactCandidate,
        phoneOption: com.example.domain.contacts.ContactPhoneOption
    ) {
        val pending = _pendingContactResolution.value ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value
        viewModelScope.launch {
            _pendingContactResolution.value = null
            val updated = attachContactToRequest(pending.actionRequest, candidate, phoneOption)
            executeAndRecordResolvedAction(updated, sessionId, profile, updateExisting = true)
        }
    }

    fun submitManualContactNumber(rawPhoneNumber: String) {
        val pending = _pendingContactResolution.value ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value
        viewModelScope.launch {
            if (!com.example.domain.contacts.ContactLookupService.isValidManualPhoneNumber(rawPhoneNumber)) {
                replyAndSpeak(sessionId, profile, "Please enter a valid phone number (at least 6 digits), or choose Save Without Contact.")
                return@launch
            }
            _pendingContactResolution.value = null
            val updatedParams = pending.actionRequest.parameters.toMutableMap().apply {
                put("contactDisplayName", pending.queryName.ifBlank { "Manual Number" })
                put("contactPhoneNumber", rawPhoneNumber.trim())
                remove("contactLookupUri")
            }
            val updated = pending.actionRequest.copy(parameters = updatedParams)
            executeAndRecordResolvedAction(updated, sessionId, profile, updateExisting = true)
        }
    }

    fun saveReminderWithoutContact() {
        val pending = _pendingContactResolution.value ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value
        viewModelScope.launch {
            _pendingContactResolution.value = null
            val updatedParams = pending.actionRequest.parameters.toMutableMap().apply {
                remove("contactLookupUri")
                remove("contactDisplayName")
                remove("contactPhoneNumber")
                put("isCallReminder", "false")
            }
            val updated = pending.actionRequest.copy(parameters = updatedParams)
            executeAndRecordResolvedAction(updated, sessionId, profile, updateExisting = true)
        }
    }

    fun cancelPendingContactResolution() {
        val pending = _pendingContactResolution.value ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value
        viewModelScope.launch {
            _pendingContactResolution.value = null
            repository.updateActionStatus(
                pending.actionRequest.id,
                com.example.domain.action.ActionStatus.CANCELLED.name,
                "Cancelled by user"
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(
                isSuccess = false,
                message = "Cancelled reminder setup."
            )
            replyAndSpeak(sessionId, profile, "Understood, cancelled that reminder.")
        }
    }

    fun onReminderNotificationOpened(reminderId: Long) {
        if (reminderId <= 0L) return
        viewModelScope.launch {
            triggerDueReminderPrompt(reminderId)
        }
    }

    suspend fun triggerDueReminderPrompt(reminderId: Long) {
        val requestGeneration = activeOwnerGeneration.get()
        val requestOwnerId = repository.activeOwnerId
        val rem = repository.getReminderById(reminderId) ?: return
        if (rem.ownerId != requestOwnerId || rem.isDeleted || rem.isCompleted || rem.status == "CANCELLED") return

        val now = clockMillisProvider()
        val lastAnnounced = reminderAnnouncementCooldowns[reminderId] ?: 0L
        val isDuplicateAnnouncement = (now - lastAnnounced < 60_000L)

        val isContactLinked = !rem.contactPhoneNumber.isNullOrBlank() ||
            !rem.contactLookupUri.isNullOrBlank() ||
            !rem.contactDisplayName.isNullOrBlank()

        if (!isContactLinked && isDuplicateAnnouncement) {
            return
        }
        if (!isDuplicateAnnouncement) {
            reminderAnnouncementCooldowns[reminderId] = now
        }

        val effectiveDue = rem.snoozeUntilEpochMillis ?: rem.dueTimeEpochMillis
        phase28_7Store.markReminderDue(requestOwnerId, rem.id, effectiveDue, now)

        val sessionId = ensureActiveSessionId()
        val profile = userProfile.value
        val appCtx = getApplication<Application>()
        val hideSensitive = phase28_7Store.isHideSensitiveReminderOnLockScreen(requestOwnerId)
        val isLockedRedacted = hideSensitive && com.example.domain.proactive.ProactiveManager.isDeviceLocked(appCtx)
        val formatted = com.example.domain.proactive.AnnouncementCopyBuilder.buildSingleReminderSpeech(
            reminder = rem,
            profile = profile
        )

        suspend fun recordFallbackNotification(reasonCode: String, errText: String? = null) {
            phase28_7Store.recordPlaybackOutcome(requestOwnerId, reasonCode, errText, clockMillisProvider())
            val rec = phase28_7Store.getReminderRecord(requestOwnerId, rem.id)
            if (rec?.notificationDeliveredAtMillis == null &&
                com.example.domain.proactive.ProactiveManager.canDeliverProactiveNotification(appCtx, profile, isUrgent = true, category = "REMINDER", nowMillis = now)
            ) {
                com.example.domain.proactive.ProactiveManager.postReminderNotification(
                    context = appCtx,
                    reminderId = rem.id,
                    title = rem.title,
                    contactDisplayName = rem.contactDisplayName,
                    contactPhoneNumber = rem.contactPhoneNumber,
                    userName = profile.userName,
                    languageCode = profile.primaryLanguage,
                    hideSensitiveOnLockScreen = hideSensitive,
                    defaultSnoozeMinutes = rec?.lastSnoozeMinutes ?: 15
                )
                phase28_7Store.markReminderNotificationDelivered(requestOwnerId, rem.id, effectiveDue, clockMillisProvider())
            }
        }

        if (!isContactLinked) {
            if (activeOwnerGeneration.get() != requestGeneration || repository.activeOwnerId != requestOwnerId) {
                return
            }
            val allowSpeak = com.example.domain.proactive.ProactiveManager.canSpeakReminderAnnouncement(
                appCtx,
                profile,
                now
            ) && profile.spokenResponseEnabled
            if (allowSpeak) {
                val spokenPhrase = if (isLockedRedacted) {
                    com.example.domain.proactive.ProactiveManager.ConversationalReminderFormatter.formatLockedGeneric(
                        userName = profile.userName,
                        languageCode = profile.primaryLanguage
                    )
                } else {
                    formatted.spokenAnnouncement
                }
                enqueueReminderSpeechAnnouncement(
                    ownerId = requestOwnerId,
                    reminder = rem,
                    spokenText = spokenPhrase,
                    profile = profile,
                    now = now,
                    isLockedRedacted = isLockedRedacted,
                    hideSensitiveOnLockScreen = hideSensitive
                )
            } else {
                val code = when {
                    com.example.domain.proactive.ProactiveManager.isMediaVolumeMuted(appCtx) -> "MUTED_FALLBACK"
                    com.example.domain.proactive.ProactiveManager.isDoNotDisturbSuppressingSpeech(appCtx) -> "DND_FALLBACK"
                    else -> "NOTIFICATION_FALLBACK"
                }
                recordFallbackNotification(code)
            }
            if (sessionId.isNotBlank()) {
                repository.insertMessage(
                    sessionId = sessionId,
                    sender = "yuzin",
                    text = formatted.spokenAnnouncement,
                    researchStatus = "NONE",
                    ownerId = requestOwnerId
                )
            }
            return
        }

        val verification = com.example.domain.contacts.ContactLookupService.verifyContactStillAvailable(appCtx, rem)
        if (activeOwnerGeneration.get() != requestGeneration || repository.activeOwnerId != requestOwnerId) {
            return
        }
        val canSpeakAnnouncement = !isDuplicateAnnouncement &&
            com.example.domain.proactive.ProactiveManager.canSpeakReminderAnnouncement(
                appCtx,
                profile,
                now
            ) && profile.spokenResponseEnabled

        when (verification) {
            is com.example.domain.contacts.ContactVerificationResult.Verified -> {
                _dueCallReminderPrompt.value = DueCallReminderPrompt(
                    reminder = rem,
                    displayName = verification.displayName,
                    phoneNumber = verification.phoneNumber,
                    isContactAvailable = true
                )
                val verifiedCopy = com.example.domain.proactive.ProactiveManager.ConversationalReminderFormatter.format(
                    title = rem.title,
                    userName = profile.userName,
                    languageCode = profile.primaryLanguage,
                    contactDisplayName = verification.displayName,
                    contactPhoneNumber = verification.phoneNumber
                )
                if (canSpeakAnnouncement) {
                    val spokenPhrase = if (isLockedRedacted) {
                        com.example.domain.proactive.ProactiveManager.ConversationalReminderFormatter.formatLockedGeneric(
                            userName = profile.userName,
                            languageCode = profile.primaryLanguage
                        )
                    } else {
                        verifiedCopy.spokenAnnouncement
                    }
                    enqueueReminderSpeechAnnouncement(
                        ownerId = requestOwnerId,
                        reminder = rem,
                        spokenText = spokenPhrase,
                        profile = profile,
                        now = now,
                        isLockedRedacted = isLockedRedacted,
                        hideSensitiveOnLockScreen = hideSensitive
                    )
                } else if (!isDuplicateAnnouncement) {
                    recordFallbackNotification("NOTIFICATION_FALLBACK")
                }
                if (!isDuplicateAnnouncement && sessionId.isNotBlank()) {
                    repository.insertMessage(
                        sessionId = sessionId,
                        sender = "yuzin",
                        text = verifiedCopy.spokenAnnouncement,
                        researchStatus = "NONE",
                        ownerId = requestOwnerId
                    )
                }
            }
            is com.example.domain.contacts.ContactVerificationResult.PermissionRevoked -> {
                val name = rem.contactDisplayName?.ifBlank { null } ?: rem.title
                val reason = "Contacts permission was revoked, so I can't verify the saved number for $name."
                _dueCallReminderPrompt.value = DueCallReminderPrompt(
                    reminder = rem,
                    displayName = name,
                    phoneNumber = null,
                    isContactAvailable = false,
                    unavailableReason = reason
                )
                val msg = "${formatted.notificationBody} $reason Please grant Contacts permission or update the reminder."
                if (canSpeakAnnouncement) {
                    val spokenPhrase = if (isLockedRedacted) {
                        com.example.domain.proactive.ProactiveManager.ConversationalReminderFormatter.formatLockedGeneric(
                            userName = profile.userName,
                            languageCode = profile.primaryLanguage
                        )
                    } else {
                        msg
                    }
                    enqueueReminderSpeechAnnouncement(
                        ownerId = requestOwnerId,
                        reminder = rem,
                        spokenText = spokenPhrase,
                        profile = profile,
                        now = now,
                        isLockedRedacted = isLockedRedacted,
                        hideSensitiveOnLockScreen = hideSensitive
                    )
                } else if (!isDuplicateAnnouncement) {
                    recordFallbackNotification("NOTIFICATION_FALLBACK")
                }
                if (!isDuplicateAnnouncement && sessionId.isNotBlank()) {
                    repository.insertMessage(
                        sessionId = sessionId,
                        sender = "yuzin",
                        text = msg,
                        researchStatus = "NONE",
                        ownerId = requestOwnerId
                    )
                }
            }
            is com.example.domain.contacts.ContactVerificationResult.ContactMissingOrChanged -> {
                val name = rem.contactDisplayName?.ifBlank { null } ?: rem.title
                _dueCallReminderPrompt.value = DueCallReminderPrompt(
                    reminder = rem,
                    displayName = name,
                    phoneNumber = null,
                    isContactAvailable = false,
                    unavailableReason = verification.reason
                )
                val msg = "${formatted.notificationBody} ${verification.reason}"
                if (canSpeakAnnouncement) {
                    val spokenPhrase = if (isLockedRedacted) {
                        com.example.domain.proactive.ProactiveManager.ConversationalReminderFormatter.formatLockedGeneric(
                            userName = profile.userName,
                            languageCode = profile.primaryLanguage
                        )
                    } else {
                        msg
                    }
                    enqueueReminderSpeechAnnouncement(
                        ownerId = requestOwnerId,
                        reminder = rem,
                        spokenText = spokenPhrase,
                        profile = profile,
                        now = now,
                        isLockedRedacted = isLockedRedacted,
                        hideSensitiveOnLockScreen = hideSensitive
                    )
                } else if (!isDuplicateAnnouncement) {
                    recordFallbackNotification("NOTIFICATION_FALLBACK")
                }
                if (!isDuplicateAnnouncement && sessionId.isNotBlank()) {
                    repository.insertMessage(
                        sessionId = sessionId,
                        sender = "yuzin",
                        text = msg,
                        researchStatus = "NONE",
                        ownerId = requestOwnerId
                    )
                }
            }
        }
    }

    private suspend fun enqueueReminderSpeechAnnouncement(
        ownerId: String,
        reminder: com.example.data.model.ScheduledReminder,
        spokenText: String,
        profile: UserProfile,
        now: Long,
        isLockedRedacted: Boolean = false,
        hideSensitiveOnLockScreen: Boolean = true
    ) {
        val effectiveDue = reminder.snoozeUntilEpochMillis ?: reminder.dueTimeEpochMillis
        val appCtx = getApplication<Application>()
        speechAnnouncementCoordinator.enqueueAndEvaluate(
            com.example.domain.speech.AnnouncementRequest(
                id = "reminder_${ownerId}_${reminder.id}_$now",
                targetKey = "reminder_${reminder.id}",
                targetIds = listOf(reminder.id),
                category = com.example.domain.speech.AnnouncementCategory.REMINDER_DUE,
                priority = com.example.domain.speech.AnnouncementPriority.URGENT_REMINDER,
                spokenText = spokenText,
                languageCode = profile.primaryLanguage,
                enqueuedAtMillis = now,
                expiresAtMillis = now + REMINDER_ANNOUNCEMENT_TTL_MS,
                userName = profile.userName,
                speed = profile.speakingSpeed,
                pitch = profile.speakingPitch,
                voiceName = profile.voiceName,
                voiceGender = profile.voiceGender,
                onSpokenCompleted = {
                    val doneNow = clockMillisProvider()
                    phase28_7Store.markReminderSpoken(
                        ownerId = ownerId,
                        reminderId = reminder.id,
                        dueEpochMillis = effectiveDue,
                        nowMillis = doneNow
                    )
                    phase28_7Store.recordPlaybackOutcome(
                        ownerId = ownerId,
                        outcomeCode = if (isLockedRedacted) "LOCKSCREEN_REDACTED" else "SPOKEN_DONE",
                        error = null,
                        nowMillis = doneNow
                    )
                },
                onCancelledOrExpired = { err ->
                    val errNow = clockMillisProvider()
                    if (err.startsWith("TTS_ERROR")) {
                        phase28_7Store.markReminderSpeechError(
                            ownerId = ownerId,
                            reminderId = reminder.id,
                            error = err,
                            nowMillis = errNow
                        )
                        phase28_7Store.recordPlaybackOutcome(
                            ownerId = ownerId,
                            outcomeCode = "TTS_ERROR_FALLBACK",
                            error = err,
                            nowMillis = errNow
                        )
                        if (com.example.domain.proactive.ProactiveManager.canDeliverProactiveNotification(
                                context = appCtx,
                                profile = profile,
                                isUrgent = true,
                                category = "REMINDER",
                                nowMillis = errNow
                            )
                        ) {
                            com.example.domain.proactive.ProactiveManager.postReminderNotification(
                                context = appCtx,
                                reminderId = reminder.id,
                                title = reminder.title,
                                contactDisplayName = reminder.contactDisplayName,
                                contactPhoneNumber = reminder.contactPhoneNumber,
                                userName = profile.userName,
                                languageCode = profile.primaryLanguage,
                                hideSensitiveOnLockScreen = hideSensitiveOnLockScreen
                            )
                            phase28_7Store.markReminderNotificationDelivered(ownerId, reminder.id, effectiveDue, errNow)
                        }
                    }
                }
            )
        )
    }

    fun confirmDueCallNow() {
        val prompt = _dueCallReminderPrompt.value ?: return
        val requestGeneration = activeOwnerGeneration.get()
        val requestOwnerId = repository.activeOwnerId
        if (prompt.reminder.ownerId != requestOwnerId || prompt.reminder.isDeleted) {
            _dueCallReminderPrompt.value = null
            return
        }
        val sessionId = _currentSessionId.value
        val profile = userProfile.value
        viewModelScope.launch {
            val freshReminder = repository.getReminderById(prompt.reminder.id)
            if (freshReminder == null || freshReminder.ownerId != requestOwnerId || freshReminder.isDeleted || freshReminder.isCompleted || freshReminder.status == "CANCELLED") {
                _dueCallReminderPrompt.value = null
                return@launch
            }
            val verification = com.example.domain.contacts.ContactLookupService.verifyContactStillAvailable(
                getApplication(),
                freshReminder
            )
            if (activeOwnerGeneration.get() != requestGeneration || repository.activeOwnerId != requestOwnerId) {
                return@launch
            }
            when (verification) {
                is com.example.domain.contacts.ContactVerificationResult.Verified -> {
                    val opened = com.example.domain.contacts.ContactLookupService.openDialer(
                        getApplication(),
                        verification.phoneNumber
                    )
                    com.example.domain.proactive.ProactiveManager.dismissReminderNotification(getApplication(), freshReminder.id)
                    speechAnnouncementCoordinator.cancelMatchingTargetId(freshReminder.id, "REMINDER_CONFIRMED")
                    if (freshReminder.recurrenceRule == "NONE") {
                        repository.markReminderCompleted(freshReminder.id)
                        phase28_7Store.markReminderTerminal(
                            requestOwnerId,
                            freshReminder.id,
                            com.example.data.local.AnnouncementDeliveryState.COMPLETED,
                            clockMillisProvider()
                        )
                    }
                    _dueCallReminderPrompt.value = null
                    val msg = if (opened) {
                        "Opening phone dialer for ${verification.displayName} (${verification.phoneNumber})."
                    } else {
                        "Could not open a phone dialer app on this device."
                    }
                    _latestActionFeedback.value = com.example.domain.action.ExecutionResult(opened, msg)
                    recordAction(
                        actionType = "MANAGE_REMINDER",
                        summary = "Dial confirmed for ${verification.displayName}",
                        status = if (opened) "COMPLETED" else "FAILED",
                        resultMessage = if (opened) "Opened dialer" else msg
                    )
                    replyAndSpeak(sessionId, profile, msg, expectedOwnerId = requestOwnerId, expectedGeneration = requestGeneration)
                }
                is com.example.domain.contacts.ContactVerificationResult.PermissionRevoked -> {
                    _dueCallReminderPrompt.value = prompt.copy(
                        isContactAvailable = false,
                        phoneNumber = null,
                        unavailableReason = "Contacts permission was revoked. Grant permission or edit the reminder."
                    )
                    replyAndSpeak(sessionId, profile, "Contacts permission was revoked, so I can't verify the number before calling.", expectedOwnerId = requestOwnerId, expectedGeneration = requestGeneration)
                }
                is com.example.domain.contacts.ContactVerificationResult.ContactMissingOrChanged -> {
                    _dueCallReminderPrompt.value = prompt.copy(
                        isContactAvailable = false,
                        phoneNumber = null,
                        unavailableReason = verification.reason
                    )
                    replyAndSpeak(sessionId, profile, verification.reason, expectedOwnerId = requestOwnerId, expectedGeneration = requestGeneration)
                }
            }
        }
    }

    fun snoozeDueCallPrompt(snoozeMinutes: Int = 15) {
        val prompt = _dueCallReminderPrompt.value ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value
        val ownerId = repository.activeOwnerId
        val safeMinutes = snoozeMinutes.coerceIn(1, 1440)
        viewModelScope.launch {
            _dueCallReminderPrompt.value = null
            speechAnnouncementCoordinator.cancelMatchingTargetId(prompt.reminder.id, "REMINDER_SNOOZED")
            com.example.domain.proactive.ProactiveManager.dismissReminderNotification(getApplication(), prompt.reminder.id)
            val now = clockMillisProvider()
            repository.snoozeReminder(prompt.reminder.id, safeMinutes, now)
            val updated = repository.getReminderById(prompt.reminder.id)
            if (updated != null) {
                val targetDueMillis = updated.snoozeUntilEpochMillis ?: updated.dueTimeEpochMillis
                val wall = com.example.domain.proactive.ProactiveManager.wallClockSpecFor(targetDueMillis)
                phase28_7Store.saveReminderWallClockMeta(
                    ownerId = ownerId,
                    reminderId = updated.id,
                    dueEpochMillis = targetDueMillis,
                    zoneId = wall.zoneId,
                    wallHour = wall.hour,
                    wallMinute = wall.minute,
                    snoozeMinutes = safeMinutes,
                    nowMillis = now
                )
                val outcome = com.example.domain.proactive.ProactiveManager.scheduleReminderAlarm(getApplication(), updated, now)
                phase28_7Store.resetReminderForReschedule(
                    ownerId,
                    prompt.reminder.id,
                    targetDueMillis,
                    now
                )
                phase28_7Store.recordScheduleOutcome(
                    ownerId = ownerId,
                    reminderId = updated.id,
                    scheduled = outcome.scheduled,
                    isExact = outcome.isExact,
                    requiresExactAlarmPermission = outcome.requiresExactAlarmPermission,
                    reason = outcome.reason,
                    nowMillis = now
                )
            }
            val msg = "Snoozed reminder to call ${prompt.displayName} for $safeMinutes minutes."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
            replyAndSpeak(sessionId, profile, msg)
        }
    }

    fun dismissDueCallPrompt() {
        val prompt = _dueCallReminderPrompt.value ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value
        val ownerId = repository.activeOwnerId
        viewModelScope.launch {
            _dueCallReminderPrompt.value = null
            speechAnnouncementCoordinator.cancelMatchingTargetId(prompt.reminder.id, "REMINDER_DISMISSED")
            com.example.domain.proactive.ProactiveManager.dismissReminderNotification(getApplication(), prompt.reminder.id)
            val now = clockMillisProvider()
            if (prompt.reminder.recurrenceRule == "NONE") {
                repository.markReminderCompleted(prompt.reminder.id)
            }
            phase28_7Store.markReminderTerminal(
                ownerId,
                prompt.reminder.id,
                com.example.data.local.AnnouncementDeliveryState.DISMISSED,
                now
            )
            val msg = "Dismissed call reminder for ${prompt.displayName}."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
            replyAndSpeak(sessionId, profile, msg)
        }
    }

    fun clearDueCallPromptOnly() {
        _dueCallReminderPrompt.value = null
    }

    fun clearActionFeedback() {
        _latestActionFeedback.value = null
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
                repository,
                clockMillisProvider()
            )
            val status = if (execResult.isSuccess) com.example.domain.action.ActionStatus.COMPLETED else com.example.domain.action.ActionStatus.FAILED
            repository.updateActionStatus(action.id, status.name, sanitizeActionText(execResult.message))
            _latestActionFeedback.value = execResult

            val reply = if (execResult.isSuccess) {
                "Confirmed! ${execResult.message}"
            } else {
                "Action failed: ${execResult.message}"
            }
            replyAndSpeak(sessionId, profile, reply)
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
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(
                isSuccess = false,
                message = "Cancelled: ${sanitizeActionText(action.summary)}"
            )
            val reply = "Understood, cancelled action: ${action.summary}."
            replyAndSpeak(sessionId, profile, reply)
        }
    }

    // Timers (UI + Persistent Room + AlarmManager + Monotonic TimerCoordinator + Spoken Completion)
    fun setSpokenTimersEnabled(enabled: Boolean) {
        val owner = repository.activeOwnerId
        viewModelScope.launch {
            phase28_7Store.setSpokenTimersEnabled(owner, enabled)
        }
    }

    fun startTimer(durationSeconds: Int, label: String = "Yuzin Timer") {
        viewModelScope.launch {
            val now = clockMillisProvider()
            val req = com.example.domain.action.ActionRequest(
                actionType = com.example.domain.action.ActionType.SET_TIMER,
                parameters = mapOf(
                    "durationSeconds" to durationSeconds.toString(),
                    "durationMinutes" to maxOf(1, durationSeconds / 60).toString(),
                    "label" to label.ifBlank { "Yuzin Timer" }
                ),
                summary = "Start timer \"$label\" (${com.example.domain.action.ActionExecutor.formatDuration(durationSeconds * 1000L)})"
            )
            val result = com.example.domain.action.ActionExecutor.executeAction(
                getApplication(),
                req,
                repository,
                now
            )
            _latestActionFeedback.value = result
            repository.recordAction(
                com.example.data.model.ActionHistoryItem(
                    id = req.id,
                    actionType = req.actionType.name,
                    summary = sanitizeActionText(req.summary),
                    parametersJson = sanitizeActionParams(req.parameters),
                    status = if (result.isSuccess) "COMPLETED" else "FAILED",
                    resultMessage = sanitizeActionText(result.message),
                    requiresConfirmation = false
                )
            )
        }
    }

    fun pauseTimer(timerId: Long) {
        viewModelScope.launch {
            val existing = repository.getTimerById(timerId) ?: return@launch
            if (!existing.status.equals("RUNNING", ignoreCase = true)) return@launch
            val ownerId = existing.ownerId
            val now = clockMillisProvider()
            val remaining = timerCoordinator.computeRemainingNow(existing)
            speechAnnouncementCoordinator.cancelMatchingTargetId(timerId, "TIMER_PAUSED")
            phase28_7Store.saveTimerPaused(ownerId, timerId, remaining, now)
            repository.updateTimer(
                existing.copy(
                    startedAtEpochMillis = now,
                    endTimeEpochMillis = now + remaining,
                    status = "PAUSED"
                )
            )
            com.example.domain.proactive.ProactiveManager.cancelTimerAlarm(getApplication(), timerId)
            val msg = "Paused timer \"${existing.label}\"."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
        }
    }

    fun resumeTimer(timerId: Long) {
        viewModelScope.launch {
            val existing = repository.getTimerById(timerId) ?: return@launch
            if (!existing.status.equals("PAUSED", ignoreCase = true)) return@launch
            val ownerId = existing.ownerId
            val now = clockMillisProvider()
            val savedRemaining = phase28_7Store.getTimerRecords(ownerId)[timerId]?.remainingWhenPausedMillis
                ?: timerCoordinator.computeRemainingNow(existing)
            val remaining = savedRemaining.coerceIn(1000L, existing.durationMillis)
            val newEnd = now + remaining
            val resumed = existing.copy(
                startedAtEpochMillis = newEnd - existing.durationMillis,
                endTimeEpochMillis = newEnd,
                status = "RUNNING"
            )
            phase28_7Store.clearTimerPausedOnResumeOrReset(ownerId, timerId, now)
            repository.updateTimer(resumed)
            com.example.domain.proactive.ProactiveManager.scheduleTimerAlarm(getApplication(), resumed, now)
            val msg = "Resumed timer \"${existing.label}\"."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
        }
    }

    fun resetTimer(timerId: Long, autoStart: Boolean = false) {
        viewModelScope.launch {
            val existing = repository.getTimerById(timerId) ?: return@launch
            val ownerId = existing.ownerId
            val now = clockMillisProvider()
            speechAnnouncementCoordinator.cancelMatchingTargetId(timerId, "TIMER_RESET")
            com.example.domain.proactive.ProactiveManager.cancelTimerAlarm(getApplication(), timerId)
            if (autoStart) {
                val reset = existing.copy(
                    startedAtEpochMillis = now,
                    endTimeEpochMillis = now + existing.durationMillis,
                    status = "RUNNING"
                )
                phase28_7Store.clearTimerPausedOnResumeOrReset(ownerId, timerId, now)
                repository.updateTimer(reset)
                com.example.domain.proactive.ProactiveManager.scheduleTimerAlarm(getApplication(), reset, now)
            } else {
                val resetPaused = existing.copy(
                    startedAtEpochMillis = now,
                    endTimeEpochMillis = now + existing.durationMillis,
                    status = "PAUSED"
                )
                phase28_7Store.clearTimerPausedOnResumeOrReset(ownerId, timerId, now)
                phase28_7Store.saveTimerPaused(ownerId, timerId, existing.durationMillis, now)
                repository.updateTimer(resetPaused)
            }
            val msg = "Reset timer \"${existing.label}\"."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
        }
    }

    fun dismissCompletedTimer(timerId: Long) {
        viewModelScope.launch {
            val existing = repository.getTimerById(timerId)
            val ownerId = existing?.ownerId ?: repository.activeOwnerId
            val now = clockMillisProvider()
            speechAnnouncementCoordinator.cancelMatchingTargetId(timerId, "TIMER_DISMISSED")
            com.example.domain.proactive.ProactiveManager.dismissTimerNotification(getApplication(), timerId)
            phase28_7Store.dismissCompletedTimer(ownerId, timerId, now)
        }
    }

    fun cancelTimer(timerId: Long) {
        viewModelScope.launch {
            val existing = repository.getTimerById(timerId)
            val ownerId = existing?.ownerId ?: repository.activeOwnerId
            speechAnnouncementCoordinator.cancelMatchingTargetId(timerId, "TIMER_CANCELLED")
            repository.updateTimerStatus(timerId, "CANCELLED")
            phase28_7Store.removeTimerRecord(ownerId, timerId)
            com.example.domain.proactive.ProactiveManager.cancelTimerAlarm(getApplication(), timerId)
            val msg = "Cancelled timer \"${existing?.label ?: "Timer"}\"."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
            recordAction("MANAGE_TIMER", msg, "COMPLETED", msg)
        }
    }

    internal suspend fun handleTimerExpired(timer: com.example.data.model.ActiveTimer) {
        val ownerId = timer.ownerId.ifBlank { repository.activeOwnerId }
        val now = clockMillisProvider()
        val claimed = phase28_7Store.claimTimerCompletionHandling(ownerId, timer.id, now)
        if (!claimed) return

        val appCtx = getApplication<Application>()
        val latest = repository.getTimerById(timer.id) ?: timer
        if (latest.status.equals("CANCELLED", ignoreCase = true) ||
            latest.status.equals("PAUSED", ignoreCase = true)
        ) {
            return
        }
        if (!latest.status.equals("COMPLETED", ignoreCase = true)) {
            repository.updateTimerStatus(timer.id, "COMPLETED")
        }

        val profile = _localProfileOverride.value ?: repository.getUserProfileSync()
        if (!profile.globalNotificationsPaused && com.example.domain.proactive.ProactiveManager.hasNotificationPermission(appCtx)) {
            com.example.domain.proactive.ProactiveManager.postTimerNotification(appCtx, timer.id, latest.label)
        }

        // Guard against stale delayed completion announcements
        val delaySinceEnd = (now - latest.endTimeEpochMillis).coerceAtLeast(0L)
        if (delaySinceEnd > TIMER_ANNOUNCEMENT_TTL_MS) return

        val spokenTimersAllowed = phase28_7Store.isSpokenTimersEnabled(ownerId)
        val allowSpeak = com.example.domain.proactive.ProactiveManager.canSpeakTimerAnnouncement(
            context = appCtx,
            profile = profile,
            spokenTimersEnabled = spokenTimersAllowed,
            nowMillis = now
        )
        if (!allowSpeak) return

        val spokenText = com.example.domain.proactive.AnnouncementCopyBuilder.buildTimerCompletionSpeech(
            label = latest.label,
            durationMillis = latest.durationMillis,
            languageCode = profile.primaryLanguage,
            userName = profile.userName
        )

        // IMPORTANT: Timer completions NEVER inject fabricated assistant chat messages into ConversationMessage.
        speechAnnouncementCoordinator.enqueueAndEvaluate(
            com.example.domain.speech.AnnouncementRequest(
                id = "timer_${ownerId}_${timer.id}_${latest.endTimeEpochMillis}",
                targetKey = "timer_${timer.id}",
                targetIds = listOf(timer.id),
                category = com.example.domain.speech.AnnouncementCategory.TIMER_COMPLETE,
                priority = com.example.domain.speech.AnnouncementPriority.TIMER_COMPLETE,
                spokenText = spokenText,
                languageCode = profile.primaryLanguage,
                enqueuedAtMillis = now,
                expiresAtMillis = latest.endTimeEpochMillis + TIMER_ANNOUNCEMENT_TTL_MS,
                userName = profile.userName,
                speed = profile.speakingSpeed,
                pitch = profile.speakingPitch,
                voiceName = profile.voiceName,
                voiceGender = profile.voiceGender,
                onSpokenCompleted = {
                    phase28_7Store.markTimerSpoken(ownerId, timer.id, clockMillisProvider())
                }
            )
        )
    }

    // Notes
    fun createNote(title: String, content: String) {
        viewModelScope.launch {
            val id = repository.addNote(title, content)
            val success = id > 0
            val msg = if (success) "Saved note \"$title\"." else "Failed to save note."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(success, msg)
            recordAction("CREATE_NOTE", "Save Note: ${sanitizeActionText(title)}", if (success) "COMPLETED" else "FAILED", msg)
        }
    }

    fun updateNote(note: com.example.data.model.UserNote) {
        viewModelScope.launch {
            repository.updateNote(note)
            val msg = "Updated note \"${note.title}\"."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
            recordAction("MANAGE_NOTE", "Update Note: ${sanitizeActionText(note.title)}", "COMPLETED", msg)
        }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch {
            repository.deleteNote(id)
            val msg = "Deleted note."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
            recordAction("MANAGE_NOTE", "Delete Note", "COMPLETED", msg)
        }
    }

    fun clearAllNotes() {
        viewModelScope.launch {
            repository.clearAllNotes()
        }
    }

    // Tasks
    fun addTask(title: String, dueTimeEpochMillis: Long? = null) {
        viewModelScope.launch {
            val id = repository.addTask(title, dueTimeEpochMillis)
            val success = id > 0
            val msg = if (success) "Added task \"$title\"." else "Failed to add task."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(success, msg)
            recordAction("MANAGE_TASK", "Add Task: ${sanitizeActionText(title)}", if (success) "COMPLETED" else "FAILED", msg)
        }
    }

    fun updateTaskDeadline(id: Long, dueTimeEpochMillis: Long?) {
        viewModelScope.launch {
            repository.updateTaskDeadline(id, dueTimeEpochMillis)
            val msg = if (dueTimeEpochMillis != null) "Updated task deadline." else "Cleared task deadline."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
            recordAction("MANAGE_TASK", "Update Task Deadline", "COMPLETED", msg)
        }
    }

    fun toggleTask(id: Long, completed: Boolean) {
        viewModelScope.launch {
            repository.updateTaskStatus(id, completed)
            val msg = if (completed) "Marked task completed." else "Reopened task."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
        }
    }

    fun deleteTask(id: Long) {
        viewModelScope.launch {
            repository.deleteTask(id)
            val msg = "Deleted task."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
            recordAction("MANAGE_TASK", "Delete Task", "COMPLETED", msg)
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
                    summary = sanitizeActionText(summary),
                    parametersJson = "{}",
                    status = status,
                    resultMessage = sanitizeActionText(resultMessage),
                    requiresConfirmation = false
                )
            )
        }
    }

    // Phase 6, 10 & 11: Scheduled Reminders CRUD & Proactive Automation
    fun createReminder(
        title: String,
        dueTimeEpochMillis: Long,
        description: String = "",
        recurrenceRule: String = "NONE",
        contactLookupUri: String? = null,
        contactDisplayName: String? = null,
        contactPhoneNumber: String? = null
    ) {
        viewModelScope.launch {
            val now = clockMillisProvider()
            if (title.isBlank()) {
                _latestActionFeedback.value = com.example.domain.action.ExecutionResult(false, "Reminder title cannot be empty.")
                return@launch
            }
            if (dueTimeEpochMillis <= now) {
                val msg = "Cannot schedule reminder in the past."
                _latestActionFeedback.value = com.example.domain.action.ExecutionResult(false, msg)
                recordAction("CREATE_REMINDER", "Create Reminder: $title", "FAILED", msg)
                return@launch
            }
            val id = repository.addReminder(
                title = title,
                dueTimeEpochMillis = dueTimeEpochMillis,
                description = description,
                recurrenceRule = recurrenceRule,
                contactLookupUri = contactLookupUri,
                contactDisplayName = contactDisplayName,
                contactPhoneNumber = contactPhoneNumber
            )
            val reminder = repository.getReminderById(id)
            if (reminder != null) {
                val alarmResult = com.example.domain.proactive.ProactiveManager.scheduleReminderAlarm(getApplication(), reminder, now)
                phase28_7Store.recordScheduleOutcome(
                    ownerId = reminder.ownerId,
                    reminderId = id,
                    scheduled = alarmResult.scheduled,
                    isExact = alarmResult.isExact,
                    requiresExactAlarmPermission = alarmResult.requiresExactAlarmPermission,
                    reason = alarmResult.reason,
                    nowMillis = now
                )
                if (!alarmResult.scheduled) {
                    repository.deleteReminder(id)
                    _latestActionFeedback.value = com.example.domain.action.ExecutionResult(false, alarmResult.reason)
                    recordAction("CREATE_REMINDER", "Create Reminder: $title", "FAILED", alarmResult.reason)
                } else {
                    val note = if (!alarmResult.isExact) " (approximate alarm; grant exact alarm permission for exact timing)" else ""
                    val msg = "Scheduled reminder \"$title\"$note."
                    val wall = com.example.domain.proactive.ProactiveManager.wallClockSpecFor(reminder.dueTimeEpochMillis)
                    phase28_7Store.markReminderPending(reminder.ownerId, id, reminder.dueTimeEpochMillis, now)
                    phase28_7Store.saveReminderWallClockMeta(
                        ownerId = reminder.ownerId,
                        reminderId = id,
                        dueEpochMillis = reminder.dueTimeEpochMillis,
                        zoneId = wall.zoneId,
                        wallHour = wall.hour,
                        wallMinute = wall.minute,
                        nowMillis = now
                    )
                    _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
                    recordAction("CREATE_REMINDER", "Create Reminder: $title", "COMPLETED", msg)
                }
            }
        }
    }

    fun updateReminderContact(
        reminderId: Long,
        contactLookupUri: String?,
        contactDisplayName: String?,
        contactPhoneNumber: String?
    ) {
        viewModelScope.launch {
            repository.updateReminderContact(reminderId, contactLookupUri, contactDisplayName, contactPhoneNumber)
            val msg = if (contactPhoneNumber.isNullOrBlank()) {
                "Removed contact link from reminder."
            } else {
                "Linked ${contactDisplayName ?: "contact"} to reminder."
            }
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, msg)
            recordAction("MANAGE_REMINDER", msg, "COMPLETED", msg)
        }
    }

    fun removeReminderContact(reminderId: Long) {
        updateReminderContact(reminderId, null, null, null)
    }

    fun updateReminder(reminder: com.example.data.model.ScheduledReminder) {
        viewModelScope.launch {
            val now = clockMillisProvider()
            if (reminder.dueTimeEpochMillis <= now && !reminder.isCompleted) {
                val msg = "Cannot reschedule reminder to a past time."
                _latestActionFeedback.value = com.example.domain.action.ExecutionResult(false, msg)
                recordAction("MANAGE_REMINDER", "Edit Reminder: ${reminder.title}", "FAILED", msg)
                return@launch
            }
            val reactivated = reminder.copy(
                isCompleted = false,
                isSnoozed = false,
                snoozeUntilEpochMillis = null,
                deliveredAt = null,
                deliveredByDeviceId = null,
                status = "SCHEDULED"
            )
            speechAnnouncementCoordinator.cancelMatchingTargetId(reactivated.id, "REMINDER_RESCHEDULED")
            repository.updateReminder(reactivated)
            val alarmResult = com.example.domain.proactive.ProactiveManager.scheduleReminderAlarm(getApplication(), reactivated, now)
            val ownerId = reactivated.ownerId.ifBlank { repository.activeOwnerId }
            phase28_7Store.recordScheduleOutcome(
                ownerId = ownerId,
                reminderId = reactivated.id,
                scheduled = alarmResult.scheduled,
                isExact = alarmResult.isExact,
                requiresExactAlarmPermission = alarmResult.requiresExactAlarmPermission,
                reason = alarmResult.reason,
                nowMillis = now
            )
            if (alarmResult.scheduled) {
                val wall = com.example.domain.proactive.ProactiveManager.wallClockSpecFor(reactivated.dueTimeEpochMillis)
                phase28_7Store.resetReminderForReschedule(
                    ownerId,
                    reactivated.id,
                    reactivated.dueTimeEpochMillis,
                    now
                )
                phase28_7Store.saveReminderWallClockMeta(
                    ownerId = ownerId,
                    reminderId = reactivated.id,
                    dueEpochMillis = reactivated.dueTimeEpochMillis,
                    zoneId = wall.zoneId,
                    wallHour = wall.hour,
                    wallMinute = wall.minute,
                    nowMillis = now
                )
            }
            val msg = if (alarmResult.scheduled) {
                val note = if (!alarmResult.isExact) " (approximate alarm)" else ""
                "Updated reminder \"${reactivated.title}\"$note."
            } else {
                "Reminder saved, but alarm failed: ${alarmResult.reason}"
            }
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(alarmResult.scheduled, msg)
            recordAction("MANAGE_REMINDER", "Edit Reminder: ${reactivated.title}", if (alarmResult.scheduled) "COMPLETED" else "FAILED", msg)
        }
    }

    fun markReminderCompleted(id: Long) {
        viewModelScope.launch {
            val owner = repository.activeOwnerId
            speechAnnouncementCoordinator.cancelMatchingTargetId(id, "REMINDER_COMPLETED")
            repository.markReminderCompleted(id)
            phase28_7Store.markReminderTerminal(
                owner,
                id,
                com.example.data.local.AnnouncementDeliveryState.COMPLETED,
                clockMillisProvider()
            )
            com.example.domain.proactive.ProactiveManager.cancelReminderAlarm(getApplication(), id)
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, "Reminder marked completed.")
        }
    }

    fun snoozeReminder(id: Long, snoozeMinutes: Int = 15) {
        viewModelScope.launch {
            val owner = repository.activeOwnerId
            val now = clockMillisProvider()
            val safeMins = snoozeMinutes.coerceIn(1, 1440)
            speechAnnouncementCoordinator.cancelMatchingTargetId(id, "REMINDER_SNOOZED")
            com.example.domain.proactive.ProactiveManager.dismissReminderNotification(getApplication(), id)
            repository.snoozeReminder(id, safeMins, now)
            val updated = repository.getReminderById(id)
            if (updated != null) {
                val res = com.example.domain.proactive.ProactiveManager.scheduleReminderAlarm(getApplication(), updated, now)
                val targetDue = updated.snoozeUntilEpochMillis ?: updated.dueTimeEpochMillis
                phase28_7Store.resetReminderForReschedule(owner, id, targetDue, now)
                val wall = com.example.domain.proactive.ProactiveManager.wallClockSpecFor(updated.dueTimeEpochMillis)
                phase28_7Store.saveReminderWallClockMeta(
                    ownerId = owner,
                    reminderId = id,
                    dueEpochMillis = targetDue,
                    zoneId = wall.zoneId,
                    wallHour = wall.hour,
                    wallMinute = wall.minute,
                    snoozeMinutes = safeMins,
                    nowMillis = now
                )
                phase28_7Store.recordScheduleOutcome(
                    ownerId = owner,
                    reminderId = id,
                    scheduled = res.scheduled,
                    isExact = res.isExact,
                    requiresExactAlarmPermission = res.requiresExactAlarmPermission,
                    reason = res.reason,
                    nowMillis = now
                )
            }
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, "Snoozed reminder for $safeMins minutes.")
        }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch {
            val owner = repository.activeOwnerId
            speechAnnouncementCoordinator.cancelMatchingTargetId(id, "REMINDER_DELETED")
            repository.deleteReminder(id)
            phase28_7Store.markReminderTerminal(
                owner,
                id,
                com.example.data.local.AnnouncementDeliveryState.CANCELLED,
                clockMillisProvider()
            )
            com.example.domain.proactive.ProactiveManager.cancelReminderAlarm(getApplication(), id)
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, "Reminder deleted.")
            recordAction("MANAGE_REMINDER", "Delete Reminder", "COMPLETED", "Deleted reminder")
        }
    }

    fun clearAllReminders() {
        viewModelScope.launch {
            val owner = repository.activeOwnerId
            val active = repository.getActiveRemindersSync()
            val now = clockMillisProvider()
            active.forEach {
                speechAnnouncementCoordinator.cancelMatchingTargetId(it.id, "REMINDERS_CLEARED")
                com.example.domain.proactive.ProactiveManager.cancelReminderAlarm(getApplication(), it.id)
                phase28_7Store.markReminderTerminal(
                    owner,
                    it.id,
                    com.example.data.local.AnnouncementDeliveryState.CANCELLED,
                    now
                )
            }
            repository.clearAllReminders()
        }
    }

    private fun saveProfileAndSyncProactive(updated: UserProfile) {
        _localProfileOverride.value = updated
        viewModelScope.launch {
            repository.saveUserProfile(updated)
            val appCtx = getApplication<Application>()
            if (!updated.proactiveEnabled || updated.globalNotificationsPaused) {
                com.example.domain.proactive.ProactiveManager.cancelAllProactiveAlarms(appCtx)
            } else {
                com.example.domain.proactive.ProactiveManager.rescheduleAllProactiveWork(
                    appCtx,
                    repository,
                    clockMillisProvider()
                )
            }
        }
    }

    // Proactive Companion & Quiet Hours Controls
    fun setProactiveEnabled(enabled: Boolean) {
        val curr = userProfile.value
        saveProfileAndSyncProactive(curr.copy(proactiveEnabled = enabled))
    }

    fun setCheckInsEnabled(enabled: Boolean) {
        val curr = userProfile.value
        saveProfileAndSyncProactive(curr.copy(checkInsEnabled = enabled))
    }

    fun setCheckInFrequency(freq: String) {
        val curr = userProfile.value
        saveProfileAndSyncProactive(curr.copy(checkInFrequency = freq))
    }

    fun setDailySummaryEnabled(enabled: Boolean) {
        val curr = userProfile.value
        saveProfileAndSyncProactive(curr.copy(dailySummaryEnabled = enabled))
    }

    fun setDailySummaryPreferences(
        morningH: Int,
        morningM: Int,
        pref: String,
        eveningH: Int = userProfile.value.eveningSummaryHour,
        eveningM: Int = userProfile.value.eveningSummaryMinute
    ) {
        val curr = userProfile.value
        saveProfileAndSyncProactive(
            curr.copy(
                morningSummaryHour = morningH.coerceIn(0, 23),
                morningSummaryMinute = morningM.coerceIn(0, 59),
                eveningSummaryHour = eveningH.coerceIn(0, 23),
                eveningSummaryMinute = eveningM.coerceIn(0, 59),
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
        saveProfileAndSyncProactive(
            curr.copy(
                quietHoursEnabled = enabled,
                quietHoursStartHour = startH.coerceIn(0, 23),
                quietHoursStartMinute = startM.coerceIn(0, 59),
                quietHoursEndHour = endH.coerceIn(0, 23),
                quietHoursEndMinute = endM.coerceIn(0, 59),
                allowUrgentDuringQuietHours = allowUrgent
            )
        )
    }

    fun setGlobalNotificationsPaused(paused: Boolean) {
        val curr = userProfile.value
        saveProfileAndSyncProactive(curr.copy(globalNotificationsPaused = paused))
    }

    fun setGranularNotificationControls(
        remindersEnabled: Boolean = userProfile.value.reminderNotificationsEnabled,
        followUpsEnabled: Boolean = userProfile.value.followUpNotificationsEnabled,
        briefingsEnabled: Boolean = userProfile.value.briefingNotificationsEnabled
    ) {
        val curr = userProfile.value
        saveProfileAndSyncProactive(
            curr.copy(
                reminderNotificationsEnabled = remindersEnabled,
                followUpNotificationsEnabled = followUpsEnabled,
                briefingNotificationsEnabled = briefingsEnabled
            )
        )
    }

    fun setSpokenRemindersEnabled(enabled: Boolean) {
        val curr = userProfile.value
        updateProfile(curr.copy(spokenRemindersEnabled = enabled))
    }

    fun setHideSensitiveReminderOnLockScreen(hidden: Boolean) {
        val owner = repository.activeOwnerId
        viewModelScope.launch {
            phase28_7Store.setHideSensitiveReminderOnLockScreen(owner, hidden)
            refreshSafeDiagnostics()
        }
    }

    fun setCalendarAccessForBriefingEnabled(enabled: Boolean) {
        val curr = userProfile.value
        updateProfile(curr.copy(calendarAccessForBriefingEnabled = enabled))
        loadDailySummaryPreview()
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

    // Phase 12: Contextual Follow-Up Actions (User-Approved Only)
    fun confirmPendingFollowUpSuggestion(scheduledTimeMillis: Long? = null) {
        val candidate = _pendingFollowUpSuggestion.value ?: return
        val sessionId = pendingFollowUpSourceSessionId.ifBlank { _currentSessionId.value }
        _pendingFollowUpSuggestion.value = null
        viewModelScope.launch {
            val targetTime = scheduledTimeMillis ?: candidate.suggestedTimeEpochMillis
            val result = repository.addFollowUp(
                title = candidate.title,
                contextSnippet = candidate.contextSnippet,
                category = candidate.category,
                suggestedTimeEpochMillis = targetTime,
                sourceSessionId = sessionId,
                isUserApproved = true
            )
            val msg = if (result.isDuplicate) {
                "You already have an active follow-up for \"${candidate.title}\"."
            } else {
                "Saved follow-up for \"${candidate.title}\"."
            }
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(!result.isDuplicate, msg)
            com.example.domain.proactive.ProactiveManager.rescheduleAllProactiveWork(
                getApplication(),
                repository,
                clockMillisProvider()
            )
            if (sessionId.isNotBlank()) {
                replyAndSpeak(sessionId, userProfile.value, msg)
            }
        }
    }

    fun convertPendingFollowUpToReminder(dueTimeMillis: Long? = null) {
        val candidate = _pendingFollowUpSuggestion.value ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value
        _pendingFollowUpSuggestion.value = null
        viewModelScope.launch {
            val now = clockMillisProvider()
            val candidateTime = dueTimeMillis ?: candidate.suggestedTimeEpochMillis
            if (candidateTime != null && (!candidate.isTimingUnclear || dueTimeMillis != null) && candidateTime > now) {
                val contactQuery = com.example.domain.action.ActionParser.extractCallContactQuery(
                    candidate.title,
                    candidate.contextSnippet
                )
                if (contactQuery != null) {
                    val req = com.example.domain.action.ActionRequest(
                        actionType = com.example.domain.action.ActionType.CREATE_REMINDER,
                        parameters = mapOf(
                            "title" to candidate.title,
                            "dueTime" to candidateTime.toString(),
                            "recurrenceRule" to "NONE",
                            "isCallReminder" to "true",
                            "contactQueryName" to contactQuery
                        ),
                        summary = "Remind to: \"${candidate.title}\""
                    )
                    resolveContactAndCreateReminder(req, sessionId, profile, actionAlreadyRecorded = false)
                } else {
                    createReminder(candidate.title, candidateTime, candidate.contextSnippet)
                    replyAndSpeak(sessionId, profile, "Created a reminder for \"${candidate.title}\".")
                }
            } else {
                val params = mutableMapOf(
                    "title" to candidate.title,
                    "ambiguityReason" to "MISSING_TIME",
                    "recurrenceRule" to "NONE"
                )
                if (candidate.suggestedTimeEpochMillis != null) {
                    params["targetDateMillis"] = candidate.suggestedTimeEpochMillis.toString()
                }
                val contactQuery = com.example.domain.action.ActionParser.extractCallContactQuery(
                    candidate.title,
                    candidate.contextSnippet
                )
                if (contactQuery != null) {
                    params["isCallReminder"] = "true"
                    params["contactQueryName"] = contactQuery
                }
                val clarificationReq = com.example.domain.action.ActionRequest(
                    actionType = com.example.domain.action.ActionType.CREATE_REMINDER,
                    parameters = params,
                    summary = "Remind to: \"${candidate.title}\"",
                    requiresConfirmation = true,
                    confirmationMessage = "What time should I set the reminder for \"${candidate.title}\"?"
                )
                repository.recordAction(
                    com.example.data.model.ActionHistoryItem(
                        id = clarificationReq.id,
                        actionType = clarificationReq.actionType.name,
                        summary = sanitizeActionText(clarificationReq.summary),
                        parametersJson = sanitizeActionParams(clarificationReq.parameters),
                        status = com.example.domain.action.ActionStatus.PENDING_CONFIRMATION.name,
                        resultMessage = "Awaiting reminder time clarification",
                        requiresConfirmation = true
                    )
                )
                _pendingAction.value = clarificationReq
                replyAndSpeak(
                    sessionId,
                    profile,
                    clarificationReq.confirmationMessage ?: "What time should I set that reminder?"
                )
            }
        }
    }

    fun dismissPendingFollowUpSuggestion() {
        val candidate = _pendingFollowUpSuggestion.value ?: return
        dismissedFollowUpKeys.add(candidate.normalizedKey)
        _pendingFollowUpSuggestion.value = null
    }

    fun approveFollowUp(id: Long, scheduledTimeEpochMillis: Long? = null) {
        viewModelScope.launch {
            repository.approveFollowUp(id, scheduledTimeEpochMillis)
            com.example.domain.proactive.ProactiveManager.rescheduleAllProactiveWork(
                getApplication(),
                repository,
                clockMillisProvider()
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, "Follow-up approved.")
        }
    }

    fun completeFollowUp(id: Long) {
        viewModelScope.launch {
            repository.completeFollowUp(id)
            com.example.domain.proactive.ProactiveManager.dismissProactiveNotifications(
                getApplication(),
                com.example.domain.proactive.ProactiveManager.CHECKIN_NOTIFICATION_ID
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, "Follow-up marked completed.")
        }
    }

    fun postponeFollowUp(
        id: Long,
        delayMillis: Long = 2L * 3600_000L,
        explicitTargetMillis: Long? = null
    ) {
        viewModelScope.launch {
            val now = clockMillisProvider()
            val rawTarget = explicitTargetMillis ?: (now + delayMillis)
            val safeTarget = com.example.domain.proactive.ProactiveManager.adjustOutOfQuietHours(
                rawTarget,
                userProfile.value
            )
            repository.postponeFollowUp(id, safeTarget)
            com.example.domain.proactive.ProactiveManager.dismissProactiveNotifications(
                getApplication(),
                com.example.domain.proactive.ProactiveManager.CHECKIN_NOTIFICATION_ID
            )
            com.example.domain.proactive.ProactiveManager.rescheduleAllProactiveWork(
                getApplication(),
                repository,
                now
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, "Follow-up postponed.")
        }
    }

    fun dismissFollowUp(id: Long) {
        viewModelScope.launch {
            repository.dismissFollowUp(id)
            com.example.domain.proactive.ProactiveManager.dismissProactiveNotifications(
                getApplication(),
                com.example.domain.proactive.ProactiveManager.CHECKIN_NOTIFICATION_ID
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, "Follow-up dismissed.")
        }
    }

    fun convertFollowUpToReminder(
        followUp: com.example.data.model.ProactiveFollowUp,
        dueTimeEpochMillis: Long
    ) {
        viewModelScope.launch {
            val now = clockMillisProvider()
            if (dueTimeEpochMillis <= now) {
                _latestActionFeedback.value = com.example.domain.action.ExecutionResult(false, "Please choose a future reminder time.")
                return@launch
            }
            val remId = repository.addReminder(
                title = followUp.title,
                dueTimeEpochMillis = dueTimeEpochMillis,
                description = followUp.contextSnippet
            )
            val rem = repository.getReminderById(remId)
            if (rem != null) {
                com.example.domain.proactive.ProactiveManager.scheduleReminderAlarm(getApplication(), rem, now)
            }
            repository.markFollowUpConvertedToReminder(followUp.id, remId)
            com.example.domain.proactive.ProactiveManager.dismissProactiveNotifications(
                getApplication(),
                com.example.domain.proactive.ProactiveManager.CHECKIN_NOTIFICATION_ID
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, "Converted \"${followUp.title}\" to a reminder.")
        }
    }

    fun convertFollowUpToTask(followUp: com.example.data.model.ProactiveFollowUp) {
        viewModelScope.launch {
            val taskId = repository.addTask(
                title = followUp.title,
                dueTimeEpochMillis = followUp.suggestedTimeEpochMillis
            )
            repository.markFollowUpConvertedToTask(followUp.id, taskId)
            com.example.domain.proactive.ProactiveManager.dismissProactiveNotifications(
                getApplication(),
                com.example.domain.proactive.ProactiveManager.CHECKIN_NOTIFICATION_ID
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, "Added \"${followUp.title}\" to tasks.")
        }
    }

    fun deleteFollowUp(id: Long) {
        viewModelScope.launch {
            repository.deleteFollowUp(id)
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, "Follow-up deleted.")
        }
    }

    fun clearAllFollowUps() {
        viewModelScope.launch {
            repository.clearFollowUps()
            com.example.domain.proactive.ProactiveManager.dismissProactiveNotifications(
                getApplication(),
                com.example.domain.proactive.ProactiveManager.CHECKIN_NOTIFICATION_ID
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(true, "Cleared all proactive follow-ups.")
        }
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

    fun sendDailyBriefingToChat() {
        viewModelScope.launch {
            val summary = com.example.domain.proactive.ProactiveManager.buildDailySummary(
                getApplication(),
                repository
            )
            _dailySummaryPreview.value = summary
            val sessionId = _currentSessionId.value
            if (sessionId.isNotBlank()) {
                repository.insertMessage(
                    sessionId = sessionId,
                    sender = "yuzin",
                    text = summary.summaryBody
                )
            }
        }
    }

    fun triggerCheckInNow() {
        viewModelScope.launch {
            val now = clockMillisProvider()
            val checkIn = com.example.domain.proactive.ProactiveManager.generateProactiveCheckIn(repository, now)
            checkIn.followUpId?.let { id ->
                repository.markFollowUpFollowedUp(id, now)
            }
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

    // --- Phase 13: User Accounts, Google Sign-In, Guest Migration, Cloud Sync & Account Deletion ---

    fun clearAccountStatusMessage() {
        _accountStatusMessage.value = null
    }

    fun trySilentAutoSignIn(activityContext: android.content.Context) {
        viewModelScope.launch {
            val signedIn = authManager.trySilentSignIn(activityContext)
            if (signedIn != null) {
                onAuthenticatedUserEntered(signedIn, promptGuestMigration = false)
            }
        }
    }

    fun signInWithGoogle(activityContext: android.content.Context) {
        viewModelScope.launch {
            _accountStatusMessage.value = null
            when (val res = authManager.signInWithGoogle(activityContext)) {
                is com.example.domain.account.AuthActionResult.Success -> {
                    onAuthenticatedUserEntered(res.signedIn, promptGuestMigration = true)
                }
                is com.example.domain.account.AuthActionResult.Cancelled -> {
                    _accountStatusMessage.value = "Sign-in cancelled. Continuing in Guest mode."
                }
                is com.example.domain.account.AuthActionResult.Failed -> {
                    _accountStatusMessage.value = if (res.noSavedAccountFound) {
                        "No Google account is configured on this device. Add one in Android Settings or continue in Guest mode."
                    } else {
                        res.message
                    }
                }
            }
        }
    }

    private fun cancelWorkAndResetTransientStateOnOwnerChange() {
        activeOwnerGeneration.incrementAndGet()
        activeAiChatJob?.cancel()
        activeAiChatJob = null
        conversationEngine.costAndCacheEngine.clearAllCaches()
        _aiUsageSnapshot.value = conversationEngine.costAndCacheEngine.getUsageSnapshot(repository.activeOwnerId)
        _streamingAssistantText.value = null
        _isThinking.value = false
        speechAnnouncementCoordinator.cancelAll("OWNER_SWITCHED")
        cancelVoiceInput()
        stopSpeech()
        _liveTranscript.value = ""
        _pendingAction.value = null
        _pendingContactResolution.value = null
        _dueCallReminderPrompt.value = null
        _pendingFollowUpSuggestion.value = null
        _conversationIntelDiagnostics.value = com.example.domain.conversation.ConversationIntelDiagnosticsSnapshot(
            ownerUid = repository.activeOwnerId
        )
        agentExecutionEngine.clearOwnerState(repository.activeOwnerId)
        modelOrchestrationCoordinator.clearOwnerState(repository.activeOwnerId)
        researchIntelligenceCoordinator.clearOwnerState(repository.activeOwnerId)
        teacherCouncilCoordinator.clearOwnerState(repository.activeOwnerId)
        modelAdaptationCoordinator.clearOwnerState(repository.activeOwnerId)
        personalizationCoordinator.clearOwnerState(repository.activeOwnerId)
        _latestActionFeedback.value = null
        _dailySummaryPreview.value = null
        _composerText.value = ""
        _errorMessage.value = null
        _latestDiagnostic.value = null
        _lastDiagnosticErrorCategory.value = "NONE"
        _lastDiagnosticErrorTimestamp.value = null
        _lastRetryablePrompt.value = null
        pendingFollowUpSourceSessionId = ""
        dismissedFollowUpKeys.clear()
        lastSubmittedVoiceTranscript = ""
        lastSubmittedVoiceTimeMs = 0L
    }

    internal suspend fun onAuthenticatedUserEntered(
        user: com.example.data.model.AuthState.SignedIn,
        promptGuestMigration: Boolean = true
    ) {
        accountTransitionMutex.withLock {
            val appCtx = getApplication<Application>()
            val outgoingOwner = repository.activeOwnerId
            if (outgoingOwner != user.uid) {
                val outgoingReminders = repository.getRemindersRawSync(outgoingOwner)
                val outgoingTimers = repository.getTimersForOwnerSync(outgoingOwner)
                cancelWorkAndResetTransientStateOnOwnerChange()
                com.example.domain.proactive.ProactiveManager.cancelOwnerScheduledAlarms(
                    appCtx,
                    outgoingReminders,
                    outgoingTimers
                )
            }

            val switched = repository.switchActiveOwner(
                newOwnerId = user.uid,
                defaultDisplayName = user.displayName,
                markNewAccountOnboarded = true
            )
            _localProfileOverride.value = switched
            _aiUsageSnapshot.value = conversationEngine.costAndCacheEngine.getUsageSnapshot(user.uid)
            try {
                memoryIntelligenceCoordinator.refreshForOwner(user.uid, profileMemoryEnabled = switched.memoryEnabled)
                agentExecutionEngine.refreshDiagnostics(user.uid)
                modelOrchestrationCoordinator.refreshDiagnostics(user.uid)
                researchIntelligenceCoordinator.refreshDiagnostics(user.uid)
                teacherCouncilCoordinator.refreshDiagnostics(user.uid)
                modelAdaptationCoordinator.refreshDiagnostics(user.uid)
                personalAssistantCoordinator.refreshState(ownerId = user.uid)
            } catch (_: Exception) {
            }

            // Ensure active session belongs to the new owner
            val ownerSessions = repository.allSessions.first()
            _currentSessionId.value = if (ownerSessions.isNotEmpty()) {
                ownerSessions.first().sessionId
            } else {
                repository.createNewSession("First Conversation", ownerId = user.uid)
            }

            cloudSyncEngine.startRealtimeObserver(user.uid)
            cloudSyncEngine.syncForAccount(user, notificationsActive = !switched.globalNotificationsPaused)

            if (promptGuestMigration) {
                val guest = repository.getGuestDataSnapshot()
                val guestCustomized = guest.profileSnapshot?.let {
                    it.userName != "Friend" || it.aiNickname != "Yuzin" || it.isOnboardingCompleted
                } ?: false
                if (guest.totalCount > 0 || guestCustomized) {
                    val analysisResult = cloudSyncEngine.analyzeGuestMigration(user)
                    analysisResult.onSuccess { summary ->
                        if (summary.totalGuestItemsCount > 0 || summary.hasProfileConflict) {
                            _pendingGuestMigration.value = summary
                        }
                    }.onFailure { err ->
                        _pendingGuestMigration.value = com.example.data.model.GuestMigrationSummary(
                            targetUid = user.uid,
                            targetEmail = user.email,
                            targetDisplayName = user.displayName,
                            guestSessionsCount = guest.sessions.size,
                            guestMessagesCount = guest.messages.size,
                            guestMemoriesCount = guest.memories.size,
                            guestNotesCount = guest.notes.size,
                            guestTasksCount = guest.tasks.size,
                            guestRemindersCount = guest.reminders.size,
                            guestFollowUpsCount = guest.followUps.size,
                            cloudExistingRecordsCount = 0,
                            duplicateCount = 0,
                            hasProfileConflict = false,
                            localProfileSummary = guest.profileSnapshot?.userName ?: "Guest",
                            cloudProfileSummary = "Unable to inspect cloud right now",
                            isRetry = true,
                            lastError = com.example.domain.memory.MemoryPrivacyFilter.redactTechnicalError(
                                err.localizedMessage ?: "Cloud check failed — tap Retry when online.",
                                240
                            )
                        )
                    }
                }
            }

            // Refresh profile flow after pull
            repository.getOwnerProfileSnapshot(user.uid)?.let { latestSnap ->
                val current = repository.getUserProfileSync()
                val applied = current.applyOwnerSnapshotPreserveDeviceLocal(latestSnap)
                _localProfileOverride.value = applied
                repository.saveUserProfile(applied, markDirty = false)
            }

            try {
                com.example.domain.proactive.ProactiveManager.rescheduleAllActiveReminders(appCtx, repository)
            } catch (_: Exception) {
            }
        }
    }

    fun executeGuestMigration(strategy: com.example.data.model.MigrationStrategy) {
        val currentSummary = _pendingGuestMigration.value ?: return
        val signedIn = authManager.authState.value as? com.example.data.model.AuthState.SignedIn ?: return
        viewModelScope.launch {
            _isMigrationInProgress.value = true
            try {
                if (strategy == com.example.data.model.MigrationStrategy.DECIDE_LATER ||
                    strategy == com.example.data.model.MigrationStrategy.KEEP_CLOUD_ONLY_KEEP_LOCAL_GUEST
                ) {
                    _pendingGuestMigration.value = null
                    _accountStatusMessage.value = if (strategy == com.example.data.model.MigrationStrategy.KEEP_CLOUD_ONLY_KEEP_LOCAL_GUEST) {
                        "Using your cloud account. Local guest data remains safely stored in Guest mode."
                    } else {
                        "Migration deferred. You can merge guest data later from Account settings."
                    }
                    return@launch
                }

                val migratedItems = cloudSyncEngine.executeGuestMigration(
                    user = signedIn,
                    strategy = strategy
                )

                val ownerSessions = repository.allSessions.first()
                if (ownerSessions.isNotEmpty()) {
                    _currentSessionId.value = ownerSessions.first().sessionId
                }

                val syncResult = cloudSyncEngine.syncForAccount(
                    signedIn,
                    notificationsActive = !userProfile.value.globalNotificationsPaused
                )
                if (syncResult.isSuccess) {
                    _pendingGuestMigration.value = null
                    _accountStatusMessage.value = "Migrated $migratedItems item(s) safely and synced with your account."
                } else {
                    _pendingGuestMigration.value = currentSummary.copy(
                        isRetry = true,
                        lastError = syncResult.exceptionOrNull()?.localizedMessage
                            ?: "Saved locally for ${signedIn.email}, awaiting connection to finish cloud upload."
                    )
                }
            } finally {
                _isMigrationInProgress.value = false
            }
        }
    }

    fun triggerManualGuestMigrationReview() {
        val signedIn = authManager.authState.value as? com.example.data.model.AuthState.SignedIn ?: return
        viewModelScope.launch {
            cloudSyncEngine.analyzeGuestMigration(signedIn)
                .onSuccess { summary ->
                    if (summary.totalGuestItemsCount == 0 && !summary.hasProfileConflict) {
                        _accountStatusMessage.value = "No pending local guest items to migrate."
                    } else {
                        _pendingGuestMigration.value = summary
                    }
                }
                .onFailure { err ->
                    _accountStatusMessage.value = err.localizedMessage ?: "Unable to inspect guest data right now."
                }
        }
    }

    fun resolveSyncConflict(
        conflict: com.example.data.model.SyncConflictEntity,
        choice: com.example.data.model.ConflictChoice
    ) {
        val signedIn = authManager.authState.value as? com.example.data.model.AuthState.SignedIn ?: return
        viewModelScope.launch {
            cloudSyncEngine.resolveConflict(conflict, choice, signedIn)
                .onSuccess {
                    if (conflict.entityType == "PREFERENCES") {
                        repository.getOwnerProfileSnapshot(signedIn.uid)?.let { snap ->
                            val updated = userProfile.value.applyOwnerSnapshotPreserveDeviceLocal(snap)
                            _localProfileOverride.value = updated
                            repository.saveUserProfile(updated, markDirty = false)
                        }
                    }
                    _accountStatusMessage.value = "Resolved conflict for ${conflict.title}."
                }
                .onFailure { err ->
                    _accountStatusMessage.value = err.localizedMessage ?: "Could not resolve conflict yet."
                }
        }
    }

    fun syncCloudNow() {
        val signedIn = authManager.authState.value as? com.example.data.model.AuthState.SignedIn ?: return
        viewModelScope.launch {
            val res = cloudSyncEngine.syncForAccount(
                signedIn,
                notificationsActive = !userProfile.value.globalNotificationsPaused
            )
            res.onSuccess { summary ->
                repository.getOwnerProfileSnapshot(signedIn.uid)?.let { snap ->
                    val updated = userProfile.value.applyOwnerSnapshotPreserveDeviceLocal(snap)
                    _localProfileOverride.value = updated
                    repository.saveUserProfile(updated, markDirty = false)
                }
                _accountStatusMessage.value = if (summary.state == com.example.data.model.CloudSyncState.OFFLINE) {
                    "Offline: ${summary.pendingChangesCount} change(s) queued safely."
                } else {
                    "Cloud sync complete."
                }
            }.onFailure { err ->
                _accountStatusMessage.value = err.localizedMessage ?: "Cloud sync failed."
            }
        }
    }

    fun removeConnectedDevice(targetDeviceId: String) {
        val signedIn = authManager.authState.value as? com.example.data.model.AuthState.SignedIn ?: return
        viewModelScope.launch {
            cloudSyncEngine.removeConnectedDevice(signedIn.uid, targetDeviceId)
                .onSuccess {
                    _accountStatusMessage.value = "Removed device from account."
                }
                .onFailure { err ->
                    _accountStatusMessage.value = err.localizedMessage ?: "Failed to remove device."
                }
        }
    }

    fun signOut(clearCachedAccountCopy: Boolean = false) {
        viewModelScope.launch {
            accountTransitionMutex.withLock {
                val appCtx = getApplication<Application>()
                val signedIn = authManager.authState.value as? com.example.data.model.AuthState.SignedIn
                val outgoingOwner = signedIn?.uid ?: repository.activeOwnerId
                val outgoingReminders = repository.getRemindersRawSync(outgoingOwner)
                val outgoingTimers = repository.getTimersForOwnerSync(outgoingOwner)

                val uid = signedIn?.uid
                if (uid != null) {
                    cloudSyncEngine.prepareSignOutCleanup(uid)
                }

                cancelWorkAndResetTransientStateOnOwnerChange()
                com.example.domain.proactive.ProactiveManager.cancelOwnerScheduledAlarms(
                    appCtx,
                    outgoingReminders,
                    outgoingTimers
                )

                if (uid != null && clearCachedAccountCopy) {
                    repository.clearOwnerLocalCache(uid)
                    behaviourTrainingManager.clearAllOwnerData(uid)
                    knowledgeStudioManager.clearAllOwnerData(uid)
                    memoryIntelligenceCoordinator.clearAllOwnerData(uid)
                    conversationEngine.conversationIntelEngine.clearOwnerState(uid)
                    agentExecutionEngine.clearOwnerState(uid)
                    modelOrchestrationCoordinator.clearOwnerState(uid)
                    researchIntelligenceCoordinator.clearOwnerState(uid)
                    teacherCouncilCoordinator.clearOwnerState(uid)
                    modelAdaptationCoordinator.clearOwnerState(uid)
                    personalizationCoordinator.clearOwnerState(uid)
                }
                authManager.signOut()
                _pendingGuestMigration.value = null
                val guestProfile = repository.switchActiveOwner("local_user")
                _localProfileOverride.value = guestProfile
                try {
                    memoryIntelligenceCoordinator.refreshForOwner("local_user", profileMemoryEnabled = guestProfile.memoryEnabled)
                } catch (_: Exception) {
                }
                try {
                    personalizationCoordinator.refresh("local_user")
                } catch (_: Exception) {
                }
                cloudSyncEngine.setGuestSyncStatus()

                val guestSessions = repository.allSessions.first()
                _currentSessionId.value = if (guestSessions.isNotEmpty()) {
                    guestSessions.first().sessionId
                } else {
                    repository.createNewSession("First Conversation", ownerId = "local_user")
                }

                try {
                    com.example.domain.proactive.ProactiveManager.rescheduleAllActiveReminders(appCtx, repository)
                } catch (_: Exception) {
                }
                _accountStatusMessage.value = "Signed out cleanly. Switched to Guest mode."
            }
        }
    }

    suspend fun exportAccountDataJson(): String {
        val owner = repository.activeOwnerId
        return cloudSyncEngine.buildAccountExportJson(owner, authManager.authState.value)
    }

    fun deleteAccountAndData(activityContext: android.content.Context? = null) {
        viewModelScope.launch {
            accountTransitionMutex.withLock {
                val appCtx = getApplication<Application>()
                val signedIn = authManager.authState.value as? com.example.data.model.AuthState.SignedIn ?: return@withLock

                cancelWorkAndResetTransientStateOnOwnerChange()
                _accountDeletionState.value = com.example.data.model.AccountDeletionState.InProgress("Removing cloud data...")
                cloudSyncEngine.stopRealtimeObserver()

                val cloudReport = cloudSyncEngine.transport.deleteAllUserCloudData(signedIn.uid)
                if (!cloudReport.isCompleteSuccess) {
                    _accountDeletionState.value = com.example.data.model.AccountDeletionState.PartialFailure(
                        deletedItemsCount = cloudReport.deletedDocumentsCount,
                        remainingCloudCollections = cloudReport.failedCollections,
                        errorMessage = cloudReport.errorMessage
                            ?: "Some cloud collections could not be deleted: ${cloudReport.failedCollections.joinToString()}"
                    )
                    return@withLock
                }

                _accountDeletionState.value = com.example.data.model.AccountDeletionState.InProgress("Deleting authentication account...")
                var authDeleteResult = authManager.deleteAccountAuth()
                if (authDeleteResult is com.example.domain.account.FirebaseDeleteResult.RequiresRecentLogin && activityContext != null) {
                    val reauth = authManager.reauthenticateWithGoogle(activityContext)
                    if (reauth is com.example.domain.account.FirebaseDeleteResult.Deleted) {
                        authDeleteResult = authManager.deleteAccountAuth()
                    } else if (reauth is com.example.domain.account.FirebaseDeleteResult.Failed) {
                        _accountDeletionState.value = com.example.data.model.AccountDeletionState.RequiresRecentLogin
                        return@withLock
                    }
                }

                when (authDeleteResult) {
                    is com.example.domain.account.FirebaseDeleteResult.Deleted -> {
                        val outgoingReminders = repository.getRemindersRawSync(signedIn.uid)
                        val outgoingTimers = repository.getTimersForOwnerSync(signedIn.uid)
                        com.example.domain.proactive.ProactiveManager.cancelOwnerScheduledAlarms(
                            appCtx,
                            outgoingReminders,
                            outgoingTimers
                        )
                        repository.clearOwnerLocalCache(signedIn.uid)
                        behaviourTrainingManager.clearAllOwnerData(signedIn.uid)
                        knowledgeStudioManager.clearAllOwnerData(signedIn.uid)
                        memoryIntelligenceCoordinator.clearAllOwnerData(signedIn.uid)
                        conversationEngine.conversationIntelEngine.clearOwnerState(signedIn.uid)
                        agentExecutionEngine.clearOwnerState(signedIn.uid)
                        modelOrchestrationCoordinator.clearOwnerState(signedIn.uid)
                        researchIntelligenceCoordinator.clearOwnerState(signedIn.uid)
                        teacherCouncilCoordinator.clearOwnerState(signedIn.uid)
                        modelAdaptationCoordinator.clearOwnerState(signedIn.uid)
                        personalizationCoordinator.clearOwnerState(signedIn.uid)
                        _conversationIntelDiagnostics.value = com.example.domain.conversation.ConversationIntelDiagnosticsSnapshot(
                            ownerUid = "local_user"
                        )
                        _pendingGuestMigration.value = null
                        val guestProfile = repository.switchActiveOwner("local_user")
                        _localProfileOverride.value = guestProfile
                        cloudSyncEngine.setGuestSyncStatus()
                        val guestSessions = repository.allSessions.first()
                        _currentSessionId.value = if (guestSessions.isNotEmpty()) {
                            guestSessions.first().sessionId
                        } else {
                            repository.createNewSession("First Conversation", ownerId = "local_user")
                        }
                        try {
                            com.example.domain.proactive.ProactiveManager.rescheduleAllActiveReminders(appCtx, repository)
                        } catch (_: Exception) {
                        }
                        _accountDeletionState.value = com.example.data.model.AccountDeletionState.Completed
                        _accountStatusMessage.value = "Your account and cloud data have been permanently deleted."
                    }
                    is com.example.domain.account.FirebaseDeleteResult.RequiresRecentLogin -> {
                        _accountDeletionState.value = com.example.data.model.AccountDeletionState.RequiresRecentLogin
                    }
                    is com.example.domain.account.FirebaseDeleteResult.Failed -> {
                        _accountDeletionState.value = com.example.data.model.AccountDeletionState.Failed(
                            authDeleteResult.message
                        )
                    }
                }
            }
        }
    }

    fun resetAccountDeletionState() {
        _accountDeletionState.value = com.example.data.model.AccountDeletionState.Idle
    }

    fun refreshSafeDiagnostics(): com.example.util.SafeDiagnosticsSnapshot {
        val currentErrorCat = com.example.util.SafeDiagnosticsCollector.classifyDiagnosticErrorCategory(
            aiDiagnostic = _latestDiagnostic.value,
            syncSummary = syncSummary.value,
            speechState = speechState.value,
            wakeStatus = com.example.domain.wake.WakePhraseManager.status.value,
            uiErrorMessage = _errorMessage.value
        )
        if (!currentErrorCat.isNullOrBlank() && currentErrorCat != _lastDiagnosticErrorCategory.value) {
            _lastDiagnosticErrorCategory.value = currentErrorCat
            _lastDiagnosticErrorTimestamp.value = clockMillisProvider()
        }
        val activeOwner = repository.activeOwnerId
        val recordsMap = reminderAnnouncementRecords.value
        val nowMillis = clockMillisProvider()
        val activeRemindersSnapshot = allReminders.value.filter {
            !it.isCompleted && !it.isDeleted && !it.status.equals("CANCELLED", ignoreCase = true)
        }
        val initialRemindersCount = if (allReminders.value.isNotEmpty()) {
            activeRemindersSnapshot.size
        } else {
            _safeDiagnostics.value.pendingRemindersCount
        }
        val initialMissedCount = if (allReminders.value.isNotEmpty()) {
            activeRemindersSnapshot.count { rem ->
                val target = rem.snoozeUntilEpochMillis ?: rem.dueTimeEpochMillis
                val st = recordsMap[rem.id]?.state
                rem.status.equals("MISSED", ignoreCase = true) ||
                    st == com.example.data.local.AnnouncementDeliveryState.MISSED ||
                    (target < nowMillis - com.example.domain.proactive.ProactiveManager.MISSED_GRACE_WINDOW_MS &&
                        st != com.example.data.local.AnnouncementDeliveryState.SPOKEN &&
                        st != com.example.data.local.AnnouncementDeliveryState.DISMISSED)
            }
        } else {
            _safeDiagnostics.value.missedRemindersCount
        }
        val nextUpcomingReminder = activeRemindersSnapshot
            .filter { rem ->
                val target = rem.snoozeUntilEpochMillis ?: rem.dueTimeEpochMillis
                target >= nowMillis - com.example.domain.proactive.ProactiveManager.MISSED_GRACE_WINDOW_MS &&
                    !rem.status.equals("MISSED", ignoreCase = true) &&
                    recordsMap[rem.id]?.state != com.example.data.local.AnnouncementDeliveryState.MISSED
            }
            .minByOrNull { it.snoozeUntilEpochMillis ?: it.dueTimeEpochMillis }
        val nextRecord = nextUpcomingReminder?.let { recordsMap[it.id] }
        val recoveryScheduled = com.example.domain.proactive.ReminderRecoveryJobService.isRecoveryJobScheduled(getApplication())

        val initialTimersCount = if (activeTimers.value.isNotEmpty()) {
            activeTimers.value.size
        } else {
            _safeDiagnostics.value.activeTimersCount
        }
        val latestUsage = conversationEngine.costAndCacheEngine.getUsageSnapshot(activeOwner)
        _aiUsageSnapshot.value = latestUsage
        val behaviourHealth = behaviourTrainingState.value.healthReport
        val localeCode = resolveLanguageLocaleCode(userProfile.value.primaryLanguage)
        val voiceTelemetrySnapshot = speechService.refreshDiagnosticsTelemetry(localeCode)
        val snapshot = com.example.util.SafeDiagnosticsCollector.collect(
            context = getApplication(),
            profile = userProfile.value,
            authState = authState.value,
            syncSummary = syncSummary.value,
            syncConflictCount = syncConflicts.value.size,
            isNetworkOnline = isNetworkOnline.value,
            speechState = speechState.value,
            wakeStatus = com.example.domain.wake.WakePhraseManager.status.value,
            pendingRemindersCount = initialRemindersCount,
            activeTimersCount = initialTimersCount,
            lastErrorCategory = _lastDiagnosticErrorCategory.value,
            lastErrorTimestampMillis = _lastDiagnosticErrorTimestamp.value,
            latestAiDiagnostic = _latestDiagnostic.value,
            aiUsageSnapshot = latestUsage,
            ttsQualityLabel = ttsService.activeVoiceQualityLabel.value,
            trainingLabChecks = trainingLabState.value.infraMonitor.checks,
            voiceTelemetry = voiceTelemetrySnapshot,
            ttsSpeakingState = isSpeaking.value,
            audioFocusState = ttsService.audioFocusState.value,
            nowMillis = nowMillis,
            ttsPlaybackTelemetry = ttsService.playbackTelemetry.value,
            reminderSchedulerTelemetry = schedulerTelemetry.value,
            hideSensitiveReminderOnLockScreen = hideSensitiveReminderOnLockScreen.value,
            recoveryJobScheduled = recoveryScheduled,
            missedRemindersCount = initialMissedCount,
            nextReminderDueAtMillis = nextUpcomingReminder?.let { it.snoozeUntilEpochMillis ?: it.dueTimeEpochMillis },
            nextReminderIsExact = nextRecord?.scheduledExact ?: if (nextUpcomingReminder != null) {
                com.example.domain.proactive.ProactiveManager.canScheduleExactAlarms(getApplication())
            } else {
                null
            },
            nextReminderRecurrence = nextUpcomingReminder?.recurrenceRule ?: "NONE",
            ttsEngineName = ttsService.defaultEngine.value,
            ttsSelectedVoiceId = ttsService.selectedVoiceId.value,
            ttsSelectedLanguageTag = ttsService.selectedLanguageTag.value,
            ttsInitStatus = ttsService.engineInitState.value.name,
            ttsLastPlaybackError = ttsService.lastPlaybackError.value,
            spokenResponseBehavior = spokenResponseBehavior.value.name
        ).copy(
            ragKnowledgeGapsCount = knowledgeStudioState.value.intelligence.detectedKnowledgeGaps.size,
            behaviourTrainingReadiness = behaviourHealth.readinessStatus.name,
            behaviourApprovedExamplesCount = behaviourHealth.approvedCount,
            behaviourFeedbackCount = behaviourHealth.totalFeedbackCount
        )
        _safeDiagnostics.value = snapshot
        modelOrchestrationCoordinator.refreshDiagnostics(activeOwner)
        teacherCouncilCoordinator.refreshDiagnostics(activeOwner)
        modelAdaptationCoordinator.refreshDiagnostics(activeOwner)
        viewModelScope.launch {
            runCatching { personalAssistantCoordinator.refreshState(ownerId = activeOwner) }
        }
        viewModelScope.launch {
            try {
                if (repository.activeOwnerId != activeOwner) return@launch
                val liveReminderList = repository.getRemindersRawSync(activeOwner)
                    .filter { !it.isCompleted && !it.isDeleted && !it.status.equals("CANCELLED", ignoreCase = true) }
                val liveReminders = liveReminderList.size
                val liveMissed = liveReminderList.count { rem ->
                    val target = rem.snoozeUntilEpochMillis ?: rem.dueTimeEpochMillis
                    val st = recordsMap[rem.id]?.state
                    rem.status.equals("MISSED", ignoreCase = true) ||
                        st == com.example.data.local.AnnouncementDeliveryState.MISSED ||
                        (target < nowMillis - com.example.domain.proactive.ProactiveManager.MISSED_GRACE_WINDOW_MS &&
                            st != com.example.data.local.AnnouncementDeliveryState.SPOKEN &&
                            st != com.example.data.local.AnnouncementDeliveryState.DISMISSED)
                }
                val liveNext = liveReminderList
                    .filter { rem ->
                        val target = rem.snoozeUntilEpochMillis ?: rem.dueTimeEpochMillis
                        target >= nowMillis - com.example.domain.proactive.ProactiveManager.MISSED_GRACE_WINDOW_MS &&
                            !rem.status.equals("MISSED", ignoreCase = true)
                    }
                    .minByOrNull { it.snoozeUntilEpochMillis ?: it.dueTimeEpochMillis }
                val liveTimers = repository.getTimersForOwnerSync(activeOwner).size
                if (repository.activeOwnerId == activeOwner) {
                    _safeDiagnostics.value = snapshot.copy(
                        pendingRemindersCount = liveReminders,
                        activeTimersCount = liveTimers,
                        missedRemindersCount = liveMissed,
                        nextReminderDueAtMillis = liveNext?.let { it.snoozeUntilEpochMillis ?: it.dueTimeEpochMillis },
                        nextReminderRecurrence = liveNext?.recurrenceRule ?: "NONE"
                    )
                }
            } catch (_: Exception) {
            }
        }
        return snapshot
    }

    fun testLiveGeminiConnectivity() {
        viewModelScope.launch {
            _liveProbeStatus.value = ButtonTestStatus(TestButtonPhase.REQUESTING, "Probing live Gemini...")
            val result = geminiService.runLiveConnectivityProbe(getApplication())
            _latestDiagnostic.value = result.diagnostic
            _liveProbeStatus.value = if (result.isSuccess) {
                ButtonTestStatus(
                    phase = TestButtonPhase.DONE,
                    message = "Connected (${result.modelUsed}, ${result.latencyMs} ms)"
                )
            } else {
                ButtonTestStatus(
                    phase = TestButtonPhase.ERROR,
                    message = result.diagnostic.userFriendlyReason()
                )
            }
            refreshSafeDiagnostics()
        }
    }

    fun buildSafeDiagnosticsReport(): String = refreshSafeDiagnostics().formatHumanReadableReport()

    fun setAiBudgetPolicy(
        budgetMode: com.example.domain.ai.AiBudgetMode,
        allowDeepBlazeModel: Boolean
    ) {
        val owner = repository.activeOwnerId
        _aiUsageSnapshot.value = conversationEngine.costAndCacheEngine.updateBudgetPolicy(
            ownerId = owner,
            budgetMode = budgetMode,
            allowDeepBlazeModel = allowDeepBlazeModel
        )
        refreshSafeDiagnostics()
    }

    fun resetAiUsageStats() {
        val owner = repository.activeOwnerId
        _aiUsageSnapshot.value = conversationEngine.costAndCacheEngine.resetOwnerUsageStats(owner)
        refreshSafeDiagnostics()
    }

    // Phase 24: AI Training Lab actions
    fun refreshTrainingLabDiagnostics() {
        viewModelScope.launch {
            trainingLabManager.refreshDiagnostics()
            refreshSafeDiagnostics()
        }
    }

    suspend fun buildTrainingLabDiagnosticsReport(): String =
        trainingLabManager.formatRedactedDiagnosticsReport()

    fun clearTrainingLabBanner() {
        trainingLabManager.clearBanner()
    }

    fun registerTrainingDataset(
        name: String,
        description: String,
        subject: String,
        domain: String,
        datasetType: com.example.domain.training.DatasetType,
        language: String,
        source: String,
        provenance: String,
        license: String,
        fileNameOrPath: String,
        fileFormat: com.example.domain.training.DatasetFormat,
        fileSizeBytes: Long,
        recordCount: Int,
        version: String,
        privacyClassification: com.example.domain.training.PrivacyClassification,
        privateConversationOptInConfirmed: Boolean,
        sampleContentForScan: String
    ) {
        viewModelScope.launch {
            trainingLabManager.registerDataset(
                name = name,
                description = description,
                subject = subject,
                domain = domain,
                datasetType = datasetType,
                language = language,
                source = source,
                provenance = provenance,
                license = license,
                fileNameOrPath = fileNameOrPath,
                fileFormat = fileFormat,
                fileSizeBytes = fileSizeBytes,
                recordCount = recordCount,
                version = version,
                privacyClassification = privacyClassification,
                privateConversationOptInConfirmed = privateConversationOptInConfirmed,
                sampleContentForScan = sampleContentForScan
            )
            refreshTrainingLabDiagnostics()
        }
    }

    fun transitionTrainingDatasetLifecycle(
        datasetId: String,
        targetStatus: com.example.domain.training.DatasetLifecycleStatus
    ) {
        viewModelScope.launch {
            trainingLabManager.transitionDatasetLifecycle(datasetId, targetStatus)
            refreshTrainingLabDiagnostics()
        }
    }

    fun registerTrainingModel(
        modelId: String,
        name: String,
        provider: String,
        architecture: String,
        parameterCount: String,
        modelFormat: com.example.domain.training.ModelFormat,
        quantization: String,
        contextWindow: Int,
        license: String,
        sourceRepository: String,
        version: String,
        parentModelId: String?,
        parentModelVersion: String?,
        fineTuningMethod: com.example.domain.training.FineTuningMethod
    ) {
        viewModelScope.launch {
            trainingLabManager.registerModel(
                modelId = modelId,
                name = name,
                provider = provider,
                architecture = architecture,
                parameterCount = parameterCount,
                modelFormat = modelFormat,
                quantization = quantization,
                contextWindow = contextWindow,
                supportedLanguages = listOf("English", "Hindi"),
                license = license,
                sourceRepository = sourceRepository,
                version = version,
                parentModelId = parentModelId,
                parentModelVersion = parentModelVersion,
                fineTuningMethod = fineTuningMethod
            )
            refreshTrainingLabDiagnostics()
        }
    }

    fun loadStarterTrainingModelCatalog() {
        viewModelScope.launch {
            trainingLabManager.loadStarterOpenWeightCatalog()
            refreshTrainingLabDiagnostics()
        }
    }

    fun transitionTrainingModelLifecycle(
        modelId: String,
        version: String,
        targetStatus: com.example.domain.training.ModelLifecycleStatus
    ) {
        viewModelScope.launch {
            trainingLabManager.transitionModelLifecycle(modelId, version, targetStatus)
            refreshTrainingLabDiagnostics()
        }
    }

    fun rollbackTrainingModelVersion(modelId: String, targetVersion: String) {
        viewModelScope.launch {
            trainingLabManager.rollbackToModelVersion(modelId, targetVersion)
            refreshTrainingLabDiagnostics()
        }
    }

    fun submitTrainingJob(
        jobName: String,
        baseModelId: String,
        baseModelVersion: String,
        datasetRefs: List<com.example.domain.training.DatasetVersionRef>,
        method: com.example.domain.training.FineTuningMethod,
        hardwareProfile: com.example.domain.training.GpuHardwareProfile,
        hyperparameters: com.example.domain.training.TrainingHyperparameters,
        userConfirmedBillableAction: Boolean
    ) {
        viewModelScope.launch {
            trainingLabManager.submitTrainingJob(
                jobName = jobName,
                baseModelId = baseModelId,
                baseModelVersion = baseModelVersion,
                datasetRefs = datasetRefs,
                method = method,
                hardwareProfile = hardwareProfile,
                hyperparameters = hyperparameters,
                userConfirmedBillableAction = userConfirmedBillableAction
            )
            refreshTrainingLabDiagnostics()
        }
    }

    fun cancelTrainingJob(jobId: String) {
        viewModelScope.launch {
            trainingLabManager.cancelTrainingJob(jobId)
            refreshTrainingLabDiagnostics()
        }
    }

    fun updateTrainingBudgetPolicy(policy: com.example.domain.training.TrainingBudgetPolicy) {
        viewModelScope.launch {
            trainingLabManager.updateBudgetPolicy(policy)
            refreshTrainingLabDiagnostics()
        }
    }

    fun updateTrainingCloudEndpoints(config: com.example.domain.training.CloudInfraEndpointConfig) {
        viewModelScope.launch {
            trainingLabManager.updateCloudEndpointConfig(config)
            refreshTrainingLabDiagnostics()
        }
    }

    fun runTrainingLabLocalRetrievalBenchmark() {
        viewModelScope.launch {
            trainingLabManager.runLocalRetrievalBenchmark()
            refreshTrainingLabDiagnostics()
        }
    }

    // Phase 25: Knowledge & Dataset Studio actions
    fun clearKnowledgeStudioBanner() {
        knowledgeStudioManager.clearBanner()
    }

    fun updateKnowledgeSearchQuery(query: String) {
        knowledgeStudioManager.updateSearchQuery(query)
    }

    fun selectKnowledgeDomainFilter(domain: String) {
        knowledgeStudioManager.selectDomainFilter(domain)
    }

    fun selectKnowledgeLanguageFilter(language: String) {
        knowledgeStudioManager.selectLanguageFilter(language)
    }

    fun ingestKnowledgeDocumentUri(
        uri: android.net.Uri,
        metadata: com.example.domain.knowledge.studio.DocumentImportMetadataInput =
            com.example.domain.knowledge.studio.DocumentImportMetadataInput(),
        explicitFileName: String? = null,
        explicitFormat: com.example.domain.training.DatasetFormat? = null
    ) {
        knowledgeStudioManager.launchIngestFromUri(uri, metadata, explicitFileName, explicitFormat)
    }

    fun ingestKnowledgeDocumentBytes(
        bytes: ByteArray,
        fileName: String,
        mimeType: String? = null,
        metadata: com.example.domain.knowledge.studio.DocumentImportMetadataInput =
            com.example.domain.knowledge.studio.DocumentImportMetadataInput(),
        explicitFormat: com.example.domain.training.DatasetFormat? = null
    ) {
        knowledgeStudioManager.launchIngestFromBytes(bytes, fileName, mimeType, metadata, explicitFormat)
    }

    fun cancelKnowledgeIngestion(jobId: String) {
        viewModelScope.launch {
            knowledgeStudioManager.cancelIngestion(jobId)
        }
    }

    fun retryKnowledgeIngestion(jobId: String) {
        viewModelScope.launch {
            knowledgeStudioManager.retryIngestion(jobId)
        }
    }

    fun reprocessKnowledgeDocument(docId: String) {
        viewModelScope.launch {
            knowledgeStudioManager.reprocessDocument(docId)
        }
    }

    fun approveKnowledgeDocument(docId: String) {
        viewModelScope.launch {
            knowledgeStudioManager.approveDocument(docId)
        }
    }

    fun rejectKnowledgeDocument(docId: String, reason: String = "Rejected in review") {
        viewModelScope.launch {
            knowledgeStudioManager.rejectDocument(docId, reason)
        }
    }

    fun deleteKnowledgeDocument(docId: String) {
        viewModelScope.launch {
            knowledgeStudioManager.deleteDocumentSecurely(docId)
        }
    }

    fun exportKnowledgeCorpus(
        format: com.example.domain.knowledge.studio.TrainingExportFormat,
        selectedDocIds: Set<String>? = null
    ) {
        viewModelScope.launch {
            knowledgeStudioManager.exportApprovedKnowledge(format, selectedDocIds)
        }
    }

    fun registerLiveInfoSource(
        name: String,
        category: com.example.domain.knowledge.studio.LiveFeedCategory,
        endpointBaseUrl: String,
        licenseAndTerms: String,
        refreshIntervalMinutes: Int = 60,
        rateLimitPerHour: Int = 30,
        freshnessSlaMinutes: Int = 120,
        requiresApiKey: Boolean = true
    ) {
        viewModelScope.launch {
            knowledgeStudioManager.registerLiveInfoSource(
                name = name,
                category = category,
                endpointBaseUrl = endpointBaseUrl,
                licenseAndTerms = licenseAndTerms,
                refreshIntervalMinutes = refreshIntervalMinutes,
                rateLimitPerHour = rateLimitPerHour,
                freshnessSlaMinutes = freshnessSlaMinutes,
                requiresApiKey = requiresApiKey
            )
        }
    }

    fun toggleLiveInfoSourcePause(sourceId: String) {
        viewModelScope.launch {
            knowledgeStudioManager.toggleLiveSourcePause(sourceId)
        }
    }

    fun probeLiveInfoSource(sourceId: String) {
        viewModelScope.launch {
            knowledgeStudioManager.probeOrAttemptRefreshLiveSource(sourceId)
        }
    }

    fun deleteLiveInfoSource(sourceId: String) {
        viewModelScope.launch {
            knowledgeStudioManager.deleteLiveSource(sourceId)
        }
    }

    fun updateKnowledgeRagConfig(config: com.example.domain.knowledge.rag.RagRetrievalConfig) {
        viewModelScope.launch {
            knowledgeStudioManager.updateRagConfig(config)
        }
    }

    fun selectKnowledgeCollectionFilter(collectionId: String) {
        knowledgeStudioManager.selectCollectionFilter(collectionId)
    }

    fun createKnowledgeCollection(name: String, description: String = "") {
        knowledgeStudioManager.createCollection(name, description)
    }

    fun renameKnowledgeCollection(collectionId: String, newName: String, newDescription: String? = null) {
        knowledgeStudioManager.renameCollection(collectionId, newName, newDescription)
    }

    fun deleteKnowledgeCollection(collectionId: String, cascadeDeleteDocuments: Boolean = false) {
        viewModelScope.launch {
            knowledgeStudioManager.deleteCollection(collectionId, cascadeDeleteDocuments)
        }
    }

    fun moveKnowledgeDocumentToCollection(docId: String, targetCollectionId: String) {
        viewModelScope.launch {
            knowledgeStudioManager.moveDocumentToCollection(docId, targetCollectionId)
        }
    }

    fun verifyKnowledgeIndexConsistency() {
        viewModelScope.launch {
            knowledgeStudioManager.verifyAndRepairIndexConsistency()
        }
    }

    fun runKnowledgeIntelligenceEvaluation() {
        viewModelScope.launch {
            knowledgeStudioManager.runKnowledgeIntelligenceEvaluation()
        }
    }

    fun clearKnowledgeGaps() {
        knowledgeStudioManager.clearKnowledgeGaps()
    }

    // Phase 27: Conversation & Behaviour Training Engine actions
    fun clearBehaviourTrainingBanner() {
        behaviourTrainingManager.clearBanner()
    }

    fun updateBehaviourSearchQuery(query: String) {
        behaviourTrainingManager.updateSearchQuery(query)
    }

    fun selectBehaviourCategoryFilter(category: com.example.domain.training.behaviour.BehaviourCategory?) {
        behaviourTrainingManager.selectCategoryFilter(category)
    }

    fun selectBehaviourLanguageFilter(language: String) {
        behaviourTrainingManager.selectLanguageFilter(language)
    }

    fun selectBehaviourReviewFilter(status: com.example.domain.training.behaviour.BehaviourReviewStatus?) {
        behaviourTrainingManager.selectReviewFilter(status)
    }

    fun submitConversationFeedback(
        message: ConversationMessage,
        userPrompt: String,
        rating: com.example.domain.training.behaviour.FeedbackRating,
        reasons: Set<com.example.domain.training.behaviour.FeedbackIssueType> = emptySet(),
        userCorrection: String = "",
        writtenNote: String = ""
    ) {
        viewModelScope.launch {
            val classifiedCategory = com.example.domain.ai.AiTaskClassifier.classify(
                userMessage = userPrompt.ifBlank { message.text }
            ).category.name
            behaviourTrainingManager.submitConversationFeedback(
                sessionId = message.sessionId,
                messageId = message.id,
                messageTimestamp = message.timestamp,
                userPrompt = userPrompt,
                assistantReply = message.text,
                rating = rating,
                reasons = reasons,
                userCorrection = userCorrection,
                writtenNote = writtenNote,
                language = userProfile.value.primaryLanguage,
                taskCategory = classifiedCategory
            )
            refreshSafeDiagnostics()
        }
    }

    fun promoteFeedbackToBehaviourExample(
        feedbackId: String,
        explicitUserOptInConfirmed: Boolean,
        behaviourCategory: com.example.domain.training.behaviour.BehaviourCategory? = null,
        preferredCorrectedResponseOverride: String? = null
    ) {
        viewModelScope.launch {
            behaviourTrainingManager.promoteFeedbackToDraftExample(
                feedbackId = feedbackId,
                explicitUserOptInConfirmed = explicitUserOptInConfirmed,
                behaviourCategory = behaviourCategory,
                preferredCorrectedResponseOverride = preferredCorrectedResponseOverride
            )
            refreshSafeDiagnostics()
        }
    }

    fun createBehaviourExample(
        userInstruction: String,
        assistantResponse: String,
        preferredCorrectedResponse: String = "",
        languageHint: String = "Auto",
        behaviourCategory: com.example.domain.training.behaviour.BehaviourCategory =
            com.example.domain.training.behaviour.BehaviourCategory.FRIENDLY_CONVERSATION,
        expectedCharacteristics: List<String> = listOf("Clear", "Natural", "Accurate"),
        qualityNotes: String = ""
    ) {
        viewModelScope.launch {
            behaviourTrainingManager.createBehaviourExample(
                userInstruction = userInstruction,
                assistantResponse = assistantResponse,
                preferredCorrectedResponse = preferredCorrectedResponse,
                languageHint = languageHint,
                behaviourCategory = behaviourCategory,
                expectedCharacteristics = expectedCharacteristics,
                qualityNotes = qualityNotes
            )
            refreshSafeDiagnostics()
        }
    }

    fun updateBehaviourExample(
        exampleId: String,
        userInstruction: String,
        preferredCorrectedResponse: String,
        behaviourCategory: com.example.domain.training.behaviour.BehaviourCategory,
        languageHint: String,
        expectedCharacteristics: List<String>,
        qualityNotes: String
    ) {
        viewModelScope.launch {
            behaviourTrainingManager.updateBehaviourExample(
                exampleId = exampleId,
                userInstruction = userInstruction,
                preferredCorrectedResponse = preferredCorrectedResponse,
                behaviourCategory = behaviourCategory,
                languageHint = languageHint,
                expectedCharacteristics = expectedCharacteristics,
                qualityNotes = qualityNotes
            )
            refreshSafeDiagnostics()
        }
    }

    fun approveBehaviourExample(exampleId: String, notes: String = "Approved for behaviour training") {
        viewModelScope.launch {
            behaviourTrainingManager.approveExample(exampleId, notes)
            refreshSafeDiagnostics()
        }
    }

    fun rejectBehaviourExample(exampleId: String, reason: String = "Rejected during review") {
        viewModelScope.launch {
            behaviourTrainingManager.rejectExample(exampleId, reason)
            refreshSafeDiagnostics()
        }
    }

    fun deleteBehaviourFeedback(feedbackId: String) {
        viewModelScope.launch {
            behaviourTrainingManager.deleteFeedback(feedbackId)
            refreshSafeDiagnostics()
        }
    }

    fun deleteBehaviourExample(exampleId: String) {
        viewModelScope.launch {
            behaviourTrainingManager.deleteExample(exampleId)
            refreshSafeDiagnostics()
        }
    }

    fun createBehaviourDatasetVersion(
        name: String,
        description: String,
        version: String,
        targetMethod: com.example.domain.training.behaviour.BehaviourTargetMethod =
            com.example.domain.training.behaviour.BehaviourTargetMethod.SFT,
        languageScope: String = "English, Hindi, Hinglish"
    ) {
        viewModelScope.launch {
            behaviourTrainingManager.createOrBumpDatasetVersion(
                name = name,
                description = description,
                version = version,
                targetMethod = targetMethod,
                languageScope = languageScope
            )
        }
    }

    fun deleteBehaviourDataset(datasetId: String) {
        viewModelScope.launch {
            behaviourTrainingManager.deleteDataset(datasetId)
            refreshSafeDiagnostics()
        }
    }

    fun updateBehaviourConsentSettings(settings: com.example.domain.training.behaviour.BehaviourConsentSettings) {
        viewModelScope.launch {
            behaviourTrainingManager.updatePrivacyConsentSettings(settings)
        }
    }

    fun exportBehaviourDataset(
        format: com.example.domain.training.behaviour.BehaviourExportFormat,
        datasetId: String? = null
    ) {
        viewModelScope.launch {
            behaviourTrainingManager.exportApprovedBehaviourDataset(format, datasetId)
        }
    }

    // ---- Phase 31: Advanced Studio Evaluation Dashboard ----

    fun updateEvalBackendUrl(rawUrl: String) {
        studioEvaluationManager.updateBackendUrl(rawUrl)
    }

    fun selectEvalDatasetVersion(version: String) {
        studioEvaluationManager.selectDatasetVersion(version)
    }

    fun setEvalLiveOptIn(enabled: Boolean) {
        studioEvaluationManager.setLiveProviderOptIn(enabled)
    }

    fun selectEvalRun(runId: String) {
        studioEvaluationManager.selectRun(runId)
    }

    fun clearEvalBanner() {
        studioEvaluationManager.clearBanner()
    }

    fun refreshEvaluationDashboard() {
        viewModelScope.launch {
            studioEvaluationManager.refreshDashboard()
        }
    }

    fun runEvaluationBenchmark(
        executionMode: String? = null,
        category: String? = null
    ) {
        viewModelScope.launch {
            val mode = executionMode ?: if (studioEvaluationState.value.allowLiveProviderOptIn) {
                "live_provider"
            } else {
                "mock_fixture"
            }
            studioEvaluationManager.runBenchmark(executionMode = mode, category = category)
        }
    }

    fun runProviderReliabilitySuite() {
        viewModelScope.launch {
            studioEvaluationManager.runReliabilitySuite()
        }
    }

    fun submitHumanEvalApproval(
        runId: String,
        targetProvider: String,
        targetModel: String,
        justification: String,
        humanApproved: Boolean
    ) {
        viewModelScope.launch {
            studioEvaluationManager.submitHumanApproval(
                runId = runId,
                targetProvider = targetProvider,
                targetModel = targetModel,
                justification = justification,
                humanApproved = humanApproved
            )
        }
    }

    fun clearEvaluationHistory() {
        viewModelScope.launch {
            studioEvaluationManager.clearRunHistory()
        }
    }

    // ---- Phase 34: Conversation & Emotional Intelligence Studio actions ----

    fun correctLastEmotionReading(
        correctedEmotion: com.example.domain.conversation.EmotionCategory,
        note: String = "Manual clarification in Studio"
    ) {
        val activeOwner = repository.activeOwnerId
        val activeConv = _currentSessionId.value.ifBlank { "active_chat" }
        conversationEngine.conversationIntelEngine.recordUserEmotionCorrection(
            ownerUid = activeOwner,
            conversationId = activeConv,
            correctedEmotion = correctedEmotion,
            note = note
        )
        if (activeConv != "active_chat") {
            conversationEngine.conversationIntelEngine.recordUserEmotionCorrection(
                ownerUid = activeOwner,
                conversationId = "active_chat",
                correctedEmotion = correctedEmotion,
                note = note
            )
        }
        val current = _conversationIntelDiagnostics.value
        _conversationIntelDiagnostics.value = current.copy(
            ownerUid = activeOwner,
            status = "active",
            lastConversationId = activeConv,
            lastEmotion = correctedEmotion,
            lastSecondaryEmotion = null,
            lastAssessmentState = com.example.domain.conversation.EmotionAssessmentState.USER_CORRECTED,
            lastConfidence = 1.0f,
            lastCorrectedByUser = true,
            lastCorrectionNote = note,
            lastCautionNote = "User explicitly clarified state: ${correctedEmotion.displayLabel}.",
            updatedAtMs = clockMillisProvider()
        )
    }

    fun runConversationIntelEvaluation(
        datasetVersion: String = com.example.domain.conversation.EmotionalEvaluationAdapter.DATASET_DEV_V1
    ) {
        val activeOwner = repository.activeOwnerId
        val report = com.example.domain.conversation.EmotionalEvaluationAdapter.evaluate(datasetVersion)
        _conversationIntelDiagnostics.value = _conversationIntelDiagnostics.value.copy(
            ownerUid = activeOwner,
            lastEvalReport = report,
            updatedAtMs = clockMillisProvider()
        )
    }

    // ---- Phase 35: Agent Intelligence & Action Orchestration ----

    fun confirmAgentTaskStep() {
        val active = agentUiState.value.activeTask ?: return
        val conf = active.pendingConfirmation ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value
        viewModelScope.launch {
            val res = agentExecutionEngine.confirmActiveTask(
                ownerUid = repository.activeOwnerId,
                taskId = active.taskId,
                confirmationId = conf.confirmationId,
                approved = true,
                recentMessages = messages.value
            )
            res.onSuccess { updated ->
                val msg = when (updated.state) {
                    com.example.domain.agent.AgentExecutionState.AWAITING_CONFIRMATION ->
                        "Next step requires confirmation: ${updated.pendingConfirmation?.actionSummary ?: updated.honestSummary}"
                    else -> updated.honestSummary.ifBlank { "Task ${updated.state.displayLabel}." }
                }
                if (sessionId.isNotBlank()) {
                    replyAndSpeak(sessionId, profile, msg)
                }
            }
        }
    }

    fun declineAgentTaskStep() {
        val active = agentUiState.value.activeTask ?: return
        val conf = active.pendingConfirmation ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value
        viewModelScope.launch {
            val res = agentExecutionEngine.confirmActiveTask(
                ownerUid = repository.activeOwnerId,
                taskId = active.taskId,
                confirmationId = conf.confirmationId,
                approved = false,
                recentMessages = messages.value
            )
            res.onSuccess { updated ->
                if (sessionId.isNotBlank()) {
                    replyAndSpeak(sessionId, profile, updated.honestSummary.ifBlank { "Cancelled as requested." })
                }
            }
        }
    }

    fun cancelActiveAgentTask() {
        val active = agentUiState.value.activeTask ?: return
        agentExecutionEngine.cancelTask(repository.activeOwnerId, active.taskId)
    }

    fun retryActiveAgentTask() {
        val active = agentUiState.value.activeTask ?: return
        val sessionId = _currentSessionId.value
        val profile = userProfile.value
        viewModelScope.launch {
            val res = agentExecutionEngine.retryFailedSteps(
                ownerUid = repository.activeOwnerId,
                taskId = active.taskId,
                recentMessages = messages.value
            )
            res.onSuccess { updated ->
                if (sessionId.isNotBlank() && updated.honestSummary.isNotBlank()) {
                    replyAndSpeak(sessionId, profile, updated.honestSummary)
                }
            }
        }
    }

    fun dismissAgentTaskCard() {
        agentExecutionEngine.dismissActiveTaskCard()
    }

    fun openAgentConfirmationModal() {
        agentExecutionEngine.openConfirmationModal()
    }

    fun closeAgentConfirmationModal() {
        agentExecutionEngine.closeConfirmationModal()
    }

    fun setAgentMediumAutoApprove(enabled: Boolean) {
        agentExecutionEngine.setMediumAutoApprove(repository.activeOwnerId, enabled)
    }

    fun runAgentEvaluation(datasetVersion: String = com.example.domain.agent.AgentEvaluationAdapter.availableDatasets.first()) {
        val summary = com.example.domain.agent.AgentEvaluationAdapter.runEvaluation(datasetVersion, agentExecutionEngine)
        agentExecutionEngine.recordEvaluationSummary(repository.activeOwnerId, summary.summaryText)
    }

    fun previewOrchestrationRouting(
        taskType: com.example.domain.orchestration.AiTaskRouteType,
        preferLowLatency: Boolean = false
    ) {
        modelOrchestrationCoordinator.previewRouting(
            ownerUid = repository.activeOwnerId,
            taskType = taskType,
            preferLowLatency = preferLowLatency
        )
    }

    fun runOrchestrationEvaluation(
        datasetVersion: String = com.example.domain.orchestration.ModelOrchestrationEvaluationAdapter.availableDatasets.first()
    ) {
        modelOrchestrationCoordinator.runOfflineEvaluation(
            ownerUid = repository.activeOwnerId,
            datasetVersion = datasetVersion
        )
    }

    // ---- Phase 37: Research Intelligence & Grounded Web Retrieval ----

    fun cancelActiveResearch() {
        val activeId = researchUiState.value.activeTaskId
        researchIntelligenceCoordinator.cancelActiveTask(repository.activeOwnerId, activeId)
        stopAiGeneration()
    }

    fun proposeResearchToKnowledgeLibrary(
        title: String,
        summaryMarkdown: String,
        sources: List<com.example.domain.research.ResearchSource>,
        taskId: String = "chat_research"
    ) {
        val res = researchIntelligenceCoordinator.proposeKnowledgeIngestion(
            ownerUid = repository.activeOwnerId,
            title = title,
            summaryMarkdown = summaryMarkdown,
            sources = sources,
            taskId = taskId
        )
        res.onSuccess {
            _accountStatusMessage.value = "Prepared Knowledge Library review proposal: ${it.title}"
        }.onFailure { err ->
            _errorMessage.value = err.localizedMessage ?: "Verified sources are required before saving to Knowledge Library."
        }
    }

    fun approveResearchProposal(proposalId: String, approved: Boolean) {
        val owner = repository.activeOwnerId
        viewModelScope.launch {
            val res = researchIntelligenceCoordinator.approveKnowledgeProposal(
                ownerUid = owner,
                proposalId = proposalId,
                approved = approved
            )
            res.onSuccess { prop ->
                _accountStatusMessage.value = prop.statusMessage.ifBlank {
                    if (approved) "Approved research note into Knowledge Library." else "Proposal rejected."
                }
            }.onFailure { err ->
                _errorMessage.value = err.localizedMessage ?: "Could not process research proposal."
            }
        }
    }

    fun runResearchEvaluation(
        datasetVersion: String = com.example.domain.research.ResearchEvaluationAdapter.availableDatasets.first()
    ) {
        val owner = repository.activeOwnerId
        viewModelScope.launch {
            val metrics = com.example.domain.research.ResearchEvaluationAdapter.runEvaluation(datasetVersion)
            researchIntelligenceCoordinator.recordEvaluationMetrics(owner, metrics)
        }
    }

    // ---- Phase 38: Teacher Council & Continuous Learning ----

    fun reviewTeacherCandidate(
        candidateId: String,
        decision: com.example.domain.teachercouncil.CandidateQualityStatus,
        rejectionReason: String? = null
    ) {
        val owner = repository.activeOwnerId
        val res = teacherCouncilCoordinator.reviewCandidate(
            ownerUid = owner,
            candidateId = candidateId,
            decision = decision,
            reviewerUid = owner,
            rejectionReason = rejectionReason
        )
        res.onSuccess {
            _accountStatusMessage.value = "Updated ${it.candidateId} -> ${it.qualityStatus.label}"
        }.onFailure { err ->
            _errorMessage.value = err.localizedMessage ?: "Candidate review rejected."
        }
    }

    fun createTeacherExperiment(
        name: String = "Yuzin LoRA Candidate",
        datasetVersion: String = "yuzin-sft-v1"
    ) {
        val owner = repository.activeOwnerId
        val res = teacherCouncilCoordinator.createExperiment(
            ownerUid = owner,
            name = name,
            datasetVersion = datasetVersion
        )
        res.onSuccess {
            _accountStatusMessage.value = "Prepared experiment ${it.experimentId}"
        }.onFailure { err ->
            _errorMessage.value = err.localizedMessage ?: "Experiment creation failed."
        }
    }

    fun runTeacherExperimentDryRun(experimentId: String) {
        val owner = repository.activeOwnerId
        val res = teacherCouncilCoordinator.runExperimentDryRun(owner, experimentId)
        res.onFailure { err ->
            _errorMessage.value = err.localizedMessage ?: "Dry-run failed."
        }
    }

    fun approveTeacherModelPromotion(
        modelArtifactId: String,
        modelVersion: String,
        evalReportId: String,
        deploymentTarget: String
    ) {
        val owner = repository.activeOwnerId
        val res = teacherCouncilCoordinator.approveModelPromotion(
            ownerUid = owner,
            modelArtifactId = modelArtifactId,
            modelVersion = modelVersion,
            evalReportId = evalReportId,
            deploymentTarget = deploymentTarget,
            approverUid = owner,
            humanApproved = true
        )
        res.onFailure { err ->
            _errorMessage.value = err.localizedMessage ?: "Model approval rejected."
        }
    }

    fun rejectTeacherModel(modelArtifactId: String) {
        val owner = repository.activeOwnerId
        teacherCouncilCoordinator.rejectModel(owner, modelArtifactId, reviewerUid = owner)
    }

    fun rollbackTeacherModel(modelArtifactId: String) {
        teacherCouncilCoordinator.rollbackModel(repository.activeOwnerId, modelArtifactId)
    }

    fun setTeacherSchedulerEnabled(enabled: Boolean) {
        teacherCouncilCoordinator.updateScheduler(repository.activeOwnerId, enabled = enabled)
    }

    fun setTeacherSchedulerPaused(paused: Boolean) {
        teacherCouncilCoordinator.updateScheduler(repository.activeOwnerId, paused = paused)
    }

    fun runTeacherSchedulerDryCheck() {
        teacherCouncilCoordinator.runDailySchedulerDryCheck(repository.activeOwnerId)
    }

    fun runTeacherCouncilEvaluation(
        datasetVersion: String = com.example.domain.teachercouncil.TeacherCouncilEvaluationAdapter.availableDatasets.first()
    ) {
        teacherCouncilCoordinator.runOfflineEvaluation(repository.activeOwnerId, datasetVersion)
    }

    fun selectAdaptationModel(modelId: String) {
        val res = modelAdaptationCoordinator.selectModel(repository.activeOwnerId, modelId)
        res.onFailure { _errorMessage.value = it.localizedMessage ?: "Model selection failed." }
    }

    fun setAdaptationKnowledgeOnlyToggle(enabled: Boolean) {
        modelAdaptationCoordinator.setStrategyToggles(repository.activeOwnerId, knowledgeUpdateOnly = enabled)
    }

    fun setAdaptationVerifiedPrefPairs(enabled: Boolean) {
        modelAdaptationCoordinator.setStrategyToggles(repository.activeOwnerId, verifiedPreferencePairs = enabled)
    }

    fun prepareAdaptationDatasetSplits(datasetVersion: String = "yuzin-sft-v1") {
        val owner = repository.activeOwnerId
        val candidates = teacherCouncilCoordinator.diagnostics.value.candidates
        modelAdaptationCoordinator.prepareDatasetFromCandidates(owner, candidates, datasetVersion)
    }

    fun createAdaptationExperiment(
        name: String = "Yuzin QLoRA Adaptation Experiment",
        strategy: com.example.domain.adaptation.AdaptationStrategyOption =
            com.example.domain.adaptation.AdaptationStrategyOption.QLORA
    ) {
        val owner = repository.activeOwnerId
        modelAdaptationCoordinator.createControlledExperiment(owner, name = name, strategy = strategy)
            .onSuccess { _accountStatusMessage.value = "Staged experiment ${it.experimentId}" }
            .onFailure { _errorMessage.value = it.localizedMessage ?: "Experiment staging failed." }
    }

    fun approveAdaptationExperiment(experimentId: String) {
        val owner = repository.activeOwnerId
        modelAdaptationCoordinator.approveExperimentExecution(owner, experimentId, approverUid = owner, humanApproved = true)
            .onFailure { _errorMessage.value = it.localizedMessage ?: "Execution approval blocked." }
    }

    fun runAdaptationDryRun(experimentId: String) {
        val owner = repository.activeOwnerId
        modelAdaptationCoordinator.runControlledDryRun(owner, experimentId)
            .onFailure { _errorMessage.value = it.localizedMessage ?: "Dry-run failed." }
    }

    fun cancelAdaptationExperiment(experimentId: String) {
        modelAdaptationCoordinator.cancelExperiment(repository.activeOwnerId, experimentId)
    }

    fun runAdaptationHeldOutEvaluation(experimentId: String) {
        val owner = repository.activeOwnerId
        modelAdaptationCoordinator.runHeldOutEvaluation(owner, experimentId, split = "held_out")
            .onFailure { _errorMessage.value = it.localizedMessage ?: "Evaluation failed." }
    }

    fun registerAdaptationCandidate(
        experimentId: String,
        artifactId: String = "cand39_${System.currentTimeMillis() % 10000}",
        modelVersion: String = "v1.0-qlora",
        artifactSha256: String = "0".repeat(64)
    ) {
        val owner = repository.activeOwnerId
        modelAdaptationCoordinator.registerCandidateArtifact(
            ownerUid = owner,
            artifactId = artifactId,
            modelVersion = modelVersion,
            experimentId = experimentId,
            artifactSha256 = artifactSha256
        ).onFailure { _errorMessage.value = it.localizedMessage ?: "Candidate registration failed." }
    }

    fun submitAdaptationCandidateForApproval(artifactId: String) {
        modelAdaptationCoordinator.submitCandidateForHumanApproval(repository.activeOwnerId, artifactId)
            .onFailure { _errorMessage.value = it.localizedMessage ?: "Approval submission failed." }
    }

    fun approveAdaptationCandidatePromotion(artifactId: String) {
        val owner = repository.activeOwnerId
        modelAdaptationCoordinator.approveCandidatePromotion(owner, artifactId, approverUid = owner, humanApproved = true)
            .onFailure { _errorMessage.value = it.localizedMessage ?: "Promotion approval failed." }
    }

    fun deployAdaptationCandidate(artifactId: String) {
        modelAdaptationCoordinator.deployCandidate(repository.activeOwnerId, artifactId)
            .onFailure { _errorMessage.value = it.localizedMessage ?: "Candidate deploy blocked." }
    }

    fun rollbackAdaptationCandidate(artifactId: String) {
        modelAdaptationCoordinator.rollbackCandidate(repository.activeOwnerId, artifactId)
            .onFailure { _errorMessage.value = it.localizedMessage ?: "Rollback failed." }
    }

    // Phase 42: Personal Assistant Intelligence delegators
    fun refreshPersonalAssistant() {
        viewModelScope.launch {
            val quiet = runCatching {
                com.example.domain.proactive.ProactiveManager.isCurrentlyInQuietHours(userProfile.value, clockMillisProvider())
            }.getOrDefault(false)
            personalAssistantCoordinator.refreshState(
                ownerId = repository.activeOwnerId,
                isQuietHoursActive = quiet
            )
        }
    }

    fun createRichTask(
        title: String,
        dueTimeEpochMillis: Long? = null,
        priority: com.example.domain.assistant.TaskPriority = com.example.domain.assistant.TaskPriority.MEDIUM,
        category: String? = null,
        description: String = "",
        recurrence: com.example.domain.assistant.TaskRecurrence = com.example.domain.assistant.TaskRecurrence.NONE,
        goalId: String? = null,
        estimatedMinutes: Int? = null
    ) {
        viewModelScope.launch {
            val res = personalAssistantCoordinator.createTask(
                title = title,
                dueTimeEpochMillis = dueTimeEpochMillis,
                priority = priority,
                category = category,
                description = description,
                recurrence = recurrence,
                goalId = goalId,
                estimatedMinutes = estimatedMinutes,
                ownerId = repository.activeOwnerId
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(res.isSuccess, res.message)
        }
    }

    fun updateRichTaskStatus(taskId: Long, status: com.example.domain.assistant.TaskStatus) {
        viewModelScope.launch {
            val res = personalAssistantCoordinator.updateTaskDetails(
                taskId = taskId,
                newStatus = status,
                ownerId = repository.activeOwnerId
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(res.isSuccess, res.message)
        }
    }

    fun editRichTask(
        taskId: Long,
        newTitle: String? = null,
        newDueTimeMillis: Long? = null,
        newPriority: com.example.domain.assistant.TaskPriority? = null,
        newStatus: com.example.domain.assistant.TaskStatus? = null,
        newCategory: String? = null,
        newRecurrence: com.example.domain.assistant.TaskRecurrence? = null,
        newEstimatedMinutes: Int? = null,
        newDescription: String? = null
    ) {
        viewModelScope.launch {
            val res = personalAssistantCoordinator.updateTaskDetails(
                taskId = taskId,
                newTitle = newTitle,
                newDueTimeMillis = newDueTimeMillis,
                newPriority = newPriority,
                newStatus = newStatus,
                newCategory = newCategory,
                newDescription = newDescription,
                newRecurrence = newRecurrence,
                newEstimatedMinutes = newEstimatedMinutes,
                ownerId = repository.activeOwnerId
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(res.isSuccess, res.message)
        }
    }

    fun requestDeleteAssistantTask(taskId: Long) {
        viewModelScope.launch {
            val res = personalAssistantCoordinator.requestDeleteTaskWithConfirmation(
                taskIds = listOf(taskId),
                ownerId = repository.activeOwnerId
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(res.isSuccess, res.message)
        }
    }

    fun confirmPendingAssistantAction() {
        viewModelScope.launch {
            val res = personalAssistantCoordinator.confirmPendingAssistantAction(repository.activeOwnerId)
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(res.isSuccess, res.message)
        }
    }

    fun cancelPendingAssistantAction() {
        viewModelScope.launch {
            val res = personalAssistantCoordinator.cancelPendingAssistantAction(repository.activeOwnerId)
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(res.isSuccess, res.message)
        }
    }

    fun createPersonalGoal(title: String, category: String = "Personal", notes: String = "") {
        viewModelScope.launch {
            val goal = personalAssistantCoordinator.createGoal(
                title = title,
                category = category,
                notes = notes,
                ownerId = repository.activeOwnerId
            )
            val msg = if (goal != null) "Saved goal \"${goal.title}\"." else "Goal title cannot be empty."
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(goal != null, msg)
        }
    }

    fun togglePersonalGoal(goalId: String, completed: Boolean) {
        viewModelScope.launch {
            personalAssistantCoordinator.toggleGoalCompleted(goalId, completed, repository.activeOwnerId)
        }
    }

    fun deletePersonalGoal(goalId: String) {
        viewModelScope.launch {
            personalAssistantCoordinator.deleteGoal(goalId, repository.activeOwnerId)
        }
    }

    fun updateProactiveAssistantPrefs(prefs: com.example.domain.assistant.ProactiveAssistantPrefs) {
        viewModelScope.launch {
            personalAssistantCoordinator.updateProactivePrefs(prefs, repository.activeOwnerId)
        }
    }

    fun refreshUnifiedKnowledgeIntel() {
        viewModelScope.launch {
            val memories = runCatching {
                repository.getAllMemoriesSync().filter { it.ownerId == repository.activeOwnerId }
            }.getOrDefault(emptyList())
            unifiedKnowledgeCoordinator.refresh(
                ownerId = repository.activeOwnerId,
                approvedMemories = memories
            )
        }
    }

    fun runKnowledgeBenchmarks() {
        viewModelScope.launch {
            unifiedKnowledgeCoordinator.runBenchmarks()
            refreshUnifiedKnowledgeIntel()
        }
    }

    suspend fun groundKnowledgeChatPacket(
        query: String
    ): com.example.domain.knowledge.intel.GroundedConversationPacket {
        return unifiedKnowledgeCoordinator.groundChatTurn(
            query = query,
            ownerId = repository.activeOwnerId
        )
    }

    fun acceptKnowledgeSuggestionAsTask(suggestionId: String, confirmed: Boolean = true) {
        viewModelScope.launch {
            val result = unifiedKnowledgeCoordinator.acceptSuggestionAsTask(
                suggestionId = suggestionId,
                userConfirmed = confirmed,
                ownerId = repository.activeOwnerId
            )
            _latestActionFeedback.value = com.example.domain.action.ExecutionResult(result.isSuccess, result.message)
        }
    }

    fun dismissKnowledgeSuggestion(suggestionId: String) {
        unifiedKnowledgeCoordinator.dismissSuggestion(suggestionId)
    }

    fun refreshSpecializedIntelligence() {
        specializedIntelligenceEngine.refreshDiagnostics(repository.activeOwnerId)
    }

    fun runSpecializedEvaluations() {
        specializedIntelligenceEngine.runEvaluations()
        specializedIntelligenceEngine.refreshDiagnostics(repository.activeOwnerId)
    }

    suspend fun planSpecializedTurn(
        query: String
    ): com.example.domain.specialized.MultiDomainPlan {
        val memories = runCatching {
            repository.getAllMemoriesSync().filter { it.ownerId == repository.activeOwnerId }
        }.getOrDefault(emptyList())
        return specializedIntelligenceEngine.planTurn(
            query = query,
            ownerId = repository.activeOwnerId,
            approvedMemories = memories
        )
    }

    fun refreshReasoningCoding() {
        advancedReasoningEngine.refreshDiagnostics(repository.activeOwnerId)
    }

    fun runReasoningCodingEvaluationsAsync() {
        viewModelScope.launch {
            runReasoningCodingEvaluations()
        }
    }

    suspend fun runReasoningCodingEvaluations(): Pair<com.example.domain.reasoning.ReasoningEvalReport, com.example.domain.reasoning.ReasoningEvalReport> {
        val reports = advancedReasoningEngine.runEvaluations()
        advancedReasoningEngine.refreshDiagnostics(repository.activeOwnerId)
        return reports
    }

    suspend fun analyzeReasoningAndCoding(
        query: String,
        workflowOverride: com.example.domain.reasoning.ReasoningWorkflowKind? = null
    ): com.example.domain.reasoning.ReasoningPlanResult {
        val memories = runCatching {
            repository.getAllMemoriesSync().filter { it.ownerId == repository.activeOwnerId }
        }.getOrDefault(emptyList())
        return advancedReasoningEngine.analyze(
            query = query,
            ownerId = repository.activeOwnerId,
            approvedMemories = memories,
            workflowOverride = workflowOverride
        )
    }

    fun refreshPersonalization() {
        viewModelScope.launch {
            val memories = runCatching {
                repository.getAllMemoriesSync().filter { it.ownerId == repository.activeOwnerId }
            }.getOrDefault(emptyList())
            personalizationCoordinator.refresh(repository.activeOwnerId, memories)
        }
    }

    fun updateProactiveGovernancePrefs(prefs: com.example.domain.personalization.ProactiveGovernancePrefs) {
        viewModelScope.launch {
            val memories = runCatching {
                repository.getAllMemoriesSync().filter { it.ownerId == repository.activeOwnerId }
            }.getOrDefault(emptyList())
            personalizationCoordinator.updateGovernancePrefs(repository.activeOwnerId, prefs, memories)
        }
    }

    fun dismissGovernedSuggestion(suggestionId: String) {
        viewModelScope.launch {
            val memories = runCatching {
                repository.getAllMemoriesSync().filter { it.ownerId == repository.activeOwnerId }
            }.getOrDefault(emptyList())
            personalizationCoordinator.dismissSuggestion(repository.activeOwnerId, suggestionId, memories)
        }
    }

    fun snoozeGovernedSuggestion(suggestionId: String, durationMillis: Long = 2L * 3600L * 1000L) {
        viewModelScope.launch {
            val memories = runCatching {
                repository.getAllMemoriesSync().filter { it.ownerId == repository.activeOwnerId }
            }.getOrDefault(emptyList())
            personalizationCoordinator.snoozeSuggestion(repository.activeOwnerId, suggestionId, durationMillis, memories)
        }
    }

    fun submitPersonalizationFeedback(
        kind: com.example.domain.personalization.PersonalizationFeedbackKind,
        targetPreferenceId: String? = null,
        targetSuggestionId: String? = null,
        note: String = ""
    ) {
        viewModelScope.launch {
            val memories = runCatching {
                repository.getAllMemoriesSync().filter { it.ownerId == repository.activeOwnerId }
            }.getOrDefault(emptyList())
            personalizationCoordinator.submitFeedback(
                ownerId = repository.activeOwnerId,
                kind = kind,
                targetPreferenceId = targetPreferenceId,
                targetSuggestionId = targetSuggestionId,
                note = note,
                memories = memories
            )
        }
    }

    fun runPersonalizationEvaluations() {
        personalizationCoordinator.runEvaluations()
        refreshPersonalization()
    }

    override fun onCleared() {
        super.onCleared()
        timerCoordinator.shutdown()
        speechAnnouncementCoordinator.shutdown()
        studioEvaluationManager.shutdown()
        behaviourTrainingManager.shutdown()
        knowledgeStudioManager.shutdown()
        trainingLabManager.shutdown()
        conversationEngine.costAndCacheEngine.clearAllCaches()
        cloudSyncEngine.shutdown()
        speechService.shutdown()
        ttsService.shutdown()
    }

    companion object {
        private const val TIMER_ANNOUNCEMENT_TTL_MS = 10L * 60_000L
        private const val REMINDER_ANNOUNCEMENT_TTL_MS = 90L * 60_000L
    }
}
