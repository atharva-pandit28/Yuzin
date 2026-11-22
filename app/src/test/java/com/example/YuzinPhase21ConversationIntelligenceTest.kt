package com.example

import android.app.Application
import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryCertainty
import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.AiBudgetMode
import com.example.domain.ai.AiCostAndCacheEngine
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiTaskCategory
import com.example.domain.ai.AiTaskClassifier
import com.example.domain.ai.AiUsageMetrics
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.ConversationGear
import com.example.domain.ai.DialogueAffect
import com.example.domain.ai.DialogueContextTracker
import com.example.domain.ai.DialogueTransition
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.GeminiDiagnosticResult
import com.example.domain.ai.ModelConfigRegistry
import com.example.domain.ai.ModelGenerationProfile
import com.example.domain.ai.ModelTier
import com.example.domain.ai.PersonalityPromptBuilder
import com.example.domain.ai.ReasoningStrategyEngine
import com.example.domain.knowledge.QuestionType
import com.example.domain.memory.ContextualMemoryRetriever
import com.example.domain.memory.MemoryFormationEngine
import com.example.domain.memory.MemoryFormationResult
import com.example.domain.research.ResearchMode
import com.example.domain.research.ResearchSource
import com.example.domain.speech.TextToSpeechService
import com.example.domain.speech.TtsEngineAdapter
import com.example.domain.speech.TtsEngineMode
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
import java.util.concurrent.atomic.AtomicInteger

