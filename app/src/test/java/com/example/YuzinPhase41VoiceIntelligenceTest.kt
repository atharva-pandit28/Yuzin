package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ConversationPreferencesStore
import com.example.data.model.AuthState
import com.example.data.model.ConversationMessage
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.domain.ai.DialogueContextTracker
import com.example.domain.ai.DialogueTransition
import com.example.domain.conversation.ConversationTone
import com.example.domain.conversation.EmotionAnalysisResult
import com.example.domain.conversation.EmotionAssessmentState
import com.example.domain.conversation.EmotionCategory
import com.example.domain.conversation.MultilingualConversationManager
import com.example.domain.conversation.ResponseStylePlan
import com.example.domain.speech.NaturalSpeechPreparer
import com.example.domain.speech.RecognitionProviderInfo
import com.example.domain.speech.RecognizerBackendMode
import com.example.domain.speech.SpeechRecognitionService
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.SpeechRecognizerAdapter
import com.example.domain.speech.RecognizerHandle
import com.example.domain.speech.SpokenResponseBehavior
import com.example.domain.speech.SpokenResponseFormatter
import com.example.domain.speech.TextToSpeechService
import com.example.domain.speech.TtsEngineAdapter
import com.example.domain.speech.TtsInitState
import com.example.domain.speech.VoiceDiagnosticsTelemetry
import com.example.domain.speech.VoicePipelineState
import com.example.domain.wake.WakeServiceStatus
import com.example.ui.screens.VoiceIntelligenceDiagnosticsCard
import com.example.ui.theme.MyApplicationTheme
import com.example.util.SafeDiagnosticsCollector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Locale
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase41VoiceIntelligenceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Application
        get() = ApplicationProvider.getApplicationContext()

    private class FakeRecognizerAdapter(
        var permissionGranted: Boolean = true,
        var available: Boolean = true,
        var onDeviceAvailable: Boolean = false
    ) : SpeechRecognizerAdapter {
        var lastListener: RecognitionListener? = null
        var destroyCount = 0
        var startCount = 0

        override fun hasRecordAudioPermission(): Boolean = permissionGranted
        override fun isRecognitionAvailable(): Boolean = available
        override fun isOnDeviceRecognitionAvailable(): Boolean = onDeviceAvailable
        override fun resolveExplicitComponent(): android.content.ComponentName? = null

        override fun resolveProviderInfo(): RecognitionProviderInfo = RecognitionProviderInfo(
            isRecognitionAvailable = available,
            isOnDeviceAvailable = onDeviceAvailable,
            providerPackage = if (available || onDeviceAvailable) "com.google.android.tts" else "NONE",
            capabilitySummary = if (available) "Available" else "Unavailable"
        )

        override fun createRecognizer(listener: RecognitionListener): RecognizerHandle {
            lastListener = listener
            return object : RecognizerHandle {
                override fun startListening(intent: Intent) {
                    startCount++
                }
                override fun stopListening() {}
                override fun cancel() {}
                override fun destroy() {
                    destroyCount++
                }
            }
        }
    }

    private class FakeTtsAdapter(
        private val initStatus: Int = TextToSpeech.SUCCESS,
        private val speakReturn: Int = TextToSpeech.SUCCESS,
        private val voices: Set<Voice> = emptySet(),
        private val engineName: String = "com.google.android.tts"
    ) : TtsEngineAdapter {
        var listener: UtteranceProgressListener? = null
        var lastSpokenText: String? = null
        var lastRate: Float = 1.0f
        var lastPitch: Float = 1.0f
        var lastUtteranceId: String? = null
        var stopCalled = 0

        override fun setAudioAttributes(attributes: android.media.AudioAttributes): Int = TextToSpeech.SUCCESS
        override fun setOnUtteranceProgressListener(listener: UtteranceProgressListener): Int {
            this.listener = listener
            return TextToSpeech.SUCCESS
        }
        override fun isLanguageAvailable(locale: Locale): Int = TextToSpeech.LANG_AVAILABLE
        override fun setLanguage(locale: Locale): Int = TextToSpeech.LANG_AVAILABLE
        override fun getVoices(): Set<Voice>? = voices
        override fun setVoice(voice: Voice?): Int = TextToSpeech.SUCCESS
        override fun setSpeechRate(rate: Float): Int {
            lastRate = rate
            return TextToSpeech.SUCCESS
        }
        override fun setPitch(pitch: Float): Int {
            lastPitch = pitch
            return TextToSpeech.SUCCESS
        }
        override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
            lastSpokenText = text.toString()
            lastUtteranceId = utteranceId
            return speakReturn
        }
        override fun isSpeaking(): Boolean = false
        override fun stop(): Int {
            stopCalled++
            return TextToSpeech.SUCCESS
        }
        override fun shutdown() {}
        override fun getDefaultEngine(): String? = engineName
        override fun getEngines(): List<TextToSpeech.EngineInfo> = emptyList()
    }

    @Test
    fun naturalSpeechPreparer_preservesAbbreviationsAndDecimalsWhileSplitting() {
        val sample = "Dr. Sharma measured 3.14 seconds at 25°C. e.g. this is safe! Next sentence follows."
        val cleaned = NaturalSpeechPreparer.cleanForSpeech(sample)
        val sentences = NaturalSpeechPreparer.splitSentencesSafe(cleaned)

        assertTrue(cleaned.contains("Doctor Sharma"))
        assertTrue(cleaned.contains("3.14"))
        assertTrue(cleaned.contains("25 degrees Celsius"))
        assertTrue(cleaned.contains("for example,"))
        assertEquals(3, sentences.size)
        assertTrue(sentences[0].startsWith("Doctor Sharma"))
        assertTrue(sentences[2].startsWith("Next sentence"))
    }

    @Test
    fun naturalSpeechPreparer_stripsMarkdownUrlsCitationsEmojisAndRepetitiveIntro() {
        val raw = """
            Sure, I'd be happy to help!
            ### Overview
            Check [Yuzin Docs](https://example.com/docs) [1] **now** 🚀!
            - Price is ₹499 or $6
            - Date: 2026-12-20
            ```kotlin
            val x = 1
            ```
            More details at https://foo.bar/test
        """.trimIndent()

        val spoken = NaturalSpeechPreparer.prepareForSpeech(raw, behavior = SpokenResponseBehavior.DETAILED)
        assertFalse(spoken.contains("happy to help", ignoreCase = true))
        assertFalse(spoken.contains("https://"))
        assertFalse(spoken.contains("[1]"))
        assertFalse(spoken.contains("**"))
        assertFalse(spoken.contains("🚀"))
        assertTrue("Expected '499 rupees' in: $spoken", spoken.contains("499 rupees"))
        assertTrue("Expected '6 dollars' in: $spoken", spoken.contains("6 dollars"))
        assertTrue("Expected '20 December 2026' in: $spoken", spoken.contains("20 December 2026"))
        assertTrue("Expected 'Code snippet omitted' in: $spoken", spoken.contains("Code snippet omitted"))
    }

    @Test
    fun spokenResponseBehaviors_boundConciseBalancedAndDetailedLengths() {
        val longReply = (1..8).joinToString(" ") {
            "Sentence number $it explains an important part of the system clearly."
        }
        val concise = SpokenResponseFormatter.formatForBehavior(longReply, SpokenResponseBehavior.CONCISE)
        val balanced = SpokenResponseFormatter.formatForBehavior(longReply, SpokenResponseBehavior.BALANCED)
        val detailed = SpokenResponseFormatter.formatForBehavior(longReply, SpokenResponseBehavior.DETAILED)

        assertEquals(2, NaturalSpeechPreparer.splitSentencesSafe(concise).size)
        assertEquals(4, NaturalSpeechPreparer.splitSentencesSafe(balanced).size)
        assertTrue(detailed.length > balanced.length)
        assertTrue(balanced.length > concise.length)
    }

    @Test
    fun chunkForSpeech_breaksLongResponsesAtNaturalBoundaries() {
        val longText = "Dr. Patel explains that machine learning learns patterns from data, and neural networks stack layers to refine predictions. " +
            "However, overfitting can happen quickly when datasets stay small, so validation checks remain essential during training. " +
            "Finally, evaluating accuracy on unseen test sets ensures reliable behavior before deployment."

        val chunks = NaturalSpeechPreparer.chunkForSpeech(longText, maxChunkChars = 140)
        assertTrue(chunks.size >= 2)
        chunks.forEach { chunk ->
            assertTrue("Chunk exceeded bound: ${chunk.length}", chunk.length <= 140)
        }
    }

    @Test
    fun prosodyProfile_keepsDistressAndSeriousTurnsCalmNeverOverlyEnthusiastic() {
        val distressEmotion = EmotionAnalysisResult(
            primaryEmotion = EmotionCategory.DISTRESS_CRISIS,
            assessmentState = EmotionAssessmentState.CLEAR_EMOTION,
            confidence = 0.95f,
            isDistress = true
        )
        val distressPlan = ResponseStylePlan(
            recommendedTone = ConversationTone.GROUNDED_SAFE,
            empathyLevel = "high_crisis_safe",
            pacing = "gentle_step_by_step",
            humorAllowed = false,
            debateAllowed = false,
            spokenOptimized = true
        )
        val distressProsody = NaturalSpeechPreparer.resolveProsody(distressEmotion, distressPlan)
        assertTrue(distressProsody.calmModeActive)
        assertTrue(distressProsody.rateMultiplier < 1.0f)
        assertTrue(distressProsody.pitchMultiplier <= 1.0f)

        val correctedExcited = EmotionAnalysisResult(
            primaryEmotion = EmotionCategory.EXCITED_POSITIVE,
            assessmentState = EmotionAssessmentState.USER_CORRECTED,
            confidence = 0.9f,
            correctedByUser = true
        )
        val correctedProsody = NaturalSpeechPreparer.resolveProsody(correctedExcited, null)
        assertEquals(1.0f, correctedProsody.rateMultiplier, 0.001f)
    }

    @Test
    fun multilingualManager_detectsHindiEnglishHinglishAndPreservesProductNames() {
        val hindi = MultilingualConversationManager.detect("नमस्ते, आज मौसम कैसा है?")
        assertEquals("Hindi", hindi.effectiveLanguage)
        assertEquals("hi-IN", hindi.spokenLocaleTag)

        val hinglish = MultilingualConversationManager.detect("Yuzin mujhe Kotlin aur Firebase ka ek example do")
        assertEquals("Hinglish", hinglish.effectiveLanguage)
        assertTrue(hinglish.codeMixed)
        assertTrue(hinglish.preservedTechnicalTerms.any { it.equals("Yuzin", true) })
        assertTrue(hinglish.preservedTechnicalTerms.any { it.equals("Kotlin", true) })
        assertTrue(hinglish.preservedTechnicalTerms.any { it.equals("Firebase", true) })

        val english = MultilingualConversationManager.detect("Explain how TensorFlow works in Android")
        assertEquals("English", english.effectiveLanguage)
        assertTrue(english.preservedTechnicalTerms.any { it.equals("TensorFlow", true) })
    }

    @Test
    fun dialogueContinuity_resolvesVoiceToTextFollowUpExampleRequest() {
        val history = listOf(
            ConversationMessage(id = 1, sessionId = "s1", sender = "user", text = "Tell me about machine learning."),
            ConversationMessage(id = 2, sessionId = "s1", sender = "yuzin", text = "Machine learning enables systems to learn patterns from data.")
        )
        val ctx = DialogueContextTracker.analyze(
            userMessage = "Give me an example.",
            recentMessages = history,
            profileLanguage = "English"
        )
        assertEquals(DialogueTransition.ORDINAL_OR_ANAPHORA, ctx.transition)
        assertTrue(ctx.isShortContextDependentFollowUp)
        assertEquals("Tell me about machine learning.", ctx.resolvedReferent)
    }

    @Test
    fun speechRecognitionService_processingTimeoutAutoResetsAndTracksTelemetry() {
        val adapter = FakeRecognizerAdapter(permissionGranted = true, available = true)
        val service = SpeechRecognitionService(context, adapter = adapter)

        service.startListening("en-IN")
        shadowOf(Looper.getMainLooper()).idle()
        adapter.lastListener?.onReadyForSpeech(Bundle())
        adapter.lastListener?.onBeginningOfSpeech()
        adapter.lastListener?.onEndOfSpeech()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(service.state.value is SpeechRecognitionState.Processing)

        // Advance past 8s processing watchdog
        shadowOf(Looper.getMainLooper()).idleFor(8500L, TimeUnit.MILLISECONDS)
        assertTrue(service.state.value is SpeechRecognitionState.Error)
        assertEquals("FAILED", service.telemetry.value.voicePipelineHealthStatus)
        assertEquals("PROCESSING_TIMEOUT", service.telemetry.value.lastErrorLabel)

        // Verify Phase 41 auto-reset returns cleanly to Idle
        shadowOf(Looper.getMainLooper()).idleFor(4000L, TimeUnit.MILLISECONDS)
        assertEquals(SpeechRecognitionState.Idle, service.state.value)
        service.shutdown()
    }

    @Test
    fun speechRecognitionService_permissionDenialReportsUnavailableTruthfully() {
        val adapter = FakeRecognizerAdapter(permissionGranted = false, available = true)
        val service = SpeechRecognitionService(context, adapter = adapter)

        service.startListening("en-IN")
        shadowOf(Looper.getMainLooper()).idle()
        val state = service.state.value
        assertTrue(state is SpeechRecognitionState.Error && state.isPermissionError)
        val telemetry = service.refreshDiagnosticsTelemetry("en-IN")
        assertEquals("UNAVAILABLE", telemetry.voicePipelineHealthStatus)
        assertEquals("PERMISSION_DENIED", telemetry.recognizerInitStatus)
        service.shutdown()
    }

    @Test
    fun ttsService_tracksLastPlaybackErrorAndClearsOnCompletion() {
        lateinit var fakeAdapter: FakeTtsAdapter
        val ttsService = TextToSpeechService(context) { _, listener ->
            fakeAdapter = FakeTtsAdapter()
            listener.onInit(TextToSpeech.SUCCESS)
            fakeAdapter
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(TtsInitState.READY, ttsService.engineInitState.value)

        var errorSeen: String? = null
        ttsService.speak("Testing voice output.", onError = { errorSeen = it })
        shadowOf(Looper.getMainLooper()).idle()
        val uid = fakeAdapter.lastUtteranceId
        assertNotNull(uid)

        fakeAdapter.listener?.onError(uid, TextToSpeech.ERROR_SYNTHESIS)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Speech synthesis error", ttsService.lastPlaybackError.value)
        assertEquals("Speech synthesis error", errorSeen)

        ttsService.speak("Second attempt.", onError = {})
        shadowOf(Looper.getMainLooper()).idle()
        fakeAdapter.listener?.onDone(fakeAdapter.lastUtteranceId)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(ttsService.lastPlaybackError.value)
        ttsService.shutdown()
    }

    @Test
    fun conversationPreferencesStore_persistsSpokenResponseBehaviorPerOwner() = runBlocking {
        val store = ConversationPreferencesStore.getInstance(context)
        store.clearAllForTest()

        assertEquals(SpokenResponseBehavior.BALANCED, store.spokenResponseBehavior("alice").first())
        store.setSpokenResponseBehavior(SpokenResponseBehavior.CONCISE, "alice")
        store.setSpokenResponseBehavior(SpokenResponseBehavior.DETAILED, "bob")

        assertEquals(SpokenResponseBehavior.CONCISE, store.spokenResponseBehavior("alice").first())
        assertEquals(SpokenResponseBehavior.DETAILED, store.spokenResponseBehavior("bob").first())
        store.clearAllForTest()
    }

    @Test
    fun safeDiagnosticsAndCard_showTruthfulVoiceIntelligenceFieldsWithoutPii() {
        val snapshot = SafeDiagnosticsCollector.collect(
            context = context,
            profile = UserProfile(primaryLanguage = "Hinglish"),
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
            voiceTelemetry = VoiceDiagnosticsTelemetry(
                voiceState = VoicePipelineState.IDLE,
                recognitionProvider = "com.google.android.tts",
                recognitionAvailable = true,
                selectedLanguageLocale = "en-IN",
                voicePipelineHealthStatus = "AVAILABLE"
            ),
            ttsEngineName = "com.google.android.tts",
            ttsSelectedVoiceId = "en-in-x-ena-local",
            ttsSelectedLanguageTag = "en-IN",
            ttsInitStatus = "READY",
            ttsLastPlaybackError = null,
            spokenResponseBehavior = "CONCISE"
        )

        val report = snapshot.formatHumanReadableReport()
        assertTrue(report.contains("[Voice Intelligence]"))
        assertTrue(report.contains("SpeechRecognizer Availability: AVAILABLE"))
        assertTrue(report.contains("Available TTS Engine: com.google.android.tts"))
        assertTrue(report.contains("Selected Voice: en-in-x-ena-local"))
        assertTrue(report.contains("Spoken Response Behavior: CONCISE"))

        composeRule.setContent {
            MyApplicationTheme {
                VoiceIntelligenceDiagnosticsCard(diagnostics = snapshot)
            }
        }
        composeRule.onNodeWithTag("diagnostics_voice_intelligence_card").assertIsDisplayed()
    }
}
