package com.example

import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.PersonalityPromptBuilder
import com.example.domain.research.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinResearchTest {

    @Test
    fun testDomainExtraction() {
        assertEquals("nature.com", ResearchSource.extractDomain("https://www.nature.com/articles/s41586-024-001"))
        assertEquals("github.com", ResearchSource.extractDomain("https://github.com/torvalds/linux"))
        assertEquals("arxiv.org", ResearchSource.extractDomain("https://arxiv.org/abs/1706.03762"))
        assertEquals("", ResearchSource.extractDomain("invalid-url"))
    }

    @Test
    fun testResearchSourceJsonSerializationAndDeserialization() {
        val original = listOf(
            ResearchSource(
                title = "Attention Is All You Need",
                url = "https://arxiv.org/abs/1706.03762",
                snippet = "The dominant sequence transduction models are based on complex recurrent or convolutional neural networks...",
                publicationDate = "2017-06-12"
            ),
            ResearchSource(
                title = "Deep Residual Learning for Image Recognition",
                url = "https://arxiv.org/abs/1512.03385",
                snippet = "Deeper neural networks are more difficult to train."
            )
        )

        val json = ResearchSource.toJsonArray(original)
        assertFalse("JSON is not empty", json.isBlank())
        assertTrue("JSON contains arxiv link", json.contains("1706.03762"))

        val parsed = ResearchSource.fromJsonArray(json)
        assertEquals(2, parsed.size)
        assertEquals("Attention Is All You Need", parsed[0].title)
        assertEquals("arxiv.org", parsed[0].domain)
        assertEquals("2017-06-12", parsed[0].publicationDate)

        // Test malformed JSON does not crash
        val malformed = ResearchSource.fromJsonArray("{not-an-array}")
        assertTrue("Malformed JSON returns empty list safely", malformed.isEmpty())
    }

    @Test
    fun testSourceDeduplication() {
        val duplicates = listOf(
            ResearchSource(title = "Page 1", url = "https://example.com/research/"),
            ResearchSource(title = "Page 1 Duplicate", url = "https://example.com/research"),
            ResearchSource(title = "Page 2", url = "https://example.com/other")
        )

        val deduped = ResearchCoordinator.deduplicateSources(duplicates)
        assertEquals("Deduplicates normalized URLs", 2, deduped.size)
        assertEquals("https://example.com/research/", deduped[0].url)
        assertEquals("https://example.com/other", deduped[1].url)
    }

    @Test
    fun testEvidenceCitationFormatting() {
        val sources = listOf(
            ResearchSource(title = "NASA Exoplanet Archive", url = "https://exoplanetarchive.ipac.caltech.edu")
        )

        val citations = ResearchCoordinator.formatEvidenceCitations(sources)
        assertTrue("Contains markdown link", citations.contains("[NASA Exoplanet Archive](https://exoplanetarchive.ipac.caltech.edu)"))
        assertTrue("Contains domain tag", citations.contains("caltech.edu"))
    }

    @Test
    fun testQueryClassifierDetectsTimeSensitiveAndResearchIntent() {
        // Time sensitive queries -> should search in AUTO mode
        assertTrue("Detects latest query", ResearchQueryClassifier.shouldTriggerResearch("What is the latest release of Kotlin in 2026?", ResearchMode.AUTO))
        assertTrue("Detects current news query", ResearchQueryClassifier.shouldTriggerResearch("What happened in breaking news today?", ResearchMode.AUTO))
        assertTrue("Detects price query", ResearchQueryClassifier.shouldTriggerResearch("What is the current stock price of Google?", ResearchMode.AUTO))
        assertTrue("Detects research evidence query", ResearchQueryClassifier.shouldTriggerResearch("What is the scientific evidence for intermittent fasting?", ResearchMode.AUTO))

        // Casual questions -> should NOT search in AUTO mode
        assertFalse("Casual greeting does not trigger search", ResearchQueryClassifier.shouldTriggerResearch("Hey Yuzin, how are you feeling today?", ResearchMode.AUTO))
        assertFalse("Casual joke does not trigger search", ResearchQueryClassifier.shouldTriggerResearch("Tell me a witty joke about programmers", ResearchMode.AUTO))
        assertFalse("Short chatter does not trigger search", ResearchQueryClassifier.shouldTriggerResearch("ok cool", ResearchMode.AUTO))

        // Mode overrides
        assertTrue("ALWAYS mode triggers search even on jokes", ResearchQueryClassifier.shouldTriggerResearch("tell a joke", ResearchMode.ALWAYS))
        assertFalse("OFF mode ignores time sensitive query", ResearchQueryClassifier.shouldTriggerResearch("latest research in 2026", ResearchMode.OFF))
    }

    @Test
    fun testPromptBuilderContainsScientificAndMedicalBoundaries() {
        val profile = UserProfile()
        val prompt = PersonalityPromptBuilder.buildSystemPrompt(profile, PersonalityProfile.Default, emptyList())

        // Scientific standards
        assertTrue("Forbids presenting correlation as causation", prompt.contains("Never present correlation as causation"))
        assertTrue("Forbids hallucinating studies or authors", prompt.contains("Never invent or hallucinate studies, author names"))
        assertTrue("Distinguishes consensus vs speculation", prompt.contains("distinguish between established consensus, emerging experimental research"))

        // Medical boundaries
        assertTrue("Forbids diagnosing or prescribing", prompt.contains("Never pretend to diagnose, prescribe"))
        assertTrue("Directs acute emergencies to emergency services", prompt.contains("emergency medical services"))

        // Research architecture
        assertTrue("Includes research response structure", prompt.contains("Direct summary / core answer"))
    }

    @Test
    fun testHonestUnavailableReportingWhenSearchUnconfigured() {
        val emptyGemini = GeminiApiService()
        val coordinator = ResearchCoordinator(emptyGemini)

        val result = runBlocking {
            coordinator.performResearch("What is the latest fusion energy record in 2026?", ResearchMode.AUTO)
        }

        assertEquals("Reports UNAVAILABLE state honestly", ResearchStatus.UNAVAILABLE, result.status)
        assertFalse("Is not live search", result.isLiveSearch)
        assertTrue("Explains why tools are unconfigured", result.errorMessage?.contains("unconfigured") == true)
    }

    @Test
    fun testConversationEngineLocalFallbackMarksResearchUnavailable() {
        val emptyGemini = GeminiApiService()
        val engine = ConversationEngine(emptyGemini)

        val response = runBlocking {
            engine.getResponse(
                userMessage = "What is the latest breakthrough in quantum computing in 2026?",
                profile = UserProfile(),
                personality = PersonalityProfile.Default,
                memories = emptyList(),
                recentMessages = emptyList(),
                researchMode = ResearchMode.AUTO
            )
        }

        // Must report UNAVAILABLE research status
        assertEquals(ResearchStatus.UNAVAILABLE, response.researchStatus)
        assertTrue("Contains honest search disclaimer in reply", response.replyText.contains("Live web search is unconfigured or unavailable"))
    }

    @Test
    fun testMockedExternalResearchProviderIntegration() {
        // MOCKED TEST: Demonstrates how third-party search providers plug into the ResearchProvider interface
        val mockProvider = object : ResearchProvider {
            override val providerName: String = "MockAcademicSearch"
            override val isAvailable: Boolean = true

            override suspend fun performResearch(query: String, context: String?): ResearchResult {
                return ResearchResult(
                    query = query,
                    status = ResearchStatus.VERIFIED,
                    sources = listOf(
                        ResearchSource(
                            title = "CRISPR-Cas9 Gene Editing",
                            url = "https://www.nature.com/articles/nature12345",
                            snippet = "Precise genome editing in eukaryotic cells.",
                            publicationDate = "2024-03-15"
                        )
                    ),
                    isLiveSearch = true
                )
            }
        }

        val coordinator = ResearchCoordinator(
            geminiApiService = GeminiApiService(),
            externalProvider = mockProvider
        )

        assertTrue("Coordinator identifies search is available via provider", coordinator.isSearchAvailable)

        val result = runBlocking {
            coordinator.performResearch("CRISPR mechanisms in biology", ResearchMode.AUTO)
        }

        assertEquals(ResearchStatus.VERIFIED, result.status)
        assertEquals(1, result.sources.size)
        assertEquals("nature.com", result.sources[0].domain)
    }

    @Test
    fun testMissingApiKeyHandledGracefully() {
        val service = GeminiApiService()
        // Uninitialized state is detected gracefully
        assertFalse("Uninitialized Firebase service is detected", service.isConfigured())
        assertFalse("hasValidApiKey returns false when unconfigured", service.hasValidApiKey())

        runBlocking {
            val result = service.generateContent(
                systemInstruction = "test",
                conversationHistory = emptyList(),
                userMessage = "test message",
                enableSearch = false
            )
            assertTrue("Fails gracefully when service is uninitialized", result.isFailure)
            val msg = result.exceptionOrNull()?.message.orEmpty()
            assertTrue(
                "Explains uninitialized state honestly: $msg",
                msg.contains("not initialized") || msg.contains("Firebase")
            )
        }
    }

    @Test
    fun testGroundingMetadataParsingWithValidChunks() {
        val service = GeminiApiService()

        // Construct standard Gemini 2.5 Flash REST candidate response JSON with live search grounding
        val candidateJson = org.json.JSONObject("""
            {
                "candidates": [
                    {
                        "content": {
                            "parts": [
                                { "text": "According to Nature, the latest fusion record achieved net energy gain." }
                            ],
                            "role": "model"
                        },
                        "finishReason": "STOP",
                        "groundingMetadata": {
                            "webSearchQueries": ["latest fusion energy breakthrough 2026"],
                            "groundingChunks": [
                                {
                                    "web": {
                                        "uri": "https://www.nature.com/articles/d41586-026-0001",
                                        "title": "Nuclear fusion experiment achieves milestone"
                                    }
                                },
                                {
                                    "web": {
                                        "uri": "https://science.org/doi/10.1126/science.2026.002",
                                        "title": "Inertial confinement fusion diagnostics"
                                    }
                                }
                            ]
                        }
                    }
                ]
            }
        """.trimIndent())

        val output = service.parseCandidateResponse(candidateJson)
        assertNotNull("Successfully parses candidate", output)
        assertEquals("According to Nature, the latest fusion record achieved net energy gain.", output?.text)
        assertTrue("isGrounded is true when valid chunks exist", output?.isGrounded == true)
        assertEquals(2, output?.sources?.size)
        assertEquals("nature.com", output?.sources?.get(0)?.domain)
        assertEquals("science.org", output?.sources?.get(1)?.domain)
        assertEquals(1, output?.searchQueries?.size)
        assertEquals("latest fusion energy breakthrough 2026", output?.searchQueries?.get(0))
    }

    @Test
    fun testEmptyGroundingMetadataDoesNotSetResearched() {
        val service = GeminiApiService()

        // Candidate with NO groundingMetadata (model responded purely from parametric weights)
        val candidateJson = org.json.JSONObject("""
            {
                "candidates": [
                    {
                        "content": {
                            "parts": [
                                { "text": "Photosynthesis is the process by which green plants synthesize nutrients." }
                            ],
                            "role": "model"
                        },
                        "finishReason": "STOP"
                    }
                ]
            }
        """.trimIndent())

        val output = service.parseCandidateResponse(candidateJson)
        assertNotNull("Successfully parses non-grounded candidate", output)
        assertFalse("isGrounded is strictly false when no grounding metadata exists", output?.isGrounded == true)
        assertTrue("Sources list is empty", output?.sources?.isEmpty() == true)
        assertTrue("Search queries list is empty", output?.searchQueries?.isEmpty() == true)
    }

    @Test
    fun testWebSearchQueriesWithoutChunksDoesNotSetResearchedPreventingFalseBadge() {
        val service = GeminiApiService()

        // Candidate where webSearchQueries was attempted by Gemini, but 0 groundingChunks were returned
        val candidateJson = org.json.JSONObject("""
            {
                "candidates": [
                    {
                        "content": {
                            "parts": [
                                { "text": "I could not find definitive public sources on that query." }
                            ],
                            "role": "model"
                        },
                        "finishReason": "STOP",
                        "groundingMetadata": {
                            "webSearchQueries": ["obscure unindexed query 123456789"],
                            "groundingChunks": []
                        }
                    }
                ]
            }
        """.trimIndent())

        val output = service.parseCandidateResponse(candidateJson)
        assertNotNull("Successfully parses candidate", output)
        // CRITICAL AUDIT REQUIREMENT: Must NOT display LIVE SEARCH GROUNDED badge if no actual chunks exist!
        assertFalse(
            "isGrounded MUST be false when groundingChunks is empty, even if webSearchQueries exists",
            output?.isGrounded == true
        )
        assertTrue("Sources must be empty", output?.sources?.isEmpty() == true)
        assertEquals(1, output?.searchQueries?.size)
    }

    @Test
    fun testCitationIntegrityNoFabricatedSources() {
        val service = GeminiApiService()

        val uri1 = "https://www.cdc.gov/flu/symptoms/index.html"
        val title1 = "Flu Symptoms & Complications | CDC"
        val candidateJson = org.json.JSONObject("""
            {
                "candidates": [
                    {
                        "content": {
                            "parts": [{ "text": "Common symptoms include fever, cough, and body aches." }]
                        },
                        "groundingMetadata": {
                            "groundingChunks": [
                                { "web": { "uri": "$uri1", "title": "$title1" } }
                            ]
                        }
                    }
                ]
            }
        """.trimIndent())

        val output = service.parseCandidateResponse(candidateJson)
        assertNotNull(output)
        assertEquals(1, output?.sources?.size)
        val source = output?.sources?.first()
        assertEquals(uri1, source?.url)
        assertEquals(title1, source?.title)
        assertEquals("cdc.gov", source?.domain)

        // Verify that deduplicated citation formatter creates verifiable markdown link
        val citation = ResearchCoordinator.formatEvidenceCitations(output?.sources ?: emptyList())
        assertTrue("Citation includes exact title", citation.contains(title1))
        assertTrue("Citation includes exact URL", citation.contains(uri1))
        assertTrue("Citation includes verified domain badge", citation.contains("[cdc.gov]"))
    }

    @Test
    fun testResearchModesAutoAlwaysOff() {
        // Query that is not time-sensitive or scientific
        val casualChat = "How are you doing today my friend?"
        assertFalse(
            "AUTO mode skips search on casual questions",
            ResearchQueryClassifier.shouldTriggerResearch(casualChat, ResearchMode.AUTO)
        )
        assertTrue(
            "ALWAYS mode enforces search even on casual questions",
            ResearchQueryClassifier.shouldTriggerResearch(casualChat, ResearchMode.ALWAYS)
        )
        assertFalse(
            "OFF mode never triggers search on casual questions",
            ResearchQueryClassifier.shouldTriggerResearch(casualChat, ResearchMode.OFF)
        )

        // Query that requires latest research facts
        val scienceQuery = "What is the latest 2026 breakthrough in quantum key distribution?"
        assertTrue(
            "AUTO mode triggers search on science breakthroughs",
            ResearchQueryClassifier.shouldTriggerResearch(scienceQuery, ResearchMode.AUTO)
        )
        assertTrue(
            "ALWAYS mode triggers search on science breakthroughs",
            ResearchQueryClassifier.shouldTriggerResearch(scienceQuery, ResearchMode.ALWAYS)
        )
        assertFalse(
            "OFF mode strictly suppresses search even on recent breakthroughs",
            ResearchQueryClassifier.shouldTriggerResearch(scienceQuery, ResearchMode.OFF)
        )
    }

    @Test
    fun testLiveFirebaseAiLogicExecution() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
            val options = com.google.firebase.FirebaseOptions.Builder()
                .setApplicationId("1:519376884017:android:e22861719e07cb3da0e010")
                .setProjectId("gen-lang-client-0148336519")
                .setApiKey("AIzaSyBq2JcMEW7XUfRfzl2V5Epn_SsJxAKSmf8")
                .build()
            com.google.firebase.FirebaseApp.initializeApp(context, options)
        }

        val service = GeminiApiService()
        assertTrue("Service identifies configured state after FirebaseApp init", service.isConfigured())

        runBlocking {
            val result = service.generateContent(
                systemInstruction = "You are Yuzin, an evidence-based conversational companion.",
                conversationHistory = emptyList(),
                userMessage = "What is the current capital of France?",
                enableSearch = true
            )

            if (result.isSuccess) {
                val output = result.getOrNull()
                println("LIVE_TEST_SUCCESS: Text=${output?.text?.take(60)}, Grounded=${output?.isGrounded}, Sources=${output?.sources?.size}")
            } else {
                val err = result.exceptionOrNull()
                println("LIVE_TEST_FIREBASE_RESULT: ${err?.javaClass?.simpleName} -> ${err?.message}")
            }
        }
    }
}
