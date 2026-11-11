package com.example

import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.ConversationGear
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.PersonalityPromptBuilder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class YuzinConversationIntelligenceTest {

    private lateinit var conversationEngine: ConversationEngine
    private lateinit var defaultProfile: UserProfile
    private lateinit var defaultPersonality: PersonalityProfile

    @Before
    fun setUp() {
        val geminiService = GeminiApiService() // Offline instance
        conversationEngine = ConversationEngine(geminiService)
        defaultProfile = UserProfile(
            userName = "Atharva",
            aiNickname = "Yuzin",
            primaryLanguage = "English",
            conversationGear = "ADAPTIVE",
            themeMode = "DARK"
        )
        defaultPersonality = PersonalityProfile(
            humor = 0.7f,
            sarcasm = 0.5f,
            darkHumor = 0.3f,
            directness = 0.7f,
            debate = 0.6f,
            emotionalSupport = 0.7f,
            verbosity = 0.5f,
            formality = 0.1f,
            curiosity = 0.8f
        )
    }

    @Test
    fun testConversationGearResolution() {
        // Factual inquiries resolve to ASSISTANT
        assertEquals(ConversationGear.ASSISTANT, PersonalityPromptBuilder.resolveGear("ADAPTIVE", "What is photosynthesis?"))
        assertEquals(ConversationGear.ASSISTANT, PersonalityPromptBuilder.resolveGear("ADAPTIVE", "How to implement binary search in Kotlin?"))
        assertEquals(ConversationGear.ASSISTANT, PersonalityPromptBuilder.resolveGear("ADAPTIVE", "Explain how vaccines work"))
        assertEquals(ConversationGear.ASSISTANT, PersonalityPromptBuilder.resolveGear("ADAPTIVE", "Remind me to call Mom at 5 PM"))

        // Explicit debate inquiries resolve to DEBATE
        assertEquals(ConversationGear.DEBATE, PersonalityPromptBuilder.resolveGear("ADAPTIVE", "Convince me that remote work is bad"))
        assertEquals(ConversationGear.DEBATE, PersonalityPromptBuilder.resolveGear("ADAPTIVE", "Do you agree that free will is an illusion?"))
        assertEquals(ConversationGear.DEBATE, PersonalityPromptBuilder.resolveGear("ADAPTIVE", "Play devil's advocate on this topic"))

        // Casual chat resolves to FRIEND
        assertEquals(ConversationGear.FRIEND, PersonalityPromptBuilder.resolveGear("ADAPTIVE", "Hey! How is your day going?"))
        assertEquals(ConversationGear.FRIEND, PersonalityPromptBuilder.resolveGear("ADAPTIVE", "Tell me a funny joke"))
        assertEquals(ConversationGear.FRIEND, PersonalityPromptBuilder.resolveGear("ADAPTIVE", "I am having pizza tonight"))

        // Manual gear override is respected
        assertEquals(ConversationGear.FRIEND, PersonalityPromptBuilder.resolveGear("FRIEND", "Convince me that remote work is bad"))
        assertEquals(ConversationGear.ASSISTANT, PersonalityPromptBuilder.resolveGear("ASSISTANT", "Tell me a joke"))
        assertEquals(ConversationGear.DEBATE, PersonalityPromptBuilder.resolveGear("DEBATE", "What is the weather?"))
    }

    @Test
    fun test25VariedConversationScenariosNoRepetitiveCannedPhrases() = runBlocking {
        val testScenarios = listOf(
            // 1. Factual question
            "What is photosynthesis?",
            // 2. Factual question in Hindi
            "सूर्य ग्रहण क्या है?",
            // 3. Simple inquiry
            "What time is it in Tokyo?",
            // 4. Technical explanation
            "Explain dependency injection in Kotlin",
            // 5. Algorithm explanation
            "How does binary search work?",
            // 6. Casual English greeting
            "Hey! How are you doing today?",
            // 7. Casual Hinglish greeting
            "Arre kya scene hai dost?",
            // 8. Casual Hindi greeting
            "नमस्ते, आज क्या चल रहा है?",
            // 9. Joke in English
            "Tell me a joke",
            // 10. Joke in Hindi
            "चुटकुला सुनाओ",
            // 11. Emotional rough day
            "I had a really rough day at work",
            // 12. Emotional distress crisis
            "I feel completely hopeless and alone",
            // 13. Philosophical debate inquiry
            "Do you agree that free will is an illusion?",
            // 14. Opinion question
            "What is your opinion on artificial intelligence?",
            // 15. Mild disagreement
            "I think Python is much better than Kotlin",
            // 16. Banter / Playful tease
            "You are just a bunch of if-else statements",
            // 17. Task / Reminder command
            "Remind me to call Mom at 6 PM",
            // 18. Note command
            "Take a note: Buy groceries tomorrow",
            // 19. Identity inquiry
            "Who are you?",
            // 20. Capabilities inquiry
            "What can you do?",
            // 21. Follow-up turn
            "Why do you say that?",
            // 22. Weather search inquiry
            "What is the score of the match?",
            // 23. Memory recall inquiry
            "What do you remember about me?",
            // 24. Complex ethical dilemma
            "Is it ever right to break a promise?",
            // 25. Polite check-in
            "Thanks, that was really helpful!"
        )

        assertEquals("Must contain at least 25 test scenarios", 25, testScenarios.size)

        for (scenario in testScenarios) {
            val response = conversationEngine.getResponse(
                userMessage = scenario,
                profile = defaultProfile,
                personality = defaultPersonality,
                memories = emptyList(),
                recentMessages = emptyList()
            )

            val reply = response.replyText
            assertFalse("Reply must not be blank for: '$scenario'", reply.isBlank())

            // Check 1: Zero occurrences of repetitive debate openers
            assertFalse(
                "Response to '$scenario' must NOT contain 'Walk me through your argument'",
                reply.contains("Walk me through your argument", ignoreCase = true)
            )
            assertFalse(
                "Response to '$scenario' must NOT contain 'Walk me through your logic'",
                reply.contains("Walk me through your logic", ignoreCase = true)
            )

            // Check 2: Zero occurrences of canned praise
            assertFalse(
                "Response to '$scenario' must NOT contain 'Nice logic'",
                reply.contains("Nice logic", ignoreCase = true)
            )

            // Check 3: Check for sycophantic repetitive template openings
            assertFalse(
                "Response to '$scenario' must NOT contain generic canned praise",
                reply.contains("Interesting thought hai Atharva! Par walk me through", ignoreCase = true)
            )
        }
    }

    @Test
    fun testPromptBuilderContainsAntiRepetitionMandates() {
        val prompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = defaultProfile,
            personality = defaultPersonality,
            memories = emptyList(),
            isDistress = false,
            userMessage = "Tell me about quantum computing"
        )

        assertTrue("Prompt bans canned openers", prompt.contains("BAN ON CANNED OPENERS & TEMPLATES"))
        assertTrue("Prompt mandates natural addressing", prompt.contains("NATURAL ADDRESSING"))
        assertTrue("Prompt requires conversational symmetry", prompt.contains("CONVERSATIONAL SYMMETRY"))
        assertTrue("Prompt specifies active gear", prompt.contains("ACTIVE GEAR"))
    }

    @Test
    fun testSubstantiveExplanationsForScienceQueriesInAllLanguages() = runBlocking {
        val testQueries = listOf(
            "Explain quantum computing simply",
            "How do mRNA vaccines work?",
            "What is photosynthesis?",
            "How do black holes work?"
        )

        val languages = listOf("English", "Hinglish", "Hindi")

        for (lang in languages) {
            val profile = defaultProfile.copy(primaryLanguage = lang)
            for (query in testQueries) {
                val res = conversationEngine.getResponse(
                    userMessage = query,
                    profile = profile,
                    personality = defaultPersonality,
                    memories = emptyList(),
                    recentMessages = emptyList()
                )
                val reply = res.replyText
                assertTrue("Reply for '$query' in $lang must be substantive (>80 chars), was: '${reply}'", reply.length > 80)
                assertFalse("Must not deflect with 'practical way mein' in $lang", reply.contains("practical way mein", ignoreCase = true))
                assertFalse("Must not deflect with 'Next step kya plan' in $lang", reply.contains("Next step kya plan", ignoreCase = true))
            }
        }

        // Specific conceptual checks
        val quantumEng = conversationEngine.getResponse("Explain quantum computing simply", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Must explain qubits or superposition", quantumEng.replyText.contains("qubit", ignoreCase = true) || quantumEng.replyText.contains("superposition", ignoreCase = true))

        val mrnaHinglish = conversationEngine.getResponse("How do mRNA vaccines work?", defaultProfile.copy(primaryLanguage = "Hinglish"), defaultPersonality, emptyList(), emptyList())
        assertTrue("Must explain mRNA in Hinglish", mrnaHinglish.replyText.contains("mRNA", ignoreCase = true) && mrnaHinglish.replyText.contains("spike", ignoreCase = true))
    }

    @Test
    fun testJarvisLoreAndMathAndRealTimeIntelligence() = runBlocking {
        // 1. Math evaluation: 15 * 84 = 1260
        val math1 = conversationEngine.getResponse("Calculate 15 * 84", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Must correctly calculate 15 * 84: '${math1.replyText}'", math1.replyText.contains("1260") || math1.replyText.contains("1,260"))

        // 2. Math evaluation: 20 percent of 500 = 100
        val math2 = conversationEngine.getResponse("What is 20 percent of 500?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Must calculate percentage: '${math2.replyText}'", math2.replyText.contains("100"))

        // 3. Math evaluation: sqrt(144) = 12
        val math3 = conversationEngine.getResponse("sqrt(144)", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Must calculate square root: '${math3.replyText}'", math3.replyText.contains("12"))

        // 4. JARVIS / Iron Man Lore
        val jarvisEng = conversationEngine.getResponse("Who is JARVIS?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Must explain JARVIS: '${jarvisEng.replyText}'", jarvisEng.replyText.contains("Tony Stark", ignoreCase = true) && jarvisEng.replyText.contains("Paul Bettany", ignoreCase = true))

        // 5. Speed of light
        val lightSpeed = conversationEngine.getResponse("What is the speed of light?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Must state 299,792,458: '${lightSpeed.replyText}'", lightSpeed.replyText.contains("299,792,458") || lightSpeed.replyText.contains("300,000"))

        // 6. Time query
        val timeRes = conversationEngine.getResponse("What time is it?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Must give real-time clock: '${timeRes.replyText}'", timeRes.replyText.contains("currently", ignoreCase = true) || timeRes.replyText.contains("operational", ignoreCase = true))
    }

    @Test
    fun testWorldWar3AndGlobalHistoryIntelligence() = runBlocking {
        val queries = listOf(
            "What do you know about World War 3?",
            "Tell me about World War 3",
            "What is WW3?",
            "तीसरा विश्व युद्ध क्या है?"
        )

        for (q in queries) {
            val res = conversationEngine.getResponse(q, defaultProfile, defaultPersonality, emptyList(), emptyList())
            val reply = res.replyText

            // Verifies substantive knowledge
            assertTrue("Reply for '$q' must be substantive (>100 chars), was: '${reply}'", reply.length > 100)
            assertTrue("Must mention nuclear or conflict: '$reply'", reply.contains("nuclear", ignoreCase = true) || reply.contains("conflict", ignoreCase = true) || reply.contains("परमाणु", ignoreCase = true))

            // Must NOT contain the old pseudo-technical deflection template
            assertFalse("Must NOT contain canned foundational mechanics template", reply.contains("hinges on foundational mechanics", ignoreCase = true))
            assertFalse("Must NOT contain canned disciplined execution template", reply.contains("disciplined execution", ignoreCase = true))
            assertFalse("Must NOT contain next step plan deflection", reply.contains("Next step kya plan", ignoreCase = true))
        }

        // Test World War 2
        val ww2 = conversationEngine.getResponse("What happened in World War 2?", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("WW2 must mention 1939 or Allied: '${ww2.replyText}'", ww2.replyText.contains("1939") || ww2.replyText.contains("Allied", ignoreCase = true))

        // Test Gravity
        val gravity = conversationEngine.getResponse("Explain gravity simply", defaultProfile, defaultPersonality, emptyList(), emptyList())
        assertTrue("Gravity must explain mass/spacetime: '${gravity.replyText}'", gravity.replyText.contains("spacetime", ignoreCase = true) || gravity.replyText.contains("mass", ignoreCase = true))
    }

    @Test
    fun testThirtyDiverseScenariosWithoutDeflection() = runBlocking {
        val scenarios = listOf(
            "What is the capital of France?",
            "Explain quantum computing simply",
            "How do mRNA vaccines work?",
            "What do you know about World War 3?",
            "How does photosynthesis produce oxygen?",
            "What is a black hole event horizon?",
            "Calculate 125 * 8",
            "What is 15 percent of 800?",
            "Who was Marcus Aurelius?",
            "How does binary search work?",
            "What is dependency injection in Android?",
            "Explain Einstein's theory of relativity",
            "What is CRISPR gene editing?",
            "What is the second law of thermodynamics?",
            "How does nuclear fusion generate energy?",
            "What is a REST API?",
            "Tell me a programming joke",
            "How does the human brain process dopamine?",
            "How to manage stress and burnout?",
            "What was World War 1?",
            "What caused the collapse of the Soviet Union?",
            "Explain how the internet works with TCP/IP",
            "What is climate change and global warming?",
            "What is the speed of light in vacuum?",
            "Who created J.A.R.V.I.S. in Marvel lore?",
            "What is an ARC reactor?",
            "Remind me to call Mom tomorrow at 5 PM",
            "Set a timer for 15 minutes",
            "Take a note: Buy groceries and milk",
            "What is today's date?"
        )

        assertEquals("Must test exactly 30 diverse scenarios", 30, scenarios.size)

        for (scenario in scenarios) {
            val response = conversationEngine.getResponse(
                userMessage = scenario,
                profile = defaultProfile,
                personality = defaultPersonality,
                memories = emptyList(),
                recentMessages = emptyList()
            )
            val text = response.replyText

            assertTrue("Scenario '$scenario' produced an empty response", text.isNotBlank())
            assertFalse("Scenario '$scenario' must not contain 'Nice logic'", text.contains("Nice logic", ignoreCase = true))
            assertFalse("Scenario '$scenario' must not contain 'Walk me through your argument'", text.contains("Walk me through your argument", ignoreCase = true))
            assertFalse("Scenario '$scenario' must not contain 'hinges on foundational mechanics'", text.contains("hinges on foundational mechanics", ignoreCase = true))
            assertFalse("Scenario '$scenario' must not contain 'practical way mein'", text.contains("practical way mein", ignoreCase = true))
            assertFalse("Scenario '$scenario' must not contain 'Next step kya plan'", text.contains("Next step kya plan", ignoreCase = true))
        }
    }
}
