package com.example

import android.app.Application
import android.content.Context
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
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.UserProfile
import com.example.domain.speech.RecognizerHandle
import com.example.domain.speech.SpeechRecognitionService
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.SpeechRecognizerAdapter
import com.example.domain.speech.TextToSpeechService
import com.example.domain.speech.TtsEngineAdapter
import com.example.domain.speech.TtsEngineMode
import com.example.domain.speech.TtsInitState
import com.example.ui.components.OrbState
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinVoicePipelineTest {

    private lateinit var app: Application
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        // Clear any leftover singleton DB state off the main thread before each test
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
                vm.speechService.shutdown()
                vm.ttsService.shutdown()
            } catch (_: Exception) {}
        }
        createdViewModels.clear()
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
            drainMain()
            if (condition()) return
            Thread.sleep(25L)
        }
        drainMain()
        assertTrue("Condition timed out after ${timeoutMs}ms", condition())
    }

    private class FakeRecognizerAdapter(
        var available: Boolean = true,
        var permissionGranted: Boolean = true
    ) : SpeechRecognizerAdapter {
        var lastListener: RecognitionListener? = null
        val startedIntents = mutableListOf<Intent>()
        var createCount = 0
        var stopCalls = 0
        var cancelCalls = 0
        var destroyCalls = 0

        override fun isRecognitionAvailable(): Boolean = available
        override fun hasRecordAudioPermission(): Boolean = permissionGranted

        override fun createRecognizer(listener: RecognitionListener): RecognizerHandle {
            createCount++
            lastListener = listener
            return object : RecognizerHandle {
                override fun startListening(intent: Intent) {
                    startedIntents.add(intent)
                }

                override fun stopListening() {
                    stopCalls++
                }

                override fun cancel() {
                    cancelCalls++
                }

                override fun destroy() {
                    destroyCalls++
                }
            }
        }
    }

    private class FakeTtsEngineAdapter(
        private val initStatus: Int = TextToSpeech.SUCCESS,
        private val listener: TextToSpeech.OnInitListener,
        private val supportedLocales: Map<String, Int> = mapOf(
            "en-IN" to TextToSpeech.LANG_COUNTRY_AVAILABLE,
            "en-US" to TextToSpeech.LANG_COUNTRY_AVAILABLE,
            "hi-IN" to TextToSpeech.LANG_COUNTRY_AVAILABLE
        ),
        private val voiceSet: Set<Voice> = emptySet()
    ) : TtsEngineAdapter {
        var progressListener: UtteranceProgressListener? = null
        val operations = mutableListOf<String>()
        var spokenTexts = mutableListOf<Pair<String, String>>()
        var lastSetVoice: Voice? = null
        var lastSetLanguage: Locale? = null
        var activeSpeaking: Boolean = false
        var speakReturnCode: Int = TextToSpeech.SUCCESS
        var stopCalls: Int = 0
        var shutdownCalls: Int = 0

        fun triggerInit() {
            listener.onInit(initStatus)
        }

        override fun setAudioAttributes(attributes: AudioAttributes): Int = TextToSpeech.SUCCESS

        override fun setOnUtteranceProgressListener(listener: UtteranceProgressListener): Int {
            progressListener = listener
            return TextToSpeech.SUCCESS
        }

        override fun isLanguageAvailable(locale: Locale): Int {
            val tag = locale.toLanguageTag()
            return supportedLocales[tag]
                ?: supportedLocales[locale.language]
                ?: TextToSpeech.LANG_NOT_SUPPORTED
        }

        override fun setLanguage(locale: Locale): Int {
            lastSetLanguage = locale
            return isLanguageAvailable(locale)
        }

        override fun getVoices(): Set<Voice> = voiceSet

        override fun setVoice(voice: Voice?): Int {
            lastSetVoice = voice
            return if (voice != null) TextToSpeech.SUCCESS else TextToSpeech.ERROR
        }

        override fun setSpeechRate(rate: Float): Int = TextToSpeech.SUCCESS
        override fun setPitch(pitch: Float): Int = TextToSpeech.SUCCESS

        override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
            operations.add("speak:$utteranceId")
            if (speakReturnCode == TextToSpeech.SUCCESS) {
                activeSpeaking = true
                spokenTexts.add(utteranceId to text.toString())
            }
            return speakReturnCode
        }

        override fun isSpeaking(): Boolean = activeSpeaking

        override fun stop(): Int {
            stopCalls++
            operations.add("stop")
            activeSpeaking = false
            return TextToSpeech.SUCCESS
        }

        override fun shutdown() {
            shutdownCalls++
            activeSpeaking = false
        }

        override fun getDefaultEngine(): String = "com.example.fake.tts"
        override fun getEngines(): List<TextToSpeech.EngineInfo> = emptyList()
    }

    private fun bundleWithTranscript(vararg texts: String): Bundle {
        return Bundle().apply {
            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, ArrayList(texts.toList()))
        }
    }

    @Test
    fun testPermissionDeniedEmitsPermissionErrorAndDoesNotStartRecognizer() {
        val adapter = FakeRecognizerAdapter(permissionGranted = false)
        val service = SpeechRecognitionService(app, adapter)

        service.startListening("en-IN")
        drainMain()

        val state = service.state.value
        assertTrue("Expected permission error state, got $state", state is SpeechRecognitionState.Error)
        val err = state as SpeechRecognitionState.Error
        assertTrue(err.isPermissionError)
        assertEquals(0, adapter.createCount)
        service.shutdown()
    }

    @Test
    fun testSpeechRecognitionTruthfulStatesAndSuccessCleanup() {
        val adapter = FakeRecognizerAdapter()
        val service = SpeechRecognitionService(app, adapter)

        service.startListening("en-IN")
        drainMain()

        // Must NOT pretend to be Listening before onReadyForSpeech
        assertTrue("Expected Starting before onReadyForSpeech", service.state.value is SpeechRecognitionState.Starting)

        adapter.lastListener!!.onReadyForSpeech(Bundle())
        assertTrue(service.state.value is SpeechRecognitionState.Listening)

        adapter.lastListener!!.onPartialResults(bundleWithTranscript("Explain photosynthesis"))
        val listening = service.state.value as SpeechRecognitionState.Listening
        assertEquals("Explain photosynthesis", listening.partialText)

        adapter.lastListener!!.onEndOfSpeech()
        val processing = service.state.value
        assertTrue(processing is SpeechRecognitionState.Processing)
        assertEquals("Explain photosynthesis", (processing as SpeechRecognitionState.Processing).partialText)

        adapter.lastListener!!.onResults(bundleWithTranscript("Explain photosynthesis simply"))
        val success = service.state.value
        assertTrue(success is SpeechRecognitionState.Success)
        assertEquals("Explain photosynthesis simply", (success as SpeechRecognitionState.Success).transcript)
        assertEquals(1, adapter.destroyCalls)

        service.shutdown()
    }

    @Test
    fun testEmptyTranscriptEmitsErrorAndIsNeverSubmitted() {
        val adapter = FakeRecognizerAdapter()
        val service = SpeechRecognitionService(app, adapter)

        service.startListening("en-IN")
        drainMain()
        adapter.lastListener!!.onReadyForSpeech(Bundle())
        adapter.lastListener!!.onResults(bundleWithTranscript("   "))

        val state = service.state.value
        assertTrue("Blank transcript must produce Error, not Success", state is SpeechRecognitionState.Error)
        assertEquals(1, adapter.destroyCalls)

        service.shutdown()
    }

    @Test
    fun testSpeechRecognitionErrorAndLanguageFallbackAndRetry() {
        val adapter = FakeRecognizerAdapter()
        val service = SpeechRecognitionService(app, adapter)

        // Language unavailable (13) should automatically fall back once to en-US
        service.startListening("en-IN")
        drainMain()
        assertEquals(1, adapter.createCount)
        assertEquals("en-IN", adapter.startedIntents.last().getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))

        adapter.lastListener!!.onError(13 /* ERROR_LANGUAGE_UNAVAILABLE */)
        drainMain(200L)

        assertEquals(2, adapter.createCount)
        assertEquals("en-US", adapter.startedIntents.last().getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))

        // Real error on fallback emits Error and destroys recognizer
        adapter.lastListener!!.onError(SpeechRecognizer.ERROR_NETWORK)
        val state = service.state.value
        assertTrue(state is SpeechRecognitionState.Error)
        assertEquals(SpeechRecognizer.ERROR_NETWORK, (state as SpeechRecognitionState.Error).errorCode)
        assertEquals(2, adapter.destroyCalls)

        service.shutdown()
    }

    @Test
    fun testCancelListeningReleasesRecognizerAndIgnoresLateCallbacks() {
        val adapter = FakeRecognizerAdapter()
        val service = SpeechRecognitionService(app, adapter)

        service.startListening("en-IN")
        drainMain()
        val listener = adapter.lastListener!!
        listener.onReadyForSpeech(Bundle())
        listener.onPartialResults(bundleWithTranscript("half sentence"))

        service.cancelListening()
        drainMain()

        assertEquals(SpeechRecognitionState.Cancelled, service.state.value)
        assertEquals(1, adapter.cancelCalls)
        assertEquals(1, adapter.destroyCalls)

        // Stale callback arriving after cancel must be completely ignored
        listener.onResults(bundleWithTranscript("half sentence"))
        assertEquals(SpeechRecognitionState.Cancelled, service.state.value)

        // Auto-resets cleanly back to Idle
        drainMain(1300L)
        assertEquals(SpeechRecognitionState.Idle, service.state.value)

        service.shutdown()
    }

    @Test
    fun testTextToSpeechInitFailureUpdatesInitStateAndInvokesErrorCallback() {
        var fakeAdapter: FakeTtsEngineAdapter? = null
        val ttsService = TextToSpeechService(app) { _, listener ->
            FakeTtsEngineAdapter(initStatus = TextToSpeech.ERROR, listener = listener).also { fakeAdapter = it }
        }
        drainMain()
        fakeAdapter!!.triggerInit()
        drainMain()

        assertFalse(ttsService.isInitialized)
        assertEquals(TtsInitState.FAILED, ttsService.engineInitState.value)
        assertFalse(ttsService.isSpeaking.value)

        var receivedError: String? = null
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        ttsService.speak(
            text = "Hello there",
            onError = { receivedError = it }
        )
        drainMain()
        // Re-init attempt also fails -> should deliver error cleanly without getting stuck
        fakeAdapter!!.triggerInit()
        drainMain()

        assertNotNull(receivedError)
        assertFalse(ttsService.isSpeaking.value)
        ttsService.shutdown()
    }

    @Test
    fun testTextToSpeechCompletionAndNoStopAfterSpeakRace() {
        var fakeAdapter: FakeTtsEngineAdapter? = null
        val ttsService = TextToSpeechService(app) { _, listener ->
            FakeTtsEngineAdapter(initStatus = TextToSpeech.SUCCESS, listener = listener).also { fakeAdapter = it }
        }
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        drainMain()
        fakeAdapter!!.triggerInit()
        drainMain()

        var started = false
        var completed = false
        ttsService.speak(
            text = "Why is the sky blue? Sunlight scatters in Earth's atmosphere.",
            onStart = { started = true },
            onDone = { completed = true }
        )
        drainMain()

        // Critical regression assertion: stop() MUST precede speak(), never execute after speak()
        val ops = fakeAdapter!!.operations
        assertTrue("Expected stop then speak, got $ops", ops.size >= 2)
        val stopIdx = ops.indexOf("stop")
        val speakIdx = ops.indexOfFirst { it.startsWith("speak:") }
        assertTrue("stop ($stopIdx) must execute BEFORE speak ($speakIdx): $ops", stopIdx in 0 until speakIdx)
        assertEquals(1, fakeAdapter!!.spokenTexts.size)

        val utteranceId = fakeAdapter!!.spokenTexts.first().first
        fakeAdapter!!.progressListener!!.onStart(utteranceId)
        drainMain()
        assertTrue(started)
        assertTrue(ttsService.isSpeaking.value)

        fakeAdapter!!.progressListener!!.onDone(utteranceId)
        drainMain()
        assertTrue(completed)
        assertFalse("Speaking indicator must turn off after onDone", ttsService.isSpeaking.value)

        ttsService.shutdown()
    }

    @Test
    fun testTextToSpeechInterruptionResetsSpeakingState() {
        var fakeAdapter: FakeTtsEngineAdapter? = null
        val ttsService = TextToSpeechService(app) { _, listener ->
            FakeTtsEngineAdapter(initStatus = TextToSpeech.SUCCESS, listener = listener).also { fakeAdapter = it }
        }
        ttsService.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        drainMain()
        fakeAdapter!!.triggerInit()
        drainMain()

        var doneCalled = false
        ttsService.speak(text = "Long explanation about gravity.", onDone = { doneCalled = true })
        drainMain()

        val utteranceId = fakeAdapter!!.spokenTexts.first().first
        fakeAdapter!!.progressListener!!.onStart(utteranceId)
        drainMain()
        assertTrue(ttsService.isSpeaking.value)

        // Simulate system interruption via UtteranceProgressListener.onStop
        fakeAdapter!!.progressListener!!.onStop(utteranceId, true)
        drainMain()

        assertFalse("Speaking indicator must clear immediately when interrupted", ttsService.isSpeaking.value)
        assertTrue(doneCalled)

        ttsService.shutdown()
    }

    @Test
    fun testIndianEnglishVoiceSelectionPreferredOverUsEnglish() {
        val usVoice = Voice("en-us-x-sfg-local", Locale.US, Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val inFemVoice = Voice("en-in-x-ena-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val inMascVoice = Voice("en-in-x-enc-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())

        val selected = TextToSpeechService.selectBestVoice(
            voices = listOf(usVoice, inFemVoice, inMascVoice),
            targetLocale = Locale.forLanguageTag("en-IN"),
            voiceGender = "Feminine"
        )
        assertEquals("en-in-x-ena-local", selected?.name)
    }

    @Test
    fun testViewModelVoiceAutoSubmitDuplicatePreventionAndModeSwitching() = runBlocking {
        val speechAdapter = FakeRecognizerAdapter()
        var ttsAdapter: FakeTtsEngineAdapter? = null

        val speechService = SpeechRecognitionService(app, speechAdapter)
        val ttsService = TextToSpeechService(app) { _, listener ->
            FakeTtsEngineAdapter(initStatus = TextToSpeech.SUCCESS, listener = listener).also { ttsAdapter = it }
        }
        drainMain()
        ttsAdapter!!.triggerInit()
        drainMain()

        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(speechService, ttsService)
        var fakeTime = 10_000L
        vm.clockMillisProvider = { fakeTime }
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        // 1. Default profile: silent text mode & wake word OFF
        val defaultProfile = UserProfile()
        assertFalse(defaultProfile.voiceConversationEnabled)
        assertFalse(defaultProfile.autoSpeakResponse)
        assertFalse(defaultProfile.wakeWordEnabled)

        // Ensure text message in default silent mode does NOT speak automatically
        vm.sendMessage("2 + 2")
        waitUntil { vm.messages.value.any { it.sender == "yuzin" } }
        assertEquals(0, ttsAdapter!!.spokenTexts.size)

        // 2. Enable Voice Conversation Mode -> messages and voice transcripts speak automatically
        vm.setVoiceConversationEnabled(true)
        drainMain()
        assertTrue(vm.userProfile.value.voiceConversationEnabled)
        assertTrue(vm.shouldAutoSpeakResponse())

        // 3. Start voice input -> Starting -> Listening -> Success auto-submits once
        vm.startVoiceInput()
        drainMain()
        assertTrue(speechService.state.value is SpeechRecognitionState.Starting)
        assertNotEquals(OrbState.LISTENING, vm.orbState.value)

        speechAdapter.lastListener!!.onReadyForSpeech(Bundle())
        drainMain()
        assertEquals(OrbState.LISTENING, vm.orbState.value)

        val beforeCount = vm.messages.value.size
        speechAdapter.lastListener!!.onResults(bundleWithTranscript("Explain why the sky is blue"))
        waitUntil { ttsAdapter!!.spokenTexts.isNotEmpty() && vm.messages.value.size >= beforeCount + 2 }

        val afterFirst = vm.messages.value
        val userMsgsFirst = afterFirst.filter { it.sender == "user" && it.text == "Explain why the sky is blue" }
        assertEquals("Voice transcript must be auto-submitted once", 1, userMsgsFirst.size)
        assertTrue("Assistant reply should be added", afterFirst.size >= beforeCount + 2)
        assertTrue("Voice Conversation Mode should speak reply automatically", ttsAdapter!!.spokenTexts.isNotEmpty())

        // 4. Duplicate transcript within 3 seconds must be ignored
        fakeTime += 1000L
        vm.startVoiceInput()
        drainMain()
        speechAdapter.lastListener!!.onReadyForSpeech(Bundle())
        speechAdapter.lastListener!!.onResults(bundleWithTranscript("Explain why the sky is blue"))
        drainMain(200L)

        val userMsgsAfterDup = vm.messages.value.filter { it.sender == "user" && it.text == "Explain why the sky is blue" }
        assertEquals("Rapid duplicate voice transcript must not submit twice", 1, userMsgsAfterDup.size)

        // 5. Switch back to Text Mode -> stops speech & disables auto-speak; Replay still works manually
        val spokenBeforeSwitch = ttsAdapter!!.spokenTexts.size
        vm.setVoiceConversationEnabled(false)
        drainMain()
        assertFalse(vm.userProfile.value.voiceConversationEnabled)
        assertFalse(vm.shouldAutoSpeakResponse())

        val countBeforeText = vm.messages.value.size
        vm.sendMessage("Tell me one fact about gravity")
        waitUntil { vm.messages.value.size >= countBeforeText + 2 }
        assertEquals("Text mode must stay silent by default", spokenBeforeSwitch, ttsAdapter!!.spokenTexts.size)

        // Manual replayLastResponse must still speak on demand
        vm.replayLastResponse()
        drainMain()
        assertEquals(spokenBeforeSwitch + 1, ttsAdapter!!.spokenTexts.size)

        // 6. Permanent mic permission denial flags settings guidance
        vm.onMicrophonePermissionResult(granted = false, shouldShowRationale = false)
        drainMain()
        assertTrue(vm.micPermissionDeniedPermanently.value)
        assertTrue(vm.errorMessage.value?.contains("Settings", ignoreCase = true) == true)
    }
}
