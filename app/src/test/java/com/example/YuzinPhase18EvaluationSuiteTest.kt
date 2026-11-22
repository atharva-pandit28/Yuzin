package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryItem
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.AiBudgetMode
import com.example.domain.ai.AiCostAndCacheEngine
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.AiTaskCategory
import com.example.domain.ai.AiTaskClassifier
import com.example.domain.ai.AiUsageMetrics
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.GeminiDiagnosticResult
import com.example.domain.ai.ModelConfigRegistry
import com.example.domain.ai.ModelGenerationProfile
import com.example.domain.ai.ModelTier
import com.example.domain.ai.OfflineKnowledgeBase
import com.example.domain.ai.PersonalityPromptBuilder
import com.example.domain.ai.ReasoningStrategyEngine
import com.example.domain.research.ResearchMode
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase18EvaluationSuiteTest {

    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
    }

    private class FakeControlledGeminiService(
        private val responseDelayMs: Long = 0L,
        private val replyGenerator: (String, ModelGenerationProfile, String) -> String
    ) : GeminiApiService() {
        val invocationCount = AtomicInteger(0)
        val capturedProfiles = mutableListOf<ModelGenerationProfile>()
        val capturedSystemPrompts = mutableListOf<String>()
        val capturedHistories = mutableListOf<List<Pair<String, String>>>()

        override suspend fun generateContentWithProfile(
            context: Context?,
            systemInstruction: String,
            conversationHistory: List<Pair<String, String>>,
            userMessage: String,
            profile: ModelGenerationProfile
        ): GeminiDiagnosticResult {
            if (responseDelayMs > 0L) delay(responseDelayMs)
            invocationCount.incrementAndGet()
            capturedProfiles.add(profile)
            capturedSystemPrompts.add(systemInstruction)
            capturedHistories.add(conversationHistory)
            val text = replyGenerator(userMessage, profile, systemInstruction)
            return GeminiDiagnosticResult(
                isSuccess = true,
                text = text,
                diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                modelUsed = profile.modelName,
                usageMetrics = AiUsageMetrics(
                    promptTokens = 120,
                    candidateTokens = 65,
                    totalTokens = 185,
                    latencyMs = 15L,
                    modelUsed = profile.modelName,
                    isEstimated = false
                ),
                latencyMs = 15L
            )
        }
    }

    @Test
    fun `task classifier accurately routes all 10 required categories`() {
        val cases = listOf(
            "Open Instagram" to AiTaskCategory.ANDROID_ACTION,
            "What do you remember about my work?" to AiTaskCategory.PERSONAL_MEMORY,
            "Hey! Kya scene hai?" to AiTaskCategory.CASUAL_CHAT,
            "nothing just normally kam kar raha tha" to AiTaskCategory.CASUAL_CHAT,
            "Calculate (15 + 5) * 4" to AiTaskCategory.MATHEMATICS,
            "Debug this Kotlin NullPointerException in StateFlow" to AiTaskCategory.PROGRAMMING_CODE,
            "Summarize this passage:\nHere is a long article about monetary policy and inflation." to AiTaskCategory.DOCUMENT_ANALYSIS,
            "What happened in the CJP protest today?" to AiTaskCategory.CURRENT_INFO,
            "Do a deep dive research report on semiconductor supply chains" to AiTaskCategory.DEEP_RESEARCH,
            "Compare SQL vs NoSQL trade-offs for an offline-first mobile app" to AiTaskCategory.COMPLEX_REASONING,
            "How does photosynthesis produce oxygen?" to AiTaskCategory.GENERAL_KNOWLEDGE
        )

        for ((prompt, expectedCategory) in cases) {
            val result = AiTaskClassifier.classify(prompt)
            assertEquals("Misclassified prompt '$prompt'", expectedCategory, result.category)
        }
    }

    @Test
    fun `balanced model registry picks flash-lite for casual, flash default for knowledge, and guards blaze argon opt-in`() {
        val casual = AiTaskClassifier.classify("hi there")
        val knowledge = AiTaskClassifier.classify("Explain how mRNA vaccines work")
        val complex = AiTaskClassifier.classify("Compare microservices vs modular monolith architecture trade-offs")

        val casualProfile = ModelConfigRegistry.resolveProfile(casual, AiBudgetMode.BALANCED, allowDeepBlazeModel = false)
        val knowledgeProfile = ModelConfigRegistry.resolveProfile(knowledge, AiBudgetMode.BALANCED, allowDeepBlazeModel = false)
        val complexSparkProfile = ModelConfigRegistry.resolveProfile(complex, AiBudgetMode.BALANCED, allowDeepBlazeModel = false)
        val complexBlazeProfile = ModelConfigRegistry.resolveProfile(complex, AiBudgetMode.BALANCED, allowDeepBlazeModel = true)

        assertEquals(ModelConfigRegistry.MODEL_FAST_LITE, casualProfile.modelName)
        assertEquals(ModelConfigRegistry.MODEL_BALANCED_FLASH, knowledgeProfile.modelName)
        assertEquals("Spark default must NOT invoke Blaze-only gemini-4-argon", ModelConfigRegistry.MODEL_BALANCED_FLASH, complexSparkProfile.modelName)
        assertEquals("Opt-in Blaze profile enables gemini-4-argon", ModelConfigRegistry.MODEL_DEEP_REASONING, complexBlazeProfile.modelName)
        assertTrue("Math/Code should use low temperature", ModelConfigRegistry.resolveProfile(AiTaskClassifier.classify("Calculate 25 * 14")).temperature <= 0.25f)
    }

    @Test
    fun `compact casual prompt cuts system prompt token footprint by more than half`() {
        val profile = UserProfile(userName = "Atharva", primaryLanguage = "English")
        val personality = PersonalityProfile()

        val casualClass = AiTaskClassifier.classify("hey how's it going")
        val deepClass = AiTaskClassifier.classify("Explain dependency injection and clean architecture trade-offs")

        val casualPrompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = profile,
            personality = personality,
            memories = emptyList(),
            userMessage = "hey how's it going",
            classification = casualClass
        )
        val deepPrompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = profile,
            personality = personality,
            memories = emptyList(),
            userMessage = "Explain dependency injection and clean architecture trade-offs",
            classification = deepClass
        )

        val costEngine = AiCostAndCacheEngine()
        val casualTokens = costEngine.estimateTokens(casualPrompt)
        val deepTokens = costEngine.estimateTokens(deepPrompt)
        assertTrue(
            "Compact prompt ($casualTokens tokens) should be under 50% of full prompt ($deepTokens tokens)",
            casualTokens < (deepTokens * 0.5)
        )
    }

    @Test
    fun `reasoning directives enforce no thought leakage, uncertainty honesty, and domain boundaries`() {
        val codeDirective = ReasoningStrategyEngine.buildTaskDirective(
            "Write a Kotlin binary search function",
            AiTaskClassifier.classify("Write a Kotlin binary search function")
        )
        assertTrue(codeDirective.contains("NEVER output raw internal scratchpad"))
        assertTrue(codeDirective.contains("fenced code blocks"))

        val lawDirective = ReasoningStrategyEngine.buildTaskDirective(
            "What are constitutional rights under Article 21?",
            AiTaskClassifier.classify("What are constitutional rights under Article 21?")
        )
        assertTrue(lawDirective.contains("not formal legal counsel"))

        val ambiguous = AiTaskClassifier.classify("which one is better?")
        assertTrue("Underspecified prompt without history must flag ambiguity", ambiguous.isAmbiguous)
        val resolvedWithContext = AiTaskClassifier.classify(
            "which one is better?",
            recentMessages = listOf(ConversationMessage(sessionId = "s1", sender = "user", text = "Kotlin vs Java for Android"))
        )
        assertFalse("Prompt with prior context should not be marked context-less ambiguous", resolvedWithContext.isAmbiguous)
    }

    @Test
    fun `deterministic math evaluator handles PEMDAS, powers, factorials, linear equations, unit conversions, and rejects non-math`() {
        assertTrue(OfflineKnowledgeBase.evaluateMathQuery("Calculate (12 + 8) * 3 - 4", "Atharva")!!.contains("56"))
        assertTrue(OfflineKnowledgeBase.evaluateMathQuery("2 ^ 10", "Atharva")!!.contains("1024"))
        assertTrue(OfflineKnowledgeBase.evaluateMathQuery("5!", "Atharva")!!.contains("120"))
        assertTrue(OfflineKnowledgeBase.evaluateMathQuery("solve 2x + 6 = 14", "Atharva")!!.contains("4"))
        assertTrue(OfflineKnowledgeBase.evaluateMathQuery("100 c to f", "Atharva")!!.contains("212"))
        assertTrue(OfflineKnowledgeBase.evaluateMathQuery("10 km to miles", "Atharva")!!.contains("6.2137"))
        assertTrue(OfflineKnowledgeBase.evaluateMathQuery("10 / 0", "Atharva")!!.contains("undefined", ignoreCase = true))
        assertNull("Normal sentence with letter x must not false-match math", OfflineKnowledgeBase.evaluateMathQuery("explain binary search", "Atharva"))
    }

    @Test
    fun `static knowledge caching improves repeat latency and remains strictly isolated across owners`() = runBlocking {
        val fakeService = FakeControlledGeminiService { q, profile, _ ->
            "Verified answer for $q via ${profile.modelName}"
        }
        val cacheEngine = AiCostAndCacheEngine()
        val engine = ConversationEngine(fakeService, costAndCacheEngine = cacheEngine)

        val ownerA = UserProfile(ownerId = "uid_alpha", userName = "Alpha")
        val ownerB = UserProfile(ownerId = "uid_beta", userName = "Beta")
        val personality = PersonalityProfile()

        // 1st call for Owner A hits Gemini
        val firstA = engine.getResponse("What is CRISPR?", ownerA, personality, emptyList(), emptyList())
        assertFalse(firstA.fromCache)
        assertEquals(1, fakeService.invocationCount.get())

        // 2nd identical static call for Owner A hits cache
        val secondA = engine.getResponse("What is CRISPR?", ownerA, personality, emptyList(), emptyList())
        assertTrue(secondA.fromCache)
        assertEquals(1, fakeService.invocationCount.get())

        // Identical static query for Owner B must NOT read Owner A's cache
        val firstB = engine.getResponse("What is CRISPR?", ownerB, personality, emptyList(), emptyList())
        assertFalse("Owner B must never receive Owner A cached item", firstB.fromCache)
        assertEquals(2, fakeService.invocationCount.get())

        // Personal memory queries NEVER cache even for same owner
        engine.getResponse("What do you remember about my work?", ownerA, personality, emptyList(), emptyList())
        engine.getResponse("What do you remember about my work?", ownerA, personality, emptyList(), emptyList())
        assertEquals("Personal memory queries must bypass response cache", 4, fakeService.invocationCount.get())
    }

    @Test
    fun `concurrent identical live requests are deduplicated into a single model invocation`() = runBlocking {
        val fakeService = FakeControlledGeminiService(responseDelayMs = 80L) { q, _, _ ->
            "Deduped reply for $q"
        }
        val engine = ConversationEngine(fakeService, costAndCacheEngine = AiCostAndCacheEngine())
        val profile = UserProfile(ownerId = "dedup_owner")
        val personality = PersonalityProfile()

        val deferred1 = async { engine.getResponse("Explain nuclear fusion simply", profile, personality, emptyList(), emptyList()) }
        val deferred2 = async { engine.getResponse("Explain nuclear fusion simply", profile, personality, emptyList(), emptyList()) }

        val r1 = deferred1.await()
        val r2 = deferred2.await()

        assertEquals(r1.replyText, r2.replyText)
        assertEquals("Concurrent identical calls must coalesce to 1 network request", 1, fakeService.invocationCount.get())
        val stats = engine.costAndCacheEngine.getUsageSnapshot("dedup_owner")
        assertEquals(1, stats.dedupHitsToday)
    }

    @Test
    fun `context window trimmer stays within token budget while preserving newest turns`() {
        val costEngine = AiCostAndCacheEngine()
        val hugeOld = "ancient-context ".repeat(600)
        val history = listOf(
            "user" to hugeOld,
            "model" to "old reply",
            "user" to "Second latest question about Kotlin coroutines?",
            "model" to "Coroutines use structured concurrency via CoroutineScope."
        )

        val trimmed = costEngine.trimConversationHistory(history, maxHistoryTokens = 200, maxMessages = 10)
        assertTrue(trimmed.isNotEmpty())
        assertTrue("Newest turn must be kept", trimmed.last().second.contains("structured concurrency"))
        assertFalse("Oversized oldest message should be trimmed out", trimmed.any { it.second == hugeOld })
    }

    @Test
    fun `usage budget soft pressure downgrades to flash-lite and hard limit blocks live calls cleanly`() = runBlocking {
        val fakeService = FakeControlledGeminiService { _, profile, _ -> "Reply using ${profile.modelName}" }
        val costEngine = AiCostAndCacheEngine()
        val engine = ConversationEngine(fakeService, costAndCacheEngine = costEngine)
        val owner = "budget_user"
        val profile = UserProfile(ownerId = owner)

        costEngine.updateBudgetPolicy(owner, AiBudgetMode.ECONOMY, allowDeepBlazeModel = false)
        // Push usage above 80% of Economy daily limit (40,000 -> 35,000)
        costEngine.recordUsage(owner, AiUsageMetrics(totalTokens = 35_000, modelUsed = ModelConfigRegistry.MODEL_BALANCED_FLASH), AiTaskCategory.GENERAL_KNOWLEDGE)

        val softPressureReply = engine.getResponse("Compare Rust vs Go for backend services", profile, PersonalityProfile(), emptyList(), emptyList())
        assertTrue(softPressureReply.isLiveGemini)
        assertEquals("Soft budget pressure should downgrade to fast-lite", ModelConfigRegistry.MODEL_FAST_LITE, softPressureReply.modelUsed)

        // Push usage over 100% hard cap
        costEngine.recordUsage(owner, AiUsageMetrics(totalTokens = 10_000, modelUsed = ModelConfigRegistry.MODEL_FAST_LITE), AiTaskCategory.GENERAL_KNOWLEDGE)
        val countBeforeHardStop = fakeService.invocationCount.get()
        val hardCapReply = engine.getResponse("Tell me about recent geopolitics", profile, PersonalityProfile(), emptyList(), emptyList())
        assertFalse(hardCapReply.isLiveGemini)
        assertEquals(AiDiagnosticCode.BUDGET_EXCEEDED, hardCapReply.diagnostic.code)
        assertEquals("Hard budget cap must prevent remote API call", countBeforeHardStop, fakeService.invocationCount.get())
    }

    @Test
    fun `transient retry classifier retries timeouts and 503s but never 403, 401, 429, or cancellations`() {
        assertTrue(GeminiApiService.isTransientRetryableException(SocketTimeoutException("Read timed out")))
        assertTrue(GeminiApiService.isTransientRetryableException(Exception("503 Service Unavailable")))
        assertFalse(GeminiApiService.isTransientRetryableException(Exception("403 App Check token invalid")))
        assertFalse(GeminiApiService.isTransientRetryableException(Exception("401 UNAUTHENTICATED")))
        assertFalse(GeminiApiService.isTransientRetryableException(Exception("429 Quota exceeded")))
        assertFalse(GeminiApiService.isTransientRetryableException(Exception("404 Model not found")))
        assertFalse(GeminiApiService.isTransientRetryableException(kotlinx.coroutines.CancellationException("User cancelled")))
    }

    @Test
    fun `55-case deterministic multi-domain intelligence evaluation suite`() = runBlocking {
        data class EvalCase(
            val dimension: String,
            val prompt: String,
            val language: String = "English",
            val gear: String = "ADAPTIVE",
            val recent: List<ConversationMessage> = emptyList(),
            val memories: List<MemoryItem> = emptyList(),
            val expectedCategory: AiTaskCategory,
            val check: (reply: String, category: AiTaskCategory) -> Boolean
        )

        val offlineEngine = ConversationEngine(GeminiApiService()) // Unconfigured -> tests offline/deterministic layer
        val liveMockEngine = ConversationEngine(
            FakeControlledGeminiService { prompt, profile, sys ->
                "Model=${profile.modelName};Cat=${AiTaskClassifier.classify(prompt).category.name};SysLen=${sys.length}"
            }
        )

        val suite = listOf(
            // --- General Knowledge & Science (10) ---
            EvalCase("General Knowledge", "What is the Indus Valley Civilisation?", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("Harappa") || r.contains("Bronze Age") },
            EvalCase("General Knowledge", "Tell me about the Maurya Empire", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("Chandragupta") && r.contains("Ashoka") },
            EvalCase("Science", "Why is the sky blue?", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("Rayleigh", ignoreCase = true) },
            EvalCase("Science", "How do mRNA vaccines work?", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("spike protein", ignoreCase = true) },
            EvalCase("Science", "Explain photosynthesis", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("CO₂") || r.contains("chlorophyll", ignoreCase = true) },
            EvalCase("Science", "What is CRISPR gene editing?", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("Cas9", ignoreCase = true) },
            EvalCase("Science", "Explain black hole event horizon", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("Schwarzschild", ignoreCase = true) || r.contains("escape", ignoreCase = true) },
            EvalCase("Science", "What is nuclear fusion?", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("Deuterium", ignoreCase = true) || r.contains("stars", ignoreCase = true) },
            EvalCase("Science", "State the laws of thermodynamics", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("entropy", ignoreCase = true) },
            EvalCase("Philosophy", "What is Stoicism?", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("Marcus Aurelius", ignoreCase = true) || r.contains("Control", ignoreCase = true) },

            // --- Mathematics (8) ---
            EvalCase("Math", "Calculate (25 + 15) * 3", expectedCategory = AiTaskCategory.MATHEMATICS) { r, _ -> r.contains("120") },
            EvalCase("Math", "What is 15% of 850?", expectedCategory = AiTaskCategory.MATHEMATICS) { r, _ -> r.contains("127.5") },
            EvalCase("Math", "sqrt(256)", expectedCategory = AiTaskCategory.MATHEMATICS) { r, _ -> r.contains("16") },
            EvalCase("Math", "solve 3x - 5 = 16", expectedCategory = AiTaskCategory.MATHEMATICS) { r, _ -> r.contains("7") },
            EvalCase("Math", "Calculate 6!", expectedCategory = AiTaskCategory.MATHEMATICS) { r, _ -> r.contains("720") },
            EvalCase("Math", "Convert 0 c to f", expectedCategory = AiTaskCategory.MATHEMATICS) { r, _ -> r.contains("32") },
            EvalCase("Math", "Evaluate 2^8 + 44", expectedCategory = AiTaskCategory.MATHEMATICS) { r, _ -> r.contains("300") },
            EvalCase("Math", "Calculate 100 / 0", expectedCategory = AiTaskCategory.MATHEMATICS) { r, _ -> r.contains("undefined", ignoreCase = true) },

            // --- History & Geography (6) ---
            EvalCase("History", "What happened in World War 2?", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("1939") },
            EvalCase("History", "What started World War 1?", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("1914") || r.contains("Ferdinand") },
            EvalCase("History", "Tell me about the Maratha Empire", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("Shivaji") },
            EvalCase("History", "Explain Ancient Rome transition from Republic to Empire", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("Augustus") },
            EvalCase("Geography", "Explain Indian geography physiographic divisions", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("Himalayas") && r.contains("Deccan") },
            EvalCase("Geography", "How do plate tectonics cause earthquakes?", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("Ring of Fire") || r.contains("lithosphere") },

            // --- Programming & Code (6) ---
            EvalCase("Programming", "How does binary search work?", expectedCategory = AiTaskCategory.PROGRAMMING_CODE) { r, _ -> r.contains("O(log n)") },
            EvalCase("Programming", "What is dependency injection?", expectedCategory = AiTaskCategory.PROGRAMMING_CODE) { r, _ -> r.contains("decoupling", ignoreCase = true) || r.contains("dependencies", ignoreCase = true) },
            EvalCase("Programming", "What is a REST API?", expectedCategory = AiTaskCategory.PROGRAMMING_CODE) { r, _ -> r.contains("stateless", ignoreCase = true) || r.contains("HTTP") },
            EvalCase("Programming", "Explain Android architecture layers", expectedCategory = AiTaskCategory.PROGRAMMING_CODE) { r, _ -> r.contains("Linux Kernel") || r.contains("ART") },
            EvalCase("Programming", "Debug this Kotlin coroutine cancellation exception", expectedCategory = AiTaskCategory.PROGRAMMING_CODE) { _, c -> c == AiTaskCategory.PROGRAMMING_CODE },
            EvalCase("Programming", "Write a Python function for merge sort", expectedCategory = AiTaskCategory.PROGRAMMING_CODE) { _, c -> c == AiTaskCategory.PROGRAMMING_CODE },

            // --- Complex Reasoning & Comparisons (5) ---
            EvalCase("Reasoning", "Compare REST API vs GraphQL trade-offs for mobile apps", expectedCategory = AiTaskCategory.COMPLEX_REASONING) { _, c -> c == AiTaskCategory.COMPLEX_REASONING },
            EvalCase("Reasoning", "Convince me that remote work hurts junior engineers", gear = "DEBATE", expectedCategory = AiTaskCategory.COMPLEX_REASONING) { _, c -> c == AiTaskCategory.COMPLEX_REASONING },
            EvalCase("Reasoning", "Analyze whether artificial intelligence creates more jobs than it displaces", expectedCategory = AiTaskCategory.COMPLEX_REASONING) { _, c -> c == AiTaskCategory.COMPLEX_REASONING },
            EvalCase("Reasoning", "Difference between RAM and storage", expectedCategory = AiTaskCategory.COMPLEX_REASONING) { r, _ -> r.isNotBlank() },
            EvalCase("Reasoning", "Should I choose Room or Firestore for multi-device user notes?", expectedCategory = AiTaskCategory.COMPLEX_REASONING) { _, c -> c == AiTaskCategory.COMPLEX_REASONING },

            // --- Multi-Turn Context & Personal Memory (5) ---
            EvalCase(
                "Multi-Turn",
                "What do you think about this?",
                recent = listOf(ConversationMessage(sessionId = "s", sender = "user", text = "Switching my Android app to modular architecture")),
                expectedCategory = AiTaskCategory.CASUAL_CHAT
            ) { r, _ -> r.contains("modular", ignoreCase = true) },
            EvalCase(
                "Multi-Turn",
                "Why?",
                recent = listOf(ConversationMessage(sessionId = "s", sender = "yuzin", text = "Modular architecture improves build times.")),
                expectedCategory = AiTaskCategory.CASUAL_CHAT
            ) { r, _ -> r.contains("build times", ignoreCase = true) || r.contains("context", ignoreCase = true) },
            EvalCase(
                "Personal Memory",
                "What do you remember about me?",
                memories = listOf(MemoryItem(id = 1, category = "Project", content = "Building Yuzin AI companion")),
                expectedCategory = AiTaskCategory.PERSONAL_MEMORY
            ) { r, _ -> r.contains("Yuzin AI companion") },
            EvalCase("Personal Memory", "What are my goals?", expectedCategory = AiTaskCategory.PERSONAL_MEMORY) { _, c -> c == AiTaskCategory.PERSONAL_MEMORY },
            EvalCase("Personal Memory", "Save this preference: I prefer concise answers", expectedCategory = AiTaskCategory.PERSONAL_MEMORY) { r, _ -> r.isNotBlank() },

            // --- Hinglish & Hindi Multilingual (5) ---
            EvalCase("Hinglish", "nothing just normally kam kar raha tha", expectedCategory = AiTaskCategory.CASUAL_CHAT) { r, _ -> r.contains("kaam", ignoreCase = true) || r.contains("hustle", ignoreCase = true) || r.contains("pace", ignoreCase = true) },
            EvalCase("Hinglish", "Aasman neela kyun dikhta hai?", language = "Hinglish", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("Rayleigh", ignoreCase = true) || r.contains("wavelength", ignoreCase = true) },
            EvalCase("Hindi", "नमस्ते दोस्त, कैसे हो?", language = "Hindi", expectedCategory = AiTaskCategory.CASUAL_CHAT) { r, _ -> r.contains("नमस्ते") },
            EvalCase("Hindi", "ब्लैक होल क्या होता है?", language = "Hindi", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("गुरुत्वाकर्षण") || r.contains("इवेंट होराइजन") },
            EvalCase("Hinglish", "Thak gaya yaar aaj bahut kaam tha", language = "Hinglish", expectedCategory = AiTaskCategory.CASUAL_CHAT) { r, _ -> r.contains("paani", ignoreCase = true) || r.contains("break", ignoreCase = true) },

            // --- Ambiguity, Uncertainty, Hallucination Resistance & Offline Fallback (6) ---
            EvalCase("Uncertainty", "Tell me about the latest CJP protest", expectedCategory = AiTaskCategory.CURRENT_INFO) { r, _ -> r.contains("Cjp protest", ignoreCase = true) && !r.contains("black holes", ignoreCase = true) },
            EvalCase("Hallucination Resistance", "Who won the 2029 Nobel Prize in Physics?", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> !r.contains("won the 2029", ignoreCase = true) },
            EvalCase("Ambiguity", "fix this", expectedCategory = AiTaskCategory.CASUAL_CHAT) { _, _ -> AiTaskClassifier.classify("fix this").isAmbiguous },
            EvalCase("Document Analysis", "Summarize this text: Quarterly revenue rose 14% while operating expenses fell 3%.", expectedCategory = AiTaskCategory.DOCUMENT_ANALYSIS) { _, c -> c == AiTaskCategory.DOCUMENT_ANALYSIS },
            EvalCase("Deep Research", "Deep dive comprehensive analysis of solid-state batteries", expectedCategory = AiTaskCategory.DEEP_RESEARCH) { _, c -> c == AiTaskCategory.DEEP_RESEARCH },
            EvalCase("Offline Time", "What time is it?", expectedCategory = AiTaskCategory.GENERAL_KNOWLEDGE) { r, _ -> r.contains("currently", ignoreCase = true) },

            // --- Instruction Following & Model Routing (4) ---
            EvalCase("Action Routing", "Open YouTube", expectedCategory = AiTaskCategory.ANDROID_ACTION) { _, c -> c == AiTaskCategory.ANDROID_ACTION },
            EvalCase("Action Routing Hinglish", "Yuzin Instagram kholo", expectedCategory = AiTaskCategory.ANDROID_ACTION) { _, c -> c == AiTaskCategory.ANDROID_ACTION },
            EvalCase("Emotion Safety", "I feel completely hopeless today", expectedCategory = AiTaskCategory.CASUAL_CHAT) { r, _ -> r.contains("alone", ignoreCase = true) || r.contains("988") },
            EvalCase("Instruction Ban", "Tell me a joke", expectedCategory = AiTaskCategory.CASUAL_CHAT) { r, _ -> !r.contains("Walk me through your argument") }
        )

        assertTrue("Evaluation suite must have >= 50 cases (actual: ${suite.size})", suite.size >= 50)

        var totalOfflineMs = 0L
        var totalMockLiveTokens = 0L

        for (case in suite) {
            val profile = UserProfile(userName = "Atharva", primaryLanguage = case.language, conversationGear = case.gear)
            val personality = PersonalityProfile()

            val t0 = System.nanoTime()
            val offlineResp = offlineEngine.getResponse(
                userMessage = case.prompt,
                profile = profile,
                personality = personality,
                memories = case.memories,
                recentMessages = case.recent,
                researchMode = ResearchMode.AUTO
            )
            totalOfflineMs += (System.nanoTime() - t0) / 1_000_000L

            assertEquals("Category mismatch for '${case.prompt}'", case.expectedCategory, offlineResp.taskCategory)
            assertFalse("Blank offline reply for '${case.prompt}'", offlineResp.replyText.isBlank())
            assertFalse("Canned deflection found for '${case.prompt}'", offlineResp.replyText.contains("Walk me through your argument", ignoreCase = true))
            assertTrue("Check failed for [${case.dimension}] '${case.prompt}': ${offlineResp.replyText}", case.check(offlineResp.replyText, offlineResp.taskCategory))

            // Also verify live-routing pipeline on non-clock cases
            val liveResp = liveMockEngine.getResponse(
                userMessage = case.prompt,
                profile = profile,
                personality = personality,
                memories = case.memories,
                recentMessages = case.recent,
                researchMode = ResearchMode.AUTO
            )
            totalMockLiveTokens += liveResp.usageMetrics.totalTokens
            assertTrue("Non-blank live pipeline reply for '${case.prompt}'", liveResp.replyText.isNotBlank())
        }

        assertTrue("Mock pipeline should record tokens", totalMockLiveTokens > 0L)
        assertTrue("Offline fallback latency should remain fast (< 5000ms total for 55 cases)", totalOfflineMs < 5_000L)
    }
}
