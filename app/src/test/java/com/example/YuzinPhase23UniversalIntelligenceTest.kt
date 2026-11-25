package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.AdvancedReasoningEngine
import com.example.domain.ai.AiBudgetMode
import com.example.domain.ai.AiCostAndCacheEngine
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.AiTaskCategory
import com.example.domain.ai.AiTaskClassifier
import com.example.domain.ai.AiUsageMetrics
import com.example.domain.ai.ConfidenceCalibration
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.ConversationStreamEvent
import com.example.domain.ai.DialogueContextTracker
import com.example.domain.ai.DialogueTransition
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.GeminiDiagnosticResult
import com.example.domain.ai.GeminiStreamUpdate
import com.example.domain.ai.ModelConfigRegistry
import com.example.domain.ai.ModelGenerationProfile
import com.example.domain.ai.OfflineKnowledgeBase
import com.example.domain.ai.PersonalityPromptBuilder
import com.example.domain.ai.ReasoningStrategyEngine
import com.example.domain.ai.ResponseLengthMode
import com.example.domain.knowledge.ExtendedDomainKnowledgeCatalog
import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.ScientificMathEngine
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.knowledge.UniversalKnowledgeEngine
import com.example.domain.memory.ContextualMemoryRetriever
import com.example.domain.research.ResearchMode
import com.example.domain.research.ResearchSource
import com.example.domain.research.ResearchStatus
import com.example.domain.research.SourceEvaluationEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * Phase 23 Universal Intelligence & Advanced Knowledge Engine Evaluation Suite (105 scenarios).
 *
 * Strictly separates:
 * - DETERMINISTIC tests: 20-domain + Cybersecurity catalog & retriever, ScientificMathEngine (2x2 systems,
 *   logs, quadratics, stats, trig), false-premise checks #11-#16, AdvancedReasoningEngine (contradictions,
 *   implicit assumptions, confidence calibration, response length), ContextualMemoryRetriever, and offline
 *   fallbacks.
 * - MOCKED STREAMING / MODEL tests: Simulated chunked Gemini streaming (TTFT + latency telemetry), tag
 *   sanitization, prompt-directive injection, and research verification boundaries.
 * - LIVE BOUNDARY ASSERTIONS: Explicitly verify unconfigured/offline environments report `isLiveGemini = false`
 *   and never fake Firebase AI Logic or Google Search grounding success.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase23UniversalIntelligenceTest {

    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
    }

    private class FakeControlledGeminiService(
        private val replyProvider: (systemInstruction: String, userMessage: String, profile: ModelGenerationProfile) -> GeminiDiagnosticResult
    ) : GeminiApiService() {
        val calls = AtomicInteger(0)
        var lastSystemInstruction: String = ""
        var lastProfile: ModelGenerationProfile? = null

        override suspend fun generateContentWithProfile(
            context: Context?,
            systemInstruction: String,
            conversationHistory: List<Pair<String, String>>,
            userMessage: String,
            profile: ModelGenerationProfile
        ): GeminiDiagnosticResult {
            calls.incrementAndGet()
            lastSystemInstruction = systemInstruction
            lastProfile = profile
            return replyProvider(systemInstruction, userMessage, profile)
        }
    }

    private class FakeStreamingGeminiService(
        private val chunks: List<String>,
        private val delayPerChunkMs: Long = 15L,
        private val searchToolSucceeded: Boolean = false,
        private val sources: List<ResearchSource> = emptyList()
    ) : GeminiApiService() {
        var lastSystemInstruction: String = ""

        override fun generateContentStreamWithProfile(
            context: Context?,
            systemInstruction: String,
            conversationHistory: List<Pair<String, String>>,
            userMessage: String,
            profile: ModelGenerationProfile
        ): Flow<GeminiStreamUpdate> = flow {
            lastSystemInstruction = systemInstruction
            val startedMs = System.currentTimeMillis()
            val sb = StringBuilder()
            var firstChunkMs = 0L
            for (chunk in chunks) {
                delay(delayPerChunkMs)
                sb.append(chunk)
                val visible = sb.toString()
                    .replace(Regex("""\[MEMORY:[^\]]*\]?$""", RegexOption.IGNORE_CASE), "")
                    .trimEnd()
                if (visible.isNotEmpty()) {
                    if (firstChunkMs == 0L) firstChunkMs = System.currentTimeMillis()
                    emit(GeminiStreamUpdate.Partial(visible, chunk, profile.modelName))
                }
            }
            val totalLatency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            val ttft = if (firstChunkMs > 0L) (firstChunkMs - startedMs).coerceAtLeast(1L) else totalLatency
            emit(
                GeminiStreamUpdate.Completed(
                    GeminiDiagnosticResult(
                        isSuccess = true,
                        text = sb.toString(),
                        diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                        modelUsed = profile.modelName,
                        sources = sources,
                        isGrounded = sources.isNotEmpty(),
                        usageMetrics = AiUsageMetrics(
                            promptTokens = 120,
                            candidateTokens = 65,
                            totalTokens = 185,
                            latencyMs = totalLatency,
                            modelUsed = profile.modelName,
                            isEstimated = false,
                            timeToFirstTokenMs = ttft
                        ),
                        latencyMs = totalLatency,
                        searchAttempted = profile.enableSearch,
                        searchToolSucceeded = searchToolSucceeded,
                        timeToFirstTokenMs = ttft
                    )
                )
            )
        }
    }

    private fun testProfile(
        ownerId: String = "phase23_user",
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

    // =========================================================================
    // A. UNIVERSAL KNOWLEDGE TAXONOMY, CYBERSECURITY & CATALOG (01 - 28)
    // =========================================================================

    @Test
    fun test01_all20DomainsPreservedPlusCybersecurityAnalysisFlag() {
        assertEquals(20, KnowledgeDomain.entries.size)
        val cyber = UniversalKnowledgeEngine.analyzeQuery("How does Zero Trust and AES encryption stop phishing and ransomware?")
        assertTrue(cyber.isCybersecurityEducation)
        assertEquals(KnowledgeDomain.CS_PROGRAMMING, cyber.primaryDomain)
        assertTrue(cyber.buildPromptDirective().contains("CYBERSECURITY", ignoreCase = true))
    }

    @Test
    fun test02_cybersecurityCatalogEntryRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Explain AES encryption, Zero Trust, and MFA against phishing")
        assertNotNull(ans)
        assertTrue(ans!!.contains("AES-256") && ans.contains("Zero Trust"))
    }

    @Test
    fun test03_calculusCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Explain derivatives and integrals in calculus")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Fundamental Theorem of Calculus"))
    }

    @Test
    fun test04_bayesTheoremCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("How does Bayes theorem update probabilities with base rates?")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Posterior", ignoreCase = true) || ans.contains("P(A|B)"))
    }

    @Test
    fun test05_quantumMechanicsCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("What is Heisenberg uncertainty principle and wave-particle duality?")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Heisenberg") || ans.contains("superposition"))
    }

    @Test
    fun test06_cosmologyAndDarkMatterCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("What is dark matter, dark energy, and the Big Bang?")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Dark Matter") && ans.contains("Cosmic Microwave Background"))
    }

    @Test
    fun test07_chemistryAcidsBasesAndBondingCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Difference between covalent and ionic bonding and pH scale")
        assertNotNull(ans)
        assertTrue(ans!!.contains("pH") && ans.contains("Covalent"))
    }

    @Test
    fun test08_diabetesAndHypertensionCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Explain Type 2 diabetes, insulin resistance, and hypertension")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Insulin") && ans.contains("educational", ignoreCase = true))
    }

    @Test
    fun test09_antibioticResistanceCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("How does antibiotic resistance evolve in bacteria?")
        assertNotNull(ans)
        assertTrue(ans!!.contains("zero effect on viruses") && ans.contains("peptidoglycan"))
    }

    @Test
    fun test10_transformersLlmAndHallucinationsCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("How do Transformer LLMs, RAG, and hallucinations work?")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Self-Attention") && ans.contains("Retrieval-Augmented Generation"))
    }

    @Test
    fun test11_gradientDescentAndBackpropagationCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Explain gradient descent, backpropagation, and overfitting")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Gradient Descent") && ans.contains("Overfitting"))
    }

    @Test
    fun test12_renaissanceAndIndustrialRevolutionCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("How did the Renaissance and printing press lead to the Industrial Revolution?")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Gutenberg") && ans.contains("Industrial Revolution"))
    }

    @Test
    fun test13_monsoonAndElNinoCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Explain Indian monsoon wind shifts and El Nino ocean currents")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Monsoon") && ans.contains("El Ni"))
    }

    @Test
    fun test14_compoundingAndInflationCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("How does compound interest interact with inflation and index funds?")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Real", ignoreCase = true) && ans.contains("no return is guaranteed", ignoreCase = true))
    }

    @Test
    fun test15_federalismAndElectoralSystemsCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Compare parliamentary vs presidential systems and federalism")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Federalism") && ans.contains("Parliamentary"))
    }

    @Test
    fun test16_ruleOfLawAndWritsCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Explain habeas corpus, mandamus writs, and due process")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Habeas Corpus") && ans.contains("education", ignoreCase = true))
    }

    @Test
    fun test17_logicalFallaciesAndEthicsCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Explain straw man, ad hominem, deductive vs inductive logic")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Deductive") && ans.contains("Straw Man"))
    }

    @Test
    fun test18_cognitiveBiasesAndHabitLoopCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("What are confirmation bias, loss aversion, and the habit loop?")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Confirmation Bias") && ans.contains("Cue → Craving → Response → Reward"))
    }

    @Test
    fun test19_batteriesAndSolarGridCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Compare lithium-ion vs solid-state batteries and solar photovoltaics")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Solid-State") && ans.contains("Photovoltaics"))
    }

    @Test
    fun test20_carbonCycleAndBiodiversityCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Explain the carbon cycle, ocean acidification, and biodiversity")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Carbon Cycle") && ans.contains("Biodiversity"))
    }

    @Test
    fun test21_literatureLinguisticsAndEtymologyCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Explain metaphor vs simile, etymology, and Kalidasa in literature")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Linguistic") && ans.contains("Kalidasa"))
    }

    @Test
    fun test22_startupUnitEconomicsCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Explain startup unit economics, LTV vs CAC, and defensible moats")
        assertNotNull(ans)
        assertTrue(ans!!.contains("LTV:CAC") && ans.contains("Moats"))
    }

    @Test
    fun test23_spacedRepetitionAndActiveRecallCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("How do spaced repetition, active recall, and the Feynman technique work?")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Active Recall") && ans.contains("Feynman"))
    }

    @Test
    fun test24_nutritionSleepAndMaillardCatalogRetrieval() {
        val ans = SemanticKnowledgeRetriever.findBestMatch("Explain the Maillard reaction, macronutrients, and circadian sleep")
        assertNotNull(ans)
        assertTrue(ans!!.contains("Maillard") && ans.contains("Circadian"))
    }

    @Test
    fun test25_semanticIndexDeduplicatedAndExtensive() {
        val count = SemanticKnowledgeRetriever.getIndexedEntriesCount()
        assertTrue("Unified knowledge index should contain >= 50 deduplicated entries (actual $count)", count >= 50)
        val ids = ExtendedDomainKnowledgeCatalog.Entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun test26_multilingualCatalogRecallHinglishAndHindi() {
        val hinglishCyber = SemanticKnowledgeRetriever.findBestMatch("Cybersecurity encryption aur zero trust samjhao", "Hinglish")
        assertNotNull(hinglishCyber)
        assertTrue(hinglishCyber!!.contains("Defense in Depth"))

        val hindiCalculus = SemanticKnowledgeRetriever.findBestMatch("कैलकुलस और अवकलन क्या है?", "Hindi")
        assertNotNull(hindiCalculus)
        assertTrue(hindiCalculus!!.contains("कैलकुलस"))
    }

    @Test
    fun test27_unrelatedQueriesStrictlyRejectedWithoutFalseMatch() {
        assertNull(SemanticKnowledgeRetriever.findBestMatch("How do I get a commercial fishing permit in Alaska?"))
        assertNull(SemanticKnowledgeRetriever.findBestMatch("How should I learn Jetpack Compose faster?"))
        assertNull(SemanticKnowledgeRetriever.findBestMatch("Best wood-fired pizza toppings near me"))
    }

    @Test
    fun test28_timeSensitiveCurrentAffairsBlockedFromStaticKnowledge() {
        assertNull(SemanticKnowledgeRetriever.findBestMatch("Why are lawyers protesting against the CJP today?"))
        assertNull(SemanticKnowledgeRetriever.findBestMatch("What do latest clinical trials in 2026 show on vaccines?"))
    }

    // =========================================================================
    // B. SCIENTIFIC MATH & VERIFICATION (29 - 42)
    // =========================================================================

    @Test
    fun test29_linearSystem2x2UniqueSolutionWithVerification() {
        val res = ScientificMathEngine.evaluate("solve 2x + y = 7, x - y = 2", "Atharva")
        assertNotNull(res)
        assertTrue(res!!.contains("x = 3") && res.contains("y = 1") && res.contains("[Verified:"))
    }

    @Test
    fun test30_linearSystem2x2DecimalSolutionWithVerification() {
        val res = ScientificMathEngine.evaluate("3x - 2y = 4, x + 2y = 8", "Atharva")
        assertNotNull(res)
        assertTrue(res!!.contains("x = 3") && res.contains("y = 2.5") && res.contains("[Verified:"))
    }

    @Test
    fun test31_linearSystem2x2ParallelInconsistent() {
        val res = ScientificMathEngine.evaluate("2x + 4y = 10, x + 2y = 3", "Atharva")
        assertNotNull(res)
        assertTrue(res!!.contains("No solution"))
    }

    @Test
    fun test32_linearSystem2x2CoincidentInfinite() {
        val res = ScientificMathEngine.evaluate("2x + 4y = 10, x + 2y = 5", "Atharva")
        assertNotNull(res)
        assertTrue(res!!.contains("Infinitely many solutions"))
    }

    @Test
    fun test33_logarithmBase10() {
        val res = ScientificMathEngine.evaluate("log10(1000)", "Atharva")
        assertNotNull(res)
        assertTrue(res!!.contains("3"))
    }

    @Test
    fun test34_logarithmBase2() {
        val res = ScientificMathEngine.evaluate("log2(64)", "Atharva")
        assertNotNull(res)
        assertTrue(res!!.contains("6"))
    }

    @Test
    fun test35_naturalLogarithm() {
        val res = ScientificMathEngine.evaluate("ln(1)", "Atharva")
        assertNotNull(res)
        assertTrue(res!!.contains("0"))
    }

    @Test
    fun test36_logarithmDomainErrorForZeroAndNegative() {
        val zeroLog = ScientificMathEngine.evaluate("log10(0)", "Atharva")
        val negLn = ScientificMathEngine.evaluate("ln(-5)", "Atharva")
        assertTrue(zeroLog!!.contains("undefined", ignoreCase = true))
        assertTrue(negLn!!.contains("undefined", ignoreCase = true))
    }

    @Test
    fun test37_quadraticTwoRealRootsVerified() {
        val res = ScientificMathEngine.evaluate("solve x^2 - 5x + 6 = 0", "Atharva")
        assertNotNull(res)
        assertTrue(res!!.contains("3") && res.contains("2") && res.contains("[Verified:"))
    }

    @Test
    fun test38_quadraticRepeatedRootVerified() {
        val res = ScientificMathEngine.evaluate("solve x^2 - 4x + 4 = 0", "Atharva")
        assertNotNull(res)
        assertTrue(res!!.contains("x = 2") && res.contains("[Verified:"))
    }

    @Test
    fun test39_quadraticComplexRoots() {
        val res = ScientificMathEngine.evaluate("solve x^2 + 2x + 5 = 0", "Atharva")
        assertNotNull(res)
        assertTrue(res!!.contains("i") && res.contains("Complex"))
    }

    @Test
    fun test40_linearEquationOfflineBackSubstitutionCheck() {
        val res = OfflineKnowledgeBase.evaluateMathQuery("solve 2x + 6 = 14", "Atharva")
        assertNotNull(res)
        assertTrue(res!!.contains("4") && res.contains("[Verified:"))
    }

    @Test
    fun test41_standardDeviationCalculation() {
        val res = ScientificMathEngine.evaluate("standard deviation of 2, 4, 4, 4, 5, 5, 7, 9", "Atharva")
        assertNotNull(res)
        assertTrue(res!!.contains("2"))
    }

    @Test
    fun test42_combinatoricsAndTrigonometry() {
        val ncr = ScientificMathEngine.evaluate("calculate 6C2", "Atharva")
        val trig = ScientificMathEngine.evaluate("sin(30)", "Atharva")
        assertTrue(ncr != null && ncr.contains("15"))
        assertTrue(trig != null && trig.contains("0.5"))
    }

    // =========================================================================
    // C. FALSE PREMISE & MISCONCEPTION DETECTION #11 - #16 (43 - 52)
    // =========================================================================

    @Test
    fun test43_falsePremiseBlueBlood() {
        val fp = UniversalKnowledgeEngine.detectFalsePremise("Why is blood in our veins blue until it hits oxygen?")
        assertNotNull(fp)
        assertTrue(fp!!.hasFalsePremise)
        assertTrue(fp.correctionSummary.contains("red"))
    }

    @Test
    fun test44_falsePremiseDarkSideOfMoon() {
        val fp = UniversalKnowledgeEngine.detectFalsePremise("Why doesn't the dark side of the Moon ever receive sunlight?")
        assertNotNull(fp)
        assertTrue(fp!!.hasFalsePremise)
        assertTrue(fp.correctionSummary.contains("tidal lock", ignoreCase = true))
    }

    @Test
    fun test45_falsePremiseSummerSunDistance() {
        val fp = UniversalKnowledgeEngine.detectFalsePremise("Why is summer hotter when Earth is closer to the Sun?")
        assertNotNull(fp)
        assertTrue(fp!!.hasFalsePremise)
        assertTrue(fp.correctionSummary.contains("axial tilt"))
    }

    @Test
    fun test46_falsePremiseSugarHyperactivity() {
        val fp = UniversalKnowledgeEngine.detectFalsePremise("Why does sugar cause ADHD hyperactivity in children?")
        assertNotNull(fp)
        assertTrue(fp!!.hasFalsePremise)
        assertTrue(fp.correctionSummary.contains("controlled", ignoreCase = true))
    }

    @Test
    fun test47_falsePremiseMicrowaveRadioactive() {
        val fp = UniversalKnowledgeEngine.detectFalsePremise("Do microwaves make food radioactive?")
        assertNotNull(fp)
        assertTrue(fp!!.hasFalsePremise)
        assertTrue(fp.correctionSummary.contains("non-ionizing"))
    }

    @Test
    fun test48_falsePremiseHindiGeocentric() {
        val fp = UniversalKnowledgeEngine.detectFalsePremise("सूर्य पृथ्वी के चारों ओर क्यों घूमता है?")
        assertNotNull(fp)
        assertTrue(fp!!.hasFalsePremise)
        assertTrue(fp.correctionSummary.contains("Sun", ignoreCase = true))
    }

    @Test
    fun test49_falsePremiseHindi10PercentBrain() {
        val fp = UniversalKnowledgeEngine.detectFalsePremise("इंसान अपने दिमाग का केवल 10 प्रतिशत ही क्यों इस्तेमाल करता है?")
        assertNotNull(fp)
        assertTrue(fp!!.hasFalsePremise)
        assertTrue(fp.correctionSummary.contains("fMRI") || fp.correctionSummary.contains("10%"))
    }

    @Test
    fun test50_falsePremiseHinglishFlatEarth() {
        val fp = UniversalKnowledgeEngine.detectFalsePremise("Kya prithvi flat hai?")
        assertNotNull(fp)
        assertTrue(fp!!.hasFalsePremise)
        assertTrue(fp.correctionSummary.contains("oblate spheroid"))
    }

    @Test
    fun test51_falsePremiseAntibioticsVirusesPreserved() {
        val fp = UniversalKnowledgeEngine.detectFalsePremise("Why do antibiotics cure viral colds?")
        assertNotNull(fp)
        assertTrue(fp!!.hasFalsePremise)
        assertTrue(fp.correctionSummary.contains("do NOT kill viruses"))
    }

    @Test
    fun test52_offlineEngineCorrectsFalsePremiseDirectly() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val resp = engine.getResponse(
            userMessage = "Why does the Sun orbit the Earth?",
            profile = testProfile(),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        )
        assertFalse(resp.isLiveGemini)
        assertTrue(resp.replyText.contains("Earth orbits the Sun", ignoreCase = true))
    }

    // =========================================================================
    // D. ADVANCED REASONING ENGINE (53 - 68)
    // =========================================================================

    @Test
    fun test53_contradictionZeroRiskGuaranteedHighReturns() {
        val assessment = AdvancedReasoningEngine.assess("How can I invest with zero risk and guaranteed high returns?")
        assertTrue(assessment.detectedContradictions.any { it.contains("Risk-Return Contradiction") })
    }

    @Test
    fun test54_contradictionPerpetualMotion() {
        val assessment = AdvancedReasoningEngine.assess("How do I build a perpetual motion machine for free power?")
        assertTrue(assessment.detectedContradictions.any { it.contains("Thermodynamic Violation") })
    }

    @Test
    fun test55_contradiction100PercentHeatEngine() {
        val assessment = AdvancedReasoningEngine.assess("Design a 100% efficient heat engine cycle")
        assertTrue(assessment.detectedContradictions.any { it.contains("Thermodynamic Violation") })
    }

    @Test
    fun test56_contradictionFasterThanLightMass() {
        val assessment = AdvancedReasoningEngine.assess("How can a spaceship with mass accelerate faster than light?")
        assertTrue(assessment.detectedContradictions.any { it.contains("Relativistic Limit") })
    }

    @Test
    fun test57_contradictionLogicalSelfExclusion() {
        val assessment = AdvancedReasoningEngine.assess("Build a completely offline database with real-time cloud sync")
        assertTrue(assessment.detectedContradictions.any { it.contains("Logical Contradiction") })
    }

    @Test
    fun test58_contradictionCrossTurnConstraintConflict() {
        val history = listOf(
            ConversationMessage(sessionId = "s", sender = "user", text = "Keep this app strictly offline with no cloud.")
        )
        val assessment = AdvancedReasoningEngine.assess(
            query = "Now add live multiplayer sync across devices",
            recentMessages = history
        )
        assertTrue(assessment.detectedContradictions.any { it.contains("Session Constraint Conflict") })
    }

    @Test
    fun test59_implicitAssumptionUnspecifiedJurisdiction() {
        val ka = UniversalKnowledgeEngine.analyzeQuery("Is a non-compete contract legally enforceable?")
        val assessment = AdvancedReasoningEngine.assess(
            query = "Is a non-compete contract legally enforceable?",
            knowledgeAnalysis = ka
        )
        assertTrue(assessment.implicitAssumptions.any { it.contains("Jurisdiction", ignoreCase = true) })
    }

    @Test
    fun test60_implicitAssumptionPhysicsStandardConditions() {
        val ka = UniversalKnowledgeEngine.analyzeQuery("Calculate kinetic energy of a falling stone")
        val assessment = AdvancedReasoningEngine.assess(
            query = "Calculate kinetic energy of a falling stone",
            knowledgeAnalysis = ka
        )
        assertTrue(assessment.implicitAssumptions.any { it.contains("9.81") || it.contains("standard conditions", ignoreCase = true) })
    }

    @Test
    fun test61_implicitAssumptionHypotheticalCounterfactual() {
        val ka = UniversalKnowledgeEngine.analyzeQuery("What if Earth's gravity suddenly doubled tomorrow?")
        val assessment = AdvancedReasoningEngine.assess(
            query = "What if Earth's gravity suddenly doubled tomorrow?",
            knowledgeAnalysis = ka
        )
        assertTrue(assessment.implicitAssumptions.any { it.contains("Hypothetical counterfactual") })
    }

    @Test
    fun test62_implicitAssumptionCorrelationVsCausation() {
        val assessment = AdvancedReasoningEngine.assess("Does strong correlation prove that coffee always causes longevity?")
        assertTrue(assessment.implicitAssumptions.any { it.contains("correlation", ignoreCase = true) })
    }

    @Test
    fun test63_confidenceCalibrationHighDeterministicForMath() {
        val clf = AiTaskClassifier.classify("solve 3x + 2 = 11")
        val assessment = AdvancedReasoningEngine.assess("solve 3x + 2 = 11", classification = clf)
        assertEquals(ConfidenceCalibration.HIGH_DETERMINISTIC, assessment.confidence)
    }

    @Test
    fun test64_confidenceCalibrationUncertainTimeSensitive() {
        val clf = AiTaskClassifier.classify("What are the latest RBI repo rate updates in 2026?")
        val assessment = AdvancedReasoningEngine.assess("What are the latest RBI repo rate updates in 2026?", classification = clf)
        assertEquals(ConfidenceCalibration.UNCERTAIN_TIME_SENSITIVE, assessment.confidence)
    }

    @Test
    fun test65_confidenceCalibrationBoundedHypothetical() {
        val ka = UniversalKnowledgeEngine.analyzeQuery("Suppose there were no Moon orbiting Earth")
        val assessment = AdvancedReasoningEngine.assess("Suppose there were no Moon orbiting Earth", knowledgeAnalysis = ka)
        assertEquals(ConfidenceCalibration.BOUNDED_HYPOTHETICAL, assessment.confidence)
    }

    @Test
    fun test66_confidenceCalibrationModerateAnalytical() {
        val clf = AiTaskClassifier.classify("Compare Postgres vs MongoDB trade-offs for financial ledgers")
        val assessment = AdvancedReasoningEngine.assess("Compare Postgres vs MongoDB trade-offs for financial ledgers", classification = clf)
        assertEquals(ConfidenceCalibration.MODERATE_ANALYTICAL, assessment.confidence)
    }

    @Test
    fun test67_responseLengthModeDirectVsComprehensive() {
        val shortPrompt = "What is DNA?"
        val shortClf = AiTaskClassifier.classify(shortPrompt)
        val shortKa = UniversalKnowledgeEngine.analyzeQuery(shortPrompt, taskCategory = shortClf.category)
        val shortAssessment = AdvancedReasoningEngine.assess(shortPrompt, classification = shortClf, knowledgeAnalysis = shortKa)
        assertEquals(ResponseLengthMode.DIRECT_CONCISE, shortAssessment.lengthMode)

        val deepPrompt = "Compare SQL vs NoSQL trade-offs across horizontal scaling, ACID transactions, and operational overhead"
        val deepClf = AiTaskClassifier.classify(deepPrompt)
        val deepKa = UniversalKnowledgeEngine.analyzeQuery(deepPrompt, taskCategory = deepClf.category)
        val deepAssessment = AdvancedReasoningEngine.assess(deepPrompt, classification = deepClf, knowledgeAnalysis = deepKa)
        assertEquals(ResponseLengthMode.COMPREHENSIVE_MULTI_PART, deepAssessment.lengthMode)
    }

    @Test
    fun test68_offlineConversationEngineFlagsContradictionDirectly() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val resp = engine.getResponse(
            userMessage = "Can an investment offer zero risk with guaranteed high returns?",
            profile = testProfile(),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        )
        assertTrue(resp.replyText.contains("Risk-Return Contradiction", ignoreCase = true))
        assertNotNull(resp.reasoningAssessment)
    }

    // =========================================================================
    // E. CONTEXTUAL MEMORY & CACHE ISOLATION (69 - 80)
    // =========================================================================

    @Test
    fun test69_memoryBilingualHinglishGoalAndFitnessRecall() {
        val memories = listOf(
            MemoryItem(id = 1L, category = "Goal", content = "Crack GATE CS exam target", confidence = "Confirmed", layer = MemoryLayer.SEMANTIC.name),
            MemoryItem(id = 2L, category = "Habit", content = "Morning 5km run fitness routine", confidence = "Confirmed", layer = MemoryLayer.SEMANTIC.name),
            MemoryItem(id = 3L, category = "Fact", content = "Enjoys sci-fi movies", confidence = "Confirmed")
        )
        val retrieved = ContextualMemoryRetriever.retrieveRelevant(
            userPrompt = "Aaj mera workout aur padhai ka plan kya hona chahiye?",
            allMemories = memories
        )
        assertTrue(retrieved.any { it.id == 1L || it.id == 2L })
    }

    @Test
    fun test70_memoryBilingualDietaryRecall() {
        val memories = listOf(
            MemoryItem(id = 1L, category = "Preference", content = "Strictly vegetarian diet", confidence = "Confirmed"),
            MemoryItem(id = 2L, category = "Project", content = "Yuzin Android app", confidence = "Confirmed", layer = MemoryLayer.PROJECT.name)
        )
        val retrieved = ContextualMemoryRetriever.retrieveRelevant(
            userPrompt = "Suggest a shakahari dinner recipe tonight",
            allMemories = memories
        )
        assertEquals(1, retrieved.size)
        assertEquals(1L, retrieved.first().id)
    }

    @Test
    fun test71_memoryBilingualStyleRecall() {
        val memories = listOf(
            MemoryItem(id = 1L, category = "Style", content = "Prefers Hinglish tone for casual chats", confidence = "Confirmed", layer = MemoryLayer.INTERACTION.name)
        )
        val retrieved = ContextualMemoryRetriever.retrieveRelevant(
            userPrompt = "Meri pasandida bhasha aur tone mein baat karo",
            allMemories = memories
        )
        assertEquals(1, retrieved.size)
    }

    @Test
    fun test72_memoryDuplicateSuppressionKeepsConfirmed() {
        val memories = listOf(
            MemoryItem(id = 1L, category = "Project", content = "Building Yuzin AI companion app", confidence = "Inferred", timestamp = 100L),
            MemoryItem(id = 2L, category = "Project", content = "Building Yuzin AI companion app!", confidence = "Confirmed", timestamp = 200L)
        )
        val retrieved = ContextualMemoryRetriever.retrieveRelevant(
            userPrompt = "How is my Yuzin AI companion app project looking?",
            allMemories = memories
        )
        assertEquals(1, retrieved.size)
        assertEquals(2L, retrieved.first().id)
    }

    @Test
    fun test73_memoryTieBreakerPrefersConfirmedOverInferred() {
        val memories = listOf(
            MemoryItem(id = 10L, category = "Preference", content = "Likes black coffee", confidence = "Inferred", timestamp = 5000L),
            MemoryItem(id = 11L, category = "Preference", content = "Prefers black coffee", confidence = "Confirmed", timestamp = 1000L)
        )
        val retrieved = ContextualMemoryRetriever.retrieveRelevant(
            userPrompt = "Should I grab coffee right now?",
            allMemories = memories
        )
        assertTrue(retrieved.isNotEmpty())
        assertEquals(11L, retrieved.first().id)
    }

    @Test
    fun test74_memoryTieBreakerPrefersNewerTimestampWhenBothConfirmed() {
        val memories = listOf(
            MemoryItem(id = 20L, category = "Goal", content = "Master Kotlin coroutines v1", confidence = "Confirmed", timestamp = 100L),
            MemoryItem(id = 21L, category = "Goal", content = "Master Kotlin coroutines v2", confidence = "Confirmed", timestamp = 9000L)
        )
        val retrieved = ContextualMemoryRetriever.retrieveRelevant(
            userPrompt = "Review my Kotlin coroutines goal",
            allMemories = memories
        )
        assertTrue(retrieved.size >= 2)
        assertEquals(21L, retrieved.first().id)
    }

    @Test
    fun test75_memoryGreetingNegativeInjectionGuard() {
        val memories = listOf(
            MemoryItem(id = 1L, category = "Project", content = "Yuzin Android app", confidence = "Confirmed")
        )
        assertTrue(ContextualMemoryRetriever.retrieveRelevant("hi", memories).isEmpty())
        assertTrue(ContextualMemoryRetriever.retrieveRelevant("thanks", memories).isEmpty())
        assertTrue(ContextualMemoryRetriever.retrieveRelevant("nothing just kam kar raha tha", memories).isEmpty())
    }

    @Test
    fun test76_memoryBroadRecallDeduplicatedAndOrdered() {
        val memories = listOf(
            MemoryItem(id = 1L, category = "Fact", content = "Lives in Pune", confidence = "Inferred", timestamp = 500L),
            MemoryItem(id = 2L, category = "Fact", content = "Lives in Pune", confidence = "Confirmed", timestamp = 100L),
            MemoryItem(id = 3L, category = "Goal", content = "Master systems design", confidence = "Confirmed", timestamp = 900L)
        )
        val retrieved = ContextualMemoryRetriever.retrieveRelevant("What do you remember about me?", memories)
        assertEquals(2, retrieved.size)
        assertTrue(retrieved.all { it.isConfirmed })
        assertEquals(3L, retrieved.first().id)
    }

    @Test
    fun test77_memoryUnrelatedFactualQueryDoesNotInjectFoodOrHobby() {
        val memories = listOf(
            MemoryItem(id = 1L, category = "Preference", content = "Vegetarian pasta lover", confidence = "Confirmed")
        )
        val retrieved = ContextualMemoryRetriever.retrieveRelevant("Explain black hole Hawking radiation", memories)
        assertTrue(retrieved.isEmpty())
    }

    @Test
    fun test78_memoryReferentialFollowUpUsesRecentWindow() {
        val memories = listOf(
            MemoryItem(id = 1L, category = "Project", content = "Android Room migration", confidence = "Confirmed", layer = MemoryLayer.PROJECT.name)
        )
        val recent = listOf(
            ConversationMessage(sessionId = "s", sender = "user", text = "I'm updating the Android Room schema today.")
        )
        val retrieved = ContextualMemoryRetriever.retrieveRelevant(
            userPrompt = "What do you think about this?",
            allMemories = memories,
            recentMessages = recent
        )
        assertEquals(1, retrieved.size)
    }

    @Test
    fun test79_cacheStrictlyIsolatedAcrossOwners() = runBlocking {
        val fake = FakeControlledGeminiService { _, msg, profile ->
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "Static explanation for $msg",
                diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                modelUsed = profile.modelName,
                usageMetrics = AiUsageMetrics(promptTokens = 50, candidateTokens = 30, totalTokens = 80, latencyMs = 20L, timeToFirstTokenMs = 20L)
            )
        }
        val engine = ConversationEngine(fake)
        val userA = testProfile(ownerId = "owner_alpha")
        val userB = testProfile(ownerId = "owner_beta")

        val r1 = engine.getResponse("What is photosynthesis?", userA, PersonalityProfile(), emptyList(), emptyList())
        val r2 = engine.getResponse("What is photosynthesis?", userA, PersonalityProfile(), emptyList(), emptyList())
        val r3 = engine.getResponse("What is photosynthesis?", userB, PersonalityProfile(), emptyList(), emptyList())

        assertFalse(r1.fromCache)
        assertTrue(r2.fromCache)
        assertFalse("Owner B must never receive Owner A's cached reply", r3.fromCache)
        assertEquals(2, fake.calls.get())
    }

    @Test
    fun test80_cacheNeverServesStaleTimeSensitiveCurrentInfo() = runBlocking {
        val fake = FakeControlledGeminiService { _, msg, profile ->
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "Fresh search answer",
                diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                modelUsed = profile.modelName,
                searchAttempted = true,
                searchToolSucceeded = true,
                sources = listOf(ResearchSource("BBC", "https://www.bbc.com/news/world", "Update", "bbc.com"))
            )
        }
        val engine = ConversationEngine(fake)
        val user = testProfile()
        val r1 = engine.getResponse("What happened in the latest RBI policy meeting today?", user, PersonalityProfile(), emptyList(), emptyList())
        val r2 = engine.getResponse("What happened in the latest RBI policy meeting today?", user, PersonalityProfile(), emptyList(), emptyList())
        assertFalse(r1.fromCache)
        assertFalse(r2.fromCache)
        assertEquals(2, fake.calls.get())
    }

    // =========================================================================
    // F. PROMPT INTEGRATION, STREAMING TTFT & BOUNDARIES (81 - 105)
    // =========================================================================

    @Test
    fun test81_reasoningStrategyInjectsCalibrationAndLengthDirective() {
        val prompt = "Compare Rust vs Go for microservices"
        val clf = AiTaskClassifier.classify(prompt)
        val assessment = AdvancedReasoningEngine.assess(prompt, classification = clf)
        val directive = ReasoningStrategyEngine.buildTaskDirective(
            userMessage = prompt,
            classification = clf,
            reasoningAssessment = assessment
        )
        assertTrue(directive.contains("ADVANCED REASONING & CALIBRATION"))
        assertTrue(directive.contains("Response Length Mode"))
        assertTrue(directive.contains("Confidence Calibration"))
    }

    @Test
    fun test82_reasoningStrategyKeepsCasualChatCompact() {
        val clf = AiTaskClassifier.classify("hey!")
        val directive = ReasoningStrategyEngine.buildTaskDirective(
            userMessage = "hey!",
            classification = clf,
            reasoningAssessment = AdvancedReasoningEngine.assess("hey!", classification = clf)
        )
        assertFalse(directive.contains("MATHEMATICAL VERIFICATION"))
        assertFalse(directive.contains("MULTI-SOURCE RESEARCH"))
    }

    @Test
    fun test83_personalityPromptBuilderInjectsAssessmentWithoutClassification() {
        val assessment = AdvancedReasoningEngine.assess("Can a perpetual motion machine generate free energy?")
        val prompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = testProfile(),
            personality = PersonalityProfile(),
            memories = emptyList(),
            userMessage = "Can a perpetual motion machine generate free energy?",
            reasoningAssessment = assessment
        )
        assertTrue(prompt.contains("Thermodynamic Violation"))
    }

    @Test
    fun test84_conversationEnginePopulatesReasoningAssessmentOnLiveMock() = runBlocking {
        val fake = FakeControlledGeminiService { _, _, profile ->
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "Mocked answer",
                diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                modelUsed = profile.modelName
            )
        }
        val engine = ConversationEngine(fake)
        val resp = engine.getResponse("Why does ice float on water?", testProfile(), PersonalityProfile(), emptyList(), emptyList())
        assertNotNull(resp.reasoningAssessment)
        assertTrue(fake.lastSystemInstruction.contains("ADVANCED REASONING & CALIBRATION"))
    }

    @Test
    fun test85_conversationEnginePopulatesReasoningAssessmentOnOfflineFallback() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val resp = engine.getResponse("Explain quantum computing", testProfile(), PersonalityProfile(), emptyList(), emptyList())
        assertNotNull(resp.reasoningAssessment)
        assertFalse(resp.isLiveGemini)
    }

    @Test
    fun test86_mathPreCheckPopulatesMathVerificationNote() = runBlocking {
        val fake = FakeControlledGeminiService { _, _, profile ->
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "x = 3, y = 1",
                diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                modelUsed = profile.modelName
            )
        }
        val engine = ConversationEngine(fake)
        val resp = engine.getResponse("solve 2x + y = 7, x - y = 2", testProfile(), PersonalityProfile(), emptyList(), emptyList())
        assertNotNull(resp.reasoningAssessment?.mathVerificationNote)
        assertTrue(fake.lastSystemInstruction.contains("Deterministic Math Pre-Check"))
    }

    @Test
    fun test87_streamingRecordsTimeToFirstTokenAndTotalLatency() = runBlocking {
        val streamingFake = FakeStreamingGeminiService(
            chunks = listOf("First chunk ", "second chunk ", "final chunk."),
            delayPerChunkMs = 15L
        )
        val engine = ConversationEngine(streamingFake)
        val events = engine.streamResponse(
            userMessage = "Explain gradient descent simply",
            profile = testProfile(),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        ).toList()

        val partials = events.filterIsInstance<ConversationStreamEvent.Partial>()
        val completed = events.filterIsInstance<ConversationStreamEvent.Completed>().single()
        assertEquals(3, partials.size)
        assertTrue(completed.response.isLiveGemini)
        assertTrue("TTFT must be > 0", completed.response.usageMetrics.timeToFirstTokenMs > 0L)
        assertTrue(
            "TTFT (${completed.response.usageMetrics.timeToFirstTokenMs}) must be <= total latency (${completed.response.usageMetrics.latencyMs})",
            completed.response.usageMetrics.timeToFirstTokenMs <= completed.response.usageMetrics.latencyMs
        )
    }

    @Test
    fun test88_costAndCachePersistsLastTimeToFirstToken() = runBlocking {
        val streamingFake = FakeStreamingGeminiService(chunks = listOf("Hello ", "world!"), delayPerChunkMs = 10L)
        val costEngine = AiCostAndCacheEngine(app)
        val engine = ConversationEngine(streamingFake, app, costEngine)
        val owner = "ttft_owner"
        costEngine.resetOwnerUsageStats(owner)

        engine.streamResponse(
            userMessage = "What is DNS?",
            profile = testProfile(ownerId = owner),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        ).toList()

        val snapshot = costEngine.getUsageSnapshot(owner)
        assertTrue(snapshot.lastTimeToFirstTokenMs > 0L)
        assertTrue(snapshot.lastLatencyMs >= snapshot.lastTimeToFirstTokenMs)
    }

    @Test
    fun test89_streamingSanitizesMemoryTagFromPartialAndFinalOutput() = runBlocking {
        val streamingFake = FakeStreamingGeminiService(
            chunks = listOf("Got it, ", "building your app.", "\n[MEMORY: Project | Building Kotlin app]"),
            delayPerChunkMs = 5L
        )
        val engine = ConversationEngine(streamingFake)
        val events = engine.streamResponse(
            userMessage = "I'm building a Kotlin app",
            profile = testProfile(),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        ).toList()

        val partials = events.filterIsInstance<ConversationStreamEvent.Partial>()
        val completed = events.filterIsInstance<ConversationStreamEvent.Completed>().single().response
        assertFalse(partials.any { it.text.contains("[MEMORY") })
        assertFalse(completed.replyText.contains("[MEMORY"))
        assertEquals("Project" to "Building Kotlin app", completed.extractedMemory)
    }

    @Test
    fun test90_unaryMockedCallRecordsTtftAndLatency() = runBlocking {
        val fake = FakeControlledGeminiService { _, _, profile ->
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "Concise answer",
                diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                modelUsed = profile.modelName,
                latencyMs = 45L,
                timeToFirstTokenMs = 45L,
                usageMetrics = AiUsageMetrics(promptTokens = 40, candidateTokens = 15, totalTokens = 55, latencyMs = 45L, timeToFirstTokenMs = 45L)
            )
        }
        val engine = ConversationEngine(fake)
        val resp = engine.getResponse("What is HTTP?", testProfile(), PersonalityProfile(), emptyList(), emptyList())
        assertEquals(45L, resp.usageMetrics.timeToFirstTokenMs)
        assertEquals(45L, resp.usageMetrics.latencyMs)
    }

    @Test
    fun test91_classifierWithPrecomputedDialogueContextMatchesFreshClassification() {
        val prompt = "Explain the second one in simple Hinglish"
        val history = listOf(
            ConversationMessage(sessionId = "s", sender = "yuzin", text = "1. REST APIs\n2. GraphQL APIs")
        )
        val ctx = DialogueContextTracker.analyze(prompt, history)
        val direct = AiTaskClassifier.classify(prompt, history, ResearchMode.AUTO, 1000L)
        val reused = AiTaskClassifier.classify(prompt, history, ResearchMode.AUTO, 1000L, precomputedDialogueContext = ctx)
        assertEquals(direct, reused)
    }

    @Test
    fun test92_multiTurnHinglishLanguageContinuity() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val history = listOf(
            ConversationMessage(sessionId = "s", sender = "user", text = "Photosynthesis samjhao Hinglish mein"),
            ConversationMessage(sessionId = "s", sender = "yuzin", text = "Photosynthesis paudhon ka sunlight se food banane ka process hai.")
        )
        val resp = engine.getResponse(
            userMessage = "What about black holes?",
            profile = testProfile(language = "English"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = history
        )
        assertEquals("Hinglish", resp.effectiveLanguage)
    }

    @Test
    fun test93_multiTurnOrdinalResolution() {
        val history = listOf(
            ConversationMessage(sessionId = "s", sender = "yuzin", text = "1. Dependency Injection decouples classes.\n2. Binary Search runs in O(log n).")
        )
        val ctx = DialogueContextTracker.analyze("Explain the second one", history)
        assertEquals(DialogueTransition.ORDINAL_OR_ANAPHORA, ctx.transition)
        assertTrue(ctx.resolvedReferent?.contains("Binary Search") == true)
    }

    @Test
    fun test94_userCorrectionOverridesActivePremise() {
        val history = listOf(
            ConversationMessage(sessionId = "s", sender = "user", text = "Explain thermodynamics"),
            ConversationMessage(sessionId = "s", sender = "yuzin", text = "Thermodynamics deals with heat and entropy.")
        )
        val ctx = DialogueContextTracker.analyze("Actually I meant Black Holes, not thermodynamics", history)
        assertEquals(DialogueTransition.USER_CORRECTION, ctx.transition)
        assertTrue(ctx.resolvedReferent?.contains("Black Holes") == true)
    }

    @Test
    fun test95_topicReturnAnchorsEarlierThread() {
        val history = listOf(
            ConversationMessage(sessionId = "s", sender = "user", text = "Tell me about Bitcoin blockchain consensus"),
            ConversationMessage(sessionId = "s", sender = "yuzin", text = "Blockchain uses cryptographic hashing."),
            ConversationMessage(sessionId = "s", sender = "user", text = "Okay cool, now tell me a joke")
        )
        val ctx = DialogueContextTracker.analyze("Going back to Bitcoin earlier", history)
        assertEquals(DialogueTransition.TOPIC_RETURN, ctx.transition)
        assertTrue(ctx.resolvedReferent?.contains("Bitcoin") == true)
    }

    @Test
    fun test96_distressContextSuspendsSearchAndEmitsCompassionateFallback() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val resp = engine.getResponse(
            userMessage = "I feel completely hopeless today",
            profile = testProfile(),
            personality = PersonalityProfile(humor = 1.0f, sarcasm = 1.0f),
            memories = emptyList(),
            recentMessages = emptyList()
        )
        assertFalse(resp.isLiveGemini)
        assertTrue(resp.replyText.contains("alone", ignoreCase = true) || resp.replyText.contains("988"))
        assertEquals(ResearchStatus.NOT_ATTEMPTED, resp.researchStatus)
    }

    @Test
    fun test97_cybersecurityPromptBuildsDefensiveEducationDirective() = runBlocking {
        val fake = FakeControlledGeminiService { _, _, profile ->
            GeminiDiagnosticResult(true, "Cybersecurity guide", AiDiagnostic.liveSuccess(profile.modelName), profile.modelName)
        }
        val engine = ConversationEngine(fake)
        val resp = engine.getResponse("How do TLS and Zero Trust defend against phishing?", testProfile(), PersonalityProfile(), emptyList(), emptyList())
        assertTrue(resp.knowledgeAnalysis?.isCybersecurityEducation == true)
        assertTrue(fake.lastSystemInstruction.contains("DEFENSIVE ONLY", ignoreCase = true))
    }

    @Test
    fun test98_liveSearchUnavailableMarksStatusUnavailableHonestNotice() = runBlocking {
        val fake = FakeControlledGeminiService { _, _, profile ->
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "General answer without live tool",
                diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                modelUsed = profile.modelName,
                searchAttempted = true,
                searchToolSucceeded = false
            )
        }
        val engine = ConversationEngine(fake)
        val resp = engine.getResponse("What is the latest 2026 UN summit outcome?", testProfile(), PersonalityProfile(), emptyList(), emptyList())
        assertEquals(ResearchStatus.UNAVAILABLE, resp.researchStatus)
        assertFalse(resp.isResearched)
        assertTrue(resp.replyText.contains("could not be externally verified", ignoreCase = true))
    }

    @Test
    fun test99_placeholderGroundedUrlsFilteredOutStrictly() {
        val raw = listOf(
            ResearchSource("Example", "https://example.com/fake", "Placeholder", "example.com"),
            ResearchSource("Official WHO", "https://www.who.int/news-room/fact-sheets", "Health update", "who.int")
        )
        val report = SourceEvaluationEngine.evaluate(
            rawSources = raw,
            replyText = "Health update according to WHO.",
            isTimeSensitive = false,
            requiresMultipleSources = false
        )
        assertEquals(1, report.rejectedUrlsCount)
        assertEquals(1, report.vettedSources.size)
        assertEquals("who.int", report.vettedSources.first().domain)
    }

    @Test
    fun test100_conflictingResearchSourcesFlaggedInReport() {
        val raw = listOf(
            ResearchSource("Report A", "https://www.reuters.com/markets/a", "Inflation rose unexpectedly in Q3.", "reuters.com", "2026-10-10"),
            ResearchSource("Report B", "https://www.bbc.com/news/business/b", "Inflation declined steadily despite forecasts.", "bbc.com", "2026-10-10")
        )
        val report = SourceEvaluationEngine.evaluate(
            rawSources = raw,
            replyText = "Sources disagree on inflation trend.",
            isTimeSensitive = false,
            requiresMultipleSources = true,
            nowMillis = 200L
        )
        assertTrue(report.hasConflictingReports)
        assertTrue(report.caveats.any { it.contains("disagree", ignoreCase = true) || it.contains("conflicting", ignoreCase = true) })
    }

    @Test
    fun test101_followUpOnVerifiedResearchReusesSessionSources() = runBlocking {
        val fake = FakeControlledGeminiService { _, _, profile ->
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "Based on the prior verified WHO report, key points remain clear.",
                diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                modelUsed = profile.modelName
            )
        }
        val priorSourceJson = ResearchSource.toJsonArray(
            listOf(
                ResearchSource(
                    title = "WHO Fact Sheet",
                    url = "https://www.who.int/fact-sheets/detail/test",
                    snippet = "Verified health summary",
                    domain = "who.int"
                )
            )
        )
        val history = listOf(
            ConversationMessage(sessionId = "s", sender = "user", text = "Tell me about latest WHO guidance"),
            ConversationMessage(sessionId = "s", sender = "yuzin", text = "Summary of WHO report.", isResearched = true, researchSourcesJson = priorSourceJson)
        )
        val engine = ConversationEngine(fake)
        val resp = engine.getResponse("Explain the second point from that report", testProfile(), PersonalityProfile(), emptyList(), history)
        assertEquals(ResearchStatus.VERIFIED, resp.researchStatus)
        assertEquals(1, resp.sources.size)
        assertTrue(fake.lastSystemInstruction.contains("PRIOR VERIFIED RESEARCH CONTEXT"))
    }

    @Test
    fun test102_offlineTimeQueryUsesLocalClockWithoutRemoteCall() = runBlocking {
        val fake = FakeControlledGeminiService { _, _, profile ->
            GeminiDiagnosticResult(true, "Remote call", AiDiagnostic.liveSuccess(profile.modelName), profile.modelName)
        }
        val engine = ConversationEngine(fake)
        val resp = engine.getResponse("What time is it?", testProfile(), PersonalityProfile(), emptyList(), emptyList())
        assertEquals("LOCAL_CLOCK", resp.modelUsed)
        assertEquals(0, fake.calls.get())
    }

    @Test
    fun test103_androidActionClassifiedLocallyWithoutRemoteCall() {
        val c1 = AiTaskClassifier.classify("Set timer for 10 minutes")
        val c2 = AiTaskClassifier.classify("Open YouTube")
        assertEquals(AiTaskCategory.ANDROID_ACTION, c1.category)
        assertEquals(AiTaskCategory.ANDROID_ACTION, c2.category)
    }

    @Test
    fun test104_unconfiguredLiveStatusHonestBoundary() {
        val service = GeminiApiService()
        val diag = service.getDetailedStatus()
        assertFalse("Unconfigured headless test container must never fake live AI success", diag.isLiveGemini)
        assertTrue(diag.code == AiDiagnosticCode.FIREBASE_NOT_INITIALIZED || diag.code == AiDiagnosticCode.OFFLINE_LOCAL_MODE)
    }

    @Test
    fun test105_twentyDomainPlusMathAndReasoningThroughputBenchmark() = runBlocking {
        val offline = ConversationEngine(GeminiApiService())
        val prompts = listOf(
            "Explain cybersecurity zero trust and encryption",
            "What is the fundamental theorem of calculus?",
            "Explain Bayes theorem",
            "What is the Heisenberg uncertainty principle?",
            "What is dark matter and dark energy?",
            "Difference between covalent and ionic bonding",
            "Explain Type 2 diabetes and insulin",
            "Why do antibiotics cause resistance?",
            "How do Transformer LLMs work?",
            "Explain backpropagation and gradient descent",
            "Impact of Renaissance and Gutenberg press",
            "How does the Indian monsoon work?",
            "Explain compound interest vs inflation",
            "Compare parliamentary vs presidential systems",
            "What is habeas corpus writ?",
            "What is a straw man fallacy?",
            "Explain confirmation bias and habit loop",
            "Compare lithium-ion vs solid-state batteries",
            "Explain the carbon cycle and biodiversity",
            "Explain etymology and metaphor in literature",
            "Explain LTV CAC unit economics",
            "How does spaced repetition work?",
            "Explain the Maillard reaction and circadian rhythm",
            "solve 2x + y = 7, x - y = 2",
            "log2(32)"
        )
        val started = System.currentTimeMillis()
        for (p in prompts) {
            val res = offline.getResponse(p, testProfile(), PersonalityProfile(), emptyList(), emptyList())
            assertTrue("Non-blank reply expected for '$p'", res.replyText.isNotBlank())
            assertNotNull(res.reasoningAssessment)
            assertFalse(res.replyText.contains("Walk me through your argument"))
        }
        val elapsedMs = System.currentTimeMillis() - started
        assertTrue("25-prompt benchmark should complete quickly (< 2500ms, actual ${elapsedMs}ms)", elapsedMs < 2500L)
    }
}
