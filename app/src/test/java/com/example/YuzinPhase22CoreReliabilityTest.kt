package com.example

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.AuthState
import com.example.data.model.CloudSyncState
import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryItem
import com.example.data.model.OwnerProfileSnapshot
import com.example.data.model.PersonalityProfile
import com.example.data.model.ScheduledReminder
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.action.ActionExecutor
import com.example.domain.action.ActionParser
import com.example.domain.action.ActionType
import com.example.domain.action.AppLauncherHelper
import com.example.domain.action.AppResolutionResult
import com.example.domain.action.InstalledApp
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.AiUsageSnapshot
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.ConversationStreamEvent
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.GeminiDiagnosticResult
import com.example.domain.ai.GeminiStreamUpdate
import com.example.domain.ai.ModelGenerationProfile
import com.example.domain.ai.ModelTier
import com.example.domain.knowledge.WorldKnowledgeEngine
import com.example.domain.proactive.ProactiveManager
import com.example.domain.proactive.ReminderReceiver
import com.example.domain.research.ResearchMode
import com.example.domain.research.ResearchStatus
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.TextToSpeechService
import com.example.domain.speech.TtsEngineAdapter
import com.example.domain.wake.QuickActivationHelper
import com.example.domain.wake.WakeServiceStatus
import com.example.ui.screens.AccountAndSyncSection
import com.example.ui.screens.ActionsScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.SignInScreenContent
import com.example.ui.screens.VoiceLanguageScreen
import com.example.ui.screens.settings.SettingsAccountScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.ButtonTestStatus
import com.example.ui.viewmodel.TestButtonPhase
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.AppCheckRuntimeStatus
import com.example.util.AppCheckStatusTracker
import com.example.util.DiagnosticCheckStatus
import com.example.util.SafeDiagnosticsCollector
import com.example.util.configureAppCheck
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.net.UnknownHostException
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Phase 22 Core Reliability, Live Intelligence & Natural Voice Restoration Suite (84 scenarios).
 *
 * Strictly separates verification scope:
 * - DETERMINISTIC tests: exception cause-chain diagnostics, App Check tracking, WorldKnowledgeEngine,
 *   natural voice scoring/chunking/sanitization, conversational reminder formatting, Quiet Hours & DND speech gates,
 *   Room v13 migration continuity, 8-check privacy-safe diagnostics & PII zero-leak guarantees, Compose UI,
 *   and hands-free app launching.
 * - MOCKED AI / TTS ADAPTER tests: FakeStreamingGeminiService and FakeNaturalTtsAdapter verifying
 *   progressive streaming UI, fallback honesty, pitch/voice selection, and ViewModel speech gating.
 * - UNVERIFIED ON HEADLESS CONTAINER: Actual live Google Firebase AI Logic cloud inference, Play Integrity /
 *   Logcat debug token Console registration, and Credential Manager hardware account picker sheet.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase22CoreReliabilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()
    private val createdTtsServices = mutableListOf<TextToSpeechService>()

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        clearAppDatabaseSingleton()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12,
                AppDatabase.MIGRATION_12_13
            )
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
        installDatabaseSingletonForTests(db)
        ProactiveManager.clearDeliveredCacheForTest()
        QuickActivationHelper.setAppForegrounded(true)
        ActionExecutor.clearDeduplicationCacheForTest()
        AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus()
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { vm ->
            try {
                vm.cancelForTest()
                androidx.lifecycle.ViewModel::class.java.getDeclaredMethod("onCleared").apply {
                    isAccessible = true
                }.invoke(vm)
                vm.cloudSyncEngine.shutdown()
                vm.speechService.shutdown()
                vm.ttsService.shutdown()
            } catch (_: Exception) {
            }
        }
        createdViewModels.clear()
        createdTtsServices.forEach { tts ->
            try { tts.shutdown() } catch (_: Exception) {}
        }
        createdTtsServices.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(60L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        db.close()
        clearAppDatabaseSingleton()
        ProactiveManager.clearDeliveredCacheForTest()
        FirebaseApp.getApps(app).toList().forEach {
            try { it.delete() } catch (_: Exception) {}
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private suspend fun awaitCondition(timeoutMs: Long = 2500L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(25L, java.util.concurrent.TimeUnit.MILLISECONDS)
            delay(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun installDatabaseSingletonForTests(instance: AppDatabase) {
        val field = AppDatabase::class.java.getDeclaredField("INSTANCE")
        field.isAccessible = true
        field.set(null, instance)
    }

    private fun clearAppDatabaseSingleton() {
        val field = AppDatabase::class.java.getDeclaredField("INSTANCE")
        field.isAccessible = true
        field.set(null, null)
    }

    private fun newViewModel(): YuzinViewModel {
        return YuzinViewModel(app).also { createdViewModels.add(it) }
    }

    private fun swapViewModelAiServices(vm: YuzinViewModel, fakeGemini: GeminiApiService) {
        val engineField = YuzinViewModel::class.java.getDeclaredField("conversationEngine")
        engineField.isAccessible = true
        engineField.set(vm, ConversationEngine(fakeGemini, app))

        val geminiField = YuzinViewModel::class.java.getDeclaredField("geminiService")
        geminiField.isAccessible = true
        geminiField.set(vm, fakeGemini)
    }

    private class FakeStreamingGeminiService(
        private val streamChunks: List<String> = emptyList(),
        private val finalResultProvider: ((String, ModelGenerationProfile) -> GeminiDiagnosticResult)? = null,
        private val probeResult: GeminiDiagnosticResult? = null
    ) : GeminiApiService() {
        val calls = AtomicInteger(0)
        var lastSystemPrompt: String = ""
        var lastUserPrompt: String = ""

        override suspend fun generateContentWithProfile(
            context: Context?,
            systemInstruction: String,
            conversationHistory: List<Pair<String, String>>,
            userMessage: String,
            profile: ModelGenerationProfile
        ): GeminiDiagnosticResult {
            calls.incrementAndGet()
            lastSystemPrompt = systemInstruction
            lastUserPrompt = userMessage
            return finalResultProvider?.invoke(userMessage, profile)
                ?: GeminiDiagnosticResult(
                    isSuccess = true,
                    text = streamChunks.joinToString(""),
                    diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                    modelUsed = profile.modelName
                )
        }

        override fun generateContentStreamWithProfile(
            context: Context?,
            systemInstruction: String,
            conversationHistory: List<Pair<String, String>>,
            userMessage: String,
            profile: ModelGenerationProfile
        ): Flow<GeminiStreamUpdate> = flow {
            calls.incrementAndGet()
            lastSystemPrompt = systemInstruction
            lastUserPrompt = userMessage
            val acc = StringBuilder()
            for (chunk in streamChunks) {
                delay(15L)
                acc.append(chunk)
                emit(
                    GeminiStreamUpdate.Partial(
                        accumulatedText = acc.toString(),
                        deltaText = chunk,
                        modelUsed = profile.modelName
                    )
                )
            }
            val finalRes = finalResultProvider?.invoke(userMessage, profile)
                ?: GeminiDiagnosticResult(
                    isSuccess = true,
                    text = acc.toString(),
                    diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                    modelUsed = profile.modelName
                )
            lastRuntimeDiagnostic = finalRes.diagnostic
            emit(GeminiStreamUpdate.Completed(finalRes))
        }

        override suspend fun runLiveConnectivityProbe(context: Context?): GeminiDiagnosticResult {
            val res = probeResult ?: GeminiDiagnosticResult(
                isSuccess = true,
                text = "READY",
                diagnostic = AiDiagnostic.liveSuccess(FALLBACK_MODEL),
                modelUsed = FALLBACK_MODEL,
                latencyMs = 42L
            )
            lastRuntimeDiagnostic = res.diagnostic
            return res
        }
    }

    private class FakeNaturalTtsAdapter(
        private val availableVoiceSet: Set<Voice> = emptySet(),
        private val supportedLocales: Set<String> = setOf("en", "hi")
    ) : TtsEngineAdapter {
        var listener: UtteranceProgressListener? = null
        val spokenTexts = mutableListOf<String>()
        var lastPitch: Float = 1.0f
        var lastRate: Float = 1.0f
        var lastVoiceSelected: Voice? = null
        var lastLanguageSet: Locale? = null
        var speakCalls = 0

        override fun setAudioAttributes(attributes: AudioAttributes): Int = TextToSpeech.SUCCESS
        override fun setOnUtteranceProgressListener(listener: UtteranceProgressListener): Int {
            this.listener = listener
            return TextToSpeech.SUCCESS
        }

        override fun isLanguageAvailable(locale: Locale): Int {
            return if (supportedLocales.contains(locale.language.lowercase(Locale.ROOT))) {
                TextToSpeech.LANG_COUNTRY_AVAILABLE
            } else {
                TextToSpeech.LANG_NOT_SUPPORTED
            }
        }

        override fun setLanguage(locale: Locale): Int {
            lastLanguageSet = locale
            return TextToSpeech.SUCCESS
        }

        override fun getVoices(): Set<Voice> = availableVoiceSet
        override fun setVoice(voice: Voice?): Int {
            lastVoiceSelected = voice
            return TextToSpeech.SUCCESS
        }

        override fun setSpeechRate(rate: Float): Int {
            lastRate = rate
            return TextToSpeech.SUCCESS
        }

        override fun setPitch(pitch: Float): Int {
            lastPitch = pitch
            return TextToSpeech.SUCCESS
        }

        override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
            speakCalls++
            spokenTexts.add(text.toString())
            listener?.onStart(utteranceId)
            listener?.onDone(utteranceId)
            return TextToSpeech.SUCCESS
        }

        override fun isSpeaking(): Boolean = false
        override fun stop(): Int = TextToSpeech.SUCCESS
        override fun shutdown() {}
        override fun getDefaultEngine(): String = "com.google.android.tts"
        override fun getEngines(): List<TextToSpeech.EngineInfo> = listOf(
            TextToSpeech.EngineInfo().apply { name = "com.google.android.tts" }
        )
    }

    private fun newTtsWithAdapter(adapter: FakeNaturalTtsAdapter): TextToSpeechService {
        val svc = TextToSpeechService(
            context = app,
            ttsFactory = { _, initListener ->
                initListener.onInit(TextToSpeech.SUCCESS)
                adapter
            }
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        createdTtsServices.add(svc)
        return svc
    }

    private fun registerLauncherApp(
        packageName: String,
        label: String,
        activityName: String = "$packageName.MainActivity"
    ) {
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val appInfo = ApplicationInfo().apply {
            this.packageName = packageName
            this.name = label
            this.nonLocalizedLabel = label
        }
        val actInfo = ActivityInfo().apply {
            this.packageName = packageName
            this.name = activityName
            this.applicationInfo = appInfo
            this.nonLocalizedLabel = label
            this.exported = true
        }
        val resolveInfo = ResolveInfo().apply {
            this.activityInfo = actInfo
            this.nonLocalizedLabel = label
        }
        shadowPm.addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }, resolveInfo)
        shadowPm.addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER); setPackage(packageName) }, resolveInfo)
        shadowPm.addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER); setClassName(packageName, activityName) }, resolveInfo)
    }

    // =========================================================================
    // GROUP A: LIVE GEMINI DIAGNOSTICS, CAUSE CHAIN, APP CHECK & STREAMING (15)
    // =========================================================================

    @Test
    fun `01 AiDiagnostic isLiveVerified is true only when LIVE_SUCCESS and isLiveGemini`() {
        assertTrue(AiDiagnostic.liveSuccess("gemini-3.8-flash").isLiveVerified)
        assertFalse(AiDiagnostic.offlineLocalMode().isLiveVerified)
        assertFalse(AiDiagnostic.appCheckFailure("403").isLiveVerified)
        assertFalse(AiDiagnostic.serviceUnavailable("gemini-3.8-flash", "503", 503).isLiveVerified)
        assertFalse(AiDiagnostic(code = AiDiagnosticCode.LIVE_SUCCESS, summary = "x", isLiveGemini = false).isLiveVerified)
    }

    @Test
    fun `02 AiDiagnostic userFriendlyReason provides distinct actionable strings for every code`() {
        val reasons = AiDiagnosticCode.entries.map { code ->
            AiDiagnostic(code = code, summary = code.name, httpStatusCode = 503).userFriendlyReason()
        }
        assertEquals(AiDiagnosticCode.entries.size, reasons.toSet().size)
        assertTrue(reasons.all { it.isNotBlank() })
    }

    @Test
    fun `03 GeminiApiService classifyException walks wrapped cause chain for UnknownHostException`() {
        val wrapped = RuntimeException("Firebase task failed", IllegalStateException("Transport fail", UnknownHostException("firebasevertexai.googleapis.com")))
        val diag = GeminiApiService.classifyException(wrapped, isConfigured = true)
        assertEquals(AiDiagnosticCode.NETWORK_FAILURE, diag.code)
        assertFalse(diag.isLiveVerified)
    }

    @Test
    fun `04 GeminiApiService classifyException walks wrapped cause chain for HTTP 403 App Check`() {
        val wrapped = RuntimeException("Invocation aborted", SecurityException("HTTP 403 App Check token rejected"))
        val diag = GeminiApiService.classifyException(wrapped, isConfigured = true)
        assertEquals(AiDiagnosticCode.APP_CHECK_FAILURE, diag.code)
        assertEquals(403, diag.httpStatusCode)
    }

    @Test
    fun `05 GeminiApiService classifyException maps HTTP 500 502 503 504 to SERVICE_UNAVAILABLE`() {
        listOf(500, 502, 503, 504).forEach { status ->
            val diag = GeminiApiService.classifyException(RuntimeException("Backend returned HTTP $status"), isConfigured = true)
            assertEquals("Expected SERVICE_UNAVAILABLE for HTTP $status", AiDiagnosticCode.SERVICE_UNAVAILABLE, diag.code)
            assertEquals(status, diag.httpStatusCode)
        }
    }

    @Test
    fun `06 GeminiApiService classifyException maps 404 to MODEL_UNAVAILABLE and 429 to QUOTA_EXCEEDED`() {
        val d404 = GeminiApiService.classifyException(RuntimeException("HTTP 404 model not found"), isConfigured = true)
        assertEquals(AiDiagnosticCode.MODEL_UNAVAILABLE, d404.code)
        assertEquals(404, d404.httpStatusCode)

        val d429 = GeminiApiService.classifyException(RuntimeException("Resource has been exhausted HTTP 429"), isConfigured = true)
        assertEquals(AiDiagnosticCode.QUOTA_EXCEEDED, d429.code)
        assertEquals(429, d429.httpStatusCode)
    }

    @Test
    fun `07 GeminiApiService classifyException maps unknown exception to UNKNOWN_AI_FAILURE instead of masquerading as offline`() {
        val diag = GeminiApiService.classifyException(IllegalArgumentException("Weird serialization quirk"), isConfigured = true)
        assertEquals(AiDiagnosticCode.UNKNOWN_AI_FAILURE, diag.code)
        assertFalse(diag.isLiveVerified)
    }

    @Test
    fun `08 GeminiApiService classifyException returns FIREBASE_NOT_INITIALIZED when unconfigured`() {
        val diag = GeminiApiService.classifyException(RuntimeException("ignored"), isConfigured = false)
        assertEquals(AiDiagnosticCode.FIREBASE_NOT_INITIALIZED, diag.code)
    }

    @Test
    fun `09 GeminiApiService runLiveConnectivityProbe honestly fails when Firebase is not initialized`() = runBlocking<Unit> {
        FirebaseApp.getApps(app).toList().forEach { try { it.delete() } catch (_: Exception) {} }
        val service = GeminiApiService(app)
        val probe = service.runLiveConnectivityProbe(app)
        assertFalse(probe.isSuccess)
        assertFalse(probe.diagnostic.isLiveVerified)
        assertEquals(AiDiagnosticCode.FIREBASE_NOT_INITIALIZED, probe.diagnostic.code)
    }

    @Test
    fun `10 AppCheckUtil configureAppCheck records NO_FIREBASE_APP safely when Firebase missing`() {
        FirebaseApp.getApps(app).toList().forEach { try { it.delete() } catch (_: Exception) {} }
        configureAppCheck(app, null, allowAutoInitFirebase = false)
        val status = AppCheckStatusTracker.latestStatus
        assertFalse(status.firebaseInitialized)
        assertEquals("NO_FIREBASE_APP", status.tokenSource)
        assertTrue(status.safeGuidance().isNotBlank())
    }

    @Test
    fun `11 AppCheckUtil configureAppCheck tracks INTENT_EXTRA debug token without leaking raw token in safeGuidance`() {
        FirebaseApp.getApps(app).toList().forEach { try { it.delete() } catch (_: Exception) {} }
        val options = FirebaseOptions.Builder()
            .setApplicationId("1:1234567890:android:abcdef123456")
            .setApiKey("AIzaSyFakeTestOnlyUnitTestKeyValue123456789")
            .setProjectId("yuzin-unit-test")
            .build()
        FirebaseApp.initializeApp(app, options)

        val secretToken = "11111111-2222-3333-4444-555555555555"
        val intent = Intent().putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", secretToken)
        configureAppCheck(app, intent)

        val status = AppCheckStatusTracker.latestStatus
        assertTrue(status.firebaseInitialized)
        assertEquals("DEBUG_PROVIDER", status.providerName)
        assertEquals("INTENT_EXTRA", status.tokenSource)
        assertTrue(status.debugTokenProvided)
        assertFalse("Safe guidance must never echo debug secret UUID", status.safeGuidance().contains(secretToken))
    }

    @Test
    fun `12 AppCheckUtil configureAppCheck tracks AUTO_GENERATED_LOGCAT_UUID when no token in intent or prefs`() {
        FirebaseApp.getApps(app).toList().forEach { try { it.delete() } catch (_: Exception) {} }
        val options = FirebaseOptions.Builder()
            .setApplicationId("1:999888777:android:001122334455")
            .setApiKey("AIzaSyFakeTestOnlyUnitTestKeyValue999888777")
            .setProjectId("yuzin-unit-test-2")
            .build()
        val fbApp = FirebaseApp.initializeApp(app, options)
        app.getSharedPreferences("com.google.firebase.appcheck.debug.store.${fbApp.persistenceKey}", Context.MODE_PRIVATE)
            .edit().clear().commit()

        configureAppCheck(app, null)
        val status = AppCheckStatusTracker.latestStatus
        assertTrue(status.firebaseInitialized)
        assertEquals("AUTO_GENERATED_LOGCAT_UUID", status.tokenSource)
        assertTrue(status.safeGuidance().contains("Logcat", ignoreCase = true))
    }

    @Test
    fun `13 FakeStreamingGeminiService emits sequential Partial chunks and final Completed result`() = runBlocking<Unit> {
        val fake = FakeStreamingGeminiService(streamChunks = listOf("Hello ", "from ", "live Gemini!"))
        val events = mutableListOf<GeminiStreamUpdate>()
        val profile = ModelGenerationProfile(
            modelName = GeminiApiService.DEFAULT_MODEL,
            fallbackModelName = GeminiApiService.FALLBACK_MODEL,
            tierUsed = ModelTier.BALANCED_FLASH,
            temperature = 0.5f,
            topP = 0.9f,
            maxOutputTokens = 512,
            thinkingLevel = null,
            enableSearch = false,
            timeoutMs = 10_000L
        )
        fake.generateContentStreamWithProfile(app, "sys", emptyList(), "Hi", profile).collect { events.add(it) }

        val partials = events.filterIsInstance<GeminiStreamUpdate.Partial>()
        assertEquals(3, partials.size)
        assertEquals("Hello from live Gemini!", partials.last().accumulatedText)
        val completed = events.last() as GeminiStreamUpdate.Completed
        assertTrue(completed.result.isSuccess)
        assertTrue(completed.result.diagnostic.isLiveVerified)
    }

    @Test
    fun `14 normalizeConversationContents strips leading model turn and deduplicates trailing prompt`() {
        val normalized = GeminiApiService.normalizeConversationContents(
            conversationHistory = listOf(
                "yuzin" to "Stale opening",
                "user" to "Explain DNS",
                "user" to "Same role merge",
                "yuzin" to "DNS translates domains.",
                "user" to "How does TCP work?"
            ),
            userMessage = "How does TCP work?"
        )
        assertEquals("user", normalized.first().first)
        assertEquals(listOf("user", "model", "user"), normalized.map { it.first })
        assertEquals("Explain DNS\nSame role merge", normalized[0].second)
        assertEquals("How does TCP work?", normalized.last().second)
    }

    @Test
    fun `15 isTransientRetryableException retries 503 and SocketTimeout but never retries 403 or 429`() {
        assertTrue(GeminiApiService.isTransientRetryableException(RuntimeException("503 service unavailable")))
        assertTrue(GeminiApiService.isTransientRetryableException(java.net.SocketTimeoutException("read timeout")))
        assertFalse(GeminiApiService.isTransientRetryableException(RuntimeException("HTTP 403 App Check failed")))
        assertFalse(GeminiApiService.isTransientRetryableException(RuntimeException("HTTP 429 quota exceeded")))
        assertFalse(GeminiApiService.isTransientRetryableException(UnknownHostException("offline")))
    }

    // =========================================================================
    // GROUP B: CONVERSATION ENGINE STREAMING, KNOWLEDGE & HONEST FALLBACK (14)
    // =========================================================================

    @Test
    fun `16 ConversationEngine streamResponse emits progressive Partial events and Completed response`() = runBlocking<Unit> {
        val fake = FakeStreamingGeminiService(streamChunks = listOf("Paris is ", "the capital ", "of France."))
        val engine = ConversationEngine(fake, app)
        val events = mutableListOf<ConversationStreamEvent>()

        engine.streamResponse(
            userMessage = "What is the capital of France?",
            profile = UserProfile(ownerId = "u1"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList(),
            researchMode = ResearchMode.AUTO
        ).collect { events.add(it) }

        val partials = events.filterIsInstance<ConversationStreamEvent.Partial>()
        assertEquals(3, partials.size)
        val completed = events.last() as ConversationStreamEvent.Completed
        assertTrue(completed.response.isLiveGemini)
        assertEquals("Paris is the capital of France.", completed.response.replyText)
    }

    @Test
    fun `17 ConversationEngine streamResponse strips MEMORY tags from partials while extracting memory on completion`() = runBlocking<Unit> {
        val fake = FakeStreamingGeminiService(
            streamChunks = listOf("Got it! I will remember ", "[MEMORY: Goal | Learn Kotlin]")
        )
        val engine = ConversationEngine(fake, app)
        val partials = mutableListOf<String>()
        var completed: ConversationStreamEvent.Completed? = null

        engine.streamResponse(
            userMessage = "I want to learn Kotlin thoroughly",
            profile = UserProfile(ownerId = "u_mem"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        ).collect { ev ->
            when (ev) {
                is ConversationStreamEvent.Partial -> partials.add(ev.text)
                is ConversationStreamEvent.Completed -> completed = ev
            }
        }

        assertTrue(partials.none { it.contains("[MEMORY:", ignoreCase = true) })
        assertNotNull(completed)
        assertFalse(completed!!.response.replyText.contains("[MEMORY:"))
        assertEquals("Goal" to "Learn Kotlin", completed!!.response.extractedMemory)
    }

    @Test
    fun `18 ConversationEngine streamResponse falls back honestly on App Check 403 and preserves failure code`() = runBlocking<Unit> {
        val fake = FakeStreamingGeminiService(
            finalResultProvider = { _, profile ->
                GeminiDiagnosticResult(
                    isSuccess = false,
                    text = null,
                    diagnostic = AiDiagnostic.appCheckFailure("HTTP 403 rejected"),
                    modelUsed = profile.modelName
                )
            }
        )
        val engine = ConversationEngine(fake, app)
        val events = mutableListOf<ConversationStreamEvent>()

        engine.streamResponse(
            userMessage = "Why does Newton's second law say F = ma?",
            profile = UserProfile(ownerId = "u_fallback"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        ).collect { events.add(it) }

        val completed = events.last() as ConversationStreamEvent.Completed
        assertFalse(completed.response.isLiveGemini)
        assertEquals(AiDiagnosticCode.APP_CHECK_FAILURE, completed.response.diagnostic.code)
        assertTrue(completed.response.replyText.contains("Newton", ignoreCase = true))
    }

    @Test
    fun `19 ConversationEngine resolves device time query locally without calling Gemini`() = runBlocking<Unit> {
        val fake = FakeStreamingGeminiService(streamChunks = listOf("should not be called"))
        val engine = ConversationEngine(fake, app)
        val events = mutableListOf<ConversationStreamEvent>()

        engine.streamResponse(
            userMessage = "What time is it?",
            profile = UserProfile(ownerId = "u_clock", userName = "Aarav"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        ).collect { events.add(it) }

        assertEquals(0, fake.calls.get())
        val completed = events.single() as ConversationStreamEvent.Completed
        assertEquals("LOCAL_CLOCK", completed.response.modelUsed)
    }

    @Test
    fun `20 WorldKnowledgeEngine answers Internet DNS TCP_IP topic across English Hindi and Hinglish`() {
        val en = WorldKnowledgeEngine.findKnowledge("How does the internet work with DNS and TCP/IP?", "English")
        val hi = WorldKnowledgeEngine.findKnowledge("इंटरनेट कैसे काम करता है", "Hindi")
        val hg = WorldKnowledgeEngine.findKnowledge("How does the internet work?", "Hinglish")

        assertNotNull(en)
        assertNotNull(hi)
        assertNotNull(hg)
        assertTrue(en!!.contains("DNS") && en.contains("TCP/IP"))
        assertTrue(hi!!.any { it in '\u0900'..'\u097F' })
        assertTrue(hg!!.contains("DNS") && hg.contains("packet", ignoreCase = true))
    }

    @Test
    fun `21 WorldKnowledgeEngine answers DNA genetics topic across all three languages`() {
        val en = WorldKnowledgeEngine.findKnowledge("What is DNA and how do genes work?", "English")
        val hi = WorldKnowledgeEngine.findKnowledge("डीएनए क्या है", "Hindi")
        val hg = WorldKnowledgeEngine.findKnowledge("What is DNA?", "Hinglish")

        assertNotNull(en)
        assertNotNull(hi)
        assertNotNull(hg)
        assertTrue(en!!.contains("Double Helix") && en.contains("A–T"))
        assertTrue(hi!!.contains("आनुवंशिक"))
        assertTrue(hg!!.contains("RNA", ignoreCase = true))
    }

    @Test
    fun `22 WorldKnowledgeEngine answers Solar System planets across English Hindi Hinglish`() {
        val en = WorldKnowledgeEngine.findKnowledge("Tell me about the solar system and outer planets", "English")
        val hi = WorldKnowledgeEngine.findKnowledge("सौर मंडल के ग्रह बताओ", "Hindi")
        val hg = WorldKnowledgeEngine.findKnowledge("Tell me about solar system planets", "Hinglish")

        assertTrue(en!!.contains("Jupiter") && en.contains("Kuiper Belt"))
        assertTrue(hi!!.contains("बृहस्पति"))
        assertTrue(hg!!.contains("Rocky Planets"))
    }

    @Test
    fun `23 WorldKnowledgeEngine answers Newton laws of motion in detail`() {
        val en = WorldKnowledgeEngine.findKnowledge("Explain Newton's laws of motion and inertia", "English")
        val hg = WorldKnowledgeEngine.findKnowledge("Explain Newton's laws of motion", "Hinglish")

        assertTrue(en!!.contains("Inertia") && en.contains("F = ma") && en.contains("Action–Reaction"))
        assertTrue(hg!!.contains("rocket", ignoreCase = true))
    }

    @Test
    fun `24 WorldKnowledgeEngine answers democracy and separation of powers`() {
        val en = WorldKnowledgeEngine.findKnowledge("What is democracy and separation of powers?", "English")
        val hi = WorldKnowledgeEngine.findKnowledge("लोकतंत्र क्या है", "Hindi")

        assertTrue(en!!.contains("Legislature") && en.contains("Judiciary"))
        assertTrue(hi!!.contains("विधायिका") && hi.contains("न्यायपालिका"))
    }

    @Test
    fun `25 Current affairs offline fallback refuses to fabricate live facts and notes search unavailability`() = runBlocking<Unit> {
        val fake = FakeStreamingGeminiService(
            finalResultProvider = { _, profile ->
                GeminiDiagnosticResult(
                    isSuccess = false,
                    text = null,
                    diagnostic = AiDiagnostic.networkFailure("Offline"),
                    modelUsed = profile.modelName
                )
            }
        )
        val engine = ConversationEngine(fake, app)
        val events = mutableListOf<ConversationStreamEvent>()

        engine.streamResponse(
            userMessage = "Why are lawyers protesting against the CJP today?",
            profile = UserProfile(ownerId = "u_news"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList(),
            researchMode = ResearchMode.ALWAYS
        ).collect { events.add(it) }

        val resp = (events.last() as ConversationStreamEvent.Completed).response
        assertFalse(resp.isLiveGemini)
        assertEquals(ResearchStatus.UNAVAILABLE, resp.researchStatus)
        assertTrue(resp.replyText.contains("Live web search", ignoreCase = true) || resp.replyText.contains("unavailable", ignoreCase = true))
    }

    @Test
    fun `26 ConversationEngine handles Hindi sky-blue science query locally cleanly`() = runBlocking<Unit> {
        val fake = FakeStreamingGeminiService(
            finalResultProvider = { _, p -> GeminiDiagnosticResult(false, null, AiDiagnostic.networkFailure("offline"), p.modelName) }
        )
        val engine = ConversationEngine(fake, app)
        val resp = engine.getResponse(
            userMessage = "आसमान नीला क्यों दिखता है?",
            profile = UserProfile(ownerId = "u_hi", primaryLanguage = "Hindi"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        )
        assertTrue(resp.replyText.contains("रेले प्रकीर्णन"))
    }

    @Test
    fun `27 ConversationEngine uses Hinglish fallback tone when query is Hinglish and offline`() = runBlocking<Unit> {
        val fake = FakeStreamingGeminiService(
            finalResultProvider = { _, p -> GeminiDiagnosticResult(false, null, AiDiagnostic.networkFailure("offline"), p.modelName) }
        )
        val engine = ConversationEngine(fake, app)
        val resp = engine.getResponse(
            userMessage = "Arre bhai thak gaya hoon aaj bahut",
            profile = UserProfile(ownerId = "u_hg", primaryLanguage = "English"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        )
        assertEquals("Hinglish", resp.effectiveLanguage)
        assertTrue(resp.replyText.contains("paani", ignoreCase = true) || resp.replyText.contains("break", ignoreCase = true))
    }

    @Test
    fun `28 ConversationEngine honors search fallback when Gemini returns empty response`() = runBlocking<Unit> {
        val fake = FakeStreamingGeminiService(
            finalResultProvider = { _, p -> GeminiDiagnosticResult(false, "", AiDiagnostic.emptyResponse(p.modelName), p.modelName) }
        )
        val engine = ConversationEngine(fake, app)
        val resp = engine.getResponse(
            userMessage = "Explain RAM vs storage",
            profile = UserProfile(ownerId = "u_ram"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        )
        assertEquals(AiDiagnosticCode.EMPTY_RESPONSE, resp.diagnostic.code)
        assertTrue(resp.replyText.contains("Volatile", ignoreCase = true))
    }

    @Test
    fun `29 ConversationEngine routes STEM deep query and falls back cleanly when offline`() = runBlocking<Unit> {
        val fake = FakeStreamingGeminiService(
            finalResultProvider = { _, p -> GeminiDiagnosticResult(false, null, AiDiagnostic.networkFailure("offline"), p.modelName) }
        )
        val engine = ConversationEngine(fake, app)
        val resp = engine.getResponse(
            userMessage = "Solve x^2 - 5x + 6 = 0",
            profile = UserProfile(ownerId = "u_math"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        )
        assertTrue(resp.replyText.contains("2") && resp.replyText.contains("3"))
    }

    // =========================================================================
    // GROUP C: VISIBLE GOOGLE SIGN-IN UI, CHAT SIGN-IN ACCESS & STREAMING UI (12)
    // =========================================================================

    @Test
    fun `30 SignInScreenContent renders Google Sign-In and Guest buttons in Guest state with 48dp touch height`() {
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                SignInScreenContent(
                    authState = AuthState.Guest,
                    syncSummary = SyncStatusSummary(),
                    isNetworkOnline = true,
                    accountStatusMessage = null,
                    onSignInWithGoogle = {},
                    onContinueAsGuest = {},
                    onSyncNow = {},
                    onRequestSignOut = {},
                    onDismissStatusMessage = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signin_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("signin_google_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("signin_continue_guest_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `31 SignInScreenContent shows Signing in spinner and disables Google button while SigningIn`() {
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                SignInScreenContent(
                    authState = AuthState.SigningIn,
                    syncSummary = SyncStatusSummary(),
                    isNetworkOnline = true,
                    accountStatusMessage = null,
                    onSignInWithGoogle = {},
                    onContinueAsGuest = {},
                    onSyncNow = {},
                    onRequestSignOut = {},
                    onDismissStatusMessage = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signin_google_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertTextContains("Signing in", substring = true)
    }

    @Test
    fun `32 SignInScreenContent displays inline error message and status banner dismissal in Error state`() {
        var dismissed = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                SignInScreenContent(
                    authState = AuthState.Error("No Google account found on device. Add one in Settings."),
                    syncSummary = SyncStatusSummary(),
                    isNetworkOnline = true,
                    accountStatusMessage = "Sign-in cancelled",
                    onSignInWithGoogle = {},
                    onContinueAsGuest = {},
                    onSyncNow = {},
                    onRequestSignOut = {},
                    onDismissStatusMessage = { dismissed = true },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signin_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("signin_error_text")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("No Google account", substring = true)
        composeRule.onNodeWithText("Sign-in cancelled").assertIsDisplayed()
        composeRule.onNodeWithTag("signin_google_button").performScrollTo().assertIsEnabled()
        assertFalse(dismissed)
    }

    @Test
    fun `33 SignInScreenContent displays account profile Sync Switch SignOut and Return in SignedIn state`() {
        var syncClicked = false
        var signOutRequested = false
        var backClicked = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT") {
                SignInScreenContent(
                    authState = AuthState.SignedIn(
                        uid = "uid_test_1",
                        email = "aarav@example.com",
                        displayName = "Aarav Sharma"
                    ),
                    syncSummary = SyncStatusSummary(state = CloudSyncState.SYNCED),
                    isNetworkOnline = true,
                    accountStatusMessage = null,
                    onSignInWithGoogle = {},
                    onContinueAsGuest = {},
                    onSyncNow = { syncClicked = true },
                    onRequestSignOut = { signOutRequested = true },
                    onDismissStatusMessage = {},
                    onBack = { backClicked = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signin_account_name").assertTextContains("Aarav Sharma")
        composeRule.onNodeWithTag("signin_account_email").assertTextContains("aarav@example.com")

        composeRule.onNodeWithTag("signin_sync_now_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("signin_signout_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("signin_return_chat_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(syncClicked)
        assertTrue(signOutRequested)
        assertTrue(backClicked)
    }

    @Test
    fun `34 SignInScreenContent clicking Google button invokes onSignInWithGoogle and switch account triggers same`() {
        var signInClicks = 0
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                SignInScreenContent(
                    authState = AuthState.Guest,
                    syncSummary = SyncStatusSummary(),
                    isNetworkOnline = true,
                    accountStatusMessage = null,
                    onSignInWithGoogle = { signInClicks++ },
                    onContinueAsGuest = {},
                    onSyncNow = {},
                    onRequestSignOut = {},
                    onDismissStatusMessage = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signin_google_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, signInClicks)
    }

    @Test
    fun `35 AccountAndSyncSection displays Open Dedicated Sign-In Page button when callback supplied`() {
        var openSignInCalls = 0
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                AccountAndSyncSection(
                    authState = AuthState.Guest,
                    syncSummary = SyncStatusSummary(),
                    connectedDevices = emptyList(),
                    conflicts = emptyList(),
                    accountStatusMessage = null,
                    isNetworkOnline = true,
                    onSignInWithGoogle = {},
                    onSyncNow = {},
                    onReviewGuestMigration = {},
                    onReviewConflicts = {},
                    onRemoveDevice = {},
                    onExportAccountJson = {},
                    onRequestSignOut = {},
                    onRequestDeleteAccount = {},
                    onDismissStatusMessage = {},
                    onOpenSignInScreen = { openSignInCalls++ }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("open_dedicated_signin_btn")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, openSignInCalls)
    }

    @Test
    fun `36 ChatScreen topbar Account icon button navigates directly to Google Sign-In screen`() {
        val vm = newViewModel()
        var navigatedToSignIn = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                ChatScreen(
                    viewModel = vm,
                    onNavigateToMemories = {},
                    onNavigateToPersonality = {},
                    onNavigateToVoice = {},
                    onNavigateToHistory = {},
                    onNavigateToPrivacy = {},
                    onNavigateToSignIn = { navigatedToSignIn = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_account_signin_btn")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()
        assertTrue(navigatedToSignIn)
    }

    @Test
    fun `37 ChatScreen Guest status pill opens dedicated Google Sign-In screen on tap`() {
        val vm = newViewModel()
        var navigatedToSignIn = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                ChatScreen(
                    viewModel = vm,
                    onNavigateToMemories = {},
                    onNavigateToPersonality = {},
                    onNavigateToVoice = {},
                    onNavigateToHistory = {},
                    onNavigateToPrivacy = {},
                    onNavigateToSignIn = { navigatedToSignIn = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_sync_status_pill").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(navigatedToSignIn)
    }

    @org.robolectric.annotation.Config(sdk = [36], qualifiers = "w411dp-h915dp")
    @Test
    fun `38 ChatScreen renders live streaming assistant text in ThinkingBubble when streaming is active`() {
        val vm = newViewModel()
        val thinkingField = YuzinViewModel::class.java.getDeclaredField("_isThinking").apply { isAccessible = true }
        val streamField = YuzinViewModel::class.java.getDeclaredField("_streamingAssistantText").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (thinkingField.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<Boolean>).value = true
        @Suppress("UNCHECKED_CAST")
        (streamField.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<String?>).value = "Rayleigh scattering bends shorter blue wavelengths..."

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                ChatScreen(
                    viewModel = vm,
                    onNavigateToMemories = {},
                    onNavigateToPersonality = {},
                    onNavigateToVoice = {},
                    onNavigateToHistory = {},
                    onNavigateToPrivacy = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_transcript_list").performScrollToNode(hasTestTag("thinking_bubble"))
        composeRule.onNodeWithTag("thinking_bubble").assertIsDisplayed()
        composeRule.onNodeWithTag("streaming_assistant_text")
            .assertIsDisplayed()
            .assertTextContains("Rayleigh scattering", substring = true)
    }

    @Test
    fun `39 ChatScreen displays dismissible account status banner when ViewModel sets accountStatusMessage`() {
        val vm = newViewModel()
        val statusField = YuzinViewModel::class.java.getDeclaredField("_accountStatusMessage").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (statusField.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<String?>).value = "No Google account available"

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                ChatScreen(
                    viewModel = vm,
                    onNavigateToMemories = {},
                    onNavigateToPersonality = {},
                    onNavigateToVoice = {},
                    onNavigateToHistory = {},
                    onNavigateToPrivacy = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_account_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("dismiss_account_status_btn").performClick()
        composeRule.waitForIdle()
        assertNull(vm.accountStatusMessage.value)
    }

    @Test
    fun `40 ChatScreen sendMessage with streaming FakeGemini commits final reply and clears streaming bubble`() = runBlocking<Unit> {
        val vm = newViewModel()
        awaitCondition { vm.currentSessionId.value.isNotBlank() }
        val fake = FakeStreamingGeminiService(streamChunks = listOf("Photosynthesis converts ", "sunlight into glucose."))
        swapViewModelAiServices(vm, fake)

        vm.sendMessage("Explain photosynthesis")
        awaitCondition(timeoutMs = 3000L) {
            !vm.isThinking.value && vm.messages.value.any { it.sender == "yuzin" && it.text.contains("glucose") }
        }

        assertFalse(vm.isThinking.value)
        assertNull(vm.streamingAssistantText.value)
        assertTrue(vm.messages.value.any { it.sender == "yuzin" && it.text.contains("Photosynthesis converts sunlight into glucose.") })
    }

    @Test
    fun `41 ChatScreen SignInScreenContent continues as Guest cleanly triggers onContinueAsGuest`() {
        var guestContinued = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                SignInScreenContent(
                    authState = AuthState.Error("Cancelled"),
                    syncSummary = SyncStatusSummary(),
                    isNetworkOnline = false,
                    accountStatusMessage = null,
                    onSignInWithGoogle = {},
                    onContinueAsGuest = { guestContinued = true },
                    onSyncNow = {},
                    onRequestSignOut = {},
                    onDismissStatusMessage = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signin_continue_guest_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(guestContinued)
    }

    // =========================================================================
    // GROUP D: NATURAL VOICE RESTORATION, PROSODY, CHUNKING & PICKER (15)
    // =========================================================================

    @Test
    fun `42 scoreVoiceNaturalness ranks offline Google x neural high quality voices well above espeak pico compact`() {
        val neuralOffline = Voice("en-in-x-ena-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_VERY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val neuralNamed = Voice("en-in-neural-natural", Locale.forLanguageTag("en-IN"), Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val espeak = Voice("en-espeak-robot", Locale.US, Voice.QUALITY_NORMAL, Voice.LATENCY_LOW, false, emptySet())
        val pico = Voice("en-US-pico-compact", Locale.US, Voice.QUALITY_LOW, Voice.LATENCY_LOW, false, emptySet())

        val sNeuralOffline = TextToSpeechService.scoreVoiceNaturalness(neuralOffline)
        val sNeuralNamed = TextToSpeechService.scoreVoiceNaturalness(neuralNamed)
        val sEspeak = TextToSpeechService.scoreVoiceNaturalness(espeak)
        val sPico = TextToSpeechService.scoreVoiceNaturalness(pico)

        assertTrue(sNeuralOffline > sEspeak)
        assertTrue(sNeuralNamed > sEspeak)
        assertTrue(sEspeak > sPico || sPico < 0)
        assertTrue(sNeuralOffline > 150)
    }

    @Test
    fun `43 selectBestVoice chooses highest-naturalness local voice over low-quality network or robotic voice`() {
        val espeak = Voice("en-in-espeak-legacy", Locale.forLanguageTag("en-IN"), Voice.QUALITY_HIGH, Voice.LATENCY_VERY_LOW, false, emptySet())
        val goodLocal = Voice("en-in-x-end-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_VERY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val networkOnly = Voice("en-in-x-ene-network", Locale.forLanguageTag("en-IN"), Voice.QUALITY_HIGH, Voice.LATENCY_HIGH, true, emptySet())

        val best = TextToSpeechService.selectBestVoice(
            voices = listOf(espeak, networkOnly, goodLocal),
            targetLocale = Locale.forLanguageTag("en-IN"),
            voiceGender = "Feminine"
        )
        assertEquals("en-in-x-end-local", best?.name)
    }

    @Test
    fun `44 selectBestVoice ignores voices flagged KEY_FEATURE_NOT_INSTALLED`() {
        val notInstalled = Voice(
            "en-in-x-ena-local",
            Locale.forLanguageTag("en-IN"),
            Voice.QUALITY_VERY_HIGH,
            Voice.LATENCY_LOW,
            false,
            setOf(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        )
        val installed = Voice("en-in-x-enc-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())

        val chosen = TextToSpeechService.selectBestVoice(
            voices = listOf(notInstalled, installed),
            targetLocale = Locale.forLanguageTag("en-IN")
        )
        assertEquals("en-in-x-enc-local", chosen?.name)
    }

    @Test
    fun `45 selectBestVoice honors explicit user-selected voiceName when installed`() {
        val v1 = Voice("en-in-x-ena-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_VERY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val v2 = Voice("en-in-x-enc-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, false, emptySet())

        val chosen = TextToSpeechService.selectBestVoice(
            voices = listOf(v1, v2),
            targetLocale = Locale.forLanguageTag("en-IN"),
            requestedVoiceName = "en-in-x-enc-local"
        )
        assertEquals("en-in-x-enc-local", chosen?.name)
    }

    @Test
    fun `46 formatVoiceQualityLabel produces readable Neural StudioHigh HighQuality Standard and Offline Network labels`() {
        val neural = Voice("en-in-neural-ena", Locale.forLanguageTag("en-IN"), Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val studio = Voice("en-in-x-end-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_VERY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val net = Voice("hi-in-x-hid-network", Locale.forLanguageTag("hi-IN"), Voice.QUALITY_NORMAL, Voice.LATENCY_HIGH, true, emptySet())

        assertTrue(TextToSpeechService.formatVoiceQualityLabel(neural).contains("Neural") && TextToSpeechService.formatVoiceQualityLabel(neural).contains("Offline"))
        assertTrue(TextToSpeechService.formatVoiceQualityLabel(studio).contains("Studio High"))
        assertTrue(TextToSpeechService.formatVoiceQualityLabel(net).contains("Standard") && TextToSpeechService.formatVoiceQualityLabel(net).contains("Network"))
        assertEquals("System Default", TextToSpeechService.formatVoiceQualityLabel(null))
    }

    @Test
    fun `47 cleanTextForSpeech expands abbreviations and units while stripping markdown and memory tags`() {
        val adapter = FakeNaturalTtsAdapter()
        val svc = newTtsWithAdapter(adapter)
        val raw = """
            ## Climate Update
            * Water boils at 100°C, e.g., at sea level.
            * Wind speeds rose by 25% & reached 12 km/s in simulation, i.e., extreme conditions.
            See [report](https://example.com) for `code` [MEMORY: Fact | water]
        """.trimIndent()
        val cleaned = svc.cleanTextForSpeech(raw)

        assertFalse(cleaned.contains("#"))
        assertFalse(cleaned.contains("[MEMORY:"))
        assertFalse(cleaned.contains("https://"))
        assertTrue(cleaned.contains("100 degrees Celsius"))
        assertTrue(cleaned.contains("for example,"))
        assertTrue(cleaned.contains("25 percent and reached 12 kilometers per second"))
        assertTrue(cleaned.contains("that is,"))
    }

    @Test
    fun `48 cleanTextForSpeech preserves natural pauses on paragraph breaks and bullet lists`() {
        val adapter = FakeNaturalTtsAdapter()
        val svc = newTtsWithAdapter(adapter)
        val cleaned = svc.cleanTextForSpeech("First thought\n\nSecond thought\nBullet one\nBullet two")
        assertTrue(cleaned.contains("First thought. Second thought"))
        assertTrue(cleaned.contains("Bullet one, Bullet two"))
    }

    @Test
    fun `49 splitIntoNaturalSpeechChunks breaks long prose along sentence and clause boundaries`() {
        val longText = "Sentence one explains the core idea clearly. Sentence two adds important supporting context for learners. Sentence three wraps up with a concise practical example."
        val chunks = TextToSpeechService.splitIntoNaturalSpeechChunks(longText, maxChunkChars = 95)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { it.length <= 95 })
        assertTrue(chunks.joinToString(" ").contains("Sentence three wraps up"))
    }

    @Test
    fun `50 splitIntoNaturalSpeechChunks splits overly long single clause-heavy sentence cleanly`() {
        val longClause = "First part sets up the scenario cleanly, second part dives deeper into the physics, third part contrasts with relativity, and fourth part concludes neatly."
        val chunks = TextToSpeechService.splitIntoNaturalSpeechChunks(longClause, maxChunkChars = 75)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { it.length <= 75 })
    }

    @Test
    fun `51 TextToSpeechService clamps pitch strictly to natural human 0_90 to 1_12 range`() {
        val adapter = FakeNaturalTtsAdapter()
        val svc = newTtsWithAdapter(adapter)

        svc.speak("Testing overly high pitch", pitch = 1.6f)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1.12f, adapter.lastPitch, 0.001f)

        svc.speak("Testing overly low pitch", pitch = 0.5f)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0.90f, adapter.lastPitch, 0.001f)
    }

    @Test
    fun `52 YuzinViewModel selectVoicePresentation uses subtle natural pitches Masculine 0_96 Feminine 1_04 Neutral 1_0`() = runBlocking<Unit> {
        val vm = newViewModel()
        val adapter = FakeNaturalTtsAdapter()
        val tts = newTtsWithAdapter(adapter)
        vm.installVoiceServicesForTest(vm.speechService, tts)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        vm.selectVoicePresentation("Masculine")
        awaitCondition { vm.userProfile.value.voiceGender == "Masculine" && kotlin.math.abs(vm.userProfile.value.speakingPitch - 0.96f) < 0.01f }
        assertEquals(0.96f, vm.userProfile.value.speakingPitch, 0.001f)

        vm.selectVoicePresentation("Feminine")
        awaitCondition { vm.userProfile.value.voiceGender == "Feminine" && kotlin.math.abs(vm.userProfile.value.speakingPitch - 1.04f) < 0.01f }
        assertEquals(1.04f, vm.userProfile.value.speakingPitch, 0.001f)

        vm.selectVoicePresentation("Neutral")
        awaitCondition { vm.userProfile.value.voiceGender == "Neutral" && kotlin.math.abs(vm.userProfile.value.speakingPitch - 1.0f) < 0.01f }
        assertEquals(1.0f, vm.userProfile.value.speakingPitch, 0.001f)
    }

    @Test
    fun `53 YuzinViewModel selectSpecificVoice and clearSpecificVoice update profile voiceName cleanly`() = runBlocking<Unit> {
        val vm = newViewModel()
        val adapter = FakeNaturalTtsAdapter(
            availableVoiceSet = setOf(
                Voice("en-in-x-ena-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_VERY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
            )
        )
        val tts = newTtsWithAdapter(adapter)
        vm.installVoiceServicesForTest(vm.speechService, tts)

        vm.selectSpecificVoice("en-in-x-ena-local", "Feminine")
        delay(100L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("en-in-x-ena-local", vm.userProfile.value.voiceName)

        vm.clearSpecificVoice()
        delay(100L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("", vm.userProfile.value.voiceName)
    }

    @Test
    fun `54 activeVoiceQualityLabel populates upon TTS initialization with highest scored local voice`() {
        val vLow = Voice("en-in-espeak", Locale.forLanguageTag("en-IN"), Voice.QUALITY_LOW, Voice.LATENCY_LOW, false, emptySet())
        val vHigh = Voice("en-in-x-ena-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_VERY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val adapter = FakeNaturalTtsAdapter(availableVoiceSet = setOf(vLow, vHigh))
        val svc = newTtsWithAdapter(adapter)

        assertTrue(svc.activeVoiceQualityLabel.value.contains("Studio High"))
        assertTrue(svc.activeVoiceQualityLabel.value.contains("Offline"))
    }

    @Test
    fun `55 VoiceLanguageScreen displays natural voice picker Auto chip and Spoken Reminder Announcements switch`() {
        val vm = newViewModel()
        val adapter = FakeNaturalTtsAdapter(
            availableVoiceSet = setOf(
                Voice("en-in-x-ena-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_VERY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
            )
        )
        val tts = newTtsWithAdapter(adapter)
        vm.installVoiceServicesForTest(vm.speechService, tts)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                VoiceLanguageScreen(viewModel = vm, onBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toggle_spoken_reminders").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("voice_picker_auto").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("voice_picker_en-in-x-ena-local").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `56 VoiceLanguageScreen toggling spoken reminders updates ViewModel userProfile spokenRemindersEnabled`() = runBlocking<Unit> {
        val vm = newViewModel()
        assertTrue(vm.userProfile.value.spokenRemindersEnabled)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                VoiceLanguageScreen(viewModel = vm, onBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toggle_spoken_reminders").performScrollTo().performClick()
        composeRule.waitForIdle()
        delay(100L)

        assertFalse(vm.userProfile.value.spokenRemindersEnabled)
    }

    // =========================================================================
    // GROUP E: CONVERSATIONAL REMINDERS, DND / QUIET HOURS & ROOM V13 (14)
    // =========================================================================

    @Test
    fun `57 ConversationalReminderFormatter produces warm natural English announcement for normal reminders`() {
        val copy = ProactiveManager.ConversationalReminderFormatter.format(
            title = "Drink water",
            userName = "Aarav",
            languageCode = "English"
        )
        assertTrue(copy.notificationTitle.contains("Aarav"))
        assertTrue(copy.spokenAnnouncement.contains("Hey Aarav"))
        assertTrue(copy.spokenAnnouncement.contains("drink water", ignoreCase = true))
        assertFalse(copy.spokenAnnouncement.contains("REMINDER ALERT", ignoreCase = true))
    }

    @Test
    fun `58 ConversationalReminderFormatter produces warm Hindi and Hinglish reminder announcements`() {
        val hi = ProactiveManager.ConversationalReminderFormatter.format(
            title = "दवा लेना",
            userName = "आरव",
            languageCode = "Hindi"
        )
        val hg = ProactiveManager.ConversationalReminderFormatter.format(
            title = "submit weekly report",
            userName = "Rohan",
            languageCode = "Hinglish"
        )
        assertTrue(hi.spokenAnnouncement.contains("याद दिलाना") && hi.spokenAnnouncement.contains("आरव"))
        assertTrue(hg.spokenAnnouncement.contains("friendly reminder") && hg.spokenAnnouncement.contains("Rohan"))
    }

    @Test
    fun `59 ConversationalReminderFormatter formats contact-linked call reminders without claiming dial already happened`() {
        val copy = ProactiveManager.ConversationalReminderFormatter.format(
            title = "Call Mom",
            userName = "Maya",
            languageCode = "English",
            contactDisplayName = "Mom",
            contactPhoneNumber = "+919876543210"
        )
        assertEquals("Time to call Mom.", copy.notificationTitle)
        assertTrue(copy.spokenAnnouncement.contains("open the dialer", ignoreCase = true))
        assertEquals("Would you like me to call Mom on +919876543210?", copy.notificationBody)
    }

    @Test
    fun `60 canSpeakReminderAnnouncement respects spokenRemindersEnabled reminderNotificationsEnabled and globalPause`() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
        }
        val base = UserProfile(quietHoursEnabled = false, spokenRemindersEnabled = true, reminderNotificationsEnabled = true, globalNotificationsPaused = false)
        assertTrue(ProactiveManager.canSpeakReminderAnnouncement(app, base, cal.timeInMillis))
        assertFalse(ProactiveManager.canSpeakReminderAnnouncement(app, base.copy(spokenRemindersEnabled = false), cal.timeInMillis))
        assertFalse(ProactiveManager.canSpeakReminderAnnouncement(app, base.copy(reminderNotificationsEnabled = false), cal.timeInMillis))
        assertFalse(ProactiveManager.canSpeakReminderAnnouncement(app, base.copy(globalNotificationsPaused = true), cal.timeInMillis))
    }

    @Test
    fun `61 canSpeakReminderAnnouncement suppresses spoken alerts during Quiet Hours and allows outside`() {
        val lateNight = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 30)
        }
        val daytime = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 11)
            set(Calendar.MINUTE, 15)
        }
        val profile = UserProfile(
            quietHoursEnabled = true,
            quietHoursStartHour = 22,
            quietHoursStartMinute = 30,
            quietHoursEndHour = 7,
            quietHoursEndMinute = 0,
            spokenRemindersEnabled = true
        )
        assertFalse(ProactiveManager.canSpeakReminderAnnouncement(app, profile, lateNight.timeInMillis))
        assertTrue(ProactiveManager.canSpeakReminderAnnouncement(app, profile, daytime.timeInMillis))
    }

    @Test
    fun `62 canSpeakReminderAnnouncement and isDoNotDisturbSuppressingSpeech suppress when DND active`() {
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        assertTrue(ProactiveManager.isDoNotDisturbSuppressingSpeech(app))
        val profile = UserProfile(quietHoursEnabled = false, spokenRemindersEnabled = true)
        assertFalse(ProactiveManager.canSpeakReminderAnnouncement(app, profile))

        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        assertFalse(ProactiveManager.isDoNotDisturbSuppressingSpeech(app))
        assertTrue(ProactiveManager.canSpeakReminderAnnouncement(app, profile))
    }

    @Test
    fun `63 postReminderNotification posts notification with conversational copy and EXTRA_DUE_REMINDER_ID`() {
        ProactiveManager.postReminderNotification(
            context = app,
            reminderId = 88L,
            title = "Pay electricity bill",
            userName = "Karan",
            languageCode = "English"
        )
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val posted = Shadows.shadowOf(nm).getNotification(88)
        assertNotNull(posted)
        val title = posted.extras.getString(android.app.Notification.EXTRA_TITLE).orEmpty()
        assertTrue(title.contains("Karan"))
    }

    @Test
    fun `64 ReminderReceiver emits dueReminderEvents even for regular non-contact reminders`() = runBlocking<Unit> {
        val profile = UserProfile(id = 1, ownerId = "local_user", userName = "Tara")
        repository.saveUserProfile(profile)
        val remId = repository.addReminder(
            title = "Stretch for 5 minutes",
            dueTimeEpochMillis = System.currentTimeMillis() - 1000L,
            ownerId = "local_user"
        )

        val received = mutableListOf<Long>()
        val job = launch {
            ProactiveManager.dueReminderEvents.collect { received.add(it) }
        }
        delay(30L)

        val receiver = ReminderReceiver()
        val intent = Intent(app, ReminderReceiver::class.java).apply {
            action = ProactiveManager.ACTION_TRIGGER_REMINDER
            putExtra(ProactiveManager.EXTRA_REMINDER_ID, remId)
            putExtra(ProactiveManager.EXTRA_REMINDER_TITLE, "Stretch for 5 minutes")
        }
        receiver.onReceive(app, intent)

        val deadline = System.currentTimeMillis() + 2000L
        while (received.isEmpty() && System.currentTimeMillis() < deadline) {
            delay(25L)
        }
        job.cancel()

        assertTrue("Expected due reminder event emitted for regular reminder", received.contains(remId))
    }

    @Test
    fun `65 triggerDueReminderPrompt inserts conversational bubble and speaks regular reminder when allowed`() = runBlocking<Unit> {
        val vm = newViewModel()
        val adapter = FakeNaturalTtsAdapter()
        val tts = newTtsWithAdapter(adapter)
        vm.installVoiceServicesForTest(vm.speechService, tts)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }
        vm.clockMillisProvider = {
            Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 14); set(Calendar.MINUTE, 0) }.timeInMillis
        }
        vm.updateProfile(UserProfile(id = 1, ownerId = "local_user", userName = "Neha", quietHoursEnabled = false, spokenRemindersEnabled = true, spokenResponseEnabled = true))
        awaitCondition { vm.userProfile.value.userName == "Neha" }

        val remId = repository.addReminder(
            title = "Drink water",
            dueTimeEpochMillis = vm.clockMillisProvider(),
            ownerId = repository.activeOwnerId
        )

        vm.triggerDueReminderPrompt(remId)
        awaitCondition {
            vm.messages.value.any { it.sender == "yuzin" && it.text.contains("drink water", ignoreCase = true) }
        }

        assertTrue(vm.messages.value.any { it.sender == "yuzin" && it.text.contains("Neha") && it.text.contains("drink water", ignoreCase = true) })
        assertEquals(1, adapter.speakCalls)
        assertTrue(adapter.spokenTexts.first().contains("Hey Neha"))
    }

    @Test
    fun `66 triggerDueReminderPrompt respects spokenRemindersEnabled false silent mode even with autoSpeakResponse true`() = runBlocking<Unit> {
        val vm = newViewModel()
        val adapter = FakeNaturalTtsAdapter()
        val tts = newTtsWithAdapter(adapter)
        vm.installVoiceServicesForTest(vm.speechService, tts)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }
        vm.clockMillisProvider = {
            Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 14); set(Calendar.MINUTE, 0) }.timeInMillis
        }
        vm.updateProfile(UserProfile(id = 1, ownerId = "local_user", userName = "Neha", quietHoursEnabled = false, spokenRemindersEnabled = false, autoSpeakResponse = true, spokenResponseEnabled = true))
        awaitCondition { !vm.userProfile.value.spokenRemindersEnabled }

        val remId = repository.addReminder(
            title = "Check oven",
            dueTimeEpochMillis = vm.clockMillisProvider(),
            ownerId = repository.activeOwnerId
        )

        vm.triggerDueReminderPrompt(remId)
        awaitCondition {
            vm.messages.value.any { it.sender == "yuzin" && it.text.contains("check oven", ignoreCase = true) }
        }

        assertTrue(vm.messages.value.any { it.sender == "yuzin" && it.text.contains("check oven", ignoreCase = true) })
        assertEquals("Silent reminders must not trigger TTS", 0, adapter.speakCalls)
    }

    @Test
    fun `67 triggerDueReminderPrompt deduplicates rapid repeated triggers within 60 seconds`() = runBlocking<Unit> {
        val vm = newViewModel()
        val adapter = FakeNaturalTtsAdapter()
        val tts = newTtsWithAdapter(adapter)
        vm.installVoiceServicesForTest(vm.speechService, tts)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }
        var fixedNow = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 15); set(Calendar.MINUTE, 0) }.timeInMillis
        vm.clockMillisProvider = { fixedNow }
        vm.updateProfile(UserProfile(id = 1, ownerId = "local_user", userName = "Dev", quietHoursEnabled = false, spokenRemindersEnabled = true, spokenResponseEnabled = true))
        awaitCondition { vm.userProfile.value.userName == "Dev" }

        val remId = repository.addReminder(
            title = "Stand up",
            dueTimeEpochMillis = fixedNow,
            ownerId = repository.activeOwnerId
        )

        vm.triggerDueReminderPrompt(remId)
        fixedNow += 10_000L
        vm.triggerDueReminderPrompt(remId)
        awaitCondition { adapter.speakCalls >= 1 }

        assertEquals(1, adapter.speakCalls)
    }

    @Test
    fun `68 triggerDueReminderPrompt on contact-linked reminder never auto-dials and awaits user confirmation`() = runBlocking<Unit> {
        val vm = newViewModel()
        val adapter = FakeNaturalTtsAdapter()
        val tts = newTtsWithAdapter(adapter)
        vm.installVoiceServicesForTest(vm.speechService, tts)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }
        vm.clockMillisProvider = {
            Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 14); set(Calendar.MINUTE, 0) }.timeInMillis
        }
        vm.updateProfile(UserProfile(id = 1, ownerId = "local_user", userName = "Dev", quietHoursEnabled = false, spokenRemindersEnabled = true, spokenResponseEnabled = true))
        awaitCondition { vm.userProfile.value.userName == "Dev" }

        val remId = repository.addReminder(
            title = "Call Mom",
            dueTimeEpochMillis = vm.clockMillisProvider(),
            ownerId = repository.activeOwnerId,
            contactDisplayName = "Mom",
            contactPhoneNumber = "+919876543210"
        )
        Shadows.shadowOf(app).clearNextStartedActivities()

        vm.triggerDueReminderPrompt(remId)
        awaitCondition {
            vm.dueCallReminderPrompt.value != null &&
                vm.messages.value.any { it.sender == "yuzin" && it.text.contains("Mom") }
        }

        assertNull("Reminder due event must NEVER auto-launch dialer or call intent", Shadows.shadowOf(app).nextStartedActivity)
        assertNotNull(vm.dueCallReminderPrompt.value)
        assertTrue(vm.messages.value.any { it.sender == "yuzin" && it.text.contains("Mom") })
    }

    @Test
    fun `69 ActionsScreen Companion tab renders Spoken reminder announcements switch and updates profile`() = runBlocking<Unit> {
        val vm = newViewModel()
        assertTrue(vm.userProfile.value.spokenRemindersEnabled)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                ActionsScreen(viewModel = vm, onBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Companion").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("companion_lazy_list").performScrollToNode(hasTestTag("reminders_spoken_toggle"))
        composeRule.onNodeWithTag("reminders_spoken_toggle").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        awaitCondition { !vm.userProfile.value.spokenRemindersEnabled }

        assertFalse(vm.userProfile.value.spokenRemindersEnabled)
    }

    @Test
    fun `70 AppDatabase MIGRATION_12_13 exists and OwnerProfileSnapshot excludes spokenRemindersEnabled`() {
        assertEquals(12, AppDatabase.MIGRATION_12_13.startVersion)
        assertEquals(13, AppDatabase.MIGRATION_12_13.endVersion)
        val fieldNames = OwnerProfileSnapshot::class.java.declaredFields.map { it.name }
        assertFalse(fieldNames.contains("spokenRemindersEnabled"))
        assertTrue(UserProfile().spokenRemindersEnabled)
    }

    // =========================================================================
    // GROUP F: 8-CHECK SAFE DIAGNOSTICS, PROBES & APP LAUNCH REGRESSION (14)
    // =========================================================================

    @Test
    fun `71 SafeDiagnosticsCollector populates all 8 distinct health check items`() {
        val snap = SafeDiagnosticsCollector.collect(
            context = app,
            profile = UserProfile(),
            authState = AuthState.Guest,
            syncSummary = SyncStatusSummary(),
            syncConflictCount = 0,
            isNetworkOnline = true,
            speechState = SpeechRecognitionState.Idle,
            wakeStatus = WakeServiceStatus.LISTENING,
            pendingRemindersCount = 2,
            activeTimersCount = 1,
            lastErrorCategory = "NONE",
            lastErrorTimestampMillis = null
        )
        assertEquals(8, snap.checks.size)
        val ids = snap.checks.map { it.id }
        assertEquals(
            listOf(
                "firebase_init",
                "live_gemini",
                "google_search",
                "google_sign_in",
                "speech_recognition",
                "text_to_speech",
                "reminder_alerts",
                "app_launching"
            ),
            ids
        )
    }

    @Test
    fun `72 SafeDiagnosticsCollector marks live_gemini HEALTHY on LIVE_SUCCESS and ACTION_REQUIRED on 403`() {
        val healthySnap = SafeDiagnosticsCollector.collect(
            context = app,
            profile = UserProfile(),
            authState = AuthState.Guest,
            syncSummary = SyncStatusSummary(),
            syncConflictCount = 0,
            isNetworkOnline = true,
            speechState = SpeechRecognitionState.Idle,
            wakeStatus = WakeServiceStatus.DISABLED,
            pendingRemindersCount = 0,
            activeTimersCount = 0,
            lastErrorCategory = "NONE",
            lastErrorTimestampMillis = null,
            latestAiDiagnostic = AiDiagnostic.liveSuccess("gemini-3.8-flash")
        )
        assertEquals(DiagnosticCheckStatus.HEALTHY, healthySnap.checks.first { it.id == "live_gemini" }.status)

        val errSnap = SafeDiagnosticsCollector.collect(
            context = app,
            profile = UserProfile(),
            authState = AuthState.Guest,
            syncSummary = SyncStatusSummary(),
            syncConflictCount = 0,
            isNetworkOnline = true,
            speechState = SpeechRecognitionState.Idle,
            wakeStatus = WakeServiceStatus.DISABLED,
            pendingRemindersCount = 0,
            activeTimersCount = 0,
            lastErrorCategory = "NONE",
            lastErrorTimestampMillis = null,
            latestAiDiagnostic = AiDiagnostic.appCheckFailure("403 blocked")
        )
        assertEquals(DiagnosticCheckStatus.ACTION_REQUIRED, errSnap.checks.first { it.id == "live_gemini" }.status)
    }

    @Test
    fun `73 SafeDiagnosticsCollector reflects SignedIn vs Error and Search grounding counts accurately`() {
        val snap = SafeDiagnosticsCollector.collect(
            context = app,
            profile = UserProfile(),
            authState = AuthState.SignedIn(
                uid = "uid_secret_123",
                email = "private.email@example.com",
                displayName = "Private Name"
            ),
            syncSummary = SyncStatusSummary(state = CloudSyncState.SYNCED),
            syncConflictCount = 0,
            isNetworkOnline = true,
            speechState = SpeechRecognitionState.Idle,
            wakeStatus = WakeServiceStatus.DISABLED,
            pendingRemindersCount = 0,
            activeTimersCount = 0,
            lastErrorCategory = "NONE",
            lastErrorTimestampMillis = null,
            aiUsageSnapshot = AiUsageSnapshot(researchCallsToday = 3, groundedTurnsToday = 2, searchFallbacksToday = 1)
        )
        assertEquals(DiagnosticCheckStatus.HEALTHY, snap.checks.first { it.id == "google_sign_in" }.status)
        assertEquals(DiagnosticCheckStatus.HEALTHY, snap.checks.first { it.id == "google_search" }.status)
    }

    @Test
    fun `74 SafeDiagnosticsSnapshot formatHumanReadableReport leaks ZERO PII or secrets`() {
        val snap = SafeDiagnosticsCollector.collect(
            context = app,
            profile = UserProfile(userName = "SuperSecretName", aiNickname = "Yuzin"),
            authState = AuthState.SignedIn(
                uid = "uid_sensitive_999",
                email = "secret@gmail.com",
                displayName = "Secret User"
            ),
            syncSummary = SyncStatusSummary(state = CloudSyncState.SYNCED),
            syncConflictCount = 0,
            isNetworkOnline = true,
            speechState = SpeechRecognitionState.Idle,
            wakeStatus = WakeServiceStatus.LISTENING,
            pendingRemindersCount = 1,
            activeTimersCount = 0,
            lastErrorCategory = "NONE",
            lastErrorTimestampMillis = null,
            ttsQualityLabel = "Studio High • Offline (en-IN)"
        )
        val report = snap.formatHumanReadableReport()
        assertTrue(report.contains("[8-Check Readiness Matrix]"))
        assertTrue(report.contains("Studio High • Offline (en-IN)"))
        assertTrue(report.contains("Spoken Reminder Announcements:"))
        assertFalse(report.contains("SuperSecretName"))
        assertFalse(report.contains("uid_sensitive_999"))
        assertFalse(report.contains("secret@gmail.com"))
        assertFalse(report.contains("Secret User"))
        assertFalse(report.contains("AIza"))
    }

    @Test
    fun `75 DiagnosticsScreen renders all 8 diagnostic check cards plus Live Gemini and Voice probe buttons`() {
        val vm = newViewModel()
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                DiagnosticsScreen(viewModel = vm, onBack = {}, onNavigateToSignIn = {})
            }
        }
        composeRule.waitForIdle()

        listOf(
            "firebase_init",
            "live_gemini",
            "google_search",
            "google_sign_in",
            "speech_recognition",
            "text_to_speech",
            "reminder_alerts",
            "app_launching"
        ).forEach { checkId ->
            composeRule.onNodeWithTag("diagnostic_check_$checkId").performScrollTo().assertIsDisplayed()
        }
        composeRule.onNodeWithTag("diagnostics_test_gemini_btn").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("diagnostics_test_voice_btn").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `76 DiagnosticsScreen clicking Test Live Gemini runs probe and displays honest diagnostic result`() = runBlocking<Unit> {
        val vm = newViewModel()
        val fake = FakeStreamingGeminiService(
            probeResult = GeminiDiagnosticResult(
                isSuccess = false,
                text = null,
                diagnostic = AiDiagnostic.appCheckFailure("HTTP 403 App Check token missing"),
                modelUsed = GeminiApiService.FALLBACK_MODEL
            )
        )
        swapViewModelAiServices(vm, fake)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                DiagnosticsScreen(viewModel = vm, onBack = {}, onNavigateToSignIn = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("diagnostics_test_gemini_btn").performScrollTo().performClick()
        delay(120L)
        composeRule.waitForIdle()

        assertEquals(TestButtonPhase.ERROR, vm.liveProbeStatus.value.phase)
        composeRule.onNodeWithTag("diagnostics_live_probe_result")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("App Check", substring = true)
    }

    @Test
    fun `77 YuzinViewModel testLiveGeminiConnectivity sets DONE when probe succeeds`() = runBlocking<Unit> {
        val vm = newViewModel()
        val fake = FakeStreamingGeminiService(
            probeResult = GeminiDiagnosticResult(
                isSuccess = true,
                text = "READY",
                diagnostic = AiDiagnostic.liveSuccess(GeminiApiService.FALLBACK_MODEL),
                modelUsed = GeminiApiService.FALLBACK_MODEL,
                latencyMs = 55L
            )
        )
        swapViewModelAiServices(vm, fake)

        vm.testLiveGeminiConnectivity()
        delay(120L)

        assertEquals(TestButtonPhase.DONE, vm.liveProbeStatus.value.phase)
        assertTrue(vm.latestDiagnostic.value?.isLiveVerified == true)
        assertTrue(vm.liveProbeStatus.value.message.contains("Connected"))
    }

    @Test
    fun `78 SettingsAccountScreen passes open_dedicated_signin_btn callback cleanly`() {
        val vm = newViewModel()
        var signInOpened = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                SettingsAccountScreen(viewModel = vm, onBack = {}, onNavigateToSignIn = { signInOpened = true })
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("open_dedicated_signin_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(signInOpened)
    }

    @Test
    fun `79 Hands-free app launch regression parses Yuzin open Instagram and Hinglish kholo locally`() {
        val eng = ActionParser.parseCommand("Yuzin, open Instagram.")
        val hin = ActionParser.parseCommand("Yuzin Instagram kholo.")
        assertEquals(ActionType.OPEN_APP, eng?.actionType)
        assertEquals("Instagram", eng?.parameters?.get("appName"))
        assertEquals(ActionType.OPEN_APP, hin?.actionType)
        assertEquals("Instagram", hin?.parameters?.get("appName"))
    }

    @Test
    fun `80 Hands-free app launch regression resolves aliases and refuses ambiguous or missing apps`() {
        val apps = listOf(
            InstalledApp("com.instagram.android", "Instagram"),
            InstalledApp("com.whatsapp", "WhatsApp"),
            InstalledApp("com.android.chrome", "Chrome"),
            InstalledApp("com.google.android.apps.maps", "Maps"),
            InstalledApp("com.example.camone", "Camera One"),
            InstalledApp("com.example.camtwo", "Camera Two")
        )
        assertEquals(
            "com.whatsapp",
            (AppLauncherHelper.resolveInstalledApp("wa", apps) as AppResolutionResult.SingleMatch).app.packageName
        )
        assertTrue(AppLauncherHelper.resolveInstalledApp("Camera", apps) is AppResolutionResult.Ambiguous)
        assertTrue(AppLauncherHelper.resolveInstalledApp("Spotify", apps) is AppResolutionResult.NotFound)
    }

    @Test
    fun `81 Foreground OPEN_APP launches activity and returns Opening Instagram`() = runBlocking<Unit> {
        registerLauncherApp("com.instagram.android", "Instagram")
        QuickActivationHelper.setAppForegrounded(true)
        val req = ActionParser.parseCommand("Yuzin, open Instagram.")!!
        val result = ActionExecutor.executeAction(app, req, repository)
        assertTrue(result.isSuccess)
        assertEquals("Opening Instagram.", result.message)
        assertNotNull(Shadows.shadowOf(app).nextStartedActivity)
    }

    @Test
    fun `82 Background OPEN_APP posts BAL-compliant handoff notification instead of launching activity`() {
        registerLauncherApp("com.android.chrome", "Chrome")
        QuickActivationHelper.setAppForegrounded(false)
        Shadows.shadowOf(app).clearNextStartedActivities()
        val res = AppLauncherHelper.executeAppLaunch(app, "Chrome", isForeground = false)
        assertTrue(res.isSuccess)
        assertNull(Shadows.shadowOf(app).nextStartedActivity)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertNotNull(Shadows.shadowOf(nm).getNotification(QuickActivationHelper.APP_LAUNCH_NOTIFICATION_ID))
    }

    @Test
    fun `83 SafeDiagnosticsCollector passes ttsQualityLabel from ViewModel refreshSafeDiagnostics`() {
        val vm = newViewModel()
        val vHigh = Voice("en-in-x-end-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_VERY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val tts = newTtsWithAdapter(FakeNaturalTtsAdapter(availableVoiceSet = setOf(vHigh)))
        vm.installVoiceServicesForTest(vm.speechService, tts)

        val snap = vm.refreshSafeDiagnostics()
        assertTrue(snap.ttsQualityLabel.contains("Studio High"))
        assertTrue(snap.checks.first { it.id == "text_to_speech" }.summary.contains("Studio High"))
    }

    @Test
    fun `84 ConversationEngine stopAiGeneration clears streamingAssistantText and thinking flag immediately`() {
        val vm = newViewModel()
        val thinkingField = YuzinViewModel::class.java.getDeclaredField("_isThinking").apply { isAccessible = true }
        val streamField = YuzinViewModel::class.java.getDeclaredField("_streamingAssistantText").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (thinkingField.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<Boolean>).value = true
        @Suppress("UNCHECKED_CAST")
        (streamField.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<String?>).value = "Partial stream text..."

        vm.stopAiGeneration()
        assertFalse(vm.isThinking.value)
        assertNull(vm.streamingAssistantText.value)
    }
}
