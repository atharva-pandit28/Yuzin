package com.example

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ConversationPreferencesStore
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.GeminiDiagnosticResult
import com.example.domain.ai.ModelGenerationProfile
import com.example.domain.proactive.ProactiveManager
import com.example.domain.speech.RecognitionProviderInfo
import com.example.domain.speech.RecognizerBackendMode
import com.example.domain.speech.RecognizerHandle
import com.example.domain.speech.SpeechRecognitionService
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.SpeechRecognizerAdapter
import com.example.domain.speech.TextToSpeechService
import com.example.domain.speech.TtsEngineAdapter
import com.example.domain.speech.TtsEngineMode
import com.example.domain.wake.WakePhraseManager
import com.example.ui.components.OrbState
import com.example.ui.components.StateIndicatorBadge
import com.example.ui.components.YuzinOrb
import com.example.ui.navigation.YuzinNavigationShell
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.voice.VoiceModeOverlay
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Locale
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase28_5VoiceOverlayTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        WakePhraseManager.resetForTest(app)
        clearAppDatabaseSingleton()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
        installDatabaseSingletonForTests(db)
        ProactiveManager.clearDeliveredCacheForTest()
        runBlocking {
            ConversationPreferencesStore.getInstance(app).clearAllForTest()
            repository.saveUserProfile(
                UserProfile(
                    ownerId = "local_user",
                    userName = "Atharva",
                    aiNickname = "Yuzin",
                    isOnboardingCompleted = true,
                    themeMode = "DARK",
                    voiceConversationEnabled = true,
                    spokenResponseEnabled = true,
                    autoSpeakResponse = true
                )
            )
        }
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
        WakePhraseManager.resetForTest(app)
        runBlocking {
            ConversationPreferencesStore.getInstance(app).clearAllForTest()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(50L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        db.close()
        clearAppDatabaseSingleton()
        FirebaseApp.getApps(app).toList().forEach {
            try {
                it.delete()
            } catch (_: Exception) {
            }
        }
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

    private fun drainMain(advanceMs: Long = 0L) {
        if (advanceMs > 0L) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(advanceMs, TimeUnit.MILLISECONDS)
        } else {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private suspend fun awaitCondition(timeoutMs: Long = 5000L, predicate: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(25L, TimeUnit.MILLISECONDS)
            delay(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private class FakeRecognizerAdapter(
        var permissionGranted: Boolean = true,
        var systemAvailable: Boolean = true
    ) : SpeechRecognizerAdapter {
        var lastListener: RecognitionListener? = null
        var createCount = 0
        var stopCount = 0
        var cancelCount = 0
        var destroyCount = 0

        override fun isRecognitionAvailable(): Boolean = systemAvailable
        override fun isOnDeviceRecognitionAvailable(): Boolean = false
        override fun hasRecordAudioPermission(): Boolean = permissionGranted
        override fun resolveExplicitComponent(): ComponentName? =
            ComponentName("com.google.android.googlequicksearchbox", "GoogleSpeechService")

        override fun resolveProviderInfo(): RecognitionProviderInfo = RecognitionProviderInfo(
            isRecognitionAvailable = systemAvailable,
            isOnDeviceAvailable = false,
            selectedBackendMode = RecognizerBackendMode.SYSTEM_DEFAULT,
            providerPackage = "com.google.android.googlequicksearchbox",
            discoveredProvidersCount = 1
        )

        override fun createRecognizer(listener: RecognitionListener): RecognizerHandle =
            createRecognizer(listener, RecognizerBackendMode.SYSTEM_DEFAULT, null)

        override fun createRecognizer(
            listener: RecognitionListener,
            mode: RecognizerBackendMode,
            explicitComponent: ComponentName?
        ): RecognizerHandle {
            createCount++
            lastListener = listener
            return object : RecognizerHandle {
                override fun startListening(intent: Intent) {}
                override fun stopListening() {
                    stopCount++
                }
                override fun cancel() {
                    cancelCount++
                }
                override fun destroy() {
                    destroyCount++
                }
            }
        }
    }

    private class FakeTtsAdapter(
        private val listener: TextToSpeech.OnInitListener,
        private val supportedLocales: Map<String, Int> = mapOf(
            "en-IN" to TextToSpeech.LANG_COUNTRY_AVAILABLE,
            "en-US" to TextToSpeech.LANG_COUNTRY_AVAILABLE,
            "hi-IN" to TextToSpeech.LANG_COUNTRY_AVAILABLE
        )
    ) : TtsEngineAdapter {
        var progressListener: UtteranceProgressListener? = null
        val spokenTexts = mutableListOf<Pair<String, String>>()
        var activeSpeaking = false
        var stopCount = 0

        fun triggerReady() {
            listener.onInit(TextToSpeech.SUCCESS)
        }

        override fun setAudioAttributes(attributes: AudioAttributes) = TextToSpeech.SUCCESS
        override fun setOnUtteranceProgressListener(listener: UtteranceProgressListener): Int {
            progressListener = listener
            return TextToSpeech.SUCCESS
        }
        override fun isLanguageAvailable(locale: Locale): Int {
            return supportedLocales[locale.toLanguageTag()]
                ?: supportedLocales[locale.language]
                ?: TextToSpeech.LANG_NOT_SUPPORTED
        }
        override fun setLanguage(locale: Locale): Int = isLanguageAvailable(locale)
        override fun getVoices(): Set<Voice> = emptySet()
        override fun setVoice(voice: Voice?) = TextToSpeech.SUCCESS
        override fun setSpeechRate(rate: Float) = TextToSpeech.SUCCESS
        override fun setPitch(pitch: Float) = TextToSpeech.SUCCESS
        override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
            activeSpeaking = true
            spokenTexts.add(utteranceId to text.toString())
            return TextToSpeech.SUCCESS
        }
        override fun isSpeaking(): Boolean = activeSpeaking
        override fun stop(): Int {
            stopCount++
            activeSpeaking = false
            return TextToSpeech.SUCCESS
        }
        override fun shutdown() {
            activeSpeaking = false
        }
        override fun getDefaultEngine() = "com.example.fake.tts"
        override fun getEngines(): List<TextToSpeech.EngineInfo> = emptyList()
    }

    private fun resultsBundle(vararg text: String) = Bundle().apply {
        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, ArrayList(text.toList()))
    }

    private fun installFakeVoiceAndGemini(
        vm: YuzinViewModel,
        replyText: String = "Clear skies and gentle focus ahead.",
        permissionGranted: Boolean = true
    ): Pair<FakeRecognizerAdapter, FakeTtsAdapter> {
        val recognizer = FakeRecognizerAdapter(permissionGranted = permissionGranted)
        val speechService = SpeechRecognitionService(app, recognizer)
        var ttsAdapter: FakeTtsAdapter? = null
        val ttsService = TextToSpeechService(app) { _, l ->
            FakeTtsAdapter(l).also { ttsAdapter = it }
        }
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        drainMain()
        ttsAdapter!!.triggerReady()
        drainMain()
        vm.installVoiceServicesForTest(speechService, ttsService)

        val fakeGemini = object : GeminiApiService(app) {
            override suspend fun generateContentWithProfile(
                context: Context?,
                systemInstruction: String,
                conversationHistory: List<Pair<String, String>>,
                userMessage: String,
                profile: ModelGenerationProfile
            ): GeminiDiagnosticResult {
                return GeminiDiagnosticResult(
                    isSuccess = true,
                    text = replyText,
                    diagnostic = AiDiagnostic(
                        code = AiDiagnosticCode.LIVE_SUCCESS,
                        summary = "Online reply",
                        isLiveGemini = true
                    )
                )
            }
        }
        val engineField = YuzinViewModel::class.java.getDeclaredField("conversationEngine").apply { isAccessible = true }
        engineField.set(vm, ConversationEngine(fakeGemini, app))
        return recognizer to ttsAdapter!!
    }

    private fun hasStateDescription(expected: String): SemanticsMatcher =
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expected)

    @Test
    fun `01 YuzinOrb 2_0 renders all 8 required states with distinct semantics and minimum touch target`() {
        val stateHolder = mutableStateOf(OrbState.IDLE)
        val expectedLabels = mapOf(
            OrbState.IDLE to "Idle",
            OrbState.REQUESTING_PERMISSION to "Requesting permission",
            OrbState.INITIALIZING to "Initializing",
            OrbState.LISTENING to "Listening",
            OrbState.PROCESSING to "Processing",
            OrbState.SPEAKING to "Speaking",
            OrbState.ERROR to "Error",
            OrbState.CANCELLED to "Cancelled"
        )
        assertEquals(8, OrbState.entries.size)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                YuzinOrb(
                    state = stateHolder.value,
                    size = 180.dp,
                    audioLevel = if (stateHolder.value == OrbState.LISTENING) 5.5f else 0f,
                    onClick = {}
                )
                StateIndicatorBadge(state = stateHolder.value)
            }
        }
        composeRule.waitForIdle()

        OrbState.entries.forEach { state ->
            composeRule.runOnUiThread { stateHolder.value = state }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("yuzin_orb")
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
                .assert(hasStateDescription(expectedLabels.getValue(state)))
            composeRule.onNodeWithTag("state_indicator_badge").assertIsDisplayed()
        }
    }

    @Test
    fun `02 audioLevelFlow reactivity isolates parent recompositions and ignores silence or non-listening states`() {
        val levelFlow = MutableStateFlow(0f)
        val orbStateHolder = mutableStateOf(OrbState.IDLE)
        var parentCompositionCount = 0

        composeRule.setContent {
            parentCompositionCount++
            MyApplicationTheme(themeMode = "LIGHT", reducedMotionOverride = true) {
                YuzinOrb(
                    state = orbStateHolder.value,
                    audioLevelFlow = levelFlow,
                    size = 180.dp
                )
            }
        }
        composeRule.waitForIdle()
        val baselineCompositions = parentCompositionCount

        // Emit RMS while IDLE -> parent must not recompose and orb stays Idle
        levelFlow.value = 7.5f
        composeRule.waitForIdle()
        assertEquals(baselineCompositions, parentCompositionCount)
        composeRule.onNodeWithTag("yuzin_orb").assert(hasStateDescription("Idle"))

        // Switch to LISTENING and burst RMS updates -> leaf handles reactivity cleanly without recomposing parent
        composeRule.runOnUiThread { orbStateHolder.value = OrbState.LISTENING }
        composeRule.waitForIdle()
        val listeningBaseline = parentCompositionCount
        for (rms in listOf(0f, 3.2f, 8.4f, 1.5f, 0f)) {
            levelFlow.value = rms
            composeRule.waitForIdle()
        }
        assertEquals(listeningBaseline, parentCompositionCount)
        composeRule.onNodeWithTag("yuzin_orb").assert(hasStateDescription("Listening"))
    }

    @Test
    fun `03 enter and exit VoiceModeOverlay from ChatTopBar pill and QuickToolsSheet and BackHandler`() = runBlocking<Unit> {
        val vm = newViewModel()
        installFakeVoiceAndGemini(vm)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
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

        // Open from ChatTopBar scrollable pill
        composeRule.onNodeWithTag("open_voice_overlay_pill").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(vm.isVoiceOverlayVisible.value)
        composeRule.onNodeWithTag("voice_mode_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_overlay_brand_logo").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_overlay_title").assertIsDisplayed()

        // Close via top bar close button
        composeRule.onNodeWithTag("voice_overlay_close_btn").performClick()
        composeRule.waitForIdle()
        assertFalse(vm.isVoiceOverlayVisible.value)
        composeRule.onAllNodesWithTag("voice_mode_overlay").assertCountEquals(0)

        // Open from QuickToolsSheet
        composeRule.onNodeWithTag("quick_tools_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_tool_voice_overlay").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(vm.isVoiceOverlayVisible.value)
        composeRule.onNodeWithTag("voice_mode_overlay").assertIsDisplayed()

        // Return to chat via bottom Back to Chat button
        composeRule.onNodeWithTag("voice_overlay_return_chat_btn").performClick()
        composeRule.waitForIdle()
        assertFalse(vm.isVoiceOverlayVisible.value)
        composeRule.onAllNodesWithTag("voice_mode_overlay").assertCountEquals(0)

        // Open again and dismiss via system back press (BackHandler)
        composeRule.runOnUiThread { vm.openVoiceOverlay() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_mode_overlay").assertIsDisplayed()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertFalse(vm.isVoiceOverlayVisible.value)
        composeRule.onAllNodesWithTag("voice_mode_overlay").assertCountEquals(0)
    }

    @Test
    fun `04 YuzinNavigationShell hosts full-screen VoiceModeOverlay cleanly across Compact Medium Expanded Light and Dark`() = runBlocking<Unit> {
        val vm = newViewModel()
        installFakeVoiceAndGemini(vm)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        val widthState = mutableStateOf(380.dp)
        val themeState = mutableStateOf("LIGHT")

        composeRule.setContent {
            MyApplicationTheme(themeMode = themeState.value, reducedMotionOverride = true) {
                Box(modifier = Modifier.width(widthState.value)) {
                    YuzinNavigationShell(viewModel = vm)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnUiThread { vm.openVoiceOverlay() }
        composeRule.waitForIdle()

        // Compact Light
        composeRule.onNodeWithTag("voice_mode_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("yuzin_orb").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_overlay_controls_bar").assertIsDisplayed()

        // Medium Dark
        composeRule.runOnUiThread {
            widthState.value = 700.dp
            themeState.value = "DARK"
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_mode_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_overlay_transcript_card").assertIsDisplayed()

        // Expanded Dark side-by-side
        composeRule.runOnUiThread { widthState.value = 960.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_mode_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("yuzin_orb").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_overlay_assistant_preview_card").assertIsDisplayed()
    }

    @Test
    fun `05 voice turn lifecycle Listening partial live transcript Stop Listening Processing and single session submit`() = runBlocking<Unit> {
        val vm = newViewModel()
        val (recognizer, _) = installFakeVoiceAndGemini(vm, replyText = "Quantum tunneling lets particles pass barriers.")
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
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

        composeRule.runOnUiThread { vm.openVoiceOverlay() }
        composeRule.waitForIdle()

        // Start Listening
        composeRule.onNodeWithTag("voice_overlay_start_listening_btn").performClick()
        drainMain()
        composeRule.waitForIdle()
        assertEquals(OrbState.INITIALIZING, vm.orbState.value)
        composeRule.onNodeWithTag("yuzin_orb").assert(hasStateDescription("Initializing"))

        // Ready for speech + RMS + live partial transcript
        recognizer.lastListener!!.onReadyForSpeech(Bundle())
        recognizer.lastListener!!.onRmsChanged(6.2f)
        recognizer.lastListener!!.onPartialResults(resultsBundle("What is quantum"))
        drainMain()
        composeRule.waitForIdle()

        assertEquals(OrbState.LISTENING, vm.orbState.value)
        composeRule.onNodeWithTag("voice_overlay_transcript_text").assertTextContains("What is quantum")
        composeRule.onNodeWithTag("voice_overlay_stop_listening_btn").assertIsDisplayed()

        // Tap Stop Listening -> calls recognizer.stopListening() -> onEndOfSpeech() -> Processing
        composeRule.onNodeWithTag("voice_overlay_stop_listening_btn").performClick()
        drainMain()
        assertEquals(1, recognizer.stopCount)
        recognizer.lastListener!!.onEndOfSpeech()
        drainMain()
        composeRule.waitForIdle()
        assertEquals(OrbState.PROCESSING, vm.orbState.value)

        // Final results -> submits ONCE to shared ChatScreen session and previews assistant reply
        val sessionBefore = vm.currentSessionId.value
        recognizer.lastListener!!.onResults(resultsBundle("What is quantum tunneling?"))
        awaitCondition { vm.messages.value.count { it.sender == "yuzin" } >= 1 }
        composeRule.waitForIdle()

        assertEquals(sessionBefore, vm.currentSessionId.value)
        assertEquals(1, vm.messages.value.count { it.sender == "user" && it.text == "What is quantum tunneling?" })
        composeRule.onNodeWithTag("voice_overlay_assistant_preview_text")
            .assertTextContains("Quantum tunneling lets particles pass barriers.")
    }

    @Test
    fun `06 speaking state and interruption via Stop Speech and orb tap halt TTS cleanly`() = runBlocking<Unit> {
        val vm = newViewModel()
        val (_, ttsAdapter) = installFakeVoiceAndGemini(vm, replyText = "Here is a spoken weather briefing.")
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                VoiceModeOverlay(
                    viewModel = vm,
                    onClose = { vm.closeVoiceOverlay() }
                )
            }
        }
        composeRule.waitForIdle()

        vm.replaySpeech("Here is a spoken weather briefing.")
        drainMain()
        assertEquals(1, ttsAdapter.spokenTexts.size)
        val utteranceId = ttsAdapter.spokenTexts.first().first
        ttsAdapter.progressListener!!.onStart(utteranceId)
        drainMain()
        composeRule.waitForIdle()

        assertTrue(vm.isSpeaking.value)
        assertEquals(OrbState.SPEAKING, vm.orbState.value)
        composeRule.onNodeWithTag("voice_overlay_stop_speaking_btn").assertIsDisplayed().performClick()
        drainMain()
        composeRule.waitForIdle()

        assertFalse(vm.isSpeaking.value)
        assertEquals(OrbState.IDLE, vm.orbState.value)
        assertTrue(ttsAdapter.stopCount >= 1)

        // Also test interrupting by tapping YuzinOrb directly during SPEAKING
        vm.replaySpeech("Second spoken reply.")
        drainMain()
        val secondId = ttsAdapter.spokenTexts.last().first
        ttsAdapter.progressListener!!.onStart(secondId)
        drainMain()
        composeRule.waitForIdle()
        assertTrue(vm.isSpeaking.value)

        composeRule.onNodeWithTag("yuzin_orb").performClick()
        drainMain()
        composeRule.waitForIdle()
        assertFalse(vm.isSpeaking.value)
    }

    @Test
    fun `07 cancel active voice capture transitions to CANCELLED and ignores stale results`() = runBlocking<Unit> {
        val vm = newViewModel()
        val (recognizer, _) = installFakeVoiceAndGemini(vm)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT", reducedMotionOverride = true) {
                VoiceModeOverlay(
                    viewModel = vm,
                    onClose = { vm.closeVoiceOverlay() }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("voice_overlay_start_listening_btn").performClick()
        drainMain()
        val listener = recognizer.lastListener!!
        listener.onReadyForSpeech(Bundle())
        listener.onPartialResults(resultsBundle("unfinished thought"))
        drainMain()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("voice_overlay_cancel_btn").assertIsDisplayed().performClick()
        drainMain()
        composeRule.waitForIdle()

        assertEquals(OrbState.CANCELLED, vm.orbState.value)
        assertEquals(1, recognizer.cancelCount)
        composeRule.onNodeWithTag("yuzin_orb").assert(hasStateDescription("Cancelled"))

        // Late stale result must never submit a user message
        listener.onResults(resultsBundle("unfinished thought"))
        drainMain(200L)
        assertTrue(vm.messages.value.none { it.text.contains("unfinished thought") })
    }

    @Test
    fun `08 mute voice output toggle disables auto-speak and stops active speech`() = runBlocking<Unit> {
        val vm = newViewModel()
        val (_, ttsAdapter) = installFakeVoiceAndGemini(vm, replyText = "Quiet reply when muted.")
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                VoiceModeOverlay(
                    viewModel = vm,
                    onClose = { vm.closeVoiceOverlay() }
                )
            }
        }
        composeRule.waitForIdle()

        // Toggle mute ON
        composeRule.onNodeWithTag("voice_overlay_mute_output_btn").performClick()
        awaitCondition { !vm.userProfile.value.autoSpeakResponse }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_overlay_mute_output_btn").assertTextContains("Muted")

        val spokenBefore = ttsAdapter.spokenTexts.size
        vm.sendMessage("Test silent mode inside overlay", fromVoice = true)
        awaitCondition { vm.messages.value.any { it.sender == "yuzin" } }
        drainMain()
        assertEquals("Muted voice output must prevent auto-speak", spokenBefore, ttsAdapter.spokenTexts.size)

        // Toggle mute OFF (Voice On)
        composeRule.onNodeWithTag("voice_overlay_mute_output_btn").performClick()
        awaitCondition { vm.userProfile.value.autoSpeakResponse }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_overlay_mute_output_btn").assertTextContains("Voice On")
    }

    @Test
    fun `09 recoverable recognition error enters ERROR state and Retry restarts listening cleanly`() = runBlocking<Unit> {
        val vm = newViewModel()
        val (recognizer, _) = installFakeVoiceAndGemini(vm)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                VoiceModeOverlay(
                    viewModel = vm,
                    onClose = { vm.closeVoiceOverlay() }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("voice_overlay_start_listening_btn").performClick()
        drainMain()
        recognizer.lastListener!!.onError(SpeechRecognizer.ERROR_NETWORK)
        drainMain()
        composeRule.waitForIdle()

        assertEquals(OrbState.ERROR, vm.orbState.value)
        composeRule.onNodeWithTag("voice_overlay_error_card").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_overlay_retry_btn").assertIsDisplayed().performClick()
        drainMain()
        composeRule.waitForIdle()

        assertEquals(2, recognizer.createCount)
        assertEquals(OrbState.INITIALIZING, vm.orbState.value)
    }

    @Test
    fun `10 permission denial and permanent denial surface RequestingPermission error and Open Settings CTA`() = runBlocking<Unit> {
        val vm = newViewModel()
        installFakeVoiceAndGemini(vm, permissionGranted = false)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                VoiceModeOverlay(
                    viewModel = vm,
                    onClose = { vm.closeVoiceOverlay() }
                )
            }
        }
        composeRule.waitForIdle()

        // Requesting permission transition
        vm.onMicrophonePermissionRequested()
        drainMain()
        composeRule.waitForIdle()
        assertEquals(OrbState.REQUESTING_PERMISSION, vm.orbState.value)
        composeRule.onNodeWithTag("yuzin_orb").assert(hasStateDescription("Requesting permission"))

        // Permanent denial
        vm.onMicrophonePermissionResult(granted = false, shouldShowRationale = false)
        drainMain()
        composeRule.waitForIdle()

        assertEquals(OrbState.ERROR, vm.orbState.value)
        composeRule.onNodeWithTag("voice_overlay_error_card").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_overlay_open_settings_btn").assertIsDisplayed()
    }

    @Test
    fun `11 overlay state and active listening session survive configuration resize without duplication`() = runBlocking<Unit> {
        val vm = newViewModel()
        val (recognizer, _) = installFakeVoiceAndGemini(vm)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        val widthState = mutableStateOf(390.dp)
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                Box(modifier = Modifier.width(widthState.value)) {
                    YuzinNavigationShell(viewModel = vm)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnUiThread { vm.openVoiceOverlay() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_overlay_start_listening_btn").performClick()
        drainMain()
        recognizer.lastListener!!.onReadyForSpeech(Bundle())
        recognizer.lastListener!!.onPartialResults(resultsBundle("Remember my appointment"))
        drainMain()
        composeRule.waitForIdle()

        val initialCreates = recognizer.createCount
        // Resize from Compact -> Expanded (simulating orientation / window class change)
        composeRule.runOnUiThread { widthState.value = 920.dp }
        composeRule.waitForIdle()

        assertTrue(vm.isVoiceOverlayVisible.value)
        assertEquals(OrbState.LISTENING, vm.orbState.value)
        assertEquals("Must not duplicate recognizer on resize", initialCreates, recognizer.createCount)
        composeRule.onNodeWithTag("voice_overlay_transcript_text").assertTextContains("Remember my appointment")
    }

    @Test
    fun `12 large font scales 1_5x and 2_0x preserve 48dp targets and visibility with reduced motion`() = runBlocking<Unit> {
        val vm = newViewModel()
        installFakeVoiceAndGemini(vm)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        val fontScaleState = mutableStateOf(1.5f)
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScaleState.value)
            ) {
                MyApplicationTheme(themeMode = "LIGHT", reducedMotionOverride = true) {
                    VoiceModeOverlay(
                        viewModel = vm,
                        onClose = { vm.closeVoiceOverlay() }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val minPx = with(composeRule.density) { 48.dp.toPx() } - 0.5f
        listOf(
            "voice_overlay_close_btn",
            "yuzin_orb",
            "voice_overlay_start_listening_btn",
            "voice_overlay_mute_output_btn",
            "voice_overlay_return_chat_btn"
        ).forEach { tag ->
            val node = composeRule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
            assertTrue("Expected $tag width >= 48dp at 1.5x fontScale", node.touchBoundsInRoot.width >= minPx)
            assertTrue("Expected $tag height >= 48dp at 1.5x fontScale", node.touchBoundsInRoot.height >= minPx)
        }

        composeRule.runOnUiThread { fontScaleState.value = 2.0f }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_overlay_start_listening_btn").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("voice_overlay_mute_output_btn").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("voice_overlay_return_chat_btn").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `13 closing overlay cancels in-flight mic capture cleanly while preserving session history`() = runBlocking<Unit> {
        val vm = newViewModel()
        val (recognizer, _) = installFakeVoiceAndGemini(vm)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        vm.sendMessage("Existing note")
        awaitCondition { vm.messages.value.size >= 2 }

        vm.openVoiceOverlay()
        vm.startVoiceInput()
        awaitCondition { recognizer.lastListener != null }
        recognizer.lastListener!!.onReadyForSpeech(Bundle())
        drainMain()
        assertEquals(OrbState.LISTENING, vm.orbState.value)

        vm.closeVoiceOverlay()
        drainMain()
        assertFalse(vm.isVoiceOverlayVisible.value)
        assertEquals(1, recognizer.cancelCount)
        assertTrue(vm.messages.value.any { it.text == "Existing note" })
    }
}
