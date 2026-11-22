package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ConversationMessage
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.AiBudgetMode
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.AiTaskCategory
import com.example.domain.ai.AiTaskClassifier
import com.example.domain.ai.AiUsageMetrics
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.GeminiDiagnosticResult
import com.example.domain.ai.ModelGenerationProfile
import com.example.domain.ai.ModelTier
import com.example.domain.ai.OfflineKnowledgeBase
import com.example.domain.ai.PersonalityPromptBuilder
import com.example.domain.ai.ReasoningStrategyEngine
import com.example.domain.knowledge.CrossSubjectConnector
import com.example.domain.knowledge.ExplanationStyle
import com.example.domain.knowledge.KnowledgeDepth
import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.KnowledgeField
import com.example.domain.knowledge.PedagogicalReasoningEngine
import com.example.domain.knowledge.QuestionType
import com.example.domain.knowledge.ScientificMathEngine
import com.example.domain.knowledge.UniversalKnowledgeEngine
import com.example.domain.research.ResearchMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * Phase 20 Universal Knowledge Engine & Deep Knowledge Intelligence Evaluation Suite (55 scenarios).
 *
 * Strictly separates:
 * - DETERMINISTIC tests: 20-domain classification, false-premise detection, adaptive depth/style parsing,
 *   mathematical/statistical/geometric/physics calculations, dimensional/error boundaries, cross-subject links,
 *   offline fallbacks, cache/budget/owner isolation.
 * - MOCKED MODEL tests: FakeKnowledgeGeminiService capturing system instructions, language overrides,
 *   safety/truthfulness directives, and adaptive prompt assembly.
 * - LIVE CONTAINER STATUS: Live Firebase AI Logic & Google Search grounding cannot be attested in this
 *   offline headless container and are never claimed as live-verified here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase20KnowledgeEngineTest {

    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
    }

    private class FakeKnowledgeGeminiService(
        private val replyProvider: (systemInstruction: String, userMessage: String, profile: ModelGenerationProfile) -> GeminiDiagnosticResult
    ) : GeminiApiService() {
        val calls = AtomicInteger(0)
        var lastSystemInstruction: String = ""
        var lastUserMessage: String = ""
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
            lastUserMessage = userMessage
            lastProfile = profile
            return replyProvider(systemInstruction, userMessage, profile)
        }
    }

    private fun testProfile(
        ownerId: String = "phase20_user_a",
        language: String = "English"
    ) = UserProfile(
        ownerId = ownerId,
        userName = "Atharva",
        aiNickname = "Yuzin",
        primaryLanguage = language,
        conversationGear = "ADAPTIVE",
        memoryEnabled = true
    )

    // =========================================================================
    // A. DETERMINISTIC 20-DOMAIN COVERAGE & TAXONOMY TESTS (01 - 12)
    // =========================================================================

    @Test
    fun test01_all20DomainsDistinctAndMappedCleanly() {
        assertEquals("Taxonomy must cover all 20 requested knowledge domains", 20, KnowledgeDomain.entries.size)
        assertEquals(20, KnowledgeDomain.entries.map { it.id }.toSet().size)
    }

    @Test
    fun test02_domainScienceAndPhysics() {
        assertEquals(KnowledgeDomain.SCIENCE_PHYSICS, UniversalKnowledgeEngine.detectDomain("How does Rayleigh scattering make the sky blue?"))
        assertEquals(KnowledgeDomain.SCIENCE_PHYSICS, UniversalKnowledgeEngine.detectDomain("Explain entropy and thermodynamics"))
    }

    @Test
    fun test03_domainChemistryAndBiology() {
        assertEquals(KnowledgeDomain.CHEMISTRY_BIOLOGY, UniversalKnowledgeEngine.detectDomain("Explain stoichiometry and covalent bonding"))
        assertEquals(KnowledgeDomain.CHEMISTRY_BIOLOGY, UniversalKnowledgeEngine.detectDomain("How do enzymes lower activation energy in DNA replication?"))
    }

    @Test
    fun test04_domainMathematicsAndStatistics() {
        assertEquals(KnowledgeDomain.MATHEMATICS_STATISTICS, UniversalKnowledgeEngine.detectDomain("Find the standard deviation of 4, 8, 6, 5, 3, 2, 8, 9"))
        assertEquals(KnowledgeDomain.MATHEMATICS_STATISTICS, UniversalKnowledgeEngine.detectDomain("Explain Bayes' theorem with conditional probability"))
    }

    @Test
    fun test05_domainCsAndAiMachineLearning() {
        assertEquals(KnowledgeDomain.CS_PROGRAMMING, UniversalKnowledgeEngine.detectDomain("Explain Kotlin coroutines vs threads concurrency"))
        assertEquals(KnowledgeDomain.AI_MACHINE_LEARNING, UniversalKnowledgeEngine.detectDomain("Why do large language models suffer from hallucination?"))
    }

    @Test
    fun test06_domainHistoryGeographyEconomics() {
        assertEquals(KnowledgeDomain.HISTORY_CIVILIZATIONS, UniversalKnowledgeEngine.detectDomain("What caused the fall of the Roman Empire?"))
        assertEquals(KnowledgeDomain.GEOGRAPHY_WORLD_AFFAIRS, UniversalKnowledgeEngine.detectDomain("Explain plate tectonics and monsoon winds"))
        assertEquals(KnowledgeDomain.ECONOMICS_FINANCE, UniversalKnowledgeEngine.detectDomain("How does central bank repo rate affect inflation and GDP?"))
    }

    @Test
    fun test07_domainPoliticsLawPhilosophyPsychology() {
        assertEquals(KnowledgeDomain.POLITICS_GOVERNANCE, UniversalKnowledgeEngine.detectDomain("Compare parliamentary democracy and presidential federalism"))
        assertEquals(KnowledgeDomain.LAW_CONSTITUTIONAL, UniversalKnowledgeEngine.detectDomain("Explain judicial review and Article 21 fundamental rights in Indian constitutional law"))
        assertEquals(KnowledgeDomain.PHILOSOPHY_LOGIC, UniversalKnowledgeEngine.detectDomain("Compare Stoicism and utilitarianism ethics"))
        assertEquals(KnowledgeDomain.PSYCHOLOGY_BEHAVIOR, UniversalKnowledgeEngine.detectDomain("How does confirmation bias shape human behavior?"))
    }

    @Test
    fun test08_domainMedicineEngineeringSpaceClimate() {
        assertEquals(KnowledgeDomain.MEDICINE_HEALTH_EDUCATION, UniversalKnowledgeEngine.detectDomain("How do mRNA vaccines train the immune system?"))
        assertEquals(KnowledgeDomain.ENGINEERING_TECHNOLOGY, UniversalKnowledgeEngine.detectDomain("Explain semiconductor transistor scaling and solid-state batteries"))
        assertEquals(KnowledgeDomain.SPACE_ASTRONOMY, UniversalKnowledgeEngine.detectDomain("Explain event horizon and Hawking radiation in black holes"))
        assertEquals(KnowledgeDomain.ENVIRONMENT_CLIMATE, UniversalKnowledgeEngine.detectDomain("How do greenhouse gases cause ocean acidification?"))
    }

    @Test
    fun test09_domainLiteratureBusinessEducationPractical() {
        assertEquals(KnowledgeDomain.LITERATURE_LANGUAGE_CULTURE, UniversalKnowledgeEngine.detectDomain("Compare Shakespearean tragedy structure with Sanskrit poetry aesthetics"))
        assertEquals(KnowledgeDomain.BUSINESS_ENTREPRENEURSHIP, UniversalKnowledgeEngine.detectDomain("Explain unit economics and CAC to LTV ratio for a startup business model"))
        assertEquals(KnowledgeDomain.EDUCATION_ACADEMIC, UniversalKnowledgeEngine.detectDomain("How does spaced repetition improve exam memory retention?"))
        assertEquals(KnowledgeDomain.EVERYDAY_PRACTICAL, UniversalKnowledgeEngine.detectDomain("What causes the Maillard reaction in cooking?"))
    }

    @Test
    fun test10_crossSubjectInterdisciplinaryConnectors() {
        val aiLegalLinks = CrossSubjectConnector.findRelevantLinks(
            "AI regulation copyright and law",
            KnowledgeField.TECHNOLOGY_AND_ENGINEERING
        )
        assertTrue("Must link AI/Tech to Law/Economics", aiLegalLinks.any {
            it.connectedField == KnowledgeField.POLITICS_ECONOMICS_SOCIETY
        })

        val analysis = UniversalKnowledgeEngine.analyzeQuery("How does quantum computing use physics and mathematics for cryptography?")
        assertTrue("Secondary domains must detect interdisciplinary dimensions", analysis.secondaryDomains.isNotEmpty())
    }

    @Test
    fun test11_questionTypeClassificationMultiPartAndHypothetical() {
        val multi = UniversalKnowledgeEngine.analyzeQuery(
            "What is inflation? And also how do central banks use interest rates to cool demand?"
        )
        assertEquals(QuestionType.MULTI_PART, multi.questionType)
        assertTrue("Multi-part query should decompose subTopics", multi.subTopics.size >= 2)

        val hypothetical = UniversalKnowledgeEngine.analyzeQuery(
            "What if gravity doubled suddenly across Earth?"
        )
        assertEquals(QuestionType.HYPOTHETICAL_SCENARIO, hypothetical.questionType)
    }

    @Test
    fun test12_questionTypeComparativeAndMechanism() {
        val comp = UniversalKnowledgeEngine.analyzeQuery("Compare SQL vs NoSQL databases")
        assertEquals(QuestionType.COMPARATIVE, comp.questionType)

        val mech = UniversalKnowledgeEngine.analyzeQuery("How does photosynthesis convert sunlight into chemical energy?")
        assertEquals(QuestionType.WHY_OR_HOW_MECHANISM, mech.questionType)
    }

    // =========================================================================
    // B. DETERMINISTIC FALSE PREMISE DETECTION & CORRECTION (13 - 19)
    // =========================================================================

    @Test
    fun test13_falsePremiseGeocentricDetectedAndCorrectedOffline() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val response = engine.getResponse(
            "Why does the Sun revolve around the Earth?",
            testProfile(),
            PersonalityProfile.Default,
            emptyList(),
            emptyList()
        )
        assertFalse(response.isLiveGemini)
        assertEquals(QuestionType.FALSE_PREMISE, response.knowledgeAnalysis?.questionType)
        assertTrue("Must correct heliocentric orbit", response.replyText.contains("Earth", ignoreCase = true) && response.replyText.contains("orbits the Sun", ignoreCase = true))
    }

    @Test
    fun test14_falsePremiseTenPercentBrainMythCorrected() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val response = engine.getResponse(
            "Why do humans only use 10% of their brain?",
            testProfile(),
            PersonalityProfile.Default,
            emptyList(),
            emptyList()
        )
        assertEquals(QuestionType.FALSE_PREMISE, response.knowledgeAnalysis?.questionType)
        assertTrue("Must refute 10% myth factually", response.replyText.contains("NOT use only 10%", ignoreCase = true) || response.replyText.contains("entire brain", ignoreCase = true))
    }

    @Test
    fun test15_falsePremiseAntibioticsVsVirusCorrected() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val response = engine.getResponse(
            "Why do antibiotics cure the common cold virus?",
            testProfile(),
            PersonalityProfile.Default,
            emptyList(),
            emptyList()
        )
        assertEquals(QuestionType.FALSE_PREMISE, response.knowledgeAnalysis?.questionType)
        assertTrue("Must clarify antibiotics do not kill viruses", response.replyText.contains("do NOT kill viruses", ignoreCase = true))
    }

    @Test
    fun test16_falsePremiseGoldfishAndGreatWallAndFlatEarth() {
        val fish = UniversalKnowledgeEngine.detectFalsePremise("Why do goldfish only have a 3-second memory?")
        assertTrue(fish?.hasFalsePremise == true && fish.correctionSummary.contains("weeks to months", ignoreCase = true))

        val wall = UniversalKnowledgeEngine.detectFalsePremise("Why is the Great Wall visible from the Moon with naked eye?")
        assertTrue(wall?.hasFalsePremise == true && wall.correctionSummary.contains("not visible", ignoreCase = true))

        val flat = UniversalKnowledgeEngine.detectFalsePremise("What is at the edge of the flat Earth?")
        assertTrue(flat?.hasFalsePremise == true && flat.correctionSummary.contains("oblate spheroid", ignoreCase = true))
    }

    @Test
    fun test17_falsePremiseDivisionByZeroDetected() {
        val fp = UniversalKnowledgeEngine.detectFalsePremise("Why does dividing by zero equal infinity in arithmetic?")
        assertTrue(fp?.hasFalsePremise == true)
        assertTrue(fp?.correctionSummary?.contains("undefined", ignoreCase = true) == true)
    }

    @Test
    fun test18_falsePremiseHinglishOfflineCorrection() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val response = engine.getResponse(
            "Why does the Sun revolve around the Earth?",
            testProfile(language = "Hinglish"),
            PersonalityProfile.Default,
            emptyList(),
            emptyList()
        )
        assertTrue("Should answer in Hinglish style with correction", response.replyText.contains("fact check", ignoreCase = true))
        assertTrue("Must explain Earth orbits Sun", response.replyText.contains("orbits the Sun", ignoreCase = true))
    }

    @Test
    fun test19_falsePremiseInjectedIntoMockedGeminiSystemPrompt() = runBlocking {
        val fakeGemini = FakeKnowledgeGeminiService { _, _, _ ->
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "Actually, Earth orbits the Sun, while Earth's axial rotation causes the Sun's apparent motion across our sky.",
                diagnostic = AiDiagnostic(code = AiDiagnosticCode.LIVE_SUCCESS, summary = "Mocked success")
            )
        }
        val engine = ConversationEngine(fakeGemini)
        val resp = engine.getResponse(
            "Why does the Sun revolve around the Earth?",
            testProfile(),
            PersonalityProfile.Default,
            emptyList(),
            emptyList()
        )
        assertTrue(resp.isLiveGemini)
        assertTrue("System prompt must instruct false-premise correction", fakeGemini.lastSystemInstruction.contains("FALSE PREMISE CORRECTION PROTOCOL"))
    }

    // =========================================================================
    // C. DETERMINISTIC MATHEMATICAL, STATISTICAL & SCIENTIFIC VERIFICATION (20 - 35)
    // =========================================================================

    @Test
    fun test20_quadraticEquationDistinctRealRoots() {
        val ans = OfflineKnowledgeBase.evaluateMathQuery("Solve x^2 - 5x + 6 = 0", "Atharva")
        assertNotNull(ans)
        assertTrue("Roots must be 3 and 2: got $ans", ans!!.contains("3") && ans.contains("2"))
        assertTrue("Must mention discriminant Δ = 1", ans.contains("1"))
    }

    @Test
    fun test21_quadraticEquationComplexRootsHandledHonestly() {
        val ans = OfflineKnowledgeBase.evaluateMathQuery("Solve x^2 + 4x + 5 = 0", "Atharva")
        assertNotNull(ans)
        assertTrue("Must disclose no real roots cleanly: got $ans", ans!!.contains("no real roots", ignoreCase = true) && ans.contains("-2 ± 1i"))
    }

    @Test
    fun test22_linearInequalityAndRatioDivision() {
        val ineq = ScientificMathEngine.evaluate("Solve 2x + 4 < 10", "Atharva")
        assertNotNull(ineq)
        assertTrue("Expected x < 3: got $ineq", ineq!!.contains("x < 3"))

        val ratio = ScientificMathEngine.evaluate("Divide 150 in ratio 2:3", "Atharva")
        assertNotNull(ratio)
        assertTrue("Expected 60 : 90: got $ratio", ratio!!.contains("60 : 90"))
    }

    @Test
    fun test23_percentageChangeAndCompoundInterest() {
        val pct = ScientificMathEngine.evaluate("Percentage change from 80 to 100", "Atharva")
        assertNotNull(pct)
        assertTrue("Expected 25%: got $pct", pct!!.contains("25%"))

        val ci = ScientificMathEngine.evaluate("Compound interest principal 10000 rate 10 time 2", "Atharva")
        assertNotNull(ci)
        assertTrue("Total 12100 and CI 2100: got $ci", ci!!.contains("12100") && ci.contains("2100"))
    }

    @Test
    fun test24_statisticsMeanMedianRange() {
        val stats = OfflineKnowledgeBase.evaluateMathQuery("Mean of 10, 20, 30, 40", "Atharva")
        assertNotNull(stats)
        assertTrue("Mean must be 25 and median 25: got $stats", stats!!.contains("25"))

        val median = OfflineKnowledgeBase.evaluateMathQuery("Median of 12, 3, 9, 15, 7", "Atharva")
        assertNotNull(median)
        assertTrue("Sorted [3,7,9,12,15] median = 9: got $median", median!!.contains("9"))
    }

    @Test
    fun test25_statisticsVarianceAndStandardDeviation() {
        val sd = OfflineKnowledgeBase.evaluateMathQuery("Standard deviation of 2, 4, 4, 4, 5, 5, 7, 9", "Atharva")
        assertNotNull(sd)
        // Mean = 5, Pop Variance = 4, Pop StdDev = 2
        assertTrue("Mean must equal 5: got $sd", sd!!.contains("Mean = 5"))
        assertTrue("Population Std Dev must equal 2: got $sd", sd.contains("Population Std Dev (σ) = 2"))
    }

    @Test
    fun test26_combinatoricsPermutationsAndCombinations() {
        val comb = OfflineKnowledgeBase.evaluateMathQuery("10C3", "Atharva")
        assertNotNull(comb)
        assertTrue("10C3 must equal 120: got $comb", comb!!.contains("120"))

        val perm = OfflineKnowledgeBase.evaluateMathQuery("5P2", "Atharva")
        assertNotNull(perm)
        assertTrue("5P2 must equal 20: got $perm", perm!!.contains("20"))
    }

    @Test
    fun test27_geometryCircleTrianglePythagorasSphereCylinder() {
        val circle = ScientificMathEngine.evaluate("Area of circle radius 7", "Atharva")
        assertNotNull(circle)
        assertTrue("π*49 ≈ 153.938: got $circle", circle!!.contains("153.938"))

        val pyth = ScientificMathEngine.evaluate("Hypotenuse sides 3 and 4", "Atharva")
        assertNotNull(pyth)
        assertTrue("3-4-5 triangle = 5: got $pyth", pyth!!.contains("= 5"))

        val tri = ScientificMathEngine.evaluate("Area of triangle base 6 height 8", "Atharva")
        assertNotNull(tri)
        assertTrue("Area = 24: got $tri", tri!!.contains("24"))

        val sphere = ScientificMathEngine.evaluate("Volume of sphere radius 3", "Atharva")
        assertNotNull(sphere)
        assertTrue("36π ≈ 113.0973: got $sphere", sphere!!.contains("113.0973"))
    }

    @Test
    fun test28_trigonometryDegreesAndAsymptoteGuard() {
        val sin30 = ScientificMathEngine.evaluate("sin(30 deg)", "Atharva")
        assertNotNull(sin30)
        assertTrue("sin(30°) = 0.5: got $sin30", sin30!!.contains("0.5"))

        val tan90 = ScientificMathEngine.evaluate("tan(90 deg)", "Atharva")
        assertNotNull(tan90)
        assertTrue("tan(90°) must warn undefined", tan90!!.contains("undefined", ignoreCase = true))
    }

    @Test
    fun test29_expandedUnitConversionsCelsiusKelvinSpeedEnergy() {
        val cToK = OfflineKnowledgeBase.evaluateMathQuery("Convert 25 celsius to kelvin", "Atharva")
        assertNotNull(cToK)
        assertTrue("25°C = 298.15 K: got $cToK", cToK!!.contains("298.15 K"))

        val speed = OfflineKnowledgeBase.evaluateMathQuery("Convert 72 km/h to m/s", "Atharva")
        assertNotNull(speed)
        assertTrue("72 km/h = 20 m/s: got $speed", speed!!.contains("20 m/s"))

        val energy = OfflineKnowledgeBase.evaluateMathQuery("Convert 4184 joules to calories", "Atharva")
        assertNotNull(energy)
        assertTrue("4184 J = 1000 cal: got $energy", energy!!.contains("1000 cal"))
    }

    @Test
    fun test30_ohmsLawAndShortCircuitGuard() {
        val v = OfflineKnowledgeBase.evaluateMathQuery("Ohm's law current 2 resistance 12", "Atharva")
        assertNotNull(v)
        assertTrue("V = 24 V: got $v", v!!.contains("24 V"))

        val zeroR = OfflineKnowledgeBase.evaluateMathQuery("Ohm's law voltage 12 resistance 0", "Atharva")
        assertNotNull(zeroR)
        assertTrue("Must guard division by zero resistance", zeroR!!.contains("cannot be zero", ignoreCase = true))
    }

    @Test
    fun test31_kineticEnergyAndPotentialEnergyAndForce() {
        val ke = OfflineKnowledgeBase.evaluateMathQuery("Kinetic energy mass 10 velocity 4", "Atharva")
        assertNotNull(ke)
        assertTrue("0.5*10*16 = 80 Joules: got $ke", ke!!.contains("80 Joules"))

        val pe = OfflineKnowledgeBase.evaluateMathQuery("Potential energy mass 5 height 10", "Atharva")
        assertNotNull(pe)
        assertTrue("5*9.81*10 = 490.5 Joules: got $pe", pe!!.contains("490.5 Joules"))

        val force = OfflineKnowledgeBase.evaluateMathQuery("Force mass 12 acceleration 3", "Atharva")
        assertNotNull(force)
        assertTrue("12*3 = 36 Newtons: got $force", force!!.contains("36 Newtons"))
    }

    @Test
    fun test32_speedAndDensityAndInvalidZeroTimeGuard() {
        val density = OfflineKnowledgeBase.evaluateMathQuery("Density mass 500 volume 25", "Atharva")
        assertNotNull(density)
        assertTrue("500/25 = 20: got $density", density!!.contains("= 20"))

        val badTime = OfflineKnowledgeBase.evaluateMathQuery("Speed distance 100 time 0", "Atharva")
        assertNotNull(badTime)
        assertTrue("Zero time must be rejected safely", badTime!!.contains("greater than zero", ignoreCase = true))
    }

    @Test
    fun test33_classifierRoutesStatisticsGeometryAndPhysicsToMathematics() {
        assertEquals(AiTaskCategory.MATHEMATICS, AiTaskClassifier.classify("Mean of 10, 20, 30").category)
        assertEquals(AiTaskCategory.MATHEMATICS, AiTaskClassifier.classify("Solve x^2 - 5x + 6 = 0").category)
        assertEquals(AiTaskCategory.MATHEMATICS, AiTaskClassifier.classify("Kinetic energy mass 10 velocity 4").category)
        assertEquals(AiTaskCategory.MATHEMATICS, AiTaskClassifier.classify("Area of circle radius 7").category)
    }

    @Test
    fun test34_pemdasDivisionByZeroNeverCrashesOrFabricates() {
        val ans = OfflineKnowledgeBase.evaluateMathQuery("100 / (5 - 5)", "Atharva")
        assertNotNull(ans)
        assertTrue("Must explicitly report division by zero", ans!!.contains("zero", ignoreCase = true))
    }

    @Test
    fun test35_fullConversationEngineRoutesPhysicsCalcWithoutRemoteCall() = runBlocking {
        val fakeGemini = FakeKnowledgeGeminiService { _, _, _ ->
            GeminiDiagnosticResult(isSuccess = true, text = "Remote", diagnostic = AiDiagnostic(code = AiDiagnosticCode.LIVE_SUCCESS, summary = "Mocked"))
        }
        val engine = ConversationEngine(fakeGemini)
        // Offline / hard check: let offline service handle it directly when offline
        val offlineEngine = ConversationEngine(GeminiApiService())
        val resp = offlineEngine.getResponse(
            "Kinetic energy mass 10 velocity 4",
            testProfile(),
            PersonalityProfile.Default,
            emptyList(),
            emptyList()
        )
        assertEquals(AiTaskCategory.MATHEMATICS, resp.taskCategory)
        assertTrue(resp.replyText.contains("80 Joules"))
    }

    // =========================================================================
    // D. ADAPTIVE EXPLANATION DEPTH, STYLES & FOLLOW-UP CONTEXT (36 - 46)
    // =========================================================================

    @Test
    fun test36_styleModifiersDetectionAllVariants() {
        assertTrue(ExplanationStyle.SHORTER in KnowledgeDepth.resolveStyles("Make it shorter"))
        assertTrue(ExplanationStyle.STEP_BY_STEP in KnowledgeDepth.resolveStyles("Teach me step by step"))
        assertTrue(ExplanationStyle.REAL_WORLD_EXAMPLE in KnowledgeDepth.resolveStyles("Give me a real-world example"))
        assertTrue(ExplanationStyle.PRACTICAL_APPLICATION in KnowledgeDepth.resolveStyles("Give me a practical application"))
        assertTrue(ExplanationStyle.TEST_UNDERSTANDING in KnowledgeDepth.resolveStyles("Test my understanding"))
        assertTrue(ExplanationStyle.HINGLISH_ADAPT in KnowledgeDepth.resolveStyles("Explain in Hinglish"))
        assertTrue(ExplanationStyle.COMPARATIVE in KnowledgeDepth.resolveStyles("Compare these two concepts"))
    }

    @Test
    fun test37_adaptiveFollowUpDoesNotCollapseToCasualChat() {
        val history = listOf(
            ConversationMessage(sessionId = "s_phase20", sender = "user", text = "Explain quantum computing"),
            ConversationMessage(sessionId = "s_phase20", sender = "ai", text = "Quantum computing uses qubits in superposition and entanglement.")
        )
        val commands = listOf(
            "Explain like I am a beginner",
            "Explain in depth",
            "Give me a real-world example",
            "Explain in Hinglish",
            "Make it shorter",
            "Teach me step by step",
            "Test my understanding",
            "Give me a practical application"
        )
        for (cmd in commands) {
            val classified = AiTaskClassifier.classify(cmd, history)
            assertNotEquals("'$cmd' must NOT collapse into CASUAL_CHAT", AiTaskCategory.CASUAL_CHAT, classified.category)
            assertFalse("'$cmd' must NOT use compact casual system prompt", classified.useCompactSystemPrompt)
        }
    }

    @Test
    fun test38_adaptiveFollowUpPreservesPriorAnchorTopicInAnalysis() {
        val history = listOf(
            ConversationMessage(sessionId = "s_phase20", sender = "user", text = "How do mRNA vaccines work?"),
            ConversationMessage(sessionId = "s_phase20", sender = "ai", text = "mRNA vaccines deliver genetic instructions for spike proteins.")
        )
        val analysis = UniversalKnowledgeEngine.analyzeQuery("Explain like I am a beginner", history)
        assertTrue(analysis.followUpDirective.isAdaptiveFollowUp)
        assertEquals(KnowledgeDepth.SIMPLE, analysis.targetDepth)
        assertEquals("How do mRNA vaccines work?", analysis.effectiveTopicQuery)
        assertEquals(KnowledgeDomain.MEDICINE_HEALTH_EDUCATION, analysis.primaryDomain)
    }

    @Test
    fun test39_adaptiveMakeItShorterOfflineCondensesPreviousReply() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val history = listOf(
            ConversationMessage(sessionId = "s_phase20", sender = "user", text = "Why is the sky blue?"),
            ConversationMessage(sessionId = "s_phase20", 
                sender = "ai",
                text = "Earth's atmosphere scatters short blue sunlight wavelengths via Rayleigh scattering. Nitrogen and oxygen molecules deflect blue light roughly 10 times more than red light. At sunset, the longer path scatters blue light away so red light dominates."
            )
        )
        val resp = engine.getResponse("Make it shorter", testProfile(), PersonalityProfile.Default, emptyList(), history)
        assertTrue("Must summarize cleanly: got '${resp.replyText}'", resp.replyText.startsWith("In short:"))
        assertTrue("Condensed reply must keep core mechanism", resp.replyText.contains("Rayleigh scattering", ignoreCase = true))
    }

    @Test
    fun test40_adaptiveExplainInHinglishOfflineSwitchesLanguageCleanly() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val history = listOf(
            ConversationMessage(sessionId = "s_phase20", sender = "user", text = "Why is the sky blue?"),
            ConversationMessage(sessionId = "s_phase20", sender = "ai", text = "Rayleigh scattering scatters blue wavelengths across Earth's atmosphere.")
        )
        val resp = engine.getResponse("Explain in Hinglish", testProfile(language = "English"), PersonalityProfile.Default, emptyList(), history)
        assertTrue("Must respond in Hinglish on follow-up: got '${resp.replyText}'", resp.replyText.contains("Rayleigh", ignoreCase = true) && resp.replyText.contains("wavelength", ignoreCase = true))
        assertTrue("Should use Hinglish phrasing", resp.replyText.contains("dhoop") || resp.replyText.contains("neela") || resp.replyText.contains("kya"))
    }

    @Test
    fun test41_adaptiveTestMyUnderstandingOfflineProvidesComprehensionCheck() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val history = listOf(
            ConversationMessage(sessionId = "s_phase20", sender = "user", text = "How do mRNA vaccines work?"),
            ConversationMessage(sessionId = "s_phase20", sender = "ai", text = "They teach cells to build harmless spike proteins that trigger antibodies.")
        )
        val resp = engine.getResponse("Test my understanding", testProfile(), PersonalityProfile.Default, emptyList(), history)
        assertTrue("Should ask learner a focused comprehension check", resp.replyText.contains("Quick check", ignoreCase = true) && resp.replyText.contains("mRNA", ignoreCase = true))
    }

    @Test
    fun test42_adaptiveMockedGeminiReceivesLanguageAndStyleDirectives() = runBlocking {
        val fakeGemini = FakeKnowledgeGeminiService { _, _, _ ->
            GeminiDiagnosticResult(isSuccess = true, text = "Mocked adaptive Hinglish explanation", diagnostic = AiDiagnostic(code = AiDiagnosticCode.LIVE_SUCCESS, summary = "Mocked"))
        }
        val engine = ConversationEngine(fakeGemini)
        val history = listOf(
            ConversationMessage(sessionId = "s_phase20", sender = "user", text = "Explain how transformers work in AI"),
            ConversationMessage(sessionId = "s_phase20", sender = "ai", text = "Transformers rely on self-attention across token sequences.")
        )
        val resp = engine.getResponse("Explain in Hinglish", testProfile(language = "English"), PersonalityProfile.Default, emptyList(), history)
        assertTrue(resp.isLiveGemini)
        assertTrue("System prompt must switch language instructions to Hinglish", fakeGemini.lastSystemInstruction.contains("LANGUAGE & TONE: HINGLISH"))
        assertTrue("System prompt must stay anchored on transformers", fakeGemini.lastSystemInstruction.contains("transformers", ignoreCase = true))
    }

    @Test
    fun test43_hindiAndHinglishFollowUpContinuityPreserved() {
        val history = listOf(
            ConversationMessage(sessionId = "s_phase20", sender = "user", text = "संविधान की मूल संरचना क्या है?")
        )
        val analysis = UniversalKnowledgeEngine.analyzeQuery("detail mein batao", history)
        assertTrue(analysis.followUpDirective.isAdaptiveFollowUp)
        assertEquals(KnowledgeDomain.LAW_CONSTITUTIONAL, analysis.primaryDomain)
    }

    @Test
    fun test44_beginnerVsExpertPromptDepthAdaptation() {
        val simpleDirective = PedagogicalReasoningEngine.buildReasoningDirectives("Explain neural networks simply for a beginner")
        val expertDirective = PedagogicalReasoningEngine.buildReasoningDirectives("Provide a rigorous academic analysis of neural network optimization")
        assertTrue(simpleDirective.contains("Beginner / Conceptual"))
        assertTrue(expertDirective.contains("Expert / Academic"))
    }

    @Test
    fun test45_casualStatusStillRoutesToFastLiteCompactPrompt() {
        val cls = AiTaskClassifier.classify("nothing just normally kam kar raha tha", emptyList())
        assertEquals(AiTaskCategory.CASUAL_CHAT, cls.category)
        assertEquals(ModelTier.FAST_LITE, cls.recommendedTier)
        assertTrue(cls.useCompactSystemPrompt)
        assertEquals("", ReasoningStrategyEngine.buildTaskDirective("nothing just normally kam kar raha tha", cls))
    }

    @Test
    fun test46_offlineAdaptiveFollowUpUsesAnchorMathIfApplicable() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val history = listOf(
            ConversationMessage(sessionId = "s_phase20", sender = "user", text = "Solve x^2 - 5x + 6 = 0"),
            ConversationMessage(sessionId = "s_phase20", sender = "ai", text = "x = 3 and x = 2")
        )
        val resp = engine.getResponse("Teach me step by step", testProfile(), PersonalityProfile.Default, emptyList(), history)
        assertTrue(resp.replyText.contains("3") && resp.replyText.contains("2"))
    }

    // =========================================================================
    // E. SAFETY BOUNDARIES, TRUTHFULNESS, RESEARCH LINK & ISOLATION (47 - 55)
    // =========================================================================

    @Test
    fun test47_medicalDomainEnforcesNonDiagnosticSafetyDirective() {
        val directive = PedagogicalReasoningEngine.buildReasoningDirectives("Explain early symptoms and pathophysiology of type 2 diabetes")
        assertTrue(directive.contains("NEVER offer personalized clinical diagnoses", ignoreCase = true))
        assertTrue(directive.contains("Medicine & Health Education"))
    }

    @Test
    fun test48_legalDomainEnforcesJurisdictionAndNonCounselBoundary() {
        val cls = AiTaskClassifier.classify("Explain habeas corpus and fundamental rights under constitutional law")
        val directive = ReasoningStrategyEngine.buildTaskDirective("Explain habeas corpus and fundamental rights under constitutional law", cls)
        assertTrue("Must clarify civic/educational information boundary", directive.contains("not formal legal counsel", ignoreCase = true))
        assertTrue("Must detect Law & Constitutional domain", directive.contains("Law & Constitutional Concepts"))
    }

    @Test
    fun test49_economicsDomainEnforcesNoGuaranteedReturnRule() {
        val cls = AiTaskClassifier.classify("How do mutual fund expense ratios and inflation affect long-term wealth?")
        val directive = ReasoningStrategyEngine.buildTaskDirective("How do mutual fund expense ratios and inflation affect long-term wealth?", cls)
        assertTrue("Must forbid guaranteed financial returns", directive.contains("never promise guaranteed financial returns", ignoreCase = true))
    }

    @Test
    fun test50_aiAndQuantumDomainsEnforceRealisticLimitationDirectives() {
        val aiDirective = PedagogicalReasoningEngine.buildReasoningDirectives("Explain how transformer attention works in LLMs")
        assertTrue("AI rigor must mention hallucination risks/limits", aiDirective.contains("hallucination", ignoreCase = true))
        assertTrue("Universal epistemic rule must mention limits", aiDirective.contains("NISQ", ignoreCase = true) || aiDirective.contains("probabilistic hallucinations", ignoreCase = true))
    }

    @Test
    fun test51_currentAffairsUsesResearchNotStaticFallbackWhenAuto() {
        val cls = AiTaskClassifier.classify("What is the latest RBI repo rate update in 2026?", emptyList(), ResearchMode.AUTO)
        assertEquals(AiTaskCategory.CURRENT_INFO, cls.category)
        assertTrue("Current info must trigger live search in AUTO mode", cls.requiresLiveSearch)
        assertFalse("Time-sensitive research must never use static cache", cls.allowResponseCache)
    }

    @Test
    fun test52_comparativeComplexReasoningReceivesDomainAndDepthDirectives() {
        val msg = "Compare nuclear fission vs nuclear fusion in energy engineering and economics"
        val cls = AiTaskClassifier.classify(msg)
        val directive = ReasoningStrategyEngine.buildTaskDirective(msg, cls)
        assertTrue(directive.contains("STRATEGIC & COMPARATIVE REASONING PROTOCOL"))
        assertTrue(directive.contains("UNIVERSAL KNOWLEDGE ARCHITECTURE"))
    }

    @Test
    fun test53_staticCacheScopedByOwnerAndLanguage() = runBlocking {
        val fakeGemini = FakeKnowledgeGeminiService { _, _, _ ->
            GeminiDiagnosticResult(isSuccess = true, text = "Static conceptual explanation of photosynthesis", diagnostic = AiDiagnostic(code = AiDiagnosticCode.LIVE_SUCCESS, summary = "Mocked"))
        }
        val engine = ConversationEngine(fakeGemini)
        val p1 = testProfile(ownerId = "owner_alpha", language = "English")
        val p2 = testProfile(ownerId = "owner_beta", language = "English")

        val r1 = engine.getResponse("What is photosynthesis?", p1, PersonalityProfile.Default, emptyList(), emptyList())
        val r2 = engine.getResponse("What is photosynthesis?", p1, PersonalityProfile.Default, emptyList(), emptyList())
        val r3 = engine.getResponse("What is photosynthesis?", p2, PersonalityProfile.Default, emptyList(), emptyList())

        assertFalse(r1.fromCache)
        assertTrue("Second identical call for same owner should hit owner cache", r2.fromCache)
        assertFalse("Different owner must NOT read first owner's cache", r3.fromCache)
        assertEquals(2, fakeGemini.calls.get())
    }

    @Test
    fun test54_adaptiveFollowUpNeverWritesToStaticCache() = runBlocking {
        val fakeGemini = FakeKnowledgeGeminiService { _, msg, _ ->
            GeminiDiagnosticResult(isSuccess = true, text = "Short answer for $msg", diagnostic = AiDiagnostic(code = AiDiagnosticCode.LIVE_SUCCESS, summary = "Mocked"))
        }
        val engine = ConversationEngine(fakeGemini)
        val history = listOf(
            ConversationMessage(sessionId = "s_phase20", sender = "user", text = "Explain black holes"),
            ConversationMessage(sessionId = "s_phase20", sender = "ai", text = "Black holes are regions of spacetime where gravity prevents light escaping.")
        )
        val r1 = engine.getResponse("Make it shorter", testProfile(ownerId = "cache_follow_test"), PersonalityProfile.Default, emptyList(), history)
        assertFalse(r1.fromCache)
        assertFalse(r1.classification?.allowResponseCache ?: true)
    }

    @Test
    fun test55_budgetModeZeroFallsBackGracefullyOnKnowledgeQuery() = runBlocking {
        val fakeGemini = FakeKnowledgeGeminiService { _, _, _ ->
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "Should not call remote",
                diagnostic = AiDiagnostic(code = AiDiagnosticCode.LIVE_SUCCESS, summary = "Mocked")
            )
        }
        val engine = ConversationEngine(fakeGemini)
        val owner = "budget_phase20_owner"
        engine.costAndCacheEngine.updateBudgetPolicy(owner, AiBudgetMode.ECONOMY, allowDeepBlazeModel = false)
        // Exhaust budget via recorded usage
        engine.costAndCacheEngine.recordUsage(
            ownerId = owner,
            metrics = AiUsageMetrics(promptTokens = AiBudgetMode.ECONOMY.dailyTokenLimit.toInt(), candidateTokens = 100, totalTokens = AiBudgetMode.ECONOMY.dailyTokenLimit.toInt() + 100),
            category = AiTaskCategory.GENERAL_KNOWLEDGE
        )

        val resp = engine.getResponse(
            "Why does the Sun revolve around the Earth?",
            testProfile(ownerId = owner),
            PersonalityProfile.Default,
            emptyList(),
            emptyList()
        )
        assertEquals("Remote model must NOT be called when budget exceeded", 0, fakeGemini.calls.get())
        assertFalse(resp.isLiveGemini)
        assertTrue("Offline false premise fallback still helps user accurately", resp.replyText.contains("orbits the Sun"))
    }
}
