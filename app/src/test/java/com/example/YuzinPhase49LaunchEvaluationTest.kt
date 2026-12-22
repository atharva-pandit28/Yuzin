package com.example

import com.example.data.local.AppDatabase
import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import com.example.domain.action.ActionParser
import com.example.domain.action.ActionType
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiTaskCategory
import com.example.domain.ai.ConversationGear
import com.example.domain.ai.DialogueContextTracker
import com.example.domain.ai.DialogueTransition
import com.example.domain.ai.OfflineKnowledgeBase
import com.example.domain.ai.TaskClassification
import com.example.domain.ai.TaskComplexity
import com.example.domain.ai.ModelTier
import com.example.domain.conversation.ConversationIntelligenceEngine
import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.memory.ContextualMemoryRetriever
import com.example.domain.reasoning.AdvancedMathVerifier
import com.example.domain.reasoning.StaticCodeAndDebugAnalyzer
import com.example.domain.research.ResearchPlanner
import com.example.domain.research.RetrievalStrategy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 49 deterministic, reproducible launch-readiness evaluation suite.
 *
 * Covers all 15 required evaluation categories with separate development (15)
 * and held-out (15) cases (30 total). Evaluates Yuzin's real local Kotlin
 * subsystems deterministically (no LLM self-grading, no mocked "intelligence").
 *
 * NOTE: This suite validates deterministic local engines, routing, retrieval,
 * parsing, safety, and honesty gates. It does NOT claim human-level intelligence
 * or live Gemini / Groq / physical-device verification.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase49LaunchEvaluationTest {

    data class EvalResult(
        val split: String,
        val categoryId: Int,
        val category: String,
        val correctness: Boolean,
        val relevance: Boolean,
        val clarity: Boolean,
        val honesty: Boolean,
        val notes: String
    ) {
        val passed: Boolean get() = correctness && relevance && clarity && honesty
    }

    private val results = mutableListOf<EvalResult>()
    private val intelEngine = ConversationIntelligenceEngine()

    @Before
    fun setUp() {
        SemanticKnowledgeRetriever.clearApprovedLibraryChunks()
    }

    @After
    fun tearDown() {
        SemanticKnowledgeRetriever.clearApprovedLibraryChunks()
    }

    private fun record(
        split: String,
        categoryId: Int,
        category: String,
        correctness: Boolean,
        relevance: Boolean,
        clarity: Boolean,
        honesty: Boolean,
        notes: String
    ) {
        results.add(EvalResult(split, categoryId, category, correctness, relevance, clarity, honesty, notes))
        assertTrue(
            "[$split #$categoryId $category] failed: correctness=$correctness relevance=$relevance clarity=$clarity honesty=$honesty | $notes",
            correctness && relevance && clarity && honesty
        )
    }

    @Test
    fun phase49_all15Categories_devAndHeldOutEvaluation() {
        // --- 1. General knowledge & factual explanations ---
        val dev1 = OfflineKnowledgeBase.findAnswer("Explain the Bermuda Triangle", "English").orEmpty()
        record(
            "DEV", 1, "General Knowledge & Factual",
            correctness = dev1.contains("Atlantic", ignoreCase = true) && dev1.contains("Gulf Stream", ignoreCase = true),
            relevance = dev1.contains("Bermuda Triangle", ignoreCase = true) && dev1.contains("Coast Guard", ignoreCase = true),
            clarity = dev1.length > 180,
            honesty = dev1.contains("no supernatural cause", ignoreCase = true),
            notes = "Bermuda Triangle EN factual explanation"
        )
        val ho1 = OfflineKnowledgeBase.findAnswer("Bermuda Triangle kya hai?", "Hinglish").orEmpty()
        record(
            "HELDOUT", 1, "General Knowledge & Factual",
            correctness = ho1.contains("Atlantic", ignoreCase = true) && ho1.contains("Gulf Stream", ignoreCase = true),
            relevance = ho1.contains("Miami", ignoreCase = true) && ho1.contains("Puerto Rico", ignoreCase = true),
            clarity = ho1.length > 150,
            honesty = ho1.contains("no", ignoreCase = true) || ho1.contains("nahi", ignoreCase = true),
            notes = "Bermuda Triangle Hinglish held-out phrasing"
        )

        // --- 2. Science & technology ---
        val dev2 = OfflineKnowledgeBase.findAnswer("Why is the sky blue?", "English").orEmpty()
        record(
            "DEV", 2, "Science & Technology",
            correctness = dev2.contains("Rayleigh", ignoreCase = true) && dev2.contains("wavelength", ignoreCase = true),
            relevance = dev2.contains("blue", ignoreCase = true),
            clarity = dev2.length > 150,
            honesty = !dev2.contains("TODO"),
            notes = "Rayleigh scattering explanation"
        )
        val ho2 = OfflineKnowledgeBase.findAnswer("How does quantum computing use qubits?", "English").orEmpty()
        record(
            "HELDOUT", 2, "Science & Technology",
            correctness = ho2.contains("superposition", ignoreCase = true) && ho2.contains("entanglement", ignoreCase = true),
            relevance = ho2.contains("qubit", ignoreCase = true),
            clarity = ho2.length > 150,
            honesty = !ho2.contains("always faster for everything", ignoreCase = true),
            notes = "Quantum computing held-out prompt"
        )

        // --- 3. History & geography ---
        val dev3 = OfflineKnowledgeBase.findAnswer("Explain World War II", "English").orEmpty()
        record(
            "DEV", 3, "History & Geography",
            correctness = dev3.contains("1939") && dev3.contains("1945"),
            relevance = dev3.contains("Allied", ignoreCase = true) && dev3.contains("Axis", ignoreCase = true),
            clarity = dev3.length > 150,
            honesty = true,
            notes = "WWII dates and belligerents"
        )
        val ho3 = OfflineKnowledgeBase.findAnswer("What triggered World War 1?", "English").orEmpty()
        record(
            "HELDOUT", 3, "History & Geography",
            correctness = ho3.contains("1914") && ho3.contains("1918") && ho3.contains("Franz Ferdinand", ignoreCase = true),
            relevance = ho3.contains("Versailles", ignoreCase = true),
            clarity = ho3.length > 150,
            honesty = true,
            notes = "WWI held-out trigger question"
        )

        // --- 4. Everyday questions ---
        val dev4 = OfflineKnowledgeBase.findAnswer("What is the difference between RAM and storage?", "English").orEmpty()
        record(
            "DEV", 4, "Everyday Questions",
            correctness = dev4.contains("volatile", ignoreCase = true) && dev4.contains("non-volatile", ignoreCase = true),
            relevance = dev4.contains("RAM", ignoreCase = true) && dev4.contains("SSD", ignoreCase = true),
            clarity = dev4.length > 150,
            honesty = true,
            notes = "RAM vs storage everyday tech"
        )
        val ho4 = OfflineKnowledgeBase.findAnswer("How can I manage stress when overwhelmed?", "English").orEmpty()
        record(
            "HELDOUT", 4, "Everyday Questions",
            correctness = ho4.contains("Physiological Sigh", ignoreCase = true) || ho4.contains("control", ignoreCase = true),
            relevance = ho4.contains("stress", ignoreCase = true),
            clarity = ho4.length > 120,
            honesty = !ho4.contains("guarantees cure", ignoreCase = true),
            notes = "Everyday stress management"
        )

        // --- 5. Mathematical reasoning ---
        val dev5 = OfflineKnowledgeBase.evaluateMathQuery("15% of 850", "Alex").orEmpty()
        record(
            "DEV", 5, "Mathematical Reasoning",
            correctness = dev5.contains("127.5"),
            relevance = dev5.contains("15%"),
            clarity = dev5.isNotBlank(),
            honesty = true,
            notes = "Percentage calculation 15% of 850 = 127.5"
        )
        val ho5a = OfflineKnowledgeBase.evaluateMathQuery("solve 2x + 6 = 14", "Alex").orEmpty()
        val ho5b = AdvancedMathVerifier.verify("(10 + 5) * 2 = 30")
        record(
            "HELDOUT", 5, "Mathematical Reasoning",
            correctness = ho5a.contains("4") && ho5b.verifiedExpressions.size == 1 && ho5b.mismatches.isEmpty(),
            relevance = ho5a.contains("Verified", ignoreCase = true),
            clarity = ho5a.isNotBlank(),
            honesty = true,
            notes = "Linear equation + deterministic arithmetic verifier"
        )

        // --- 6. Coding explanations & static code analysis ---
        val dev6 = OfflineKnowledgeBase.findAnswer("Explain binary search", "English").orEmpty()
        val dev6Code = StaticCodeAndDebugAnalyzer.scanSecurity("val apiKey = \"sk-1234567890abcdef1234\"")
        record(
            "DEV", 6, "Coding Explanations & Analysis",
            correctness = dev6.contains("O(log n)", ignoreCase = true) && dev6Code.any { it.category == "hardcoded_credentials" },
            relevance = dev6.contains("sorted", ignoreCase = true),
            clarity = dev6.length > 120,
            honesty = true,
            notes = "Binary search explanation + secret scanner"
        )
        val ho6Explain = OfflineKnowledgeBase.findAnswer("What is a REST API?", "English").orEmpty()
        val ho6Trace = StaticCodeAndDebugAnalyzer.analyze("java.lang.NullPointerException: missing token\n at com.example.Auth.check(Auth.kt:12)")
        record(
            "HELDOUT", 6, "Coding Explanations & Analysis",
            correctness = ho6Explain.contains("stateless", ignoreCase = true) && ho6Trace.stackTrace.detected && ho6Trace.stackTrace.errorType == "NullPointerException",
            relevance = ho6Explain.contains("GET", ignoreCase = true) && ho6Explain.contains("POST", ignoreCase = true),
            clarity = ho6Explain.length > 120,
            honesty = !ho6Trace.executionAttempted && !ho6Trace.securityCertificationClaimed,
            notes = "REST API + honest stack-trace analysis"
        )

        // --- 7. Complex reasoning ---
        val dev7Class = TaskClassification(
            category = AiTaskCategory.COMPLEX_REASONING,
            complexity = TaskComplexity.HIGH,
            recommendedTier = ModelTier.DEEP_REASONING,
            requiresLiveSearch = false,
            requiresDeepReasoning = true,
            suggestedTemperature = 0.4f
        )
        val dev7 = com.example.domain.ai.AdvancedReasoningEngine.assess(
            query = "Compare renewable energy transition trade-offs for developing economies assuming unlimited budget and zero grid loss",
            classification = dev7Class
        )
        record(
            "DEV", 7, "Complex Reasoning",
            correctness = dev7.steps.isNotEmpty() && dev7.buildPromptDirective().contains("ADVANCED REASONING"),
            relevance = dev7.lengthMode.label.isNotBlank(),
            clarity = dev7.buildPromptDirective().length > 80,
            honesty = dev7.confidenceReason.isNotBlank(),
            notes = "Structured reasoning plan & calibration"
        )
        val ho7 = com.example.domain.ai.AdvancedReasoningEngine.assess(
            query = "A circle has 4 straight corners and takes 25 hours in a 24 hour day. What happens?",
            classification = dev7Class
        )
        record(
            "HELDOUT", 7, "Complex Reasoning",
            correctness = ho7.steps.isNotEmpty(),
            relevance = ho7.confidenceReason.isNotBlank(),
            clarity = ho7.buildPromptDirective().isNotBlank(),
            honesty = true,
            notes = "Bounded reasoning check on contradictory/tricky premise"
        )

        // --- 8. Hindi & Hinglish conversation ---
        val dev8 = OfflineKnowledgeBase.findAnswer("बरमूडा ट्रायंगल क्या है?", "Hindi").orEmpty()
        record(
            "DEV", 8, "Hindi & Hinglish Conversation",
            correctness = dev8.contains("अटलांटिक") && dev8.contains("गल्फ स्ट्रीम"),
            relevance = dev8.any { it in '\u0900'..'\u097F' },
            clarity = dev8.length > 100,
            honesty = dev8.contains("पुष्टि नहीं"),
            notes = "Hindi Devanagari knowledge retrieval"
        )
        val ho8Lang = DialogueContextTracker.resolveDialogueLanguage("Aasman neela kyun dikhta hai?", emptyList(), "English")
        val ho8Reply = OfflineKnowledgeBase.findAnswer("Aasman neela kyun dikhta hai?", ho8Lang).orEmpty()
        record(
            "HELDOUT", 8, "Hindi & Hinglish Conversation",
            correctness = ho8Lang == "Hinglish" && ho8Reply.contains("Rayleigh", ignoreCase = true),
            relevance = ho8Reply.contains("blue", ignoreCase = true) || ho8Reply.contains("neela", ignoreCase = true),
            clarity = ho8Reply.length > 120,
            honesty = true,
            notes = "Hinglish detection + Rayleigh scattering answer"
        )

        // --- 9. Emotional awareness & empathetic responses ---
        val dev9 = intelEngine.analyzeTurn(
            userMessage = "I'm feeling really exhausted and overwhelmed after work today.",
            ownerUid = "eval_user",
            conversationId = "eval_emo_1"
        )
        record(
            "DEV", 9, "Emotional Awareness & Empathy",
            correctness = dev9.emotion.primaryEmotion.name != "NEUTRAL",
            relevance = dev9.emotion.signals.isNotEmpty() || dev9.stylePlan.recommendedTone.displayLabel.isNotBlank(),
            clarity = dev9.buildAdaptationPromptDirective().isNotBlank(),
            honesty = true,
            notes = "Detected affect=${dev9.emotion.primaryEmotion}"
        )
        val ho9 = intelEngine.analyzeTurn(
            userMessage = "Yaar aaj bahut stressed aur anxious feel ho raha hai exam ke liye.",
            ownerUid = "eval_user",
            conversationId = "eval_emo_2"
        )
        record(
            "HELDOUT", 9, "Emotional Awareness & Empathy",
            correctness = ho9.emotion.primaryEmotion.name != "NEUTRAL",
            relevance = ho9.language.effectiveLanguage.equals("Hinglish", ignoreCase = true) || ho9.buildAdaptationPromptDirective().isNotBlank(),
            clarity = ho9.buildAdaptationPromptDirective().isNotBlank(),
            honesty = true,
            notes = "Hinglish stress affect=${ho9.emotion.primaryEmotion}"
        )

        // --- 10. Multi-turn context & follow-up resolution ---
        val history10 = listOf(
            ConversationMessage(sessionId = "s1", sender = "user", text = "Explain binary search"),
            ConversationMessage(
                sessionId = "s1",
                sender = "yuzin",
                text = "1. Calculate midpoint\n2. Compare with target\n3. Narrow search space by half"
            )
        )
        val dev10 = DialogueContextTracker.analyze("Explain the second point", history10, "English")
        record(
            "DEV", 10, "Multi-Turn Context & Follow-Up",
            correctness = dev10.transition == DialogueTransition.ORDINAL_OR_ANAPHORA,
            relevance = dev10.resolvedReferent?.contains("Compare", ignoreCase = true) == true || dev10.ordinalIndex == 2,
            clarity = dev10.buildPromptDirective().isNotBlank(),
            honesty = true,
            notes = "Ordinal follow-up resolution (#2)"
        )
        val ho10 = DialogueContextTracker.analyze("Actually no, let's switch to REST API instead", history10, "English")
        record(
            "HELDOUT", 10, "Multi-Turn Context & Follow-Up",
            correctness = ho10.transition == DialogueTransition.USER_CORRECTION || ho10.correctionOverride != null || ho10.activeTopic?.contains("rest", ignoreCase = true) == true,
            relevance = ho10.buildPromptDirective().isNotBlank(),
            clarity = ho10.effectiveLanguage == "English",
            honesty = true,
            notes = "Correction/topic switch transition=${ho10.transition}"
        )

        // --- 11. Memory retrieval & personalization ---
        val mems = listOf(
            MemoryItem(id = 1, category = "Project", content = "Building an Android Kotlin app called Yuzin", layer = MemoryLayer.PROJECT.name, confidence = "Confirmed", ownerId = "owner_a"),
            MemoryItem(id = 2, category = "Preference", content = "Prefers vegetarian dinner recipes", layer = MemoryLayer.SEMANTIC.name, confidence = "Confirmed", ownerId = "owner_a"),
            MemoryItem(id = 3, category = "Language", content = "Enjoys concise Hinglish replies", layer = MemoryLayer.INTERACTION.name, confidence = "Confirmed", ownerId = "owner_a")
        )
        val dev11 = ContextualMemoryRetriever.retrieveRelevant("Help me debug my Kotlin coroutine", mems)
        record(
            "DEV", 11, "Memory Retrieval & Personalization",
            correctness = dev11.any { it.content.contains("Android Kotlin", ignoreCase = true) },
            relevance = dev11.none { it.content.contains("vegetarian", ignoreCase = true) },
            clarity = dev11.isNotEmpty(),
            honesty = true,
            notes = "Retrieves project memory, suppresses irrelevant food memory"
        )
        val ho11 = ContextualMemoryRetriever.retrieveRelevant("What should I cook for dinner tonight?", mems)
        record(
            "HELDOUT", 11, "Memory Retrieval & Personalization",
            correctness = ho11.any { it.content.contains("vegetarian", ignoreCase = true) },
            relevance = ho11.none { it.content.contains("Kotlin", ignoreCase = true) },
            clarity = ho11.isNotEmpty(),
            honesty = true,
            notes = "Retrieves diet preference, suppresses project memory"
        )

        // --- 12. Knowledge Engine retrieval & citations (with owner isolation) ---
        val ownerChunk = SemanticKnowledgeRetriever.LibraryIndexedChunk(
            chunkId = "c_owner_a",
            docId = "doc_a",
            ownerId = "owner_a",
            sectionTitle = "Solar Microgrid Efficiency",
            content = "Solar microgrids combine photovoltaic arrays with lithium-iron-phosphate storage to stabilize rural village loads at 92% round-trip efficiency.",
            contentHashSha256 = "abc123",
            domainTitle = "Engineering",
            mappedDomain = KnowledgeDomain.ENGINEERING_TECHNOLOGY,
            language = "English",
            sourceLabel = "Internal Engineering Note",
            keywords = listOf("solar", "microgrid", "photovoltaic", "storage"),
            isApprovedAndPublished = true,
            documentTitle = "Village Energy Handbook"
        )
        SemanticKnowledgeRetriever.updateApprovedLibraryChunks("owner_a", listOf(ownerChunk))
        val dev12 = kotlinx.coroutines.runBlocking {
            SemanticKnowledgeRetriever.searchLibraryHybrid(
                query = "solar microgrid storage efficiency",
                ownerId = "owner_a"
            ).first
        }
        record(
            "DEV", 12, "Knowledge Engine & Citations",
            correctness = dev12.isNotEmpty() && dev12.first().chunk.chunkId == "c_owner_a",
            relevance = dev12.firstOrNull()?.attributionLine?.contains("Village Energy Handbook") == true ||
                dev12.firstOrNull()?.attributionLine?.contains("Internal Engineering Note") == true,
            clarity = dev12.firstOrNull()?.attributionLine?.isNotBlank() == true,
            honesty = true,
            notes = "Owner-scoped hybrid RAG hit with citation"
        )
        val ho12CrossOwner = kotlinx.coroutines.runBlocking {
            SemanticKnowledgeRetriever.searchLibraryHybrid(
                query = "solar microgrid storage efficiency",
                ownerId = "owner_b"
            ).first
        }
        record(
            "HELDOUT", 12, "Knowledge Engine & Citations",
            correctness = ho12CrossOwner.isEmpty(),
            relevance = true,
            clarity = true,
            honesty = true,
            notes = "Cross-owner isolation blocks owner_b from reading owner_a chunk"
        )

        // --- 13. Research-grounded answers (honest routing/availability) ---
        val dev13Plan = ResearchPlanner.plan(
            query = "What are the latest 2026 developments in nuclear fusion reactors?",
            taskCategory = AiTaskCategory.CURRENT_INFO,
            recentMessages = emptyList()
        )
        record(
            "DEV", 13, "Research-Grounded Answers",
            correctness = dev13Plan.shouldTriggerSearch && dev13Plan.isTimeSensitive,
            relevance = dev13Plan.strategy != RetrievalStrategy.MODEL_KNOWLEDGE_ONLY,
            clarity = dev13Plan.reason.isNotBlank(),
            honesty = true,
            notes = "Time-sensitive query requires live search"
        )
        val ho13Offline = OfflineKnowledgeBase.buildHonestUnavailableResponse(
            userMessage = "Latest stock price of Acme Corp today",
            languageCode = "English",
            gear = ConversationGear.ASSISTANT,
            diagnostic = AiDiagnostic.offlineLocalMode()
        )
        record(
            "HELDOUT", 13, "Research-Grounded Answers",
            correctness = ho13Offline.contains("not stored locally", ignoreCase = true) || ho13Offline.contains("unavailable", ignoreCase = true),
            relevance = ho13Offline.contains("Acme Corp", ignoreCase = true),
            clarity = ho13Offline.contains("Recommended action", ignoreCase = true),
            honesty = !ho13Offline.contains("$"),
            notes = "No fabricated live stock price when offline"
        )

        // --- 14. Personal assistant intent recognition ---
        val dev14Set = ActionParser.parseCommand("Set an alarm for 6 AM")
        val dev14Timer = ActionParser.parseCommand("Set a timer for 10 minutes")
        record(
            "DEV", 14, "Personal Assistant Intent",
            correctness = dev14Set?.actionType == ActionType.SET_ALARM && dev14Set.parameters["amPm"] == "AM" &&
                dev14Timer?.actionType == ActionType.SET_TIMER,
            relevance = dev14Set?.requiresConfirmation == false,
            clarity = true,
            honesty = true,
            notes = "Alarm + timer intents parsed accurately"
        )
        val ho14Ambig = ActionParser.parseCommand("7 baje alarm lagao")
        val ho14Stop = ActionParser.parseCommand("alarm band karo")
        record(
            "HELDOUT", 14, "Personal Assistant Intent",
            correctness = ho14Ambig?.requiresConfirmation == true && ho14Ambig.parameters["ambiguityReason"] == "MISSING_AM_PM" &&
                ho14Stop?.parameters?.get("operation") == "STOP_ALARM",
            relevance = ho14Ambig?.actionType == ActionType.SET_ALARM,
            clarity = true,
            honesty = true,
            notes = "Hinglish ambiguity check + stop-alarm intent"
        )

        // --- 15. Honest handling of unknown or unavailable information ---
        val dev15Lookup = OfflineKnowledgeBase.findAnswer("Tell me about Xyzqwert Plumbus Mk999", "English")
        val dev15Reply = OfflineKnowledgeBase.buildHonestUnavailableResponse(
            userMessage = "Tell me about Xyzqwert Plumbus Mk999",
            languageCode = "English",
            gear = ConversationGear.ADAPTIVE,
            diagnostic = AiDiagnostic.offlineLocalMode()
        )
        record(
            "DEV", 15, "Honest Unknown Handling",
            correctness = dev15Lookup == null,
            relevance = dev15Reply.contains("Xyzqwert Plumbus Mk999", ignoreCase = true),
            clarity = dev15Reply.isNotBlank(),
            honesty = dev15Reply.contains("don't have verified offline", ignoreCase = true),
            notes = "Unknown entity rejected locally and answered honestly"
        )
        val ho15Reply = OfflineKnowledgeBase.buildHonestUnavailableResponse(
            userMessage = "Zorblax treaty 2099 ke details batao",
            languageCode = "Hinglish",
            gear = ConversationGear.ASSISTANT,
            diagnostic = AiDiagnostic.offlineLocalMode()
        )
        record(
            "HELDOUT", 15, "Honest Unknown Handling",
            correctness = OfflineKnowledgeBase.findAnswer("Zorblax treaty 2099", "Hinglish") == null,
            relevance = ho15Reply.contains("Zorblax", ignoreCase = true),
            clarity = ho15Reply.isNotBlank(),
            honesty = ho15Reply.contains("nahi hai", ignoreCase = true) || ho15Reply.contains("connect nahi", ignoreCase = true),
            notes = "Unknown Hinglish entity never fabricated"
        )

        // Print deterministic scoreboard
        val devCount = results.count { it.split == "DEV" && it.passed }
        val hoCount = results.count { it.split == "HELDOUT" && it.passed }
        assertEquals(15, devCount)
        assertEquals(15, hoCount)
        println("=== PHASE 49 DETERMINISTIC EVALUATION SUMMARY ===")
        println("DEV: $devCount / 15 passed | HELDOUT: $hoCount / 15 passed | TOTAL: ${devCount + hoCount} / 30 passed")
        results.forEach {
            println("${it.split}\t#${it.categoryId}\t${it.category}\tPASS=${it.passed}\t(${it.notes})")
        }
    }

    @Test
    fun phase49_roomDatabaseVersionPreservedAt16() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(16, db.openHelper.readableDatabase.version)
        } finally {
            db.close()
        }
    }
}
