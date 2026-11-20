package com.example

import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.ConversationGear
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.PersonalityPromptBuilder
import com.example.domain.knowledge.CrossSubjectConnector
import com.example.domain.knowledge.KnowledgeDepth
import com.example.domain.knowledge.KnowledgeField
import com.example.domain.knowledge.PedagogicalReasoningEngine
import com.example.domain.knowledge.WorldKnowledgeEngine
import com.example.domain.research.ResearchMode
import com.example.domain.research.ResearchQueryClassifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class YuzinUniversalKnowledgeTest {

    private lateinit var conversationEngine: ConversationEngine
    private lateinit var defaultProfile: UserProfile
    private lateinit var defaultPersonality: PersonalityProfile

    @Before
    fun setUp() {
        val mockGemini = GeminiApiService()
        conversationEngine = ConversationEngine(mockGemini)
        defaultProfile = UserProfile(
            userName = "Atharva",
            aiNickname = "Yuzin",
            primaryLanguage = "English",
            conversationGear = "ADAPTIVE",
            memoryEnabled = true
        )
        defaultPersonality = PersonalityProfile.Default
    }

    // ==========================================
    // 1. DOMAIN CLASSIFIER & PEDAGOGICAL TESTS (1-10)
    // ==========================================

    @Test
    fun test01_classifyHistoryAndCivilisations() {
        assertEquals(KnowledgeField.HISTORY_AND_CIVILISATIONS, KnowledgeField.detectField("Tell me about the Maurya Empire and Ashoka"))
        assertEquals(KnowledgeField.HISTORY_AND_CIVILISATIONS, KnowledgeField.detectField("What caused the fall of the Roman Republic?"))
        assertEquals(KnowledgeField.HISTORY_AND_CIVILISATIONS, KnowledgeField.detectField("सिंधु घाटी सभ्यता की विशेषताएं क्या थीं?"))
    }

    @Test
    fun test02_classifyGeographyAndEarth() {
        assertEquals(KnowledgeField.GEOGRAPHY_AND_EARTH, KnowledgeField.detectField("Explain plate tectonics and how Himalayas were formed"))
        assertEquals(KnowledgeField.GEOGRAPHY_AND_EARTH, KnowledgeField.detectField("Western Ghats biodiversity and river origin"))
        assertEquals(KnowledgeField.GEOGRAPHY_AND_EARTH, KnowledgeField.detectField("भारत की प्रमुख नदियाँ कौन सी हैं?"))
    }

    @Test
    fun test03_classifyScienceAndNature() {
        assertEquals(KnowledgeField.SCIENCE_AND_NATURE, KnowledgeField.detectField("How does biological evolution by natural selection work?"))
        assertEquals(KnowledgeField.SCIENCE_AND_NATURE, KnowledgeField.detectField("What is general relativity and spacetime curvature?"))
        assertEquals(KnowledgeField.SCIENCE_AND_NATURE, KnowledgeField.detectField("प्रकाश संश्लेषण की प्रक्रिया कैसे होती है?"))
    }

    @Test
    fun test04_classifyTechnologyAndEngineering() {
        assertEquals(KnowledgeField.TECHNOLOGY_AND_ENGINEERING, KnowledgeField.detectField("How are semiconductor chips manufactured?"))
        assertEquals(KnowledgeField.TECHNOLOGY_AND_ENGINEERING, KnowledgeField.detectField("Explain Moore's law and quantum tunneling in transistors"))
        assertEquals(KnowledgeField.TECHNOLOGY_AND_ENGINEERING, KnowledgeField.detectField("आर्टिफिशियल इंटेलिजेंस और न्यूरल नेटवर्क कैसे काम करते हैं?"))
    }

    @Test
    fun test05_classifyPoliticsEconomicsSociety() {
        assertEquals(KnowledgeField.POLITICS_ECONOMICS_SOCIETY, KnowledgeField.detectField("How does inflation impact consumer purchasing power?"))
        assertEquals(KnowledgeField.POLITICS_ECONOMICS_SOCIETY, KnowledgeField.detectField("Explain the preamble and fundamental rights in the Indian Constitution"))
        assertEquals(KnowledgeField.POLITICS_ECONOMICS_SOCIETY, KnowledgeField.detectField("आरबीआई की मौद्रिक नीति और रेपो रेट का क्या प्रभाव होता है?"))
    }

    @Test
    fun test06_classifyCultureReligionHumanity() {
        assertEquals(KnowledgeField.CULTURE_RELIGION_HUMANITY, KnowledgeField.detectField("Compare Advaita Vedanta philosophy with Buddhist Madhyamaka"))
        assertEquals(KnowledgeField.CULTURE_RELIGION_HUMANITY, KnowledgeField.detectField("What are the core teachings of Bhagavad Gita and Upanishads?"))
        assertEquals(KnowledgeField.CULTURE_RELIGION_HUMANITY, KnowledgeField.detectField("संसार के प्रमुख धर्मों की दार्शनिक समानताएं"))
    }

    @Test
    fun test07_classifyMathematicsAndEducation() {
        assertEquals(KnowledgeField.MATHEMATICS_AND_EDUCATION, KnowledgeField.detectField("Solve the derivative of x^3 * sin(x)"))
        assertEquals(KnowledgeField.MATHEMATICS_AND_EDUCATION, KnowledgeField.detectField("Explain Bayes' theorem with probability examples"))
        assertEquals(KnowledgeField.MATHEMATICS_AND_EDUCATION, KnowledgeField.detectField("कैलकुलस में इंटीग्रेशन को आसानी से समझाएं"))
    }

    @Test
    fun test08_classifyEverydayPracticalKnowledge() {
        assertEquals(KnowledgeField.EVERYDAY_AND_PRACTICAL, KnowledgeField.detectField("What are essential macronutrients for balanced nutrition?"))
        assertEquals(KnowledgeField.EVERYDAY_AND_PRACTICAL, KnowledgeField.detectField("The science of Maillard reaction in cooking"))
    }

    @Test
    fun test09_classifyMedicineAndHealth() {
        assertEquals(KnowledgeField.MEDICINE_AND_HEALTH, KnowledgeField.detectField("Explain human circulatory anatomy and cardiac cycle"))
        assertEquals(KnowledgeField.MEDICINE_AND_HEALTH, KnowledgeField.detectField("How does adaptive immune system create antibodies?"))
        assertEquals(KnowledgeField.MEDICINE_AND_HEALTH, KnowledgeField.detectField("मानव शरीर में रक्त परिसंचरण कैसे कार्य करता है?"))
    }

    @Test
    fun test10_classifySpaceFutureUnsolved() {
        assertEquals(KnowledgeField.SPACE_FUTURE_UNSOLVED, KnowledgeField.detectField("What is the Fermi paradox and the Great Filter?"))
        assertEquals(KnowledgeField.SPACE_FUTURE_UNSOLVED, KnowledgeField.detectField("Explain black hole event horizon and Hawking radiation"))
        assertEquals(KnowledgeField.SPACE_FUTURE_UNSOLVED, KnowledgeField.detectField("इसरो का चंद्रयान और गगनयान मिशन क्या है?"))
    }

    // ==========================================
    // 2. PEDAGOGICAL DEPTH RESOLUTION (11-15)
    // ==========================================

    @Test
    fun test11_depthSimple() {
        assertEquals(KnowledgeDepth.SIMPLE, KnowledgeDepth.resolveDepth("Explain quantum computing simply for a beginner"))
        assertEquals(KnowledgeDepth.SIMPLE, KnowledgeDepth.resolveDepth("Explain like I am five: how do airplanes fly?"))
        assertEquals(KnowledgeDepth.SIMPLE, KnowledgeDepth.resolveDepth("आसान भाषा में समझाओ कि डीएनए क्या है"))
    }

    @Test
    fun test12_depthDetailed() {
        assertEquals(KnowledgeDepth.DETAILED, KnowledgeDepth.resolveDepth("Explain how semiconductors work"))
        assertEquals(KnowledgeDepth.DETAILED, KnowledgeDepth.resolveDepth("Tell me about the Indus Valley civilisation"))
    }

    @Test
    fun test13_depthAdvanced() {
        assertEquals(KnowledgeDepth.ADVANCED, KnowledgeDepth.resolveDepth("Give a comprehensive deep dive into plate tectonics"))
        assertEquals(KnowledgeDepth.ADVANCED, KnowledgeDepth.resolveDepth("Detailed breakdown of Indian Constitution basic structure doctrine"))
    }

    @Test
    fun test14_depthExpert() {
        assertEquals(KnowledgeDepth.EXPERT, KnowledgeDepth.resolveDepth("Provide a graduate academic rigorous analysis of general relativity equations"))
        assertEquals(KnowledgeDepth.EXPERT, KnowledgeDepth.resolveDepth("Peer-reviewed mechanism of mRNA nanoparticle cellular uptake"))
    }

    @Test
    fun test15_crossSubjectConnectors() {
        val geoHistoryLinks = CrossSubjectConnector.findRelevantLinks("Himalayan barrier in Indian history", KnowledgeField.GEOGRAPHY_AND_EARTH)
        assertTrue("Must discover geo-history link", geoHistoryLinks.isNotEmpty())
        assertTrue(geoHistoryLinks.any { it.narrativeLink.contains("Himalayan barrier", ignoreCase = true) })

        val physicsTechLinks = CrossSubjectConnector.findRelevantLinks("Quantum bandgap in transistors", KnowledgeField.TECHNOLOGY_AND_ENGINEERING)
        assertTrue("Must discover physics-tech link", physicsTechLinks.isNotEmpty())
    }

    // ==========================================
    // 3. KNOWLEDGE ENGINE ENCYCLOPEDIC CONTENT (16-30)
    // ==========================================

    @Test
    fun test16_indusValleyKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("Tell me about Indus Valley civilisation", "English")
        assertNotNull(en)
        assertTrue("Must mention Harappa or Mohenjo-daro", en!!.contains("Harappa", ignoreCase = true) || en.contains("Mohenjo-daro", ignoreCase = true))
        assertTrue("Must mention drainage or grid layout", en.contains("drainage", ignoreCase = true) || en.contains("grid", ignoreCase = true))

        val hi = WorldKnowledgeEngine.findKnowledge("सिंधु घाटी सभ्यता के बारे में बताओ", "Hindi")
        assertNotNull(hi)
        assertTrue("Must mention हड़प्पा or मोहनजोदड़ो", hi!!.contains("हड़प्पा") || hi.contains("मोहनजोदड़ो"))

        val hg = WorldKnowledgeEngine.findKnowledge("Indus Valley civilisation ke baare mein batao", "Hinglish")
        assertNotNull(hg)
        assertTrue("Must mention urban planning", hg!!.contains("urban", ignoreCase = true) || hg.contains("Harappa", ignoreCase = true))
    }

    @Test
    fun test17_mauryaEmpireKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("What was the Maurya Empire and role of Ashoka?", "English")
        assertNotNull(en)
        assertTrue("Must mention Chandragupta or Chanakya", en!!.contains("Chandragupta", ignoreCase = true) || en.contains("Chanakya", ignoreCase = true))
        assertTrue("Must mention Kalinga war or Pataliputra", en.contains("Kalinga", ignoreCase = true) || en.contains("Pataliputra", ignoreCase = true))
    }

    @Test
    fun test18_guptaEmpireKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("Why is Gupta Dynasty considered the Golden Age?", "English")
        assertNotNull(en)
        assertTrue("Must mention Aryabhata or Kalidasa", en!!.contains("Aryabhata", ignoreCase = true) || en.contains("Kalidasa", ignoreCase = true))
        assertTrue("Must mention zero or decimal system", en.contains("zero", ignoreCase = true) || en.contains("decimal", ignoreCase = true))
    }

    @Test
    fun test19_marathaEmpireKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("Tell me about Chhatrapati Shivaji Maharaj and the Maratha Empire", "English")
        assertNotNull(en)
        assertTrue("Must mention Shivaji or Raigad", en!!.contains("Shivaji", ignoreCase = true) || en.contains("Raigad", ignoreCase = true))
        assertTrue("Must mention guerrilla warfare or navy", en.contains("guerrilla", ignoreCase = true) || en.contains("navy", ignoreCase = true))
    }

    @Test
    fun test20_romanEmpireKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("Rise and fall of the Roman Empire", "English")
        assertNotNull(en)
        assertTrue("Must mention Julius Caesar or Augustus", en!!.contains("Caesar", ignoreCase = true) || en.contains("Augustus", ignoreCase = true))
        assertTrue("Must mention Pax Romana or Senate", en.contains("Pax Romana", ignoreCase = true) || en.contains("Senate", ignoreCase = true))
    }

    @Test
    fun test21_indianGeographyKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("Explain Indian physical geography and river systems", "English")
        assertNotNull(en)
        assertTrue("Must mention Himalayas or Western Ghats", en!!.contains("Himalayas", ignoreCase = true) || en.contains("Western Ghats", ignoreCase = true))
        assertTrue("Must mention Ganga or Monsoon", en.contains("Ganga", ignoreCase = true) || en.contains("Monsoon", ignoreCase = true))
    }

    @Test
    fun test22_plateTectonicsKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("How do plate tectonics and continental drift work?", "English")
        assertNotNull(en)
        assertTrue("Must mention lithosphere or asthenosphere", en!!.contains("lithosphere", ignoreCase = true) || en.contains("asthenosphere", ignoreCase = true))
        assertTrue("Must mention subduction or convergent", en.contains("subduction", ignoreCase = true) || en.contains("convergent", ignoreCase = true))
    }

    @Test
    fun test23_evolutionKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("How does biological evolution by natural selection work?", "English")
        assertNotNull(en)
        assertTrue("Must mention natural selection or Charles Darwin", en!!.contains("natural selection", ignoreCase = true) || en.contains("Darwin", ignoreCase = true))
        assertTrue("Must mention allele or reproductive fitness", en.contains("allele", ignoreCase = true) || en.contains("fitness", ignoreCase = true))
    }

    @Test
    fun test24_semiconductorsKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("Explain semiconductors and how modern chips work", "English")
        assertNotNull(en)
        assertTrue("Must mention silicon or bandgap", en!!.contains("silicon", ignoreCase = true) || en.contains("bandgap", ignoreCase = true))
        assertTrue("Must mention transistor or doping", en.contains("transistor", ignoreCase = true) || en.contains("doping", ignoreCase = true))
    }

    @Test
    fun test25_indianConstitutionKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("Explain the Indian Constitution and its structure", "English")
        assertNotNull(en)
        assertTrue("Must mention Dr. B.R. Ambedkar", en!!.contains("Ambedkar", ignoreCase = true))
        assertTrue("Must mention Fundamental Rights or basic structure", en.contains("Fundamental Rights", ignoreCase = true) || en.contains("basic structure", ignoreCase = true))
    }

    @Test
    fun test26_macroeconomicsKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("What causes inflation and how do central banks control it?", "English")
        assertNotNull(en)
        assertTrue("Must mention purchasing power or CPI", en!!.contains("purchasing power", ignoreCase = true) || en.contains("CPI", ignoreCase = true))
        assertTrue("Must mention interest rate or money supply", en.contains("interest rate", ignoreCase = true) || en.contains("money supply", ignoreCase = true))
    }

    @Test
    fun test27_comparativeReligionKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("What is comparative religion and philosophical synthesis?", "English")
        assertNotNull(en)
        assertTrue("Must mention Dharma or ethics", en!!.contains("Dharma", ignoreCase = true) || en.contains("ethics", ignoreCase = true))
        assertTrue("Must mention monotheism or interconnectedness", en.contains("monotheism", ignoreCase = true) || en.contains("interconnected", ignoreCase = true))
    }

    @Test
    fun test28_humanAnatomyKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("Explain human circulatory anatomy and organ physiology", "English")
        assertNotNull(en)
        assertTrue("Must mention heart or ventricles", en!!.contains("heart", ignoreCase = true) || en.contains("ventricle", ignoreCase = true))
        assertTrue("Must include educational disclaimer", en.contains("educational", ignoreCase = true) || en.contains("medical advice", ignoreCase = true))
    }

    @Test
    fun test29_fermiParadoxKnowledge() {
        val en = WorldKnowledgeEngine.findKnowledge("What is the Fermi paradox and why haven't we met aliens?", "English")
        assertNotNull(en)
        assertTrue("Must mention Enrico Fermi", en!!.contains("Enrico Fermi", ignoreCase = true) || en.contains("Fermi", ignoreCase = true))
        assertTrue("Must mention Great Filter or Drake Equation", en.contains("Great Filter", ignoreCase = true) || en.contains("Drake", ignoreCase = true))
    }

    @Test
    fun test30_quantumComputingAndMrnaDirectLookup() {
        val qc = WorldKnowledgeEngine.findKnowledge("Explain quantum computing simply", "English")
        assertNotNull(qc)
        assertTrue(qc!!.contains("qubit", ignoreCase = true) || qc.contains("superposition", ignoreCase = true))

        val mrna = WorldKnowledgeEngine.findKnowledge("How do mRNA vaccines work?", "Hinglish")
        assertNotNull(mrna)
        assertTrue(mrna!!.contains("mRNA", ignoreCase = true) && mrna.contains("spike", ignoreCase = true))
    }

    // ==========================================
    // 4. ZERO DEFLECTION & NO NEGATIVE PHRASES (31-40)
    // ==========================================

    @Test
    fun test31_noDeflectionOnQuantumComputing() = runBlocking {
        val queries = listOf("Explain quantum computing simply", "quantum computing samjhao", "क्वांटम कंप्यूटिंग क्या है")
        for (q in queries) {
            val response = conversationEngine.getResponse(q, defaultProfile, defaultPersonality, emptyList(), emptyList())
            val text = response.replyText
            assertTrue("Reply to '$q' must be substantive (>100 chars)", text.length > 100)
            assertFalse("Must NOT contain deflection 'practical way mein'", text.contains("practical way mein", ignoreCase = true))
            assertFalse("Must NOT contain deflection 'Next step kya plan'", text.contains("Next step kya plan", ignoreCase = true))
            assertFalse("Must NOT be empty or evasive", text.contains("Walk me through your argument", ignoreCase = true))
        }
    }

    @Test
    fun test32_noDeflectionOnMrnaVaccines() = runBlocking {
        val response = conversationEngine.getResponse("How do mRNA vaccines work?", defaultProfile.copy(primaryLanguage = "Hinglish"), defaultPersonality, emptyList(), emptyList())
        val text = response.replyText
        assertTrue("mRNA reply must be substantive", text.length > 100)
        assertFalse("Must NOT contain deflection 'practical way mein'", text.contains("practical way mein", ignoreCase = true))
        assertFalse("Must NOT contain deflection 'Next step kya plan'", text.contains("Next step kya plan", ignoreCase = true))
        assertTrue("Must mention mRNA mechanisms", text.contains("mRNA", ignoreCase = true) || text.contains("spike", ignoreCase = true))
    }

    @Test
    fun test33_noDeflectionOnHistoryQuestions() = runBlocking {
        val response = conversationEngine.getResponse("Tell me about the Maurya Empire", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("History reply must be >100 chars", response.replyText.length > 100)
        assertFalse("Must NOT deflect with next step", response.replyText.contains("Next step kya plan", ignoreCase = true))
        assertTrue("Must discuss Ashoka or Chandragupta", response.replyText.contains("Ashoka", ignoreCase = true) || response.replyText.contains("Chandragupta", ignoreCase = true))
    }

    @Test
    fun test34_noDeflectionOnGeography() = runBlocking {
        val response = conversationEngine.getResponse("Explain Indian physical geography", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Geography reply must be >100 chars", response.replyText.length > 100)
        assertTrue("Must mention Himalayas or Western Ghats", response.replyText.contains("Himalaya", ignoreCase = true) || response.replyText.contains("Ghats", ignoreCase = true))
    }

    @Test
    fun test35_noDeflectionOnSemiconductors() = runBlocking {
        val response = conversationEngine.getResponse("How are computer chips manufactured?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Semiconductor reply must be >100 chars", response.replyText.length > 100)
        assertTrue("Must mention silicon or transistor", response.replyText.contains("silicon", ignoreCase = true) || response.replyText.contains("transistor", ignoreCase = true))
    }

    @Test
    fun test36_noDeflectionOnConstitution() = runBlocking {
        val response = conversationEngine.getResponse("Explain the Indian Constitution", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Constitution reply must be >100 chars", response.replyText.length > 100)
        assertTrue("Must mention Ambedkar or fundamental rights", response.replyText.contains("Ambedkar", ignoreCase = true) || response.replyText.contains("Rights", ignoreCase = true))
    }

    @Test
    fun test37_noDeflectionOnEvolution() = runBlocking {
        val response = conversationEngine.getResponse("How does biological evolution work?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Evolution reply must be >100 chars", response.replyText.length > 100)
        assertTrue("Must mention natural selection or Darwin", response.replyText.contains("natural selection", ignoreCase = true) || response.replyText.contains("Darwin", ignoreCase = true))
    }

    @Test
    fun test38_noDeflectionOnFermiParadox() = runBlocking {
        val response = conversationEngine.getResponse("What is the Fermi paradox?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Fermi paradox reply must be >100 chars", response.replyText.length > 100)
        assertTrue("Must mention Fermi or Filter", response.replyText.contains("Fermi", ignoreCase = true) || response.replyText.contains("Filter", ignoreCase = true))
    }

    @Test
    fun test39_noDeflectionOnWorldWarHistory() = runBlocking {
        val response = conversationEngine.getResponse("What do you know about World War 3?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("WW3 reply must be >100 chars", response.replyText.length > 100)
        assertFalse("Must NOT start with robotic boilerplate", response.replyText.startsWith("An examination of", ignoreCase = true))
        assertTrue("Must discuss nuclear deterrence or MAD", response.replyText.contains("nuclear", ignoreCase = true) || response.replyText.contains("deterrence", ignoreCase = true))
    }

    @Test
    fun test40_noDeflectionOnGeneralRelativity() = runBlocking {
        val response = conversationEngine.getResponse("Explain gravity and general relativity", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Gravity reply must be >100 chars", response.replyText.length > 100)
        assertTrue("Must mention spacetime or Einstein", response.replyText.contains("spacetime", ignoreCase = true) || response.replyText.contains("Einstein", ignoreCase = true))
    }

    // ==========================================
    // 5. MEMORY ISOLATION TESTS (41-45)
    // Universal knowledge must never leak into personal user memory!
    // ==========================================

    @Test
    fun test41_universalKnowledgeDoesNotExtractMemory() = runBlocking {
        val response = conversationEngine.getResponse("Tell me about the Maurya Empire and Ashoka", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertNull("Universal history query must not create a personal memory tag", response.extractedMemory)
    }

    @Test
    fun test42_quantumComputingDoesNotExtractMemory() = runBlocking {
        val response = conversationEngine.getResponse("Explain quantum computing simply", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertNull("Quantum computing explanation must not extract personal memory", response.extractedMemory)
    }

    @Test
    fun test43_mrnaVaccineDoesNotExtractMemory() = runBlocking {
        val response = conversationEngine.getResponse("How do mRNA vaccines work?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertNull("mRNA vaccine explanation must not extract personal memory", response.extractedMemory)
    }

    @Test
    fun test44_worldWarDoesNotExtractMemory() = runBlocking {
        val response = conversationEngine.getResponse("What do you know about World War 3?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertNull("World War discussion must not extract personal memory", response.extractedMemory)
    }

    @Test
    fun test45_onlyGenuinePersonalFactsExtractMemory() = runBlocking {
        val memoryResult = com.example.domain.memory.MemoryFormationEngine.extractMemoryFromUserMessage(
            "I am building a high-frequency trading bot in Rust",
            emptyList()
        )
        assertTrue("Genuine user project must extract memory", memoryResult is com.example.domain.memory.MemoryFormationResult.NewMemory)

        val worldFactResult = com.example.domain.memory.MemoryFormationEngine.extractMemoryFromUserMessage(
            "Indus Valley civilization had advanced brick drainage systems",
            emptyList()
        )
        assertTrue("Universal historical fact must be IGNORED for personal memory", worldFactResult is com.example.domain.memory.MemoryFormationResult.Ignored)
    }

    // ==========================================
    // 6. RESEARCH CLASSIFIER & RIGOR TESTS (46-52)
    // ==========================================

    @Test
    fun test46_contemporaryGeopoliticsTriggersResearch() {
        assertTrue("Current Prime Minister must trigger research", ResearchQueryClassifier.shouldTriggerResearch("Who is the current Prime Minister of the UK in 2026?", ResearchMode.AUTO))
        assertTrue("Recent election must trigger research", ResearchQueryClassifier.shouldTriggerResearch("Latest election updates 2026", ResearchMode.AUTO))
    }

    @Test
    fun test47_contemporaryEconomicsTriggersResearch() {
        assertTrue("Inflation rate query must trigger research", ResearchQueryClassifier.shouldTriggerResearch("What is the current inflation rate in India 2026?", ResearchMode.AUTO))
        assertTrue("Repo rate query must trigger research", ResearchQueryClassifier.shouldTriggerResearch("Current RBI repo rate update", ResearchMode.AUTO))
    }

    @Test
    fun test48_spaceMissionsTriggerResearch() {
        assertTrue("Gaganyaan launch must trigger research", ResearchQueryClassifier.shouldTriggerResearch("Latest news on ISRO Gaganyaan mission 2026", ResearchMode.AUTO))
        assertTrue("Artemis status must trigger research", ResearchQueryClassifier.shouldTriggerResearch("Artemis moon mission update 2026", ResearchMode.AUTO))
    }

    @Test
    fun test49_researchModeOffBypassesSearch() {
        assertFalse("ResearchMode.OFF must never trigger search", ResearchQueryClassifier.shouldTriggerResearch("Latest breakthrough in quantum computing 2026", ResearchMode.OFF))
    }

    @Test
    fun test50_researchModeAlwaysForcesSearch() {
        assertTrue("ResearchMode.ALWAYS must trigger search even on simple query", ResearchQueryClassifier.shouldTriggerResearch("What is gravity?", ResearchMode.ALWAYS))
    }

    @Test
    fun test51_sourceCredibilityRanking() {
        val rawSources = listOf(
            com.example.domain.research.ResearchSource("Random Blog", "https://randomblog.xyz/post", "snippet"),
            com.example.domain.research.ResearchSource("Nature Journal", "https://www.nature.com/articles/123", "snippet"),
            com.example.domain.research.ResearchSource("Government Portal", "https://www.pib.gov.in/release/456", "snippet"),
            com.example.domain.research.ResearchSource("University Paper", "https://iitb.ac.in/research/paper", "snippet")
        )
        val ranked = com.example.domain.research.ResearchCoordinator.deduplicateSources(rawSources)
        assertEquals("Government source must be ranked first", "pib.gov.in", ranked[0].domain)
        assertEquals("Educational source must be ranked second", "iitb.ac.in", ranked[1].domain)
        assertEquals("Nature science source must be ranked third", "nature.com", ranked[2].domain)
    }

    @Test
    fun test52_pedagogicalReasoningDirectivesIntegration() {
        val directives = PedagogicalReasoningEngine.buildReasoningDirectives("Explain plate tectonics and how Himalayas were formed")
        assertTrue("Directives must contain Geography domain", directives.contains("GEOGRAPHY", ignoreCase = true))
        assertTrue("Directives must contain Core Thesis mandate", directives.contains("Core Thesis", ignoreCase = true))
        assertTrue("Directives must contain Himalayan or geological precision", directives.contains("Himalayan", ignoreCase = true) || directives.contains("plate tectonics", ignoreCase = true))
    }

    // ==========================================
    // 7. CRITICAL MANDATED 10-QUESTION REGRESSION & PROVENANCE TESTS (53-65)
    // ==========================================

    private fun assertHonestLocalFallback(response: com.example.domain.ai.AiResponse) {
        assertFalse("Must preserve honest local fallback provenance", response.isLiveGemini)
        val text = response.replyText
        assertFalse("Must NOT contain generic template 'this concept'", text.contains("this concept", ignoreCase = true))
        assertFalse("Must NOT contain canned filler 'revolve karta hai'", text.contains("revolve karta hai", ignoreCase = true))
        assertFalse("Must NOT contain fake template 'structured logic'", text.contains("structured logic", ignoreCase = true))
    }

    @Test
    fun test53_skyBlueRayleighScatteringMandate() = runBlocking {
        val response = conversationEngine.getResponse("Why is the sky blue?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(response)
        val text = response.replyText
        assertTrue("Must explain Rayleigh scattering", text.contains("Rayleigh", ignoreCase = true) || text.contains("scattering", ignoreCase = true))
        assertTrue("Must explain atmospheric gases (nitrogen/oxygen)", text.contains("nitrogen", ignoreCase = true) || text.contains("oxygen", ignoreCase = true) || text.contains("atmosphere", ignoreCase = true))
        assertTrue("Must mention wavelength", text.contains("wavelength", ignoreCase = true))
        assertTrue("Must mention sunset fact", text.contains("sunset", ignoreCase = true) || text.contains("red", ignoreCase = true))
    }

    @Test
    fun test54_exactPhysicalFailureQuery() = runBlocking {
        // Exact user query that failed on physical device:
        val response = conversationEngine.getResponse(
            "Explain why the sky appears blue, in simple language, with one interesting fact.",
            defaultProfile.copy(primaryLanguage = "Hinglish"),
            defaultPersonality,
            emptyList(),
            emptyList()
        )
        assertHonestLocalFallback(response)
        val text = response.replyText
        assertFalse("Must NOT output ''This concept' ko seedhe aur articulate tarike se dekhein toh'", text.startsWith("'This concept'", ignoreCase = true))
        assertTrue("Must explain Rayleigh Scattering in Hinglish", text.contains("Rayleigh", ignoreCase = true))
        assertTrue("Must explain short blue wavelength scattering", text.contains("wavelength", ignoreCase = true) || text.contains("scatter", ignoreCase = true))
        assertTrue("Must include sunset interesting fact", text.contains("sunset", ignoreCase = true) || text.contains("laal", ignoreCase = true))
    }

    @Test
    fun test55_quantumComputingMandate() = runBlocking {
        val response = conversationEngine.getResponse("Explain quantum computing simply.", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(response)
        val text = response.replyText
        assertTrue("Must explain qubits or superposition", text.contains("qubit", ignoreCase = true) || text.contains("superposition", ignoreCase = true))
    }

    @Test
    fun test56_mrnaVaccinesMandate() = runBlocking {
        val response = conversationEngine.getResponse("How do mRNA vaccines work?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(response)
        val text = response.replyText
        assertTrue("Must explain spike protein or antibodies", text.contains("spike", ignoreCase = true) || text.contains("antibodies", ignoreCase = true) || text.contains("nanoparticle", ignoreCase = true))
    }

    @Test
    fun test57_worldWarOneMandate() = runBlocking {
        val response = conversationEngine.getResponse("What caused World War 1?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(response)
        val text = response.replyText
        assertTrue("Must mention Franz Ferdinand or alliances or Sarajevo", text.contains("Franz Ferdinand", ignoreCase = true) || text.contains("Sarajevo", ignoreCase = true) || text.contains("alliance", ignoreCase = true))
    }

    @Test
    fun test58_photosynthesisMandate() = runBlocking {
        val response = conversationEngine.getResponse("What is photosynthesis?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(response)
        val text = response.replyText
        assertTrue("Must mention formula, sunlight, glucose or chlorophyll", text.contains("chlorophyll", ignoreCase = true) || text.contains("glucose", ignoreCase = true) || text.contains("light", ignoreCase = true))
    }

    @Test
    fun test59_percentageMathCalculationMandate() = runBlocking {
        val response = conversationEngine.getResponse("Calculate 15% of 850.", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(response)
        val text = response.replyText
        assertTrue("Calculation must equal 127.5: got '$text'", text.contains("127.5"))
    }

    @Test
    fun test60_theoryOfRelativityMandate() = runBlocking {
        val response = conversationEngine.getResponse("Who developed the theory of relativity?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(response)
        val text = response.replyText
        assertTrue("Must name Albert Einstein", text.contains("Einstein", ignoreCase = true))
        assertTrue("Must describe Special or General Relativity", text.contains("Relativity", ignoreCase = true))
    }

    @Test
    fun test61_blackHolesMandate() = runBlocking {
        val response = conversationEngine.getResponse("Explain black holes in simple language.", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(response)
        val text = response.replyText
        assertTrue("Must explain event horizon or gravitational singularity", text.contains("Event Horizon", ignoreCase = true) || text.contains("Singularity", ignoreCase = true) || text.contains("gravity", ignoreCase = true))
    }

    @Test
    fun test62_sunsetsLookRedMandate() = runBlocking {
        val response = conversationEngine.getResponse("Why do sunsets look red?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(response)
        val text = response.replyText
        assertTrue("Must explain Rayleigh scattering / atmospheric distance", text.contains("Rayleigh", ignoreCase = true) || text.contains("path", ignoreCase = true) || text.contains("atmosphere", ignoreCase = true))
        assertTrue("Must explain longer red wavelengths passing through", text.contains("red", ignoreCase = true) && (text.contains("wavelength", ignoreCase = true) || text.contains("scatter", ignoreCase = true)))
    }

    @Test
    fun test63_ramVsStorageMandate() = runBlocking {
        val response = conversationEngine.getResponse("What is the difference between RAM and storage?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(response)
        val text = response.replyText
        assertTrue("Must explain Volatile vs Non-Volatile persistence", text.contains("Volatile", ignoreCase = true) || text.contains("temporary", ignoreCase = true) || text.contains("permanent", ignoreCase = true))
        assertTrue("Must explain speed difference", text.contains("speed", ignoreCase = true) || text.contains("latency", ignoreCase = true) || text.contains("MB/s", ignoreCase = true))
    }

    @Test
    fun test64_multilingualCoverageHindiAndHinglish() = runBlocking {
        val hindiResponse = conversationEngine.getResponse("आकाश नीला क्यों दिखाई देता है?", defaultProfile.copy(primaryLanguage = "Hindi"), defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(hindiResponse)
        assertTrue("Hindi reply must mention रेले प्रकीर्णन or तरंगदैर्घ्य", hindiResponse.replyText.contains("रेले प्रकीर्णन") || hindiResponse.replyText.contains("तरंगदैर्घ्य"))

        val hinglishRam = conversationEngine.getResponse("RAM aur storage mein kya difference hai?", defaultProfile.copy(primaryLanguage = "Hinglish"), defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(hinglishRam)
        assertTrue("Hinglish RAM reply must discuss Volatile and speed", hinglishRam.replyText.contains("Volatile", ignoreCase = true) || hinglishRam.replyText.contains("Desk", ignoreCase = true))
    }

    @Test
    fun test65_noGenericTemplateOnUnmatchedTopic() = runBlocking {
        // Query completely outside knowledge base
        val response = conversationEngine.getResponse("What is the administrative procedure for renewing a commercial fishing permit in Alaska?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertHonestLocalFallback(response)
        val text = response.replyText
        assertFalse("Must NOT claim 'this concept' revolves around structured logic", text.contains("structured logic", ignoreCase = true))
        assertFalse("Must NOT contain 'revolve karta hai'", text.contains("revolve karta hai", ignoreCase = true))
        assertTrue("Must honestly acknowledge offline limitation and offer supported subjects", text.contains("offline", ignoreCase = true) || text.contains("local database", ignoreCase = true))
    }
}

