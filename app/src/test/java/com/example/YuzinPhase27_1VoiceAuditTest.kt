package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.UserProfile
import com.example.domain.speech.RecognitionProviderInfo
import com.example.domain.speech.RecognizerBackendMode
import com.example.domain.speech.RecognizerHandle
import com.example.domain.speech.SpeechRecognitionService
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.SpeechRecognizerAdapter
import com.example.domain.speech.TextToSpeechService
import com.example.domain.speech.TtsEngineAdapter
import com.example.domain.speech.TtsEngineMode
import com.example.domain.speech.VoicePipelineState
import com.example.domain.wake.WakePhraseManager
import com.example.domain.wake.WakePhraseService
import com.example.domain.wake.WakeServiceStatus
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.TestButtonPhase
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
class YuzinPhase27_1VoiceAuditTest {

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

    private fun waitUntil(timeoutMs: Long = 5000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            drainMain(50L)
            if (condition()) return
            Thread.sleep(20L)
        }
        drainMain()
        assertTrue("Condition timed out after ${timeoutMs}ms", condition())
    }

    private class AuditRecognizerAdapter(
        var systemAvailable: Boolean = true,
        var onDeviceAvailable: Boolean = false,
        var permissionGranted: Boolean = true,
        var explicitComp: ComponentName? = ComponentName("com.google.android.googlequicksearchbox", "GoogleSpeechService")
    ) : SpeechRecognizerAdapter {
        var lastListener: RecognitionListener? = null
        val createdModes = mutableListOf<RecognizerBackendMode>()
        val startedIntents = mutableListOf<Intent>()
        var createCount = 0
        var activeHandleCount = 0
        var maxConcurrentHandles = 0
        var destroyCalls = 0
        var cancelCalls = 0

        override fun isRecognitionAvailable(): Boolean = systemAvailable
        override fun isOnDeviceRecognitionAvailable(): Boolean = onDeviceAvailable
        override fun hasRecordAudioPermission(): Boolean = permissionGranted
        override fun resolveExplicitComponent(): ComponentName? = explicitComp

        override fun resolveProviderInfo(): RecognitionProviderInfo = RecognitionProviderInfo(
            isRecognitionAvailable = systemAvailable || explicitComp != null,
            isOnDeviceAvailable = onDeviceAvailable,
            selectedBackendMode = if (systemAvailable) RecognizerBackendMode.SYSTEM_DEFAULT else RecognizerBackendMode.ON_DEVICE,
            providerPackage = explicitComp?.packageName ?: if (systemAvailable) "system_default" else "NONE",
            discoveredProvidersCount = if (explicitComp != null || systemAvailable) 1 else 0
        )

        override fun createRecognizer(listener: RecognitionListener): RecognizerHandle {
            return createRecognizer(listener, RecognizerBackendMode.SYSTEM_DEFAULT, null)
        }

        override fun createRecognizer(
            listener: RecognitionListener,
            mode: RecognizerBackendMode,
            explicitComponent: ComponentName?
        ): RecognizerHandle {
            createCount++
            activeHandleCount++
            if (activeHandleCount > maxConcurrentHandles) {
                maxConcurrentHandles = activeHandleCount
            }
            createdModes.add(mode)
            lastListener = listener
            return object : RecognizerHandle {
                private var destroyed = false
                override fun startListening(intent: Intent) {
                    startedIntents.add(intent)
                }
                override fun stopListening() {}
                override fun cancel() {
                    cancelCalls++
                }
                override fun destroy() {
                    destroyCalls++
                    if (!destroyed) {
                        destroyed = true
                        activeHandleCount = (activeHandleCount - 1).coerceAtLeast(0)
                    }
                }
            }
        }
    }

    private class AuditTtsAdapter(
        private val listener: TextToSpeech.OnInitListener
    ) : TtsEngineAdapter {
        var progressListener: UtteranceProgressListener? = null
        var activeSpeaking = false
        var stopCalls = 0
        val spokenTexts = mutableListOf<Pair<String, String>>()

        fun triggerReady() {
            listener.onInit(TextToSpeech.SUCCESS)
        }

        override fun setAudioAttributes(attributes: AudioAttributes) = TextToSpeech.SUCCESS
        override fun setOnUtteranceProgressListener(listener: UtteranceProgressListener): Int {
            progressListener = listener
            return TextToSpeech.SUCCESS
        }
        override fun isLanguageAvailable(locale: Locale) = TextToSpeech.LANG_COUNTRY_AVAILABLE
        override fun setLanguage(locale: Locale) = TextToSpeech.LANG_COUNTRY_AVAILABLE
        override fun getVoices(): Set<Voice> = emptySet()
        override fun setVoice(voice: Voice?) = TextToSpeech.SUCCESS
        override fun setSpeechRate(rate: Float) = TextToSpeech.SUCCESS
        override fun setPitch(pitch: Float) = TextToSpeech.SUCCESS
        override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
            activeSpeaking = true
            spokenTexts.add(utteranceId to text.toString())
            return TextToSpeech.SUCCESS
        }
        override fun isSpeaking() = activeSpeaking
        override fun stop(): Int {
            stopCalls++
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
    fun test01_allEightVoicePipelineStatesTransitionTruthfully() {
        val adapter = AuditRecognizerAdapter()
        val service = SpeechRecognitionService(app, adapter)

        // 1. IDLE
        assertEquals(VoicePipelineState.IDLE, service.voiceState.value)

        // 2. REQUESTING_PERMISSION
        service.markRequestingPermission()
        drainMain()
        assertEquals(VoicePipelineState.REQUESTING_PERMISSION, service.voiceState.value)

        // 3. INITIALIZING (must not claim LISTENING before onReadyForSpeech)
        service.startListening("en-IN")
        drainMain()
        assertEquals(VoicePipelineState.INITIALIZING, service.voiceState.value)
        assertTrue(service.state.value is SpeechRecognitionState.Starting)

        // 4. LISTENING + Partial Results
        adapter.lastListener!!.onReadyForSpeech(Bundle())
        assertEquals(VoicePipelineState.LISTENING, service.voiceState.value)
        adapter.lastListener!!.onPartialResults(resultsBundle("Hey Yuzin explain"))
        assertEquals("Hey Yuzin explain", (service.state.value as SpeechRecognitionState.Listening).partialText)

        // 5. PROCESSING
        adapter.lastListener!!.onEndOfSpeech()
        assertEquals(VoicePipelineState.PROCESSING, service.voiceState.value)

        // 6. RESULT_RECEIVED + telemetry update
        adapter.lastListener!!.onResults(resultsBundle("Hey Yuzin explain gravity"))
        assertEquals(VoicePipelineState.RESULT_RECEIVED, service.voiceState.value)
        assertEquals(1, service.telemetry.value.successCount)
        assertNotNull(service.telemetry.value.lastSuccessTimestampMillis)
        assertEquals("com.google.android.googlequicksearchbox", service.telemetry.value.recognitionProvider)

        // 7. CANCELLED -> IDLE
        service.startListening("en-IN")
        drainMain(150L)
        adapter.lastListener!!.onReadyForSpeech(Bundle())
        service.cancelListening()
        drainMain()
        assertEquals(VoicePipelineState.CANCELLED, service.voiceState.value)
        drainMain(1300L)
        assertEquals(VoicePipelineState.IDLE, service.voiceState.value)

        // 8. ERROR (unavailable service)
        adapter.systemAvailable = false
        adapter.onDeviceAvailable = false
        adapter.explicitComp = null
        service.startListening("en-IN")
        drainMain()
        assertEquals(VoicePipelineState.ERROR, service.voiceState.value)
        assertTrue(service.telemetry.value.failureCount >= 1)

        service.shutdown()
    }

    @Test
    fun test02_unavailableNetworkFallsBackToOnDeviceAndInitWatchdogRecovers() {
        val adapter = AuditRecognizerAdapter(systemAvailable = true, onDeviceAvailable = true)
        val service = SpeechRecognitionService(app, adapter)

        // Starts in SYSTEM_DEFAULT, hits ERROR_NETWORK -> automatically falls back once to ON_DEVICE
        service.startListening("en-IN")
        drainMain()
        assertEquals(RecognizerBackendMode.SYSTEM_DEFAULT, adapter.createdModes.last())

        adapter.lastListener!!.onError(SpeechRecognizer.ERROR_NETWORK)
        drainMain(250L)
        assertEquals(2, adapter.createCount)
        assertEquals(RecognizerBackendMode.ON_DEVICE, adapter.createdModes.last())
        assertTrue(adapter.startedIntents.last().getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))

        // If onReadyForSpeech never fires -> init watchdog triggers recovery/error cleanly (never hangs!)
        drainMain(6000L)
        assertEquals(1, adapter.maxConcurrentHandles)

        // Subsequent non-onDevice session hitting init watchdog transitions to ERROR cleanly
        adapter.onDeviceAvailable = false
        service.startListening("en-IN")
        drainMain(200L)
        assertEquals(VoicePipelineState.INITIALIZING, service.voiceState.value)
        drainMain(5700L)
        assertEquals(VoicePipelineState.ERROR, service.voiceState.value)
        assertEquals(SpeechRecognizer.ERROR_CLIENT, service.telemetry.value.lastErrorCode)

        service.shutdown()
    }

    @Test
    fun test03_multilingualLocalesAndInspectBeforeSendPreserveRawTranscript() = runBlocking {
        val adapter = AuditRecognizerAdapter()
        val speechService = SpeechRecognitionService(app, adapter)
        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(speechService, vm.ttsService)
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        // Check resolved locale strings accurately
        assertEquals("en-IN", vm.resolveLanguageLocaleCode("English"))
        assertEquals("hi-IN", vm.resolveLanguageLocaleCode("Hindi"))
        assertEquals("en-IN", vm.resolveLanguageLocaleCode("Hinglish"))

        // Switch profile to Hindi and enable Inspect-before-send
        vm.selectLanguage("Hindi")
        vm.setInspectTranscriptBeforeSend(true)
        drainMain()

        vm.startVoiceInput()
        drainMain()
        assertEquals("hi-IN", adapter.startedIntents.last().getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertEquals(app.packageName, adapter.startedIntents.last().getStringExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE))

        val rawHinglish = "Kal morning 9 baje coding karna hai"
        adapter.lastListener!!.onReadyForSpeech(Bundle())
        adapter.lastListener!!.onResults(resultsBundle(rawHinglish))
        waitUntil { vm.composerText.value == rawHinglish }

        // Must preserve raw recognized words cleanly without silently rewriting/translating
        assertEquals(rawHinglish, vm.composerText.value)
        assertEquals(0, vm.messages.value.count { it.sender == "user" })
    }

    @Test
    fun test04_ttsMicAndWakeCoordinationPreventsSelfListeningAndContention() = runBlocking {
        val adapter = AuditRecognizerAdapter()
        var ttsAdapter: AuditTtsAdapter? = null
        val speechService = SpeechRecognitionService(app, adapter)
        val ttsService = TextToSpeechService(app) { _, listener ->
            AuditTtsAdapter(listener).also { ttsAdapter = it }
        }
        drainMain()
        ttsAdapter!!.triggerReady()
        drainMain()

        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(speechService, ttsService)
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        // Simulate active background wake service + active TTS playback
        WakePhraseService.isServiceRunning.set(true)
        WakePhraseManager.updateStatus(WakeServiceStatus.LISTENING)
        vm.replaySpeech("Speaking out loud right now.")
        drainMain()
        assertTrue(vm.isSpeaking.value)
        assertFalse("Wake service must be paused when TTS speaks", WakePhraseService.isServiceRunning.get())

        // User taps microphone while Yuzin is speaking -> interrupts TTS, releases AudioFocus, starts mic after settle
        vm.toggleVoiceInput()
        drainMain(200L)

        assertFalse("TTS must stop immediately on mic tap", vm.isSpeaking.value)
        assertTrue("TTS stop must be invoked", ttsAdapter!!.stopCalls >= 1)
        assertEquals("ABANDONED", ttsService.audioFocusState.value)
        assertEquals(VoicePipelineState.INITIALIZING, vm.voiceState.value)

        // When Yuzin prepares to speak while mic is listening -> mic is cancelled before speaking
        adapter.lastListener!!.onReadyForSpeech(Bundle())
        drainMain()
        assertEquals(VoicePipelineState.LISTENING, vm.voiceState.value)
        vm.replaySpeech("Interrupting mic to speak.")
        drainMain()
        assertEquals(VoicePipelineState.IDLE, vm.voiceState.value)
        assertTrue(vm.isSpeaking.value)
    }

    @Test
    fun test05_diagnosticsMicProbeAndRedactedReportIncludeTruthfulTelemetry() = runBlocking {
        val adapter = AuditRecognizerAdapter(permissionGranted = false)
        val speechService = SpeechRecognitionService(app, adapter)
        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(speechService, vm.ttsService)
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        // 1. Permission missing -> diagnostic mic probe MUST fail truthfully (never fake pass)
        vm.testSpeechRecognitionDiagnostic()
        drainMain()
        assertEquals(TestButtonPhase.ERROR, vm.micRecognitionProbeStatus.value.phase)
        assertTrue(vm.micRecognitionProbeStatus.value.message.contains("permission", ignoreCase = true))

        // 2. Grant permission & produce real recognized words -> DONE with word count and zero transcript leak
        adapter.permissionGranted = true
        vm.testSpeechRecognitionDiagnostic()
        drainMain()
        assertEquals(TestButtonPhase.REQUESTING, vm.micRecognitionProbeStatus.value.phase)

        adapter.lastListener!!.onReadyForSpeech(Bundle())
        val secretPhrase = "My private diagnostic test phrase four"
        adapter.lastListener!!.onResults(resultsBundle(secretPhrase))
        waitUntil { vm.micRecognitionProbeStatus.value.phase == TestButtonPhase.DONE }

        assertTrue(vm.micRecognitionProbeStatus.value.message.contains("6 word(s)"))
        val report = vm.buildSafeDiagnosticsReport()
        assertTrue(report.contains("Recognition Provider: com.google.android.googlequicksearchbox"))
        assertTrue(report.contains("Success=1"))
        assertFalse("Diagnostics report must NEVER expose private transcripts", report.contains(secretPhrase))
    }

    @Test
    fun test06_composeChatAndDiagnosticsVoiceUiReflectStatesAndRetry(): Unit = runBlocking {
        val adapter = AuditRecognizerAdapter(permissionGranted = true)
        val speechService = SpeechRecognitionService(app, adapter)
        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(speechService, vm.ttsService)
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

        // Start listening directly via ViewModel (avoiding Android ActivityCompat system permission dialog in unit runner)
        vm.startVoiceInput()
        drainMain()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_capture_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("cancel_voice_button").assertIsDisplayed()

        // Trigger ERROR -> Retry button renders cleanly and recovers on tap
        adapter.lastListener!!.onReadyForSpeech(Bundle())
        adapter.lastListener!!.onError(SpeechRecognizer.ERROR_AUDIO)
        drainMain()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_retry_button").assertIsDisplayed()

        // Recognized transcript preview + Edit chip loads transcript cleanly
        vm.startVoiceInput()
        drainMain()
        adapter.lastListener!!.onReadyForSpeech(Bundle())
        adapter.lastListener!!.onResults(resultsBundle("Hello Yuzin test"))
        waitUntil { vm.recognizedTranscriptPreview.value == "Hello Yuzin test" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recognized_transcript_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("edit_recognized_transcript_btn").performClick()
        drainMain()
        assertEquals("Hello Yuzin test", vm.composerText.value)
    }

    @Test
    fun test07_composeDiagnosticsScreenDisplaysMicRecognitionButton(): Unit = runBlocking {
        val adapter = AuditRecognizerAdapter(permissionGranted = true)
        val speechService = SpeechRecognitionService(app, adapter)
        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(speechService, vm.ttsService)
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                DiagnosticsScreen(viewModel = vm, onBack = {})
            }
        }

        composeRule.onNodeWithTag("diagnostics_test_mic_recognition_btn").assertIsDisplayed()
    }
}
