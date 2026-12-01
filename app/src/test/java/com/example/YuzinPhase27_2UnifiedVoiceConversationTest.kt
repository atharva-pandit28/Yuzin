package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.UserProfile
import com.example.domain.speech.ConversationInputChannel
import com.example.domain.speech.ConversationInputNormalizer
import com.example.domain.speech.RecognitionProviderInfo
import com.example.domain.speech.RecognizerBackendMode
import com.example.domain.speech.RecognizerHandle
import com.example.domain.speech.SpeechRecognitionService
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.SpeechRecognizerAdapter
import com.example.domain.speech.TextToSpeechService
import com.example.domain.speech.TtsEngineAdapter
import com.example.domain.speech.TtsEngineMode
import com.example.domain.speech.UnifiedConversationTurnPhase
import com.example.domain.speech.VoicePipelineState
import com.example.domain.wake.WakePhraseManager
import com.example.ui.screens.ChatScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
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
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase27_2UnifiedVoiceConversationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        WakePhraseManager.resetForTest(app)
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            executor.submit { AppDatabase.getInstance(app).clearAllTables() }.get()
        } finally {
            executor.shutdown()
        }
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { vm ->
            try {
                vm.cancelForTest()
                vm.speechService.shutdown()
                vm.ttsService.shutdown()
            } catch (_: Exception) {}
        }
        createdViewModels.clear()
        WakePhraseManager.resetForTest(app)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun drainMain(advanceMs: Long = 0L) {
        if (advanceMs > 0L) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(advanceMs))
        } else {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun waitUntil(
        timeoutMs: Long = 6000L,
        message: () -> String = { "Condition timed out after ${timeoutMs}ms" },
        condition: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            drainMain(50L)
            if (condition()) return
            Thread.sleep(20L)
        }
        drainMain()
        assertTrue(message(), condition())
    }

    private class FakeRecognizerAdapter(
        var permissionGranted: Boolean = true,
        var systemAvailable: Boolean = true
    ) : SpeechRecognizerAdapter {
        var lastListener: RecognitionListener? = null
        var createCount = 0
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
                override fun stopListening() {}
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
        val spokenCalls = mutableListOf<Triple<String, Int, String>>() // (utteranceId, queueMode, text)
        var lastSetLanguage: Locale? = null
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
        override fun setLanguage(locale: Locale): Int {
            lastSetLanguage = locale
            return isLanguageAvailable(locale)
        }
        override fun getVoices(): Set<Voice> = emptySet()
        override fun setVoice(voice: Voice?) = TextToSpeech.SUCCESS
        override fun setSpeechRate(rate: Float) = TextToSpeech.SUCCESS
        override fun setPitch(pitch: Float) = TextToSpeech.SUCCESS
        override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
            activeSpeaking = true
            spokenCalls.add(Triple(utteranceId, queueMode, text.toString()))
            return TextToSpeech.SUCCESS
        }
        override fun isSpeaking() = activeSpeaking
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

    @Test
    fun test01_unifiedTypedAndVoiceShareSessionHistoryAndTurnState() = runBlocking {
        val recognizer = FakeRecognizerAdapter()
        val speechService = SpeechRecognitionService(app, recognizer)
        var ttsAdapter: FakeTtsAdapter? = null
        val ttsService = TextToSpeechService(app) { _, l ->
            FakeTtsAdapter(l).also { ttsAdapter = it }
        }
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        ttsAdapter!!.triggerReady()
        drainMain()

        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(speechService, ttsService)
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        val sessionId = vm.currentSessionId.value

        // Turn 1: Typed message
        vm.sendMessage("What is photosynthesis?")
        waitUntil { vm.messages.value.count { it.sender == "yuzin" } == 1 }
        assertEquals(ConversationInputChannel.TEXT, vm.voiceConversationUiState.value.lastInputChannel)
        val turnAfterText = vm.voiceConversationUiState.value.activeTurnId
        assertTrue(turnAfterText >= 1L)

        // Turn 2: Voice message in the exact same session
        vm.startVoiceInput()
        drainMain()
        recognizer.lastListener!!.onReadyForSpeech(Bundle())
        assertEquals(UnifiedConversationTurnPhase.LISTENING, vm.voiceConversationUiState.value.turnPhase)

        recognizer.lastListener!!.onResults(resultsBundle("Give me a quick summary"))
        waitUntil { vm.messages.value.count { it.sender == "yuzin" } == 2 }

        assertEquals(sessionId, vm.currentSessionId.value)
        assertEquals(ConversationInputChannel.VOICE, vm.voiceConversationUiState.value.lastInputChannel)
        assertTrue(vm.voiceConversationUiState.value.activeTurnId > turnAfterText)
        assertEquals(4, vm.messages.value.size)
        assertEquals("user", vm.messages.value[0].sender)
        assertEquals("yuzin", vm.messages.value[1].sender)
        assertEquals("user", vm.messages.value[2].sender)
        assertEquals("Give me a quick summary", vm.messages.value[2].text)
        assertEquals("yuzin", vm.messages.value[3].sender)
    }

    @Test
    fun test02_inputNormalizationPreservesDevanagariAndIgnoresEmptyInput() {
        assertEquals("", ConversationInputNormalizer.normalize("   \n\t  \u200B\uFEFF "))
        assertEquals("Hello\n\nWorld", ConversationInputNormalizer.normalize("  Hello \t \n\n\n\n World  ", fromVoice = false))
        assertEquals("Hello World", ConversationInputNormalizer.normalize("  Hello \n World \u200B ", fromVoice = true))

        val hindiConjunct = "नमस्ते   यूज़िन\u200D कृपया\u200C मदद करें"
        val normalizedHindi = ConversationInputNormalizer.normalize(hindiConjunct, fromVoice = true)
        assertEquals("नमस्ते यूज़िन\u200D कृपया\u200C मदद करें", normalizedHindi)
    }

    @Test
    fun test03_voiceTranscriptSubmittedExactlyOnceAndRapidDuplicateSuppressed() = runBlocking {
        val recognizer = FakeRecognizerAdapter()
        val speechService = SpeechRecognitionService(app, recognizer)
        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(speechService, vm.ttsService)
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        vm.startVoiceInput()
        drainMain()
        recognizer.lastListener!!.onReadyForSpeech(Bundle())
        recognizer.lastListener!!.onResults(resultsBundle("Set a focus goal"))
        waitUntil { vm.messages.value.count { it.sender == "user" } == 1 }

        // Rapid duplicate voice recognition within 3s should be ignored
        vm.startVoiceInput()
        drainMain()
        recognizer.lastListener!!.onReadyForSpeech(Bundle())
        recognizer.lastListener!!.onResults(resultsBundle("Set a focus goal"))
        drainMain(200L)

        assertEquals(1, vm.messages.value.count { it.sender == "user" })
    }

    @Test
    fun test04_ttsSanitizesCitationsMarkdownAndPlaysLongResponsesInOrderedChunks() {
        var adapter: FakeTtsAdapter? = null
        val ttsService = TextToSpeechService(app) { _, l ->
            FakeTtsAdapter(l).also { adapter = it }
        }
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        adapter!!.triggerReady()
        drainMain()

        val rawMarkdown = """
            ### Quick Summary
            > Water boils at 100°C [1] and saves 45% energy [Source 2].
            Check https://example.com or www.example.org vs. older guides, approx. ₹500 cost 【3】.
            - Use **clean** syntax & `inlineCode` ~~ignored~~.
        """.trimIndent()

        val speechText = ttsService.cleanTextForSpeech(rawMarkdown)
        assertFalse(speechText.contains("[1]"))
        assertFalse(speechText.contains("[Source 2]"))
        assertFalse(speechText.contains("【3】"))
        assertFalse(speechText.contains("https://"))
        assertFalse(speechText.contains("www.example.org"))
        assertFalse(speechText.contains("**"))
        assertFalse(speechText.contains("~~"))
        assertTrue(speechText.contains("100 degrees Celsius"))
        assertTrue(speechText.contains("45 percent"))
        assertTrue(speechText.contains("versus"))
        assertTrue(speechText.contains("approximately"))
        assertTrue(speechText.contains("500 rupees"))

        // Long multi-sentence response (> 320 chars) triggers ordered multi-chunk playback
        val longReply = buildString {
            repeat(5) { idx ->
                append("Sentence number ${idx + 1} explains an important detail clearly so it exceeds the per-chunk character limit cleanly. ")
            }
        }
        var starts = 0
        var dones = 0
        ttsService.speak(
            text = longReply,
            languageCode = "English",
            onStart = { starts++ },
            onDone = { dones++ }
        )
        drainMain()

        val chunkCount = ttsService.playbackTelemetry.value.chunkCount
        assertTrue("Expected > 1 chunk for long text, got $chunkCount", chunkCount > 1)
        assertEquals(1, adapter!!.spokenCalls.size)
        assertEquals(TextToSpeech.QUEUE_FLUSH, adapter!!.spokenCalls[0].second)

        val firstId = adapter!!.spokenCalls[0].first
        adapter!!.progressListener!!.onStart(firstId)
        assertEquals(1, starts)
        assertEquals(0, dones)

        // Complete chunk 0 -> queues chunk 1 via QUEUE_ADD
        adapter!!.progressListener!!.onDone(firstId)
        drainMain()
        assertEquals(2, adapter!!.spokenCalls.size)
        assertEquals(TextToSpeech.QUEUE_ADD, adapter!!.spokenCalls[1].second)
        assertEquals(0, dones)
        assertTrue(ttsService.isSpeaking.value)

        // Complete all remaining chunks
        var processed = 1
        while (processed < chunkCount) {
            val nextId = adapter!!.spokenCalls[processed].first
            adapter!!.progressListener!!.onStart(nextId)
            adapter!!.progressListener!!.onDone(nextId)
            drainMain()
            processed++
        }

        assertEquals(1, starts)
        assertEquals(1, dones)
        assertFalse(ttsService.isSpeaking.value)
        assertEquals("COMPLETED", ttsService.playbackTelemetry.value.lastOutcome)
        assertEquals("ABANDONED", ttsService.audioFocusState.value)
        ttsService.shutdown()
    }

    @Test
    fun test05_staleUtteranceCallbacksCannotClearActiveSpeechOrFocus() {
        var adapter: FakeTtsAdapter? = null
        val ttsService = TextToSpeechService(app) { _, l ->
            FakeTtsAdapter(l).also { adapter = it }
        }
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        adapter!!.triggerReady()
        drainMain()

        ttsService.speak("First utterance", languageCode = "English")
        drainMain()
        val idA = adapter!!.spokenCalls[0].first
        adapter!!.progressListener!!.onStart(idA)
        assertTrue(ttsService.isSpeaking.value)

        // Interrupt immediately with second utterance
        var bDone = false
        ttsService.speak("Second utterance", languageCode = "English", onDone = { bDone = true })
        drainMain()
        val idB = adapter!!.spokenCalls[1].first
        adapter!!.progressListener!!.onStart(idB)

        // Late stale callbacks for idA arrive asynchronously
        adapter!!.progressListener!!.onDone(idA)
        adapter!!.progressListener!!.onError(idA, TextToSpeech.ERROR_SYNTHESIS)
        drainMain()

        assertTrue("Stale onDone/onError for utterance A must not silence utterance B", ttsService.isSpeaking.value)
        assertEquals("SPEECH_TRANSIENT_FOCUS", ttsService.audioFocusState.value)
        assertFalse(bDone)

        // Active utterance B completes cleanly
        adapter!!.progressListener!!.onDone(idB)
        drainMain()
        assertFalse(ttsService.isSpeaking.value)
        assertTrue(bDone)
        assertEquals("ABANDONED", ttsService.audioFocusState.value)
        ttsService.shutdown()
    }

    @Test
    fun test06_dedupeKeyBlocksDuplicateAutoSpeakWhileManualReplayAlwaysSpeaks() {
        var adapter: FakeTtsAdapter? = null
        val ttsService = TextToSpeechService(app) { _, l ->
            FakeTtsAdapter(l).also { adapter = it }
        }
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        adapter!!.triggerReady()
        drainMain()

        ttsService.speak("Auto spoken reply", dedupeKey = "turn_1")
        drainMain()
        assertEquals(1, adapter!!.spokenCalls.size)

        // Duplicate auto-speak with same dedupeKey within 4s is ignored
        ttsService.speak("Auto spoken reply", dedupeKey = "turn_1")
        drainMain()
        assertEquals(1, adapter!!.spokenCalls.size)

        // Manual replay (dedupeKey = null) always speaks even immediately
        ttsService.speak("Auto spoken reply", dedupeKey = null)
        drainMain()
        assertEquals(2, adapter!!.spokenCalls.size)
        ttsService.shutdown()
    }

    @Test
    fun test07_interruptionStopsTtsAndTypedMessageCancelsListening() = runBlocking {
        val recognizer = FakeRecognizerAdapter()
        val speechService = SpeechRecognitionService(app, recognizer)
        var ttsAdapter: FakeTtsAdapter? = null
        val ttsService = TextToSpeechService(app) { _, l ->
            FakeTtsAdapter(l).also { ttsAdapter = it }
        }
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        ttsAdapter!!.triggerReady()
        drainMain()

        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(speechService, ttsService)
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        // 1. User taps mic while TTS is active -> stops TTS immediately
        vm.replaySpeech("Long response playing out loud.")
        drainMain()
        assertTrue(vm.isSpeaking.value)

        vm.startVoiceInput()
        drainMain(200L)
        assertFalse(vm.isSpeaking.value)
        assertEquals(VoicePipelineState.INITIALIZING, vm.voiceState.value)

        // 2. User submits typed message while mic is listening -> cancels mic capture cleanly
        recognizer.lastListener!!.onReadyForSpeech(Bundle())
        assertEquals(VoicePipelineState.LISTENING, vm.voiceState.value)
        vm.sendMessage("Actually I typed this instead")
        drainMain()
        assertEquals(VoicePipelineState.IDLE, vm.voiceState.value)
        waitUntil { vm.messages.value.any { it.sender == "user" && it.text == "Actually I typed this instead" } }
    }

    @Test
    fun test08_becomingNoisyBroadcastStopsTtsAndUpdatesTelemetry() {
        var adapter: FakeTtsAdapter? = null
        val ttsService = TextToSpeechService(app) { _, l ->
            FakeTtsAdapter(l).also { adapter = it }
        }
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        adapter!!.triggerReady()
        drainMain()

        ttsService.speak("Playing over headphones")
        drainMain()
        assertTrue(ttsService.isSpeaking.value)

        app.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        drainMain()

        assertFalse(ttsService.isSpeaking.value)
        assertTrue(ttsService.playbackTelemetry.value.wasInterrupted)
        assertEquals("INTERRUPTED", ttsService.playbackTelemetry.value.lastOutcome)
        assertEquals("ABANDONED", ttsService.audioFocusState.value)
        ttsService.shutdown()
    }

    @Test
    fun test09_recognitionErrorTransitionsToErrorAndRecoversOnRetryToIdle() = runBlocking {
        val recognizer = FakeRecognizerAdapter()
        val speechService = SpeechRecognitionService(app, recognizer)
        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(speechService, vm.ttsService)
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        vm.startVoiceInput()
        drainMain()
        recognizer.lastListener!!.onReadyForSpeech(Bundle())
        recognizer.lastListener!!.onError(SpeechRecognizer.ERROR_NO_MATCH)
        drainMain()

        assertEquals(UnifiedConversationTurnPhase.ERROR, vm.voiceConversationUiState.value.turnPhase)
        assertTrue(vm.voiceConversationUiState.value.canRetryVoice)

        // Retry succeeds cleanly and returns turn phase to IDLE
        vm.startVoiceInput()
        drainMain()
        recognizer.lastListener!!.onReadyForSpeech(Bundle())
        recognizer.lastListener!!.onResults(resultsBundle("Recovered question"))
        waitUntil(
            message = {
                "Timed out waiting for recovery: user=${vm.messages.value.any { it.text == "Recovered question" }}, " +
                    "yuzin=${vm.messages.value.any { it.sender == "yuzin" }}, " +
                    "vmVoice=${vm.voiceState.value}, svcVoice=${speechService.voiceState.value}, " +
                    "svcState=${speechService.state.value}, vmSpeech=${vm.speechState.value}, " +
                    "phase=${vm.voiceConversationUiState.value.turnPhase}, thinking=${vm.isThinking.value}"
            }
        ) {
            vm.messages.value.any { it.text == "Recovered question" } &&
                vm.messages.value.any { it.sender == "yuzin" } &&
                vm.voiceState.value == VoicePipelineState.IDLE &&
                vm.voiceConversationUiState.value.turnPhase == UnifiedConversationTurnPhase.IDLE
        }

        assertEquals(VoicePipelineState.IDLE, vm.voiceState.value)
        assertEquals(UnifiedConversationTurnPhase.IDLE, vm.voiceConversationUiState.value.turnPhase)
    }

    @Test
    fun test10_hindiEnglishAndHinglishLocaleSelection() {
        var adapter: FakeTtsAdapter? = null
        val ttsService = TextToSpeechService(app) { _, l ->
            FakeTtsAdapter(l).also { adapter = it }
        }
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        adapter!!.triggerReady()
        drainMain()

        assertEquals("hi-IN", ttsService.resolveOptimalLocale("नमस्ते दोस्त", "English").toLanguageTag())
        assertEquals("hi-IN", ttsService.resolveOptimalLocale("Hello", "Hindi").toLanguageTag())
        assertEquals("en-IN", ttsService.resolveOptimalLocale("Kal subah 8 baje remind karna", "Hinglish").toLanguageTag())
        assertEquals("en-IN", ttsService.resolveOptimalLocale("Good morning", "English").toLanguageTag())

        ttsService.speak("नमस्ते दुनिया", languageCode = "Hindi")
        drainMain()
        assertEquals("hi-IN", ttsService.playbackTelemetry.value.lastLocale)
        ttsService.shutdown()
    }

    @Test
    fun test11_safeDiagnosticsIncludesTtsTelemetryAndRedactsTranscripts() = runBlocking {
        val recognizer = FakeRecognizerAdapter()
        val speechService = SpeechRecognitionService(app, recognizer)
        var ttsAdapter: FakeTtsAdapter? = null
        val ttsService = TextToSpeechService(app) { _, l ->
            FakeTtsAdapter(l).also { ttsAdapter = it }
        }
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        ttsAdapter!!.triggerReady()
        drainMain()

        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(speechService, ttsService)
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        val privateTranscript = "Confidential medical appointment at 5pm"
        vm.startVoiceInput()
        drainMain()
        recognizer.lastListener!!.onReadyForSpeech(Bundle())
        recognizer.lastListener!!.onResults(resultsBundle(privateTranscript))
        waitUntil { vm.messages.value.any { it.text == privateTranscript } }

        vm.replaySpeech("Private assistant spoken reply about appointment")
        drainMain()
        val spokenId = ttsAdapter!!.spokenCalls.last().first
        ttsAdapter!!.progressListener!!.onStart(spokenId)
        ttsAdapter!!.progressListener!!.onDone(spokenId)
        drainMain()

        val report = vm.buildSafeDiagnosticsReport()
        assertTrue(report.contains("TTS Playback Telemetry: Outcome=COMPLETED"))
        assertTrue(report.contains("Locale=en-IN"))
        assertFalse("Diagnostics must never contain transcript text", report.contains(privateTranscript))
        assertFalse("Diagnostics must never contain reply text", report.contains("Private assistant spoken reply"))
    }

    @Test
    fun test12_composeChatScreenSupportsVisibleReplyStopSpeakingPreviewEditAnd48dpTargets(): Unit = runBlocking {
        val recognizer = FakeRecognizerAdapter()
        val speechService = SpeechRecognitionService(app, recognizer)
        var ttsAdapter: FakeTtsAdapter? = null
        val ttsService = TextToSpeechService(app) { _, l ->
            FakeTtsAdapter(l).also { ttsAdapter = it }
        }
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        ttsAdapter!!.triggerReady()
        drainMain()

        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(speechService, ttsService)
        waitUntil { vm.currentSessionId.value.isNotBlank() }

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

        // Submit voice message -> assistant message visible while speaking banner is displayed
        vm.updateProfile(UserProfile(spokenResponseEnabled = true, autoSpeakResponse = true))
        vm.startVoiceInput()
        drainMain()
        recognizer.lastListener!!.onReadyForSpeech(Bundle())
        recognizer.lastListener!!.onResults(resultsBundle("Check unified UI"))
        waitUntil { vm.messages.value.count { it.sender == "yuzin" } >= 1 }
        drainMain()
        composeRule.waitForIdle()

        // Recognized transcript preview with accessible Edit and Dismiss controls
        composeRule.onNodeWithTag("recognized_transcript_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("dismiss_recognized_preview_btn")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        // Speaking banner visible & >= 48dp touch target, while transcript list stays visible
        composeRule.onNodeWithTag("stop_speaking_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        drainMain()
        composeRule.waitForIdle()
        assertFalse(vm.isSpeaking.value)

        // Edit recognized transcript moves text into composer cleanly
        composeRule.onNodeWithTag("edit_recognized_transcript_btn").performClick()
        drainMain()
        assertEquals("Check unified UI", vm.composerText.value)
        composeRule.onNodeWithTag("chat_text_input").assertTextContains("Check unified UI")
    }
}