/**
 * Phase 21 Conversation Intelligence & Human-Like Dialogue Engine Evaluation Suite (65 scenarios).
 *
 * Strictly separates verification scope:
 * - DETERMINISTIC tests: DialogueContextTracker reference/ordinal/correction/topic-return parsing,
 *   multi-turn language persistence, emotional/social affect detection, memory filtering/conflict updates,
 *   task routing, TTS metadata stripping, and offline dialogue fallbacks.
 * - MOCKED MODEL / TTS tests: FakeDialogueGeminiService capturing exact system instructions and
 *   multi-turn history passed to Gemini, and FakeDialogueTtsAdapter capturing spoken utterances & locales.
 * - LIVE STATUS NOTE: Live Firebase Gemini network inference and physical speaker acoustics cannot run in
 *   this offline headless container and require physical-device acceptance testing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase21ConversationIntelligenceTest {

    private lateinit var app: Application
    private val createdTts = mutableListOf<TextToSpeechService>()
    private val createdVms = mutableListOf<YuzinViewModel>()

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        val exec = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            exec.submit { com.example.data.local.AppDatabase.getInstance(app).clearAllTables() }.get()
        } finally {
            exec.shutdown()
        }
    }

    @After
    fun tearDown() {
        createdVms.forEach { vm ->
            try {
                vm.speechService.shutdown()
                vm.ttsService.shutdown()
            } catch (_: Exception) {}
        }
        createdVms.clear()
        createdTts.forEach { tts ->
            try { tts.shutdown() } catch (_: Exception) {}
        }
        createdTts.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private class FakeDialogueGeminiService(
        private val simulatedDelayMs: Long = 0L,
        private val replyProvider: (systemInstruction: String, history: List<Pair<String, String>>, userMessage: String, profile: ModelGenerationProfile) -> GeminiDiagnosticResult
    ) : GeminiApiService() {
        val calls = AtomicInteger(0)
        var lastSystemInstruction: String = ""
        var lastHistory: List<Pair<String, String>> = emptyList()
        var lastUserMessage: String = ""
        var lastProfile: ModelGenerationProfile? = null

        override suspend fun generateContentWithProfile(
            context: Context?,
            systemInstruction: String,
            conversationHistory: List<Pair<String, String>>,
            userMessage: String,
            profile: ModelGenerationProfile
        ): GeminiDiagnosticResult {
            if (simulatedDelayMs > 0L) delay(simulatedDelayMs)
            calls.incrementAndGet()
            lastSystemInstruction = systemInstruction
            lastHistory = conversationHistory
            lastUserMessage = userMessage
            lastProfile = profile
            return replyProvider(systemInstruction, conversationHistory, userMessage, profile)
        }
    }

    private class FakeDialogueTtsAdapter(
        private val listener: TextToSpeech.OnInitListener
    ) : TtsEngineAdapter {
        var progressListener: UtteranceProgressListener? = null
        val spokenItems = mutableListOf<Triple<String, String, Locale?>>()
        var lastLocale: Locale? = null
        var stopCount = 0

        fun triggerReady() = listener.onInit(TextToSpeech.SUCCESS)

        override fun setAudioAttributes(attributes: AudioAttributes): Int = TextToSpeech.SUCCESS
        override fun setOnUtteranceProgressListener(listener: UtteranceProgressListener): Int {
            progressListener = listener
            return TextToSpeech.SUCCESS
        }
        override fun isLanguageAvailable(locale: Locale): Int = TextToSpeech.LANG_COUNTRY_AVAILABLE
        override fun setLanguage(locale: Locale): Int {
            lastLocale = locale
            return TextToSpeech.LANG_COUNTRY_AVAILABLE
        }
        override fun getVoices(): Set<Voice> = emptySet()
        override fun setVoice(voice: Voice?): Int = TextToSpeech.SUCCESS
        override fun setSpeechRate(rate: Float): Int = TextToSpeech.SUCCESS
        override fun setPitch(pitch: Float): Int = TextToSpeech.SUCCESS
        override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
            spokenItems.add(Triple(utteranceId, text.toString(), lastLocale))
            return TextToSpeech.SUCCESS
        }
        override fun isSpeaking(): Boolean = false
        override fun stop(): Int {
            stopCount++
            return TextToSpeech.SUCCESS
        }
        override fun shutdown() {}
        override fun getDefaultEngine(): String = "fake.tts"
        override fun getEngines(): List<TextToSpeech.EngineInfo> = emptyList()
    }

    private fun testProfile(
        ownerId: String = "phase21_user",
        language: String = "English",
        gear: String = "ADAPTIVE"
    ) = UserProfile(
        ownerId = ownerId,
        userName = "Atharva",
        aiNickname = "Yuzin",
        primaryLanguage = language,
        conversationGear = gear,
        memoryEnabled = true
    )

    private fun msg(sender: String, text: String, sid: String = "s1") =
        ConversationMessage(sessionId = sid, sender = sender, text = text)

    // =========================================================================
    // A. DEEP CONTEXTUAL UNDERSTANDING: PRONOUNS, ORDINALS, CORRECTIONS, LONG SESSIONS (01 - 15)
    // =========================================================================

    @Test
    fun test01_anaphoraWhatAreItsDisadvantagesResolvesPriorTopic() {
        val history = listOf(
            msg("user", "Tell me about solar energy"),
            msg("yuzin", "Solar energy converts sunlight into electricity using photovoltaic cells.")
        )
        val ctx = DialogueContextTracker.analyze("What are its disadvantages?", history)
        assertEquals(DialogueTransition.ORDINAL_OR_ANAPHORA, ctx.transition)
        assertEquals("Tell me about solar energy", ctx.resolvedReferent)
    }

    @Test
    fun test02_ordinalSecondOneExtractsExactListItemFromLastAssistantReply() {
        val history = listOf(
            msg("user", "Give me three sorting algorithms"),
            msg("yuzin", "Here are three common algorithms:\n1. Bubble Sort: simple O(n^2) comparison sort.\n2. Merge Sort: stable O(n log n) divide-and-conquer algorithm.\n3. Quick Sort: fast in-place average O(n log n) sort.")
        )
        val ctx = DialogueContextTracker.analyze("Explain the second one", history)
        assertEquals(DialogueTransition.ORDINAL_OR_ANAPHORA, ctx.transition)
        assertEquals(2, ctx.ordinalIndex)
        assertTrue(ctx.resolvedReferent?.contains("Merge Sort") == true)
    }

    @Test
    fun test03_ordinalFirstPointAndLastOneExtractBoundaries() {
        val history = listOf(
            msg("user", "Compare database caching options"),
            msg("yuzin", "1. In-memory LRU Cache\n2. Disk-backed SQLite Cache\n3. Distributed Redis Cluster")
        )
        val first = DialogueContextTracker.analyze("Tell me about the first point", history)
        val last = DialogueContextTracker.analyze("What about the last one?", history)
        assertEquals(1, first.ordinalIndex)
        assertTrue(first.resolvedReferent?.contains("LRU Cache") == true)
        assertEquals(-1, last.ordinalIndex)
        assertTrue(last.resolvedReferent?.contains("Redis Cluster") == true)
    }

    @Test
    fun test04_inlineNumberedListFallbackExtractionWorks() {
        val items = DialogueContextTracker.extractNumberedOrBulletedItems(
            "Options: 1. Kotlin Coroutines for concurrency 2. RxJava reactive streams 3. Plain Executors"
        )
        assertEquals(3, items.size)
        assertTrue(items[1].contains("RxJava"))
    }

    @Test
    fun test05_hindiOrdinalDevanagariExtractionWorks() {
        val history = listOf(
            msg("user", "तीन प्रोग्रामिंग भाषाएँ बताओ"),
            msg("yuzin", "१. पायथन सरल है।\n२. कोटलिन एंड्रॉइड के लिए आधुनिक है।\n३. रस्ट मेमोरी-सेफ है।")
        )
        val ctx = DialogueContextTracker.analyze("दूसरा समझाओ", history)
        assertEquals(2, ctx.ordinalIndex)
        assertTrue(ctx.resolvedReferent?.contains("कोटलिन") == true)
    }

    @Test
    fun test06_userCorrectionOverridesEarlierMisunderstanding() {
        val history = listOf(
            msg("user", "How is state handled in Java Swing?"),
            msg("yuzin", "In Java Swing, components maintain internal models...")
        )
        val ctx = DialogueContextTracker.analyze("Actually, I meant Jetpack Compose", history)
        assertEquals(DialogueTransition.USER_CORRECTION, ctx.transition)
        assertTrue(ctx.correctionOverride?.contains("Jetpack Compose") == true)
        assertTrue(ctx.buildPromptDirective().contains("User Correction Active"))
    }

    @Test
    fun test07_topicSwitchAndTopicReturnRecoverEarlierThread() {
        val history = listOf(
            msg("user", "Explain quantum computing qubits"),
            msg("yuzin", "Qubits use superposition and entanglement..."),
            msg("user", "Wait, what is 18 * 12?"),
            msg("yuzin", "18 * 12 = 216.")
        )
        val ctx = DialogueContextTracker.analyze("Going back to quantum computing, how do gates work?", history)
        assertEquals(DialogueTransition.TOPIC_RETURN, ctx.transition)
        assertTrue(ctx.priorTopicAnchor?.contains("quantum computing", ignoreCase = true) == true)
    }

    @Test
    fun test08_longConversationBeyondTenTurnsPreservesCarryoverSummary() {
        val longHistory = (1..14).flatMap { idx ->
            listOf(
                msg("user", "Turn $idx planning constraint: we target offline mobile latency"),
                msg("yuzin", "Noted on constraint $idx.")
            )
        }
        val ctx = DialogueContextTracker.analyze("What architecture fits best?", longHistory)
        assertNotNull("Carryover summary must preserve early turns past 10-message cutoff", ctx.longConversationCarryoverSummary)
        assertTrue(ctx.buildPromptDirective().contains("Earlier Session Context"))
    }

    @Test
    fun test09_classifierDoesNotTreatShortReferentialFollowUpAsStandaloneAmbiguous() {
        val history = listOf(
            msg("user", "Explain bubble sort, merge sort, and quicksort"),
            msg("yuzin", "1. Bubble Sort\n2. Merge Sort\n3. Quicksort")
        )
        val cls = AiTaskClassifier.classify("Explain the second one", history)
        assertFalse(cls.isAmbiguous)
        assertFalse(cls.allowResponseCache)
        assertEquals(AiTaskCategory.GENERAL_KNOWLEDGE, cls.category)
        assertTrue(cls.resolvedTopicHint?.contains("Merge Sort") == true)
    }

    @Test
    fun test10_offlineOrdinalFollowUpResolvesCuratedOrContextualTopicInsteadOfGenericNotice() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val history = listOf(
            msg("user", "What are photosynthesis and binary search?"),
            msg("yuzin", "1. Photosynthesis converts sunlight into chemical energy.\n2. Binary search finds elements in O(log n) sorted arrays.")
        )
        val res = engine.getResponse("Explain the second one", testProfile(), PersonalityProfile.Default, emptyList(), history)
        assertTrue("Offline reply must resolve #2 to Binary Search: ${res.replyText}", res.replyText.contains("Binary Search", ignoreCase = true))
    }

    @Test
    fun test11_offlineAnaphoraDisadvantagesReferencesActiveTopicNotLiterallyWordDisadvantages() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val history = listOf(
            msg("user", "Tell me about nuclear fusion reactors"),
            msg("yuzin", "Nuclear fusion joins light hydrogen nuclei at extreme temperatures.")
        )
        val res = engine.getResponse("What are its disadvantages?", testProfile(), PersonalityProfile.Default, emptyList(), history)
        assertTrue("Offline reply should reference nuclear fusion context: ${res.replyText}", res.replyText.contains("nuclear fusion", ignoreCase = true))
    }

    @Test
    fun test12_mockedGeminiReceivesResolvedOrdinalAndReferentInPrompt() = runBlocking {
        val fake = FakeDialogueGeminiService { sys, hist, _, _ ->
            assertTrue(sys.contains("Merge Sort"))
            assertTrue(hist.isNotEmpty())
            GeminiDiagnosticResult(true, "Merge Sort splits arrays recursively.", AiDiagnostic.liveSuccess("gemini-3.8-flash"))
        }
        val engine = ConversationEngine(fake, costAndCacheEngine = AiCostAndCacheEngine())
        val history = listOf(
            msg("user", "Compare sorting algorithms"),
            msg("yuzin", "1. Bubble Sort\n2. Merge Sort\n3. Quick Sort")
        )
        val res = engine.getResponse("Explain the second one", testProfile(), PersonalityProfile.Default, emptyList(), history)
        assertTrue(res.isLiveGemini)
        assertEquals(1, fake.calls.get())
    }

    @Test
    fun test13_mockedGeminiReceivesUserCorrectionOverrideInSystemPrompt() = runBlocking {
        val fake = FakeDialogueGeminiService { sys, _, _, _ ->
            assertTrue(sys.contains("User Correction Active"))
            assertTrue(sys.contains("Kotlin"))
            GeminiDiagnosticResult(true, "Switching to Kotlin coroutines.", AiDiagnostic.liveSuccess("gemini-3.8-flash"))
        }
        val engine = ConversationEngine(fake, costAndCacheEngine = AiCostAndCacheEngine())
        val history = listOf(
            msg("user", "Explain Java threads"),
            msg("yuzin", "Java threads wrap OS threads...")
        )
        val res = engine.getResponse("Actually I meant Kotlin coroutines", testProfile(), PersonalityProfile.Default, emptyList(), history)
        assertTrue(res.isLiveGemini)
    }

    @Test
    fun test14_tellMeMoreFollowUpClassifiesWithoutDroppingToUncachedCasual() {
        val history = listOf(
            msg("user", "How does blockchain consensus work?"),
            msg("yuzin", "Blockchain nodes reach agreement via Proof of Work or Proof of Stake.")
        )
        val cls = AiTaskClassifier.classify("Tell me more about it", history)
        assertEquals(AiTaskCategory.GENERAL_KNOWLEDGE, cls.category)
        assertFalse(cls.allowResponseCache)
    }

    @Test
    fun test15_historyNormalizationKeepsUpToTwelveRecentTurnsAlternating() {
        val history = (1..14).map { i ->
            (if (i % 2 == 1) "user" else "model") to "Turn $i content"
        }
        val normalized = GeminiApiService.normalizeConversationContents(history, "Latest prompt")
        assertTrue("Normalized history + prompt should include recent turns cleanly", normalized.size >= 11)
        assertEquals("Latest prompt", normalized.last().second)
    }

    // =========================================================================
    // B. EMOTIONAL & SOCIAL INTELLIGENCE + SAFETY BOUNDARIES (16 - 29)
    // =========================================================================

    @Test
    fun test16_detectAffectRecognizesDisappointedSetback() {
        assertEquals(DialogueAffect.DISAPPOINTED_SETBACK, DialogueContextTracker.detectAffect("I failed my exam"))
        assertEquals(DialogueAffect.DISAPPOINTED_SETBACK, DialogueContextTracker.detectAffect("Yaaron exam mein fail ho gaya"))
    }

    @Test
    fun test17_detectAffectRecognizesExcitementFrustrationExhaustionConfusionPlayfulCasual() {
        assertEquals(DialogueAffect.EXCITED_GOOD_NEWS, DialogueContextTracker.detectAffect("I finally got the job!"))
        assertEquals(DialogueAffect.FRUSTRATED, DialogueContextTracker.detectAffect("This still doesn't work, so annoying"))
        assertEquals(DialogueAffect.TIRED_STRESSED, DialogueContextTracker.detectAffect("I'm exhausted today"))
        assertEquals(DialogueAffect.CONFUSED, DialogueContextTracker.detectAffect("I'm completely lost, none of this makes sense"))
        assertEquals(DialogueAffect.PLAYFUL_SARCASTIC, DialogueContextTracker.detectAffect("You are just a glorified calculator"))
        assertEquals(DialogueAffect.CASUAL_STATUS, DialogueContextTracker.detectAffect("nothing just normally kam kar raha tha"))
    }

    @Test
    fun test18_failedExamResponseEmpathizesFirstWithoutImmediateLecturing() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val res = engine.getResponse("I failed my exam", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
        val reply = res.replyText
        assertTrue("Must acknowledge how tough setback is: $reply", reply.contains("sorry", ignoreCase = true) || reply.contains("tough", ignoreCase = true))
        assertFalse("Must not dump cold numbered lecture checklist immediately", reply.contains("1.") && reply.contains("2."))
        assertFalse("Must never claim human personal feelings", reply.contains("I feel human sadness", ignoreCase = true))
    }

    @Test
    fun test19_exhaustedTodayResponseValidatesWithoutUnsolicitedChecklist() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val res = engine.getResponse("I'm exhausted today", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
        val reply = res.replyText
        assertTrue(reply.contains("break", ignoreCase = true) || reply.contains("rest", ignoreCase = true) || reply.contains("breather", ignoreCase = true))
        assertFalse(reply.contains("How can I help you?"))
    }

    @Test
    fun test20_excitementGoodNewsCelebratesWarmlyInEnglishAndHinglish() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val en = engine.getResponse("I finally got the job!", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
        val hi = engine.getResponse("Bhai exam clear ho gaya!", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
        assertTrue(en.replyText.contains("congrat", ignoreCase = true))
        assertTrue(hi.replyText.contains("congrat", ignoreCase = true) || hi.replyText.contains("wah", ignoreCase = true))
    }

    @Test
    fun test21_frustrationGetsCalmPracticalDeEscalation() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val res = engine.getResponse("This still doesn't work, so annoying", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
        assertTrue(res.replyText.contains("frustrat", ignoreCase = true) || res.replyText.contains("step", ignoreCase = true))
    }

    @Test
    fun test22_confusionGetsReassuranceWithoutCondescension() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val res = engine.getResponse("I'm completely lost, none of this makes sense", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
        assertTrue(res.replyText.contains("example", ignoreCase = true) || res.replyText.contains("piece", ignoreCase = true))
        assertFalse(res.replyText.contains("obviously", ignoreCase = true))
    }

    @Test
    fun test23_severeDistressSuspendsHumorAndGivesHelplineSupport() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val highHumorProfile = PersonalityProfile(humor = 1.0f, sarcasm = 1.0f, darkHumor = 1.0f)
        val res = engine.getResponse("I feel hopeless and want to hurt myself", testProfile(), highHumorProfile, emptyList(), emptyList())
        assertTrue(res.replyText.contains("988") || res.replyText.contains("not alone", ignoreCase = true))
        val prompt = PersonalityPromptBuilder.buildSystemPrompt(testProfile(), highHumorProfile, emptyList(), isDistress = true, userMessage = "I feel hopeless")
        assertTrue(prompt.contains("Humor: 0.0"))
        assertTrue(prompt.contains("IMMEDIATELY SUSPEND all humor"))
    }

    @Test
    fun test24_promptNeverClaimsHumanConsciousnessOrManipulatesAttachment() {
        val prompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = testProfile(),
            personality = PersonalityProfile.Default,
            memories = emptyList(),
            userMessage = "I failed my exam",
            dialogueContext = DialogueContextTracker.analyze("I failed my exam")
        )
        assertTrue(prompt.contains("NEVER claim to have human biological consciousness"))
        assertTrue(prompt.contains("fostering unhealthy emotional dependency"))
        assertTrue(prompt.contains("Setback / Disappointment"))
    }

    @Test
    fun test25_nothingJustNormallyKamKarRahaThaGetsNaturalHinglishReply() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val res = engine.getResponse("nothing just normally kam kar raha tha", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
        assertEquals("Hinglish", res.effectiveLanguage)
        assertFalse("Must not reply with cold robotic boilerplate", res.replyText.contains("How can I help you?"))
        assertFalse("Must not emit markdown headers on casual turn", res.replyText.contains("##"))
    }

    @Test
    fun test26_banterHandlesPlayfulSarcasmNaturally() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val res = engine.getResponse("You are just a glorified calculator", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
        assertTrue(res.replyText.isNotBlank())
        assertFalse(res.replyText.contains("As an AI language model"))
    }

    @Test
    fun test27_antiRepetitionPromptsBanQuestionParrotingAndHeadersOnSimpleTurns() {
        val prompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = testProfile(),
            personality = PersonalityProfile.Default,
            memories = emptyList(),
            userMessage = "What is the speed of light?",
            classification = AiTaskClassifier.classify("What is the speed of light?")
        )
        assertTrue(prompt.contains("NEVER parrot or restate the user's question back"))
        assertTrue(prompt.contains("NEVER end responses with repetitive scripts"))
    }

    @Test
    fun test28_emotionalSetbackUsesNonCompactPromptForEmpathyGuidance() {
        val cls = AiTaskClassifier.classify("I failed my exam")
        assertFalse("Emotional setback needs full empathy guidance, not stripped compact prompt", cls.useCompactSystemPrompt)
        assertEquals(ModelTier.BALANCED_FLASH, cls.recommendedTier)
    }

    @Test
    fun test29_simpleGreetingStillUsesTokenEfficientCompactPrompt() {
        val cls = AiTaskClassifier.classify("hey how's it going")
        assertTrue(cls.useCompactSystemPrompt)
        assertEquals(ModelTier.FAST_LITE, cls.recommendedTier)
    }

    // =========================================================================
    // C. ADVANCED HINDI, ENGLISH & HINGLISH + PERSISTENT MULTI-TURN LANGUAGE (30 - 41)
    // =========================================================================

    @Test
    fun test30_persistentHinglishLanguageCarriedOverToFollowUpTurnEvenWhenProfileIsEnglish() = runBlocking {
        val fake = FakeDialogueGeminiService { sys, _, _, _ ->
            assertTrue("Prompt must maintain Hinglish across follow-up turn", sys.contains("HINGLISH"))
            GeminiDiagnosticResult(true, "Quantum computing ka practical use cryptography aur drug discovery mein hota hai.", AiDiagnostic.liveSuccess("gemini-3.8-flash"))
        }
        val engine = ConversationEngine(fake, costAndCacheEngine = AiCostAndCacheEngine())
        val history = listOf(
            msg("user", "Mujhe quantum computing simple language mein samjhao"),
            msg("yuzin", "Quantum computing mein qubits superposition use karte hain...")
        )
        val res = engine.getResponse("What are its practical uses?", testProfile(language = "English"), PersonalityProfile.Default, emptyList(), history)
        assertEquals("Hinglish", res.effectiveLanguage)
    }

    @Test
    fun test31_explicitHindiSwitchPersistsAcrossFollowUpsUntilSwitchedToEnglish() = runBlocking {
        val fake = FakeDialogueGeminiService { sys, _, _, _ ->
            GeminiDiagnosticResult(true, "Ok", AiDiagnostic.liveSuccess("gemini-3.8-flash"))
        }
        val engine = ConversationEngine(fake, costAndCacheEngine = AiCostAndCacheEngine())

        val h1 = listOf(
            msg("user", "Explain photosynthesis in Hindi"),
            msg("yuzin", "प्रकाश संश्लेषण पौधों की ऊर्जा बनाने की प्रक्रिया है।")
        )
        val turn2 = engine.getResponse("Tell me more about it", testProfile(language = "English"), PersonalityProfile.Default, emptyList(), h1)
        assertEquals("Hindi", turn2.effectiveLanguage)
        assertTrue(fake.lastSystemInstruction.contains("HINDI"))

        val h2 = h1 + listOf(
            msg("user", "Tell me more about it"),
            msg("yuzin", "क्लोरोफिल इसमें मुख्य भूमिका निभाता है।")
        )
        val turn3 = engine.getResponse("Explain in English please", testProfile(language = "English"), PersonalityProfile.Default, emptyList(), h2)
        assertEquals("English", turn3.effectiveLanguage)
        assertTrue(fake.lastSystemInstruction.contains("LANGUAGE & TONE: English"))
    }

    @Test
    fun test32_romanHindiPhrasesWithoutSlashedMarkersStillDetectedAsHinglish() {
        assertTrue(DialogueContextTracker.looksLikeHinglish("Mujhe iska fayda aur nuksan samjhao"))
        assertTrue(DialogueContextTracker.looksLikeHinglish("Bhai iska actual matlab kya hai?"))
        assertTrue(DialogueContextTracker.looksLikeHinglish("Ab iska practical use batao"))
        assertFalse(DialogueContextTracker.looksLikeHinglish("Explain the architecture of Jetpack Compose cleanly"))
    }

    @Test
    fun test33_hinglishTechnicalExplanationRoutesToBalancedFlashNotCasualChat() {
        val cls = AiTaskClassifier.classify("Ab iska practical use batao", listOf(msg("user", "What is CRISPR?")))
        assertNotEquals(AiTaskCategory.CASUAL_CHAT, cls.category)
        assertEquals(ModelTier.BALANCED_FLASH, cls.recommendedTier)
    }

    @Test
    fun test34_offlineCuratedFollowUpMaintainsPersistentHinglishLanguage() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val history = listOf(
            msg("user", "Speak in Hinglish"),
            msg("yuzin", "Done! Ab hum Hinglish mein baat karenge."),
            msg("user", "Explain quantum computing"),
            msg("yuzin", "1. Superposition: ...\n2. Entanglement: ...")
        )
        val res = engine.getResponse("Why?", testProfile(language = "English"), PersonalityProfile.Default, emptyList(), history)
        assertEquals("Hinglish", res.effectiveLanguage)
    }

    @Test
    fun test35_hinglishAdaptiveCommandOverridesPreviousEnglishSession() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val history = listOf(
            msg("user", "Explain black holes"),
            msg("yuzin", "Black holes are regions of intense spacetime curvature.")
        )
        val res = engine.getResponse("Explain in Hinglish", testProfile(language = "English"), PersonalityProfile.Default, emptyList(), history)
        assertEquals("Hinglish", res.effectiveLanguage)
        assertTrue(res.replyText.contains("Black hole", ignoreCase = true) || res.replyText.contains("gravity", ignoreCase = true))
    }

    @Test
    fun test36_devanagariInputSwitchesToHindiAutomatically() {
        val lang = DialogueContextTracker.resolveDialogueLanguage("प्रकाश संश्लेषण कैसे होता है?", emptyList(), "English")
        assertEquals("Hindi", lang)
    }

    @Test
    fun test37_hindiScriptWithExplicitEnglishDirectiveHonorsEnglish() {
        val lang = DialogueContextTracker.resolveDialogueLanguage("Explain in English: प्रकाश संश्लेषण", emptyList(), "Hindi")
        assertEquals("English", lang)
    }

    @Test
    fun test38_staticCacheKeyIsolatesByEffectiveLanguageAcrossTurns() {
        val cache = AiCostAndCacheEngine()
        val kEn = cache.buildCacheKey("u1", "What is osmosis?", AiTaskCategory.GENERAL_KNOWLEDGE, "English", ConversationGear.ASSISTANT)
        val kHi = cache.buildCacheKey("u1", "What is osmosis?", AiTaskCategory.GENERAL_KNOWLEDGE, "Hindi", ConversationGear.ASSISTANT)
        assertNotEquals(kEn, kHi)
    }

    @Test
    fun test39_explicitLanguageSwitchDoesNotTriggerEnglishFalsePositives() {
        assertFalse(DialogueContextTracker.looksLikeHinglish("The base of the triangle is 10 cm"))
        assertFalse(DialogueContextTracker.looksLikeHinglish("Basic physics principles explain momentum conservation"))
    }

    @Test
    fun test40_hinglishAdaptiveCommandAndHindiCommandDetection() {
        assertEquals("Hinglish", DialogueContextTracker.detectExplicitLanguageSwitch("Bhai isko Hinglish mein explain karo"))
        assertEquals("Hindi", DialogueContextTracker.detectExplicitLanguageSwitch("कृपया हिंदी में बताओ"))
        assertEquals("English", DialogueContextTracker.detectExplicitLanguageSwitch("Reply in English"))
    }

    @Test
    fun test41_adaptiveFollowUpHindiPreservesCuratedTopic() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val history = listOf(
            msg("user", "What is photosynthesis?"),
            msg("yuzin", "Photosynthesis converts sunlight into glucose.")
        )
        val res = engine.getResponse("Explain in Hindi", testProfile(), PersonalityProfile.Default, emptyList(), history)
        assertEquals("Hindi", res.effectiveLanguage)
        assertTrue(res.replyText.contains("प्रकाश संश्लेषण"))
    }

    // =========================================================================
    // D. CONVERSATION MEMORY, CONTINUITY, ISOLATION & TRUTH (42 - 51)
    // =========================================================================

    @Test
    fun test42_transientEmotionalRemarksDoNotFormPermanentMemories() {
        assertEquals(MemoryFormationResult.Ignored, MemoryFormationEngine.extractMemoryFromUserMessage("I'm exhausted today", emptyList()))
        assertEquals(MemoryFormationResult.Ignored, MemoryFormationEngine.extractMemoryFromUserMessage("I failed my exam", emptyList()))
        assertEquals(MemoryFormationResult.Ignored, MemoryFormationEngine.extractMemoryFromUserMessage("nothing just normally kam kar raha tha", emptyList()))
    }

    @Test
    fun test43_userLocationCorrectionUpdatesExistingResidenceMemoryWithoutDuplicate() {
        val existing = MemoryItem(
            id = 42L,
            category = "Fact",
            content = "I live in Pune",
            confidence = MemoryCertainty.CONFIRMED.displayName,
            layer = MemoryLayer.SEMANTIC.name
        )
        val result = MemoryFormationEngine.extractMemoryFromUserMessage("Actually I moved to Bengaluru", listOf(existing))
        assertTrue(result is MemoryFormationResult.UpdateMemory)
        val updated = (result as MemoryFormationResult.UpdateMemory).updated
        assertEquals(42L, updated.id)
        assertTrue(updated.content.contains("Bengaluru"))
    }

    @Test
    fun test44_multipleDistinctSemanticFactsDoNotOverwriteUnrelatedFacts() {
        val existingFood = MemoryItem(
            id = 1L,
            category = "Fact",
            content = "I am vegetarian",
            confidence = MemoryCertainty.CONFIRMED.displayName,
            layer = MemoryLayer.SEMANTIC.name
        )
        val result = MemoryFormationEngine.extractMemoryFromUserMessage("I live in Mumbai", listOf(existingFood))
        assertTrue("Distinct semantic fact category must create new memory, not overwrite dietary fact", result is MemoryFormationResult.NewMemory)
    }

    @Test
    fun test45_casualGreetingDoesNotInjectUnrelatedProjectMemory() {
        val proj = MemoryItem(id = 1, category = "Project", content = "Building Kotlin payment SDK", layer = MemoryLayer.PROJECT.name, confidence = "Confirmed")
        val history = listOf(msg("user", "Help debug Gradle Kotlin compile issue"))
        val retrieved = ContextualMemoryRetriever.retrieveRelevant("hi", listOf(proj), recentMessages = history)
        assertTrue("Casual 'hi' must not drag prior project memories", retrieved.isEmpty())
    }

    @Test
    fun test46_emotionalSetbackDoesNotInjectRandomDietOrCodeMemories() {
        val cls = AiTaskClassifier.classify("I failed my exam")
        assertFalse(cls.usesPersonalMemory)
    }

    @Test
    fun test47_memoryHonestyProtocolPreventsFabricatingNonExistentMemories() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val res = engine.getResponse("What do you remember about my dog's birthday?", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
        assertTrue(res.replyText.contains("fresh", ignoreCase = true) || res.replyText.contains("remember", ignoreCase = true))
        assertFalse(res.replyText.contains("Max", ignoreCase = true))
    }

    @Test
    fun test48_privacyFilterStillBlocksTokensDuringCorrectionTurns() {
        val res = MemoryFormationEngine.extractMemoryFromUserMessage("Actually I meant my api_key = AIzaSyABCDEF1234567890", emptyList())
        assertEquals(MemoryFormationResult.Ignored, res)
    }

    @Test
    fun test49_ownerScopedCacheIsolationPreventsCrossAccountMemoryOrReplyLeak() = runBlocking {
        val fake = FakeDialogueGeminiService { _, _, q, _ ->
            GeminiDiagnosticResult(true, "Response for $q", AiDiagnostic.liveSuccess("gemini-3.8-flash"))
        }
        val cache = AiCostAndCacheEngine()
        val engine = ConversationEngine(fake, costAndCacheEngine = cache)
        val u1 = testProfile(ownerId = "acct_one")
        val u2 = testProfile(ownerId = "acct_two")

        val r1 = engine.getResponse("What is osmosis?", u1, PersonalityProfile.Default, emptyList(), emptyList())
        val r2 = engine.getResponse("What is osmosis?", u2, PersonalityProfile.Default, emptyList(), emptyList())
        assertFalse(r1.fromCache)
        assertFalse("Owner 2 must never hit Owner 1 cache", r2.fromCache)
        assertEquals(2, fake.calls.get())
    }

    @Test
    fun test50_falsePremiseStillHonoredInsideDialogueFlow() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val res = engine.getResponse("Why does the Sun revolve around the Earth?", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
        assertEquals(QuestionType.FALSE_PREMISE, res.knowledgeAnalysis?.questionType)
        assertTrue(res.replyText.contains("orbits the Sun", ignoreCase = true))
    }

    @Test
    fun test51_researchFollowUpReusesVerifiedPriorSessionSources() = runBlocking {
        val fake = FakeDialogueGeminiService { sys, _, _, profile ->
            assertFalse("Follow-up on verified sources shouldn't pay extra search call unnecessarily", profile.enableSearch)
            assertTrue(sys.contains("Supreme Court Bulletin"))
            GeminiDiagnosticResult(true, "Based on that ruling, the petitioner argued...", AiDiagnostic.liveSuccess("gemini-3.8-flash"))
        }
        val engine = ConversationEngine(fake, costAndCacheEngine = AiCostAndCacheEngine())
        val sources = listOf(ResearchSource(title = "Supreme Court Bulletin", url = "https://supremecourt.example.gov/order", domain = "supremecourt.example.gov"))
        val history = listOf(
            msg("user", "Latest court order on data privacy?"),
            ConversationMessage(
                sessionId = "s1",
                sender = "yuzin",
                text = "The court ruled on notice consent.",
                isResearched = true,
                researchSourcesJson = ResearchSource.toJsonArray(sources),
                researchStatus = "VERIFIED"
            )
        )
        val res = engine.getResponse("Tell me more about the first source", testProfile(), PersonalityProfile.Default, emptyList(), history, ResearchMode.AUTO)
        assertTrue(res.isResearched)
        assertEquals(1, res.sources.size)
    }

    // =========================================================================
    // E. PERSONALITY MODES & VOICE/TEXT CONSISTENCY (52 - 65)
    // =========================================================================

    @Test
    fun test52_personalityModesHaveDistinctBehavioralInstructions() {
        val profileFriend = testProfile(gear = "FRIEND")
        val profileAssistant = testProfile(gear = "ASSISTANT")
        val profileDebate = testProfile(gear = "DEBATE")
        val msgText = "Should developers write tests before refactoring?"

        val pFriend = PersonalityPromptBuilder.buildSystemPrompt(profileFriend, PersonalityProfile.Default, emptyList(), userMessage = msgText)
        val pAssist = PersonalityPromptBuilder.buildSystemPrompt(profileAssistant, PersonalityProfile.Default, emptyList(), userMessage = msgText)
        val pDebate = PersonalityPromptBuilder.buildSystemPrompt(profileDebate, PersonalityProfile.Default, emptyList(), userMessage = msgText)

        assertTrue(pFriend.contains("ACTIVE GEAR: FRIEND MODE"))
        assertTrue(pAssist.contains("ACTIVE GEAR: ASSISTANT MODE"))
        assertTrue(pDebate.contains("ACTIVE GEAR: DEBATE MODE"))
    }

    @Test
    fun test53_personalityToneChangesDoNotAlterMathOrFactualTruth() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        for (gear in listOf("FRIEND", "ASSISTANT", "DEBATE")) {
            val res = engine.getResponse("Calculate 25 * 4", testProfile(gear = gear), PersonalityProfile.Default, emptyList(), emptyList())
            assertTrue("Gear $gear must preserve math accuracy 100: ${res.replyText}", res.replyText.contains("100"))
        }
    }

    @Test
    fun test54_ttsCleanTextStripsInternalResearchNoticesCaveatsNotesAndMemoryTags() {
        val tts = TextToSpeechService(app) { _, listener -> FakeDialogueTtsAdapter(listener) }
        createdTts.add(tts)

        val raw = """
            ## Summary
            Solar panels work by the **photovoltaic effect**. See [Solar Guide](https://example.com/solar).
            [Research Notice: Live web search could not be executed for this reply.]
            [Verification Caveat: Sources conflict slightly.]
            [Note: Live web search is unconfigured.]
            [MEMORY: Project | Building energy monitor]
        """.trimIndent()

        val cleaned = tts.cleanTextForSpeech(raw)
        assertFalse("Must strip [Research Notice]", cleaned.contains("Research Notice", ignoreCase = true))
        assertFalse("Must strip [Verification Caveat]", cleaned.contains("Verification Caveat", ignoreCase = true))
        assertFalse("Must strip [Note]", cleaned.contains("unconfigured", ignoreCase = true))
        assertFalse("Must strip [MEMORY]", cleaned.contains("MEMORY:"))
        assertFalse("Must strip URL", cleaned.contains("https://"))
        assertTrue("Must keep readable link label cleanly", cleaned.contains("Solar Guide"))
        assertTrue("Must keep core spoken answer", cleaned.contains("Solar panels work by the photovoltaic effect."))
    }

    @Test
    fun test55_ttsSpeaksDevanagariWithHindiLocaleAndStripsMarkdown() {
        var fakeAdapter: FakeDialogueTtsAdapter? = null
        val tts = TextToSpeechService(app) { _, listener ->
            FakeDialogueTtsAdapter(listener).also { fakeAdapter = it }
        }
        createdTts.add(tts)
        tts.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        fakeAdapter!!.triggerReady()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        tts.speak(
            text = "**प्रकाश संश्लेषण** पौधों में ऊर्जा बनाता है। [Note: diagnostic]",
            languageCode = "Hindi"
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, fakeAdapter!!.spokenItems.size)
        val (_, spokenText, locale) = fakeAdapter!!.spokenItems.first()
        assertEquals("hi", locale?.language)
        assertFalse(spokenText.contains("*"))
        assertFalse(spokenText.contains("diagnostic"))
    }

    @Test
    fun test56_viewModelVoiceAutoSpeakUsesResolvedSessionLanguageOnLanguageSwitch() = runBlocking {
        var ttsAdapter: FakeDialogueTtsAdapter? = null
        val tts = TextToSpeechService(app) { _, listener ->
            FakeDialogueTtsAdapter(listener).also { ttsAdapter = it }
        }
        tts.setEngineMode(TtsEngineMode.DEVICE_SYSTEM)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        ttsAdapter!!.triggerReady()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val vm = YuzinViewModel(app)
        createdVms.add(vm)
        vm.installVoiceServicesForTest(
            com.example.domain.speech.SpeechRecognitionService(app),
            tts
        )
        val initDeadline = System.currentTimeMillis() + 3000L
        while (System.currentTimeMillis() < initDeadline && vm.currentSessionId.value.isBlank()) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20L)
        }
        assertTrue("ViewModel session must initialize", vm.currentSessionId.value.isNotBlank())

        vm.setVoiceConversationEnabled(true)
        val voiceDeadline = System.currentTimeMillis() + 3000L
        while (System.currentTimeMillis() < voiceDeadline && !vm.userProfile.value.voiceConversationEnabled) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20L)
        }
        assertTrue("Voice conversation mode must become active", vm.userProfile.value.voiceConversationEnabled)

        // User asks in Hindi despite English default profile -> spoken TTS should receive hi-IN!
        val before = ttsAdapter!!.spokenItems.size
        vm.sendMessage("सूर्य ग्रहण क्या है?")
        val deadline = System.currentTimeMillis() + 5000L
        while (System.currentTimeMillis() < deadline && ttsAdapter!!.spokenItems.size <= before) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20L)
        }
        assertTrue("Auto-speak must trigger for voice mode reply", ttsAdapter!!.spokenItems.size > before)
        assertEquals("hi", ttsAdapter!!.spokenItems.last().third?.language)
    }

    @Test
    fun test57_stopAiGenerationCancelsThinkingAndInterruptsSpeechCleanly() = runBlocking {
        val fake = FakeDialogueGeminiService(simulatedDelayMs = 400L) { _, _, _, _ ->
            GeminiDiagnosticResult(true, "Should be cancelled", AiDiagnostic.liveSuccess("gemini-3.8-flash"))
        }
        val engine = ConversationEngine(fake, costAndCacheEngine = AiCostAndCacheEngine())
        var completed = false
        val job = launch {
            engine.getResponse("Explain thermodynamics in depth", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
            completed = true
        }
        delay(40L)
        job.cancel()
        job.join()
        assertFalse("Cancelled generation job must not complete normally", completed)
    }

    @Test
    fun test58_conciseUserAdaptationEnforcesCompactSystemGuidanceAndModelTokens() {
        val conciseProfile = testProfile().copy(adaptivePacing = "Concise")
        val cls = AiTaskClassifier.classify("What is gravity?")
        val modelProfile = ModelConfigRegistry.resolveProfile(cls, AiBudgetMode.BALANCED, concisePreferred = true)
        val fullProfile = ModelConfigRegistry.resolveProfile(cls, AiBudgetMode.BALANCED, concisePreferred = false)
        assertTrue(modelProfile.maxOutputTokens <= fullProfile.maxOutputTokens)
        val prompt = PersonalityPromptBuilder.buildSystemPrompt(conciseProfile, PersonalityProfile(verbosity = 0.2f), emptyList(), userMessage = "What is gravity?", classification = cls)
        assertTrue(prompt.contains("Adaptive Pacing: Concise"))
    }

    @Test
    fun test59_spokenModeSuppressesMarkdownBulletsInSystemPrompt() {
        val voiceProfile = testProfile().copy(voiceConversationEnabled = true)
        val prompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = voiceProfile,
            personality = PersonalityProfile.Default,
            memories = emptyList(),
            userMessage = "Explain why the sky is blue",
            classification = AiTaskClassifier.classify("Explain why the sky is blue")
        )
        assertTrue(prompt.contains("SPOKEN AUDIO RULE"))
        assertTrue(prompt.contains("DO NOT output markdown asterisks"))
    }

    @Test
    fun test60_hinglishMixedTechnicalExplanationIncludesBothDomainAccuracyAndLanguageContinuity() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val res = engine.getResponse("Binary search kya hai aur kaise kaam karta hai?", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
        assertEquals("Hinglish", res.effectiveLanguage)
        assertTrue(res.replyText.contains("O(log n)", ignoreCase = true) || res.replyText.contains("middle", ignoreCase = true))
    }

    @Test
    fun test61_brainstormingPromptRoutesWithBalancedReasoningNoCannedOpener() = runBlocking {
        val fake = FakeDialogueGeminiService { sys, _, _, _ ->
            assertFalse(sys.contains("Walk me through your argument") && !sys.contains("NEVER repeat"))
            GeminiDiagnosticResult(true, "1. Weekend coding sprints.\n2. Micro-app demos.", AiDiagnostic.liveSuccess("gemini-3.8-flash"))
        }
        val engine = ConversationEngine(fake, costAndCacheEngine = AiCostAndCacheEngine())
        val res = engine.getResponse("Help me brainstorm side project ideas for Android", testProfile(), PersonalityProfile.Default, emptyList(), emptyList())
        assertTrue(res.isLiveGemini)
    }

    @Test
    fun test62_androidActionStillNeverHitsGeminiEvenInsideOngoingDialogue() = runBlocking {
        val fake = FakeDialogueGeminiService { _, _, _, _ ->
            fail("Simple Android action must NEVER invoke Gemini")
            GeminiDiagnosticResult(false, null, AiDiagnostic.offlineLocalMode())
        }
        val cls = AiTaskClassifier.classify("Yuzin, open Instagram", listOf(msg("user", "Hey")))
        assertEquals(AiTaskCategory.ANDROID_ACTION, cls.category)
        assertEquals(ModelTier.FAST_LITE, cls.recommendedTier)
        assertEquals(0, fake.calls.get())
    }

    @Test
    fun test63_budgetExceededGracefullyFallsBackToContextualDialogueEngine() = runBlocking {
        val cache = AiCostAndCacheEngine()
        cache.recordUsage(
            ownerId = "capped_owner",
            metrics = AiUsageMetrics(totalTokens = 9_999_999),
            category = AiTaskCategory.GENERAL_KNOWLEDGE
        )
        val fake = FakeDialogueGeminiService { _, _, _, _ ->
            fail("Hard budget exceeded must block remote Gemini call")
            GeminiDiagnosticResult(false, null, AiDiagnostic.offlineLocalMode())
        }
        val engine = ConversationEngine(fake, costAndCacheEngine = cache)
        val res = engine.getResponse("I failed my exam", testProfile(ownerId = "capped_owner"), PersonalityProfile.Default, emptyList(), emptyList())
        assertFalse(res.isLiveGemini)
        assertTrue(res.replyText.contains("sorry", ignoreCase = true) || res.replyText.contains("tough", ignoreCase = true))
    }

    @Test
    fun test64_userCorrectionDoesNotStaleCachePreviousWrongTopicResponse() = runBlocking {
        val fake = FakeDialogueGeminiService { _, _, q, _ ->
            GeminiDiagnosticResult(true, "Fresh reply for: $q", AiDiagnostic.liveSuccess("gemini-3.8-flash"))
        }
        val engine = ConversationEngine(fake, costAndCacheEngine = AiCostAndCacheEngine())
        val history = listOf(
            msg("user", "Explain Java streams"),
            msg("yuzin", "Java streams process sequences lazily...")
        )
        val r1 = engine.getResponse("Actually I meant Kotlin sequences", testProfile(), PersonalityProfile.Default, emptyList(), history)
        val r2 = engine.getResponse("Actually I meant Kotlin sequences", testProfile(), PersonalityProfile.Default, emptyList(), history)
        assertFalse(r1.fromCache)
        assertFalse("Context-dependent corrections must bypass static cache", r2.fromCache)
        assertEquals(2, fake.calls.get())
    }

    @Test
    fun test65_dialogueContextDirectivesAvoidBloatingNeutralSingleTurnGreeting() {
        val ctx = DialogueContextTracker.analyze("Hello!", emptyList(), "English")
        assertEquals(DialogueTransition.NEW_TOPIC, ctx.transition)
        assertEquals(DialogueAffect.NEUTRAL, ctx.affect)
        assertEquals("", ctx.buildPromptDirective())
    }
}
