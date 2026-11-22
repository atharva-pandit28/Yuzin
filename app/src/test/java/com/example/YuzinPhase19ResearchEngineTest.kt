package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AuthState
import com.example.data.model.ConversationMessage
import com.example.data.model.PersonalityProfile
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.domain.ai.AiCostAndCacheEngine
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiTaskCategory
import com.example.domain.ai.AiTaskClassifier
import com.example.domain.ai.AiUsageMetrics
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.GeminiDiagnosticResult
import com.example.domain.ai.ModelGenerationProfile
import com.example.domain.ai.ReasoningStrategyEngine
import com.example.domain.research.RecencyStatus
import com.example.domain.research.ResearchCoordinator
import com.example.domain.research.ResearchDomain
import com.example.domain.research.ResearchMode
import com.example.domain.research.ResearchPlanner
import com.example.domain.research.ResearchProvider
import com.example.domain.research.ResearchResult
import com.example.domain.research.ResearchSource
import com.example.domain.research.ResearchStatus
import com.example.domain.research.RetrievalStrategy
import com.example.domain.research.SourceAuthorityTier
import com.example.domain.research.SourceEvaluationEngine
import com.example.domain.research.VerificationConfidence
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.wake.WakeServiceStatus
import com.example.util.SafeDiagnosticsCollector
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * Phase 19 Advanced Research Engine & Verified Knowledge Evaluation Suite (>= 30 scenarios).
 *
 * Strictly distinguishes:
 * - Deterministic logic tests (ResearchPlanner, SourceEvaluationEngine, URL hygiene, SafeDiagnostics)
 * - Mocked grounding / simulated search-tool tests (FakeGroundingGeminiService, mocked ResearchProvider)
 * - Real live search tests are NOT asserted in offline CI containers without live Play Integrity/network.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase19ResearchEngineTest {

    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
    }

    private class FakeGroundingGeminiService(
        private val responseProvider: (String, ModelGenerationProfile, String) -> GeminiDiagnosticResult
    ) : GeminiApiService() {
        val invocationCount = AtomicInteger(0)
        val capturedProfiles = mutableListOf<ModelGenerationProfile>()
        val capturedSystemPrompts = mutableListOf<String>()

        override suspend fun generateContentWithProfile(
            context: Context?,
            systemInstruction: String,
            conversationHistory: List<Pair<String, String>>,
            userMessage: String,
            profile: ModelGenerationProfile
        ): GeminiDiagnosticResult {
            invocationCount.incrementAndGet()
            capturedProfiles.add(profile)
            capturedSystemPrompts.add(systemInstruction)
            return responseProvider(userMessage, profile, systemInstruction)
        }
    }

    // --- 1..12: Intelligent Research Planning across 10+ Domains ---

    @Test
    fun `scenario 01 planner skips web search on casual conversation`() {
        val casual = ResearchPlanner.plan("Hey Yuzin, nothing much just working on code", ResearchMode.AUTO, emptyList(), AiTaskCategory.CASUAL_CHAT)
        assertFalse("Casual chat must NOT trigger web search", casual.shouldTriggerSearch)
        assertEquals(RetrievalStrategy.MODEL_KNOWLEDGE_ONLY, casual.strategy)
    }

    @Test
    fun `scenario 02 planner skips web search on static conceptual textbook question`() {
        val staticConcept = ResearchPlanner.plan("What is photosynthesis?", ResearchMode.AUTO, emptyList(), AiTaskCategory.GENERAL_KNOWLEDGE)
        assertFalse("Static textbook concept must NOT trigger unnecessary web search", staticConcept.shouldTriggerSearch)
        assertEquals(RetrievalStrategy.MODEL_KNOWLEDGE_ONLY, staticConcept.strategy)
    }

    @Test
    fun `scenario 03 planner triggers current affairs single or deep search on breaking events`() {
        val currentAffairs = ResearchPlanner.plan("What is the latest ceasefire update today?", ResearchMode.AUTO)
        assertTrue(currentAffairs.shouldTriggerSearch)
        assertTrue(currentAffairs.isTimeSensitive)
    }

    @Test
    fun `scenario 04 planner routes CJP protest and Supreme Court query to multi-source primary legal research`() {
        val cjpCivic = ResearchPlanner.plan("What happened in the CJP protest and Supreme Court bench hearing?", ResearchMode.AUTO)
        assertEquals(ResearchDomain.LEGAL_CIVIC, cjpCivic.domain)
        assertEquals(RetrievalStrategy.MULTI_SOURCE_DEEP, cjpCivic.strategy)
        assertTrue(cjpCivic.shouldTriggerSearch)
        assertTrue(cjpCivic.requireMultipleSources)
        assertTrue(cjpCivic.preferPrimaryAuthority)
    }

    @Test
    fun `scenario 05 planner routes politics and public policy queries to multi-source research`() {
        val politics = ResearchPlanner.plan("What is the current government tariff policy after the latest cabinet meeting?", ResearchMode.AUTO)
        assertEquals(ResearchDomain.POLITICS_POLICY, politics.domain)
        assertTrue(politics.shouldTriggerSearch)
        assertTrue(politics.requireMultipleSources)
    }

    @Test
    fun `scenario 06 planner routes business and economics rate queries to time-sensitive research`() {
        val biz = ResearchPlanner.plan("What is the current RBI repo rate and inflation outlook?", ResearchMode.AUTO)
        assertEquals(ResearchDomain.BUSINESS_ECONOMICS, biz.domain)
        assertTrue(biz.shouldTriggerSearch)
        assertTrue(biz.isTimeSensitive)
    }

    @Test
    fun `scenario 07 planner routes product comparisons with current pricing to multi-source research`() {
        val product = ResearchPlanner.plan("Compare Pixel 9 vs Galaxy S25 camera and battery pricing in 2026", ResearchMode.AUTO)
        assertEquals(ResearchDomain.PRODUCT_COMPARISON, product.domain)
        assertEquals(RetrievalStrategy.MULTI_SOURCE_DEEP, product.strategy)
        assertTrue(product.shouldTriggerSearch)
    }

    @Test
    fun `scenario 08 planner routes health guideline queries to multi-source primary research`() {
        val health = ResearchPlanner.plan("What do latest WHO guidelines say about diabetes treatment?", ResearchMode.AUTO)
        assertEquals(ResearchDomain.HEALTH_MEDICAL, health.domain)
        assertTrue(health.shouldTriggerSearch)
        assertTrue(health.requireMultipleSources)
        assertTrue(health.preferPrimaryAuthority)
    }

    @Test
    fun `scenario 09 planner routes academic meta-analysis queries to multi-source academic verification`() {
        val academic = ResearchPlanner.plan("What does peer-reviewed research say about intermittent fasting meta-analysis?", ResearchMode.AUTO)
        assertEquals(ResearchDomain.ACADEMIC, academic.domain)
        assertTrue(academic.shouldTriggerSearch)
        assertTrue(academic.requireMultipleSources)
    }

    @Test
    fun `scenario 10 planner keeps supplied document summarization document-grounded without web search`() {
        val doc = ResearchPlanner.plan("Summarize this article: Revenue grew 12% in Q3.", ResearchMode.AUTO, emptyList(), AiTaskCategory.DOCUMENT_ANALYSIS)
        assertEquals(ResearchDomain.DOCUMENT_CONTEXT, doc.domain)
        assertEquals(RetrievalStrategy.DOCUMENT_GROUNDED, doc.strategy)
        assertFalse("Supplied text summarization skips unnecessary web search", doc.shouldTriggerSearch)
    }

    @Test
    fun `scenario 11 complex multi-part query decomposes into multiple sub-questions`() {
        val query = "What caused the CJP protest and how did the Supreme Court respond and what are the legal implications?"
        val plan = ResearchPlanner.plan(query, ResearchMode.AUTO)
        assertEquals(RetrievalStrategy.MULTI_SOURCE_DEEP, plan.strategy)
        assertTrue("Multi-part query should decompose sub-questions", plan.subQuestions.size >= 2)
        assertTrue(plan.requireMultipleSources)
    }

    @Test
    fun `scenario 12 ResearchMode OFF suppresses search even on current events while ALWAYS forces it`() {
        val offPlan = ResearchPlanner.plan("Latest CJP protest breaking news today", ResearchMode.OFF)
        assertFalse(offPlan.shouldTriggerSearch)
        assertEquals(RetrievalStrategy.MODEL_KNOWLEDGE_ONLY, offPlan.strategy)

        val alwaysPlan = ResearchPlanner.plan("Explain gravitational waves", ResearchMode.ALWAYS)
        assertTrue(alwaysPlan.shouldTriggerSearch)
    }

    // --- 13..20: Source Evaluation, Authority Scoring, Publication-Date Awareness & URL Hygiene ---

    @Test
    fun `scenario 13 URL validator rejects javascript, file, localhost, private IPs, and placeholder domains`() {
        assertFalse(SourceEvaluationEngine.validateUrl("javascript:alert(1)"))
        assertFalse(SourceEvaluationEngine.validateUrl("file:///etc/passwd"))
        assertFalse(SourceEvaluationEngine.validateUrl("data:text/html,<h1>x</h1>"))
        assertFalse(SourceEvaluationEngine.validateUrl("http://localhost:8080/api"))
        assertFalse(SourceEvaluationEngine.validateUrl("http://192.168.1.1/admin"))
        assertFalse(SourceEvaluationEngine.validateUrl("https://example.com/fake-citation"))
        assertFalse(SourceEvaluationEngine.validateUrl("not a url"))
        assertFalse(SourceEvaluationEngine.validateUrl(""))

        assertTrue(SourceEvaluationEngine.validateUrl("https://www.supremecourt.gov/opinions/26.pdf"))
        assertTrue(SourceEvaluationEngine.validateUrl("https://www.reuters.com/world/article-123"))
        assertTrue(SourceEvaluationEngine.validateUrl("https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZ123"))
    }

    @Test
    fun `scenario 14 authority scoring ranks official and academic primary sources ahead of blogs`() {
        val sources = listOf(
            ResearchSource("Random Opinion Blog", "https://mytechthoughts.blogspot.com/post1"),
            ResearchSource("Reuters Wire Report", "https://www.reuters.com/world/report-2026", publicationDate = "2026-05-01"),
            ResearchSource("Nature Journal Study", "https://www.nature.com/articles/s41586-026-001", publicationDate = "2026-04-12"),
            ResearchSource("Supreme Court Official Order", "https://www.supremecourtofindia.gov.in/orders/2026", domain = "supremecourt.gov.in", publicationDate = "2026-05-02")
        )

        val filtered = SourceEvaluationEngine.validateAndFilterSources(sources)
        assertEquals(4, filtered.validSources.size)
        assertEquals(SourceAuthorityTier.PRIMARY_OFFICIAL, filtered.validSources[0].authorityTier)
        assertEquals(SourceAuthorityTier.PEER_REVIEWED_ACADEMIC, filtered.validSources[1].authorityTier)
        assertEquals(SourceAuthorityTier.ESTABLISHED_INSTITUTION_NEWS, filtered.validSources[2].authorityTier)
        assertEquals(SourceAuthorityTier.LOW_CONFIDENCE, filtered.validSources[3].authorityTier)
    }

    @Test
    fun `scenario 15 publication-date awareness flags outdated sources on time-sensitive queries`() {
        val now2026 = SourceEvaluationEngine.parsePublicationDateMillis("2026-06-01")!!
        val oldSources = listOf(
            ResearchSource(
                title = "Outdated 2022 Policy Brief",
                url = "https://www.reuters.com/article/old-2022",
                publicationDate = "2022-03-10"
            ),
            ResearchSource(
                title = "2022 Summary",
                url = "https://apnews.com/article/old-2022",
                publicationDate = "2022-04-01"
            )
        )

        val report = SourceEvaluationEngine.evaluate(
            rawSources = oldSources,
            replyText = "Policy summary based on 2022 briefings.",
            isTimeSensitive = true,
            requiresMultipleSources = true,
            nowMillis = now2026
        )

        assertEquals(RecencyStatus.DATED, report.recencyStatus)
        assertTrue("Must flag outdated source warning on time-sensitive query", report.hasOutdatedSourceWarning)
        assertTrue(report.caveats.any { it.contains("older publication dates", ignoreCase = true) })
    }

    @Test
    fun `scenario 16 current publication dates yield CURRENT recency and HIGH confidence when corroborated`() {
        val now2026 = SourceEvaluationEngine.parsePublicationDateMillis("2026-06-01")!!
        val currentSources = listOf(
            ResearchSource(
                title = "Official Ministry Gazette",
                url = "https://pib.gov.in/PressRelease2026.aspx",
                domain = "pib.gov.in",
                publicationDate = "2026-05-20"
            ),
            ResearchSource(
                title = "Reuters Policy Coverage",
                url = "https://www.reuters.com/world/india/policy-update-2026",
                publicationDate = "2026-05-21"
            )
        )

        val report = SourceEvaluationEngine.evaluate(
            rawSources = currentSources,
            replyText = "Both official gazette and Reuters confirm the enacted rule.",
            isTimeSensitive = true,
            requiresMultipleSources = true,
            nowMillis = now2026
        )

        assertTrue(report.verified)
        assertEquals(RecencyStatus.CURRENT, report.recencyStatus)
        assertFalse(report.hasOutdatedSourceWarning)
        assertFalse(report.singleSourceCaveat)
        assertEquals(VerificationConfidence.HIGH, report.confidence)
    }

    @Test
    fun `scenario 17 undated sources on time-sensitive query generate date-verification caveat`() {
        val report = SourceEvaluationEngine.evaluate(
            rawSources = listOf(
                ResearchSource("News Update", "https://www.bbc.com/news/world-1"),
                ResearchSource("Second Wire", "https://apnews.com/article/world-2")
            ),
            replyText = "Officials announced new measures.",
            isTimeSensitive = true,
            requiresMultipleSources = true
        )
        assertEquals(RecencyStatus.UNDATED, report.recencyStatus)
        assertTrue(report.caveats.any { it.contains("publication timestamps", ignoreCase = true) })
    }

    @Test
    fun `scenario 18 conflicting reports and allegations are detected and surfaced transparently`() {
        val contestedSources = listOf(
            ResearchSource(
                title = "Protesters march near court",
                url = "https://www.dawn.com/news/cjp-march",
                snippet = "Petitioners alleged procedural irregularities while officials denied the claim.",
                publicationDate = "2026-05-15"
            ),
            ResearchSource(
                title = "Bar Council statement on CJP protest",
                url = "https://www.reuters.com/world/asia/cjp-statement",
                snippet = "Conflicting reports emerged as critics argue the bench order remains contested.",
                publicationDate = "2026-05-15"
            )
        )

        val now = SourceEvaluationEngine.parsePublicationDateMillis("2026-05-20")!!
        val report = SourceEvaluationEngine.evaluate(
            rawSources = contestedSources,
            replyText = "According to conflicting reports, protesters alleged irregularities while the ministry rejected the allegation.",
            isTimeSensitive = true,
            requiresMultipleSources = true,
            nowMillis = now
        )

        assertTrue("Conflicting reports must be flagged", report.hasConflictingReports)
        assertTrue("Allegations/unconfirmed claims must be flagged", report.containsAllegationsOrUnconfirmed)
        assertNotEquals("High confidence should be withheld when sources conflict", VerificationConfidence.HIGH, report.confidence)
        assertTrue(report.caveats.any { it.contains("differing accounts", ignoreCase = true) })
        assertTrue(report.caveats.any { it.contains("allegations", ignoreCase = true) })
    }

    @Test
    fun `scenario 19 single independent source on multi-source query warns about limited corroboration`() {
        val now = SourceEvaluationEngine.parsePublicationDateMillis("2026-06-01")!!
        val singleDomain = listOf(
            ResearchSource("Article A", "https://www.thehindu.com/news/one", publicationDate = "2026-05-25"),
            ResearchSource("Article B same outlet", "https://www.thehindu.com/news/two", publicationDate = "2026-05-26")
        )

        val report = SourceEvaluationEngine.evaluate(
            rawSources = singleDomain,
            isTimeSensitive = true,
            requiresMultipleSources = true,
            nowMillis = now
        )

        assertEquals(1, report.uniqueDomainCount)
        assertTrue(report.singleSourceCaveat)
        assertTrue(report.caveats.any { it.contains("single independent domain", ignoreCase = true) })
    }

    // --- 20..26: Grounding Extraction, Failure Modes & Citation Hygiene in ConversationEngine ---

    @Test
    fun `scenario 20 GeminiApiService groundingSupports maps claims to sources and filters invalid URLs`() {
        val service = GeminiApiService()
        val json = JSONObject(
            """
            {
              "candidates": [{
                "content": { "parts": [{ "text": "WHO released updated 2026 malaria vaccine guidance." }] },
                "groundingMetadata": {
                  "webSearchQueries": ["WHO 2026 malaria vaccine guidance"],
                  "groundingChunks": [
                    { "web": { "uri": "https://www.who.int/news/item/2026-malaria", "title": "WHO Malaria Update 2026" } },
                    { "web": { "uri": "javascript:evil()", "title": "Bad Citation" } },
                    { "web": { "uri": "https://example.com/fabricated", "title": "Dummy Placeholder" } }
                  ],
                  "groundingSupports": [
                    { "segment": { "text": "WHO expanded recommendations in 2026." }, "groundingChunkIndices": [0] }
                  ]
                }
              }]
            }
            """.trimIndent()
        )

        val parsed = service.parseCandidateResponse(json)
        assertNotNull(parsed)
        assertTrue(parsed!!.isGrounded)
        assertEquals("Only valid real URL should survive filtering", 1, parsed.sources.size)
        assertEquals(2, parsed.rejectedSourceCount)
        assertEquals(1, parsed.groundedClaimCount)
        assertEquals("who.int", parsed.sources[0].domain)
        assertEquals(SourceAuthorityTier.PRIMARY_OFFICIAL, parsed.sources[0].authorityTier)
        assertTrue(parsed.sources[0].supportedClaims.contains("WHO expanded recommendations in 2026."))
    }

    @Test
    fun `scenario 21 mocked search tool failure fallback NEVER marks isResearched or VERIFIED`() = runBlocking {
        // Simulates GeminiApiService succeeding on unsearched retry after search tool failed
        val fallbackUnsearchedService = FakeGroundingGeminiService { _, _, _ ->
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "Based on historical context before my cutoff, here is general background on protests.",
                diagnostic = AiDiagnostic.liveSuccess("gemini-3.8-flash"),
                modelUsed = "gemini-3.8-flash",
                sources = emptyList(),
                isGrounded = false,
                searchAttempted = true,
                searchToolSucceeded = false
            )
        }
        val engine = ConversationEngine(fallbackUnsearchedService)

        val response = engine.getResponse(
            userMessage = "What happened in the CJP protest today?",
            profile = UserProfile(ownerId = "u_fallback"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList(),
            researchMode = ResearchMode.AUTO
        )

        assertTrue(response.isLiveGemini)
        assertFalse("MUST NOT set isResearched=true when search tool fell back unsearched", response.isResearched)
        assertEquals("MUST report UNAVAILABLE when search tool failed", ResearchStatus.UNAVAILABLE, response.researchStatus)
        assertTrue(response.sources.isEmpty())
        assertTrue("Reply must disclose search could not be executed", response.replyText.contains("Live web search could not be executed"))
    }

    @Test
    fun `scenario 22 mocked search returning zero valid sources marks NO_RESULTS honestly`() = runBlocking {
        val noValidSourcesService = FakeGroundingGeminiService { _, _, _ ->
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "No verifiable public record matched that obscure query.",
                diagnostic = AiDiagnostic.liveSuccess("gemini-3.8-flash"),
                modelUsed = "gemini-3.8-flash",
                sources = listOf(ResearchSource("Bad Link", "http://localhost/local")),
                isGrounded = false,
                searchAttempted = true,
                searchToolSucceeded = true,
                rejectedSourceCount = 1
            )
        }
        val engine = ConversationEngine(noValidSourcesService)

        val response = engine.getResponse(
            userMessage = "Latest court verdict on obscure zoning bill XYZ-999?",
            profile = UserProfile(ownerId = "u_no_results"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList(),
            researchMode = ResearchMode.AUTO
        )

        assertFalse(response.isResearched)
        assertEquals(ResearchStatus.NO_RESULTS, response.researchStatus)
        assertTrue(response.sources.isEmpty())
        assertTrue(response.replyText.contains("did not return verifiable external sources"))
    }

    @Test
    fun `scenario 23 mocked verified live grounding populates vetted sources, report, and verification note`() = runBlocking {
        val verifiedService = FakeGroundingGeminiService { _, profile, sys ->
            assertTrue("Search grounding must be enabled in ModelGenerationProfile", profile.enableSearch)
            assertTrue("System prompt must enforce citation integrity", sys.contains("STRICT CITATION INTEGRITY"))
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "Direct Answer: The court adjourned the petition until next month. Critics argue delays affect litigants.",
                diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                modelUsed = profile.modelName,
                sources = listOf(
                    ResearchSource(
                        title = "Supreme Court Cause List 2026",
                        url = "https://www.supremecourtofindia.gov.in/cause-list",
                        domain = "supremecourtofindia.gov.in",
                        snippet = "Petition listed for hearing next month.",
                        publicationDate = "2026-11-18"
                    ),
                    ResearchSource(
                        title = "Legal Affairs Coverage",
                        url = "https://www.reuters.com/world/court-petition-2026",
                        snippet = "Critics argue repeated adjournments prolong uncertainty.",
                        publicationDate = "2026-11-19"
                    )
                ),
                isGrounded = true,
                searchAttempted = true,
                searchToolSucceeded = true
            )
        }
        val engine = ConversationEngine(verifiedService)

        val response = engine.getResponse(
            userMessage = "What did the Supreme Court decide on the CJP protest petition?",
            profile = UserProfile(ownerId = "u_verified"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList(),
            researchMode = ResearchMode.AUTO
        )

        assertTrue(response.isResearched)
        assertEquals(ResearchStatus.VERIFIED, response.researchStatus)
        assertEquals(2, response.sources.size)
        assertNotNull(response.verificationReport)
        assertTrue(response.verificationReport!!.verified)
        assertTrue(response.verificationReport!!.hasConflictingReports)
        assertTrue("Conflict caveat appended transparently", response.replyText.contains("[Verification Caveat:"))
    }

    @Test
    fun `scenario 24 ResearchCoordinator performResearch never returns empty VERIFIED stub`() = runBlocking {
        // Real unconfigured GeminiApiService
        val unconfiguredCoord = ResearchCoordinator(GeminiApiService())
        val res = unconfiguredCoord.performResearch("Latest RBI monetary policy decision 2026", ResearchMode.AUTO)
        assertEquals(ResearchStatus.UNAVAILABLE, res.status)
        assertFalse(res.isLiveSearch)

        // Mocked external provider returning placeholder/invalid URLs must be downgraded to NO_RESULTS
        val badProvider = object : ResearchProvider {
            override val providerName = "BrokenMock"
            override val isAvailable = true
            override suspend fun performResearch(query: String, context: String?) = ResearchResult(
                query = query,
                status = ResearchStatus.VERIFIED,
                sources = listOf(ResearchSource("Fake", "https://example.com/fake")),
                isLiveSearch = true
            )
        }
        val coord = ResearchCoordinator(GeminiApiService(), externalProvider = badProvider)
        val filteredRes = coord.performResearch("Latest science discovery", ResearchMode.AUTO)
        assertEquals("Invalid citation URLs must downgrade VERIFIED to NO_RESULTS", ResearchStatus.NO_RESULTS, filteredRes.status)
        assertTrue(filteredRes.sources.isEmpty())
    }

    // --- 25..28: Follow-Up Continuity, Prompt Guidance & Cache Discipline ---

    @Test
    fun `scenario 25 follow-up question reuses prior verified session sources without duplicate search`() = runBlocking {
        val priorSources = listOf(
            ResearchSource(
                title = "ISRO Gaganyaan Orbital Test Update",
                url = "https://www.isro.gov.in/gaganyaan-2026",
                domain = "isro.gov.in",
                snippet = "Uncrewed orbital flight test completed splashdown recovery.",
                publicationDate = "2026-10-12"
            )
        )
        val history = listOf(
            ConversationMessage(sessionId = "s1", sender = "user", text = "What is the latest update on ISRO Gaganyaan?"),
            ConversationMessage(
                sessionId = "s1",
                sender = "yuzin",
                text = "ISRO completed the uncrewed orbital recovery test.",
                isResearched = true,
                researchSourcesJson = ResearchSource.toJsonArray(priorSources),
                researchStatus = ResearchStatus.VERIFIED.name
            )
        )

        val fakeService = FakeGroundingGeminiService { _, profile, sys ->
            assertFalse("Follow-up on prior sources avoids redundant web search", profile.enableSearch)
            assertTrue("System prompt must include prior verified research context", sys.contains("PRIOR VERIFIED RESEARCH CONTEXT"))
            assertTrue("System prompt must list prior source title", sys.contains("ISRO Gaganyaan Orbital Test Update"))
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "In that ISRO update, the uncrewed orbital flight test finished splashdown recovery.",
                diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                modelUsed = profile.modelName,
                searchAttempted = false,
                searchToolSucceeded = false
            )
        }
        val engine = ConversationEngine(fakeService)

        val followUp = engine.getResponse(
            userMessage = "What did those sources say about recovery?",
            profile = UserProfile(ownerId = "u_followup"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = history,
            researchMode = ResearchMode.AUTO
        )

        assertTrue(followUp.isResearched)
        assertEquals(ResearchStatus.VERIFIED, followUp.researchStatus)
        assertEquals(1, followUp.sources.size)
        assertEquals("isro.gov.in", followUp.sources[0].domain)
    }

    @Test
    fun `scenario 26 follow-up explicitly asking for latest updates triggers fresh search`() {
        val priorSources = listOf(
            ResearchSource("Old Update", "https://www.isro.gov.in/old", publicationDate = "2026-01-10")
        )
        val history = listOf(
            ConversationMessage(sessionId = "s1", sender = "user", text = "ISRO Gaganyaan news?"),
            ConversationMessage(
                sessionId = "s1",
                sender = "yuzin",
                text = "Summary",
                isResearched = true,
                researchSourcesJson = ResearchSource.toJsonArray(priorSources),
                researchStatus = ResearchStatus.VERIFIED.name
            )
        )

        val plan = ResearchPlanner.plan(
            query = "What happened after that in the latest 2026 update?",
            mode = ResearchMode.AUTO,
            recentMessages = history
        )
        assertTrue("Fresh update follow-up must trigger new live search", plan.shouldTriggerSearch)
        assertTrue(plan.isTimeSensitive)
    }

    @Test
    fun `scenario 27 time-sensitive current-info replies NEVER serve cached answers on repeat calls`() = runBlocking {
        val fakeService = FakeGroundingGeminiService { _, profile, _ ->
            GeminiDiagnosticResult(
                isSuccess = true,
                text = "Live market update.",
                diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                modelUsed = profile.modelName,
                sources = listOf(ResearchSource("NSE", "https://www.nseindia.com/market", publicationDate = "2026-11-22")),
                isGrounded = true,
                searchAttempted = true,
                searchToolSucceeded = true
            )
        }
        val engine = ConversationEngine(fakeService)
        val profile = UserProfile(ownerId = "cache_test_research")

        val first = engine.getResponse("What is the latest stock market CPI report?", profile, PersonalityProfile(), emptyList(), emptyList())
        val second = engine.getResponse("What is the latest stock market CPI report?", profile, PersonalityProfile(), emptyList(), emptyList())

        assertFalse(first.fromCache)
        assertFalse("Time-sensitive research MUST never hit static reply cache", second.fromCache)
        assertEquals(2, fakeService.invocationCount.get())
    }

    @Test
    fun `scenario 28 reasoning directives include civic-legal, economics, and product comparison boundaries`() {
        val legalDirective = ReasoningStrategyEngine.buildTaskDirective(
            "What happened in the CJP protest Supreme Court case?",
            AiTaskClassifier.classify("What happened in the CJP protest Supreme Court case?"),
            researchPlan = ResearchPlanner.plan("What happened in the CJP protest Supreme Court case?", ResearchMode.AUTO)
        )
        assertTrue(legalDirective.contains("CIVIC & LEGAL INFORMATION BOUNDARY"))
        assertTrue(legalDirective.contains("STRICT CITATION INTEGRITY"))

        val prodDirective = ReasoningStrategyEngine.buildTaskDirective(
            "Compare M4 MacBook Air vs ThinkPad X1 in 2026",
            AiTaskClassifier.classify("Compare M4 MacBook Air vs ThinkPad X1 in 2026"),
            researchPlan = ResearchPlanner.plan("Compare M4 MacBook Air vs ThinkPad X1 in 2026", ResearchMode.AUTO)
        )
        assertTrue(prodDirective.contains("PRODUCT COMPARISON PROTOCOL"))
    }

    // --- 29..32: Telemetry, Privacy Safety & Domain Coverage Verification ---

    @Test
    fun `scenario 29 research telemetry counts calls, verified turns, and search fallbacks without exposing PII or queries`() = runBlocking {
        var returnGrounded = true
        val fakeService = FakeGroundingGeminiService { _, profile, _ ->
            if (returnGrounded) {
                GeminiDiagnosticResult(
                    isSuccess = true,
                    text = "Verified live update.",
                    diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                    modelUsed = profile.modelName,
                    sources = listOf(ResearchSource("Gov Portal", "https://www.rbi.org.in/press", publicationDate = "2026-11-20")),
                    isGrounded = true,
                    searchAttempted = true,
                    searchToolSucceeded = true
                )
            } else {
                GeminiDiagnosticResult(
                    isSuccess = true,
                    text = "Unsearched model answer.",
                    diagnostic = AiDiagnostic.liveSuccess(profile.modelName),
                    modelUsed = profile.modelName,
                    sources = emptyList(),
                    isGrounded = false,
                    searchAttempted = true,
                    searchToolSucceeded = false
                )
            }
        }
        val costEngine = AiCostAndCacheEngine(app)
        val owner = "telemetry_phase19"
        costEngine.resetOwnerUsageStats(owner)
        val engine = ConversationEngine(fakeService, app, costEngine)
        val secretQuery = "Latest RBI repo rate update for my private company AcmeSecret?"

        engine.getResponse(secretQuery, UserProfile(ownerId = owner), PersonalityProfile(), emptyList(), emptyList())
        returnGrounded = false
        engine.getResponse("Latest CJP protest hearing outcome today?", UserProfile(ownerId = owner), PersonalityProfile(), emptyList(), emptyList())

        val usage = costEngine.getUsageSnapshot(owner)
        assertEquals(2, usage.researchCallsToday)
        assertEquals(1, usage.groundedTurnsToday)
        assertEquals(1, usage.searchFallbacksToday)

        val safeDiag = SafeDiagnosticsCollector.collect(
            context = app,
            profile = UserProfile(ownerId = owner),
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
            aiUsageSnapshot = usage
        )
        val report = safeDiag.formatHumanReadableReport()
        assertTrue(report.contains("Calls=2 • Grounded=1 • Fallbacks=1"))
        assertFalse("Diagnostics report must never leak query text", report.contains("AcmeSecret"))
        assertFalse("Diagnostics report must never leak source URLs", report.contains("rbi.org.in"))
    }

    @Test
    fun `scenario 30 historical, science-tech, and academic domain routing distinguishes live research vs static knowledge`() {
        val staticHistory = ResearchPlanner.plan("Who founded the Maurya Empire?", ResearchMode.AUTO)
        assertEquals(ResearchDomain.HISTORICAL, staticHistory.domain)
        assertFalse(staticHistory.shouldTriggerSearch)

        val recentHistoryDiscovery = ResearchPlanner.plan("What recent archaeological discovery changed view of Indus Valley?", ResearchMode.AUTO)
        assertEquals(ResearchDomain.HISTORICAL, recentHistoryDiscovery.domain)
        assertTrue(recentHistoryDiscovery.shouldTriggerSearch)

        val scienceResearch = ResearchPlanner.plan("What is the latest 2026 breakthrough in nuclear fusion reactors?", ResearchMode.AUTO)
        assertEquals(ResearchDomain.SCIENCE_TECH, scienceResearch.domain)
        assertTrue(scienceResearch.shouldTriggerSearch)
    }

    @Test
    fun `scenario 31 32 offline CJP protest and health queries stay honest without fabricating citations`() = runBlocking {
        val offlineEngine = ConversationEngine(GeminiApiService())
        val cjpResp = offlineEngine.getResponse(
            userMessage = "What happened in the CJP protest today?",
            profile = UserProfile(),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList(),
            researchMode = ResearchMode.AUTO
        )
        assertFalse(cjpResp.isResearched)
        assertEquals(ResearchStatus.UNAVAILABLE, cjpResp.researchStatus)
        assertTrue(cjpResp.sources.isEmpty())
        assertTrue(cjpResp.replyText.contains("Live web search is unconfigured or unavailable"))

        val healthResp = offlineEngine.getResponse(
            userMessage = "What do latest clinical trials in 2026 show for Alzheimer's drug?",
            profile = UserProfile(),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList(),
            researchMode = ResearchMode.AUTO
        )
        assertFalse(healthResp.isResearched)
        assertEquals(ResearchStatus.UNAVAILABLE, healthResp.researchStatus)
        assertTrue(healthResp.sources.isEmpty())
    }
}
