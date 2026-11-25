package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.AuthState
import com.example.data.model.ConversationMessage
import com.example.data.model.PersonalityProfile
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.ConversationStreamEvent
import com.example.domain.ai.DialogueContextTracker
import com.example.domain.ai.GeminiApiService
import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.knowledge.SemanticKnowledgeRetriever.LibraryIndexedChunk
import com.example.domain.knowledge.rag.*
import com.example.domain.knowledge.studio.DocumentImportMetadataInput
import com.example.domain.knowledge.studio.KnowledgeStudioManager
import com.example.domain.knowledge.studio.LiveFeedStatus
import com.example.domain.proactive.ProactiveManager
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.training.TrainingActionOutcome
import com.example.domain.wake.WakeServiceStatus
import com.example.ui.screens.TrainingLabScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.AppCheckRuntimeStatus
import com.example.util.AppCheckStatusTracker
import com.example.util.SafeDiagnosticsCollector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase26KnowledgeIntelligenceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private val createdViewModels = mutableListOf<YuzinViewModel>()
    private val createdManagers = mutableListOf<KnowledgeStudioManager>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("yuzin_training_lab_infra", Context.MODE_PRIVATE).edit().clear().commit()
        HybridRagEngine.setEmbeddingProvider(UnconfiguredEmbeddingProvider)
        HybridRagEngine.updateConfig(RagRetrievalConfig())
        HybridRagEngine.clearAllCaches()
        SemanticKnowledgeRetriever.clearApprovedLibraryChunks()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12,
                AppDatabase.MIGRATION_12_13,
                AppDatabase.MIGRATION_13_14,
                AppDatabase.MIGRATION_14_15
            )
            .allowMainThreadQueries()
            .build()
        installDatabaseSingleton(db)
        ProactiveManager.clearDeliveredCacheForTest()
        AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus()
    }

    @After
    fun tearDown() {
        HybridRagEngine.setEmbeddingProvider(UnconfiguredEmbeddingProvider)
        HybridRagEngine.updateConfig(RagRetrievalConfig())
        HybridRagEngine.clearAllCaches()
        SemanticKnowledgeRetriever.clearApprovedLibraryChunks()
        createdManagers.forEach { runCatching { it.shutdown() } }
        createdManagers.clear()
        createdViewModels.forEach { vm ->
            try {
                vm.cancelForTest()
                androidx.lifecycle.ViewModel::class.java.getDeclaredMethod("onCleared").apply {
                    isAccessible = true
                }.invoke(vm)
            } catch (_: Exception) {
            }
        }
        createdViewModels.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(50L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        db.close()
        clearDatabaseSingleton()
    }

    private fun installDatabaseSingleton(instance: AppDatabase) {
        val f = AppDatabase::class.java.getDeclaredField("INSTANCE")
        f.isAccessible = true
        f.set(null, instance)
    }

    private fun clearDatabaseSingleton() {
        val f = AppDatabase::class.java.getDeclaredField("INSTANCE")
        f.isAccessible = true
        f.set(null, null)
    }

    private fun newManager(
        uid: String = "uid_rag_1",
        email: String = "rag@example.com",
        authFlow: MutableStateFlow<AuthState> = MutableStateFlow(
            AuthState.SignedIn(uid = uid, email = email, displayName = "RAG Tester")
        ),
        onlineFlow: MutableStateFlow<Boolean> = MutableStateFlow(true)
    ): KnowledgeStudioManager {
        return KnowledgeStudioManager(
            context = app,
            knowledgeDao = db.knowledgeStudioDao(),
            trainingDao = db.trainingLabDao(),
            authStateFlow = authFlow,
            isOnlineFlow = onlineFlow,
            stageDelayMs = 0L
        ).also { createdManagers.add(it) }
    }

    private fun makeChunk(
        chunkId: String,
        docId: String,
        ownerId: String = "uid_rag_1",
        docTitle: String,
        sectionTitle: String,
        content: String,
        domainTitle: String = "Science & Mathematics",
        mappedDomain: KnowledgeDomain = KnowledgeDomain.SCIENCE_PHYSICS,
        language: String = "English",
        sourceLabel: String = "Curated Open Textbook",
        author: String? = "Dr. A. Researcher",
        pubDate: String? = "2024",
        keywords: List<String> = emptyList(),
        ordinal: Int = 0,
        reliability: Float = 0.88f,
        parentSummary: String? = null
    ): LibraryIndexedChunk {
        return LibraryIndexedChunk(
            chunkId = chunkId,
            docId = docId,
            ownerId = ownerId,
            sectionTitle = sectionTitle,
            content = content,
            contentHashSha256 = "hash_$chunkId",
            domainTitle = domainTitle,
            mappedDomain = mappedDomain,
            language = language,
            sourceLabel = sourceLabel,
            authorOrPublisher = author,
            publicationDate = pubDate,
            importDateMillis = 1700000000000L,
            keywords = keywords,
            confidenceScore = 0.9f,
            reliabilityScore = reliability,
            isApprovedAndPublished = true,
            documentTitle = docTitle,
            ordinal = ordinal,
            parentSummaryExcerpt = parentSummary
        )
    }

    @Test
    fun `01 Hybrid RAG combines BM25 metadata synonyms and trigram with RRF and supports non-RRF mode`() = runBlocking {
        val chunks = listOf(
            makeChunk(
                chunkId = "c_photo_1",
                docId = "doc_bio",
                docTitle = "Plant Physiology Foundations",
                sectionTitle = "Photosynthesis Overview",
                content = "Photosynthesis converts sunlight, water (H2O), and carbon dioxide (CO2) inside chloroplasts to produce glucose and oxygen.",
                mappedDomain = KnowledgeDomain.CHEMISTRY_BIOLOGY,
                keywords = listOf("photosynthesis", "chloroplast", "glucose", "co2")
            ),
            makeChunk(
                chunkId = "c_bayes_1",
                docId = "doc_math",
                docTitle = "Statistical Decision Theory",
                sectionTitle = "Bayes Theorem",
                content = "Bayes theorem updates prior probability into posterior probability using observed likelihood.",
                mappedDomain = KnowledgeDomain.MATHEMATICS_STATISTICS,
                keywords = listOf("bayes", "posterior", "probability")
            ),
            makeChunk(
                chunkId = "c_newton_1",
                docId = "doc_phys",
                docTitle = "Classical Mechanics",
                sectionTitle = "Laws of Motion",
                content = "Newton second law states net force equals mass multiplied by acceleration.",
                mappedDomain = KnowledgeDomain.SCIENCE_PHYSICS,
                keywords = listOf("newton", "force", "acceleration")
            )
        )

        val (rrfMatches, rrfDiag) = HybridRagEngine.searchHybrid(
            query = "How do plants produce glucose from sunlight and CO2?",
            ownerId = "uid_rag_1",
            chunks = chunks,
            config = RagRetrievalConfig(useReciprocalRankFusion = true, topK = 3)
        )
        assertTrue(rrfMatches.isNotEmpty())
        assertEquals("c_photo_1", rrfMatches.first().chunk.chunkId)
        assertTrue(rrfDiag.rrfUsed)

        val (weightedMatches, weightedDiag) = HybridRagEngine.searchHybrid(
            query = "How do plants produce glucose from sunlight and CO2?",
            ownerId = "uid_rag_1",
            chunks = chunks,
            config = RagRetrievalConfig(useReciprocalRankFusion = false, topK = 3)
        )
        assertTrue(weightedMatches.isNotEmpty())
        assertEquals("c_photo_1", weightedMatches.first().chunk.chunkId)
        assertFalse(weightedDiag.rrfUsed)
    }

    @Test
    fun `02 EmbeddingProvider defaults honestly to EMBEDDING_PROVIDER_NOT_CONFIGURED and uses real vectors when provided`() = runBlocking {
        assertEquals(EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED, UnconfiguredEmbeddingProvider.status)
        assertNull(UnconfiguredEmbeddingProvider.embedQuery("gravity"))
        assertNull(UnconfiguredEmbeddingProvider.embedPassage("gravity"))

        val chunks = listOf(
            makeChunk(
                chunkId = "c_neural",
                docId = "doc_ai",
                docTitle = "Deep Learning Architecture",
                sectionTitle = "Transformers",
                content = "Transformer models use multi-head self-attention to weight token relationships across sequence positions.",
                mappedDomain = KnowledgeDomain.AI_MACHINE_LEARNING
            ),
            makeChunk(
                chunkId = "c_cook",
                docId = "doc_cul",
                docTitle = "Spice Roasting Guide",
                sectionTitle = "Tempering",
                content = "Whole cumin seeds release aromatic oils quickly when toasted in warm oil.",
                domainTitle = "General Knowledge"
            )
        )

        val (_, unconfDiag) = HybridRagEngine.searchHybrid(
            query = "attention mechanism in sequence models",
            ownerId = "uid_rag_1",
            chunks = chunks,
            embeddingProvider = UnconfiguredEmbeddingProvider
        )
        assertEquals(EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED, unconfDiag.embeddingStatus)

        val customProvider = object : EmbeddingProvider {
            override val providerId: String = "verified_test_embedder"
            override val status: EmbeddingProviderStatus = EmbeddingProviderStatus.AVAILABLE_VERIFIED
            override val modelName: String = "test-embed-v1"
            override val dimensions: Int = 3
            override val statusReason: String = "Active test embedder"
            override suspend fun embedQuery(text: String): FloatArray = floatArrayOf(1f, 0f, 0f)
            override suspend fun embedPassage(text: String): FloatArray =
                if (text.contains("Transformer")) floatArrayOf(0.99f, 0.05f, 0f) else floatArrayOf(0f, 1f, 0f)
        }
        val (vecMatches, vecDiag) = HybridRagEngine.searchHybrid(
            query = "neural weighting",
            ownerId = "uid_rag_1",
            chunks = chunks,
            embeddingProvider = customProvider
        )
        assertEquals(EmbeddingProviderStatus.AVAILABLE_VERIFIED, vecDiag.embeddingStatus)
        assertEquals("verified_test_embedder", vecDiag.embeddingProviderId)
        assertEquals("c_neural", vecMatches.first().chunk.chunkId)
    }

    @Test
    fun `03 Multilingual English Hindi and Hinglish retrieval works while preserving scientific symbols`() = runBlocking {
        val chunks = listOf(
            makeChunk(
                chunkId = "c_dna",
                docId = "doc_genetics",
                docTitle = "Molecular Genetics",
                sectionTitle = "DNA mRNA and CRISPR",
                content = "Deoxyribonucleic acid (DNA) transcribes genetic instructions into mRNA; CRISPR-Cas9 enables targeted genome editing.",
                mappedDomain = KnowledgeDomain.CHEMISTRY_BIOLOGY,
                language = "English"
            ),
            makeChunk(
                chunkId = "c_atp",
                docId = "doc_cell",
                docTitle = "Cellular Bioenergetics",
                sectionTitle = "Mitochondria and ATP",
                content = "Mitochondria synthesize adenosine triphosphate (ATP) via oxidative phosphorylation to power cellular metabolism.",
                mappedDomain = KnowledgeDomain.CHEMISTRY_BIOLOGY,
                language = "English"
            ),
            makeChunk(
                chunkId = "c_hindi_solar",
                docId = "doc_hi_photo",
                docTitle = "पादप विज्ञान (Plant Science)",
                sectionTitle = "प्रकाश संश्लेषण",
                content = "पौधे सूर्य के प्रकाश (sunlight) और CO2 की सहायता से अपना भोजन बनाते हैं और ऑक्सीजन छोड़ते हैं।",
                mappedDomain = KnowledgeDomain.CHEMISTRY_BIOLOGY,
                language = "Hindi"
            )
        )

        val (hinglishMatches, _) = HybridRagEngine.searchHybrid(
            query = "DNA aur CRISPR gene editing kaise kaam karta hai?",
            ownerId = "uid_rag_1",
            chunks = chunks,
            languageCode = "Hinglish"
        )
        assertTrue(hinglishMatches.isNotEmpty())
        assertEquals("c_dna", hinglishMatches.first().chunk.chunkId)
        assertTrue(hinglishMatches.first().matchedTerms.any { it.contains("dna", ignoreCase = true) || it.contains("crispr", ignoreCase = true) })

        val (hindiMatches, _) = HybridRagEngine.searchHybrid(
            query = "What is prakash sanshleshan in plants?",
            ownerId = "uid_rag_1",
            chunks = chunks,
            languageCode = "Hindi"
        )
        assertTrue(hindiMatches.any { it.chunk.chunkId == "c_hindi_solar" })

        val (atpMatches, _) = HybridRagEngine.searchHybrid(
            query = "kya ATP mitochondria se banta hai?",
            ownerId = "uid_rag_1",
            chunks = chunks,
            languageCode = "Hinglish"
        )
        assertEquals("c_atp", atpMatches.first().chunk.chunkId)
    }

    @Test
    fun `04 Multi-turn follow-up anaphora resolution and unresolvable pronoun clarification detection work`() {
        val recent = listOf(
            ConversationMessage(
                id = 1L,
                sessionId = "s1",
                sender = "user",
                text = "Explain photosynthesis in detail",
                timestamp = 1000L
            ),
            ConversationMessage(
                id = 2L,
                sessionId = "s1",
                sender = "yuzin",
                text = "Photosynthesis occurs in two main phases: 1. Light-dependent reactions in thylakoids 2. Calvin cycle (light-independent carbon fixation).",
                timestamp = 2000L
            )
        )
        val ctx = DialogueContextTracker.analyze(
            userMessage = "What are its stages?",
            recentMessages = recent,
            profileLanguage = "English",
            isDistress = false
        )
        val understanding = RagQueryUnderstander.understand(
            userMessage = "What are its stages?",
            dialogueContext = ctx,
            recentMessages = recent
        )
        assertNotNull(understanding.topicAnchorUsed)
        assertFalse(understanding.isAmbiguousNeedsClarification)
        assertTrue(understanding.expandedQuery.contains("photosynthesis", ignoreCase = true))

        val ordinalCtx = DialogueContextTracker.analyze(
            userMessage = "Tell me more about the second one",
            recentMessages = recent,
            profileLanguage = "English",
            isDistress = false
        )
        val ordinalUnderstanding = RagQueryUnderstander.understand(
            userMessage = "Tell me more about the second one",
            dialogueContext = ordinalCtx,
            recentMessages = recent
        )
        assertNotNull(ordinalUnderstanding.topicAnchorUsed)
        assertTrue(
            ordinalUnderstanding.expandedQuery.contains("Calvin", ignoreCase = true) ||
                ordinalUnderstanding.expandedQuery.contains("photosynthesis", ignoreCase = true)
        )

        val emptyCtx = DialogueContextTracker.analyze(
            userMessage = "What about that?",
            recentMessages = emptyList(),
            profileLanguage = "English",
            isDistress = false
        )
        val ambiguous = RagQueryUnderstander.understand(
            userMessage = "What about that?",
            dialogueContext = emptyCtx,
            recentMessages = emptyList()
        )
        assertTrue(ambiguous.isAmbiguousNeedsClarification)
    }

    @Test
    fun `05 Parent-child chunk context reconstruction attaches sibling chunks and parent summary`() = runBlocking {
        val chunks = listOf(
            makeChunk(
                chunkId = "c_0",
                docId = "doc_heart",
                docTitle = "Human Cardiovascular Atlas",
                sectionTitle = "Chambers",
                content = "The heart contains four chambers: two upper atria and two lower ventricles.",
                ordinal = 0,
                parentSummary = "Complete textbook chapter on cardiac anatomy and systemic circulation."
            ),
            makeChunk(
                chunkId = "c_1",
                docId = "doc_heart",
                docTitle = "Human Cardiovascular Atlas",
                sectionTitle = "Valves",
                content = "Tricuspid and mitral atrioventricular valves prevent backflow during ventricular contraction.",
                ordinal = 1,
                parentSummary = "Complete textbook chapter on cardiac anatomy and systemic circulation."
            ),
            makeChunk(
                chunkId = "c_2",
                docId = "doc_heart",
                docTitle = "Human Cardiovascular Atlas",
                sectionTitle = "Pulmonary Circuit",
                content = "Deoxygenated blood exits the right ventricle through the pulmonary artery toward the lungs.",
                ordinal = 2,
                parentSummary = "Complete textbook chapter on cardiac anatomy and systemic circulation."
            )
        )

        val (matches, diag) = HybridRagEngine.searchHybrid(
            query = "How do mitral and tricuspid valves prevent backflow?",
            ownerId = "uid_rag_1",
            chunks = chunks,
            config = RagRetrievalConfig(includeParentChildContext = true, topK = 2)
        )
        assertTrue(matches.isNotEmpty())
        val top = matches.first()
        assertEquals("c_1", top.chunk.chunkId)
        assertNotNull(top.parentContext)
        assertTrue(top.parentContext!!.previousSiblingExcerpt!!.contains("four chambers"))
        assertTrue(top.parentContext!!.nextSiblingExcerpt!!.contains("pulmonary artery"))
        assertTrue(top.parentContext!!.parentSummaryExcerpt!!.contains("cardiac anatomy"))
        assertTrue(diag.parentChildExpandedCount >= 1)
    }

    @Test
    fun `06 Comparative multi-document decomposition retrieves from distinct documents and synthesizes together`() = runBlocking {
        val chunks = listOf(
            makeChunk(
                chunkId = "c_mitosis",
                docId = "doc_mitosis",
                docTitle = "Somatic Cell Division",
                sectionTitle = "Mitosis",
                content = "Mitosis produces two genetically identical diploid daughter cells for tissue growth and repair.",
                mappedDomain = KnowledgeDomain.CHEMISTRY_BIOLOGY,
                sourceLabel = "OpenStax Biology Ch.10",
                author = "OpenStax",
                pubDate = "2023"
            ),
            makeChunk(
                chunkId = "c_meiosis",
                docId = "doc_meiosis",
                docTitle = "Gamete Formation",
                sectionTitle = "Meiosis",
                content = "Meiosis undergoes two divisions to produce four genetically diverse haploid gametes through crossing over.",
                mappedDomain = KnowledgeDomain.CHEMISTRY_BIOLOGY,
                sourceLabel = "Cell Genetics Primer",
                author = "Dr. R. Mendel",
                pubDate = "2024"
            )
        )

        val query = "Compare mitosis and meiosis"
        val subQs = RagQueryUnderstander.decomposeMultiSubjectQueries(query)
        assertTrue(subQs.size >= 2)

        val (matches, _) = HybridRagEngine.searchHybrid(
            query = query,
            subQueries = subQs,
            ownerId = "uid_rag_1",
            chunks = chunks,
            config = RagRetrievalConfig(topK = 4)
        )
        val docIds = matches.map { it.chunk.docId }.toSet()
        assertTrue(docIds.contains("doc_mitosis"))
        assertTrue(docIds.contains("doc_meiosis"))

        val reasoning = MultiDocumentReasoningEngine.synthesize(
            query = query,
            subQueries = subQs,
            matches = matches
        )
        assertEquals(EvidenceSufficiency.SUFFICIENT_MULTI_DOC, reasoning.sufficiency)
        assertEquals(2, reasoning.uniqueDocumentCount)
        assertEquals(2, reasoning.structuredCitations.size)
        assertTrue(reasoning.calibratedConfidence >= 0.7f)
    }

    @Test
    fun `07 Contradiction detection surfaces polarity numeric and date disagreements across distinct documents`() = runBlocking {
        val chunks = listOf(
            makeChunk(
                chunkId = "c_coffee_a",
                docId = "doc_coffee_a",
                docTitle = "Nutritional Cohort Report",
                sectionTitle = "Caffeine Guidance",
                content = "Moderate coffee consumption is recommended for adult cognitive alertness, with upper threshold of 400 mg per day.",
                sourceLabel = "Cohort Journal A",
                author = "Nutrition Group A",
                pubDate = "2023"
            ),
            makeChunk(
                chunkId = "c_coffee_b",
                docId = "doc_coffee_b",
                docTitle = "Hypertension Clinical Advisory",
                sectionTitle = "Caffeine Restriction",
                content = "In severe hypertension patients, high caffeine intake is not recommended and must be limited to 150 mg per day.",
                sourceLabel = "Cardio Advisory B",
                author = "Cardio Board B",
                pubDate = "2024"
            )
        )

        val (matches, _) = HybridRagEngine.searchHybrid(
            query = "Is coffee caffeine intake recommended and how many mg?",
            ownerId = "uid_rag_1",
            chunks = chunks
        )
        val reasoning = MultiDocumentReasoningEngine.synthesize(
            query = "Is coffee caffeine intake recommended and how many mg?",
            subQueries = listOf("Is coffee caffeine intake recommended and how many mg?"),
            matches = matches
        )
        assertEquals(EvidenceSufficiency.CONFLICTING_SOURCES, reasoning.sufficiency)
        assertTrue(reasoning.contradictions.isNotEmpty())
        assertTrue(reasoning.calibratedConfidence < 0.7f)
    }

    @Test
    fun `08 Citation validation strips fabricated citations and preserves only retrieved chunk provenance`() = runBlocking {
        val chunk = makeChunk(
            chunkId = "c_valid_1",
            docId = "doc_valid_1",
            docTitle = "Verified Thermodynamics Notes",
            sectionTitle = "Entropy",
            content = "The second law of thermodynamics states total entropy in an isolated system never decreases.",
            sourceLabel = "MIT OpenCourseWare 8.044",
            author = "Prof. K. Huang",
            pubDate = "2021"
        )
        val (matches, _) = HybridRagEngine.searchHybrid(
            query = "What does the second law of thermodynamics say about entropy?",
            ownerId = "uid_rag_1",
            chunks = listOf(chunk)
        )
        val reasoning = MultiDocumentReasoningEngine.synthesize(
            query = "second law entropy",
            subQueries = listOf("second law entropy"),
            matches = matches
        )
        val replyWithFakeAndReal = """
            Entropy increases in isolated systems [Source: Verified Thermodynamics Notes].
            Additionally, fake studies confirm teleportation [Source: Imaginary Journal of Alchemy 2099].
        """.trimIndent()

        val validation = MultiDocumentReasoningEngine.validateCitationsInReply(
            replyText = replyWithFakeAndReal,
            retrievedCitations = reasoning.structuredCitations
        )
        assertEquals(1, validation.validatedCitations.size)
        assertEquals("c_valid_1", validation.validatedCitations.first().chunkId)
        assertEquals(1, validation.rejectedFabricatedReferences.size)
        assertTrue(validation.rejectedFabricatedReferences.first().contains("Imaginary Journal"))
    }

    @Test
    fun `09 Insufficient evidence and KnowledgeGapAnalyzer build ResearchPlanner handoff without auto-downloading`() = runBlocking {
        val sparseChunks = listOf(
            makeChunk(
                chunkId = "c_ocean",
                docId = "doc_ocean",
                docTitle = "Marine Salinity Basics",
                sectionTitle = "Oceans",
                content = "Seawater contains approximately 3.5 percent dissolved salts."
            )
        )
        val (emptyMatches, _) = HybridRagEngine.searchHybrid(
            query = "Latest quantum error correction threshold experiments",
            ownerId = "uid_rag_1",
            chunks = sparseChunks
        )
        assertTrue(emptyMatches.isEmpty())

        val understanding = RagQueryUnderstander.understand(
            userMessage = "Latest quantum error correction threshold experiments",
            dialogueContext = DialogueContextTracker.analyze("Latest quantum error correction threshold experiments", emptyList()),
            recentMessages = emptyList()
        )
        assertTrue(understanding.isTimeSensitiveQuery)

        val reasoning = MultiDocumentReasoningEngine.synthesize(
            query = understanding.expandedQuery,
            subQueries = understanding.subQueries,
            matches = emptyMatches,
            isTimeSensitiveQuery = understanding.isTimeSensitiveQuery
        )
        assertEquals(EvidenceSufficiency.INSUFFICIENT_OR_EMPTY, reasoning.sufficiency)

        val gap = KnowledgeGapAnalyzer.analyze(
            originalQuery = "Latest quantum error correction threshold experiments",
            understanding = understanding,
            matches = emptyMatches,
            reasoningReport = reasoning,
            existingResearchPlan = null
        )
        assertEquals(KnowledgeGapType.TIME_SENSITIVE_LIVE_NEEDED, gap.gapType)
        assertTrue(gap.shouldSuggestIngestOrResearch)
        assertNotNull(gap.researchHandoffPlan)
        assertTrue(gap.affectedDomains.isNotEmpty())
        assertTrue(gap.recommendedSourceTypes.isNotEmpty())
        assertTrue(LiveConnectorRegistry.buildAdapterDescriptors(emptyList()).all { it.status == LiveFeedStatus.NOT_CONNECTED && !it.supportsAutoStorage })
    }

    @Test
    fun `10 Strict per-owner isolation prevents cross-user document and cache leakage`() = runBlocking {
        val ownerAChunk = makeChunk(
            chunkId = "c_secret_a",
            docId = "doc_a",
            ownerId = "uid_alpha",
            docTitle = "Alpha Confidential Notes",
            sectionTitle = "Project Orion",
            content = "Project Orion uses superconducting qubits operating at 15 millikelvin."
        )
        val ownerBChunk = makeChunk(
            chunkId = "c_pub_b",
            docId = "doc_b",
            ownerId = "uid_beta",
            docTitle = "Beta Gardening Guide",
            sectionTitle = "Tomatoes",
            content = "Tomatoes require six hours of direct sunlight and balanced nitrogen fertilizer."
        )
        SemanticKnowledgeRetriever.updateApprovedLibraryChunks("uid_alpha", listOf(ownerAChunk))
        SemanticKnowledgeRetriever.updateApprovedLibraryChunks("uid_beta", listOf(ownerBChunk))

        val (alphaResults, _) = SemanticKnowledgeRetriever.searchLibraryHybrid("superconducting qubits", ownerId = "uid_alpha")
        assertEquals(1, alphaResults.size)
        assertEquals("c_secret_a", alphaResults.first().chunk.chunkId)

        val (betaLeakCheck, _) = SemanticKnowledgeRetriever.searchLibraryHybrid("superconducting qubits", ownerId = "uid_beta")
        assertTrue("Owner B must never see Owner A chunks", betaLeakCheck.isEmpty())
    }

    @Test
    fun `11 Owner query cache accelerates repeat searches and invalidates cleanly on library update or clear`() = runBlocking {
        val chunk = makeChunk(
            chunkId = "c_cache_1",
            docId = "doc_cache",
            ownerId = "uid_cache",
            docTitle = "Solar Physics",
            sectionTitle = "Fusion",
            content = "Nuclear fusion inside the solar core converts hydrogen nuclei into helium."
        )
        SemanticKnowledgeRetriever.updateApprovedLibraryChunks("uid_cache", listOf(chunk))

        val (firstMatches, firstDiag) = SemanticKnowledgeRetriever.searchLibraryHybrid(
            query = "solar core hydrogen fusion",
            ownerId = "uid_cache"
        )
        assertFalse(firstDiag.usedCache)
        assertEquals(1, firstMatches.size)
        assertEquals(1, HybridRagEngine.getCacheEntryCountForOwner("uid_cache"))

        val (secondMatches, secondDiag) = SemanticKnowledgeRetriever.searchLibraryHybrid(
            query = "solar core hydrogen fusion",
            ownerId = "uid_cache"
        )
        assertTrue(secondDiag.usedCache)
        assertEquals(1, secondMatches.size)

        // Updating owner's library invalidates only that owner's cache
        SemanticKnowledgeRetriever.updateApprovedLibraryChunks("uid_cache", emptyList())
        assertEquals(0, HybridRagEngine.getCacheEntryCountForOwner("uid_cache"))
        val (thirdMatches, thirdDiag) = SemanticKnowledgeRetriever.searchLibraryHybrid(
            query = "solar core hydrogen fusion",
            ownerId = "uid_cache"
        )
        assertFalse(thirdDiag.usedCache)
        assertTrue(thirdMatches.isEmpty())
    }

    @Test
    fun `12 Coroutine cancellation is respected cleanly during Hybrid RAG and IR evaluation`() = runBlocking {
        val chunks = (1..20).map { i ->
            makeChunk(
                chunkId = "c_cancel_$i",
                docId = "doc_cancel_$i",
                docTitle = "Document $i",
                sectionTitle = "Section $i",
                content = "Electromagnetism combines electric and magnetic fields governed by Maxwell equations."
            )
        }
        val slowCancelledEmbedder = object : EmbeddingProvider {
            override val providerId: String = "slow_embedder"
            override val status: EmbeddingProviderStatus = EmbeddingProviderStatus.AVAILABLE_VERIFIED
            override val modelName: String = "slow"
            override val dimensions: Int = 2
            override val statusReason: String = "Test"
            override suspend fun embedQuery(text: String): FloatArray {
                delay(200L)
                return floatArrayOf(1f, 0f)
            }
            override suspend fun embedPassage(text: String): FloatArray = floatArrayOf(1f, 0f)
        }

        val deferred = async(start = CoroutineStart.UNDISPATCHED) {
            HybridRagEngine.searchHybrid(
                query = "Maxwell equations",
                ownerId = "uid_rag_1",
                chunks = chunks,
                embeddingProvider = slowCancelledEmbedder
            )
        }
        deferred.cancel(CancellationException("User stopped query"))
        val outcome = runCatching { deferred.await() }
        assertTrue(outcome.isFailure)
        assertTrue(outcome.exceptionOrNull() is CancellationException)
    }

    @Test
    fun `13 Real IR evaluation computes exact Precision Recall MRR NDCG and integrates with KnowledgeStudioManager`() = runBlocking {
        assertEquals(0.5, RagEvaluationEngine.computePrecisionAtK(listOf("a", "b"), setOf("a", "c"), 2), 0.001)
        assertEquals(0.5, RagEvaluationEngine.computeRecallAtK(listOf("a", "b"), setOf("a", "c"), 2), 0.001)
        assertEquals(0.5, RagEvaluationEngine.computeReciprocalRank(listOf("x", "a", "b"), setOf("a")), 0.001)
        assertTrue(RagEvaluationEngine.computeNdcgAtK(listOf("a", "b"), setOf("a", "b"), 2) > 0.99)

        val mgr = newManager(uid = "uid_eval_1")
        // Empty user library runs isolated diagnostic fixture while truthfully reporting approvedDocumentsCount = 0
        val emptyLibReport = mgr.runKnowledgeIntelligenceEvaluation()
        assertNotNull(emptyLibReport)
        assertEquals(0, emptyLibReport!!.approvedDocumentsCount)
        assertTrue(emptyLibReport.totalCases >= 4)
        assertTrue(emptyLibReport.precisionAtK > 0.0)
        assertTrue(emptyLibReport.crossLanguageRecall > 0.0)
        assertEquals(EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED, emptyLibReport.embeddingProviderStatus)

        // Now ingest & approve 2 real documents -> evaluation runs directly on user's approved corpus
        mgr.ingestBytes(
            bytes = "Photosynthesis converts sunlight, water, and CO2 inside chloroplasts to produce glucose and oxygen.".toByteArray(),
            fileName = "bio_photo.txt",
            metadata = DocumentImportMetadataInput(title = "Biology Photosynthesis", source = "Bio Notes", license = "CC-BY-4.0")
        )
        mgr.ingestBytes(
            bytes = "Bayes theorem updates prior beliefs into posterior probabilities when new empirical evidence is observed.".toByteArray(),
            fileName = "math_bayes.txt",
            metadata = DocumentImportMetadataInput(title = "Bayesian Inference", source = "Stats Notes", license = "CC-BY-4.0")
        )
        db.knowledgeStudioDao().getDocumentsForOwnerSync("uid_eval_1").forEach { doc ->
            assertTrue(mgr.approveDocument(doc.docId) is TrainingActionOutcome.Success)
        }

        val realReport = mgr.runKnowledgeIntelligenceEvaluation()
        assertNotNull(realReport)
        assertEquals(2, realReport!!.approvedDocumentsCount)
        assertTrue(realReport.citationCorrectnessRate >= 0.99)
    }

    @Test
    fun `14 Guest mode enforces read-only restrictions on RAG config update and IR evaluation`() = runBlocking {
        val guestFlow = MutableStateFlow<AuthState>(AuthState.Guest)
        val mgr = newManager(authFlow = guestFlow)

        val updateRes = mgr.updateRagConfig(RagRetrievalConfig(topK = 8))
        assertTrue(updateRes is TrainingActionOutcome.Denied)

        val evalRes = mgr.runKnowledgeIntelligenceEvaluation()
        assertNull(evalRes)
        val emittedState = kotlinx.coroutines.withTimeout(2000L) {
            mgr.uiState.first { !it.lastBanner.isNullOrBlank() }
        }
        assertTrue(emittedState.lastBanner!!.contains("Guest mode is read-only", ignoreCase = true))
        val auditEvents = db.trainingLabDao().getAllAuditEventsSync().filter { it.actorUid == "local_user" }
        assertTrue(auditEvents.any { it.outcome == com.example.domain.training.AuditOutcome.DENIED.name })
    }

    @Test
    fun `15 ConversationEngine end-to-end getResponse and streamResponse ground in library cite real sources and reject ungrounded fakes`() = runBlocking {
        val chunks = listOf(
            makeChunk(
                chunkId = "c_crispr_1",
                docId = "doc_crispr",
                ownerId = "uid_ce_1",
                docTitle = "Genome Engineering Manual",
                sectionTitle = "CRISPR-Cas9 Mechanism",
                content = "CRISPR-Cas9 uses a programmable guide RNA (gRNA) to direct the Cas9 endonuclease to cleave target DNA sequences cleanly.",
                mappedDomain = KnowledgeDomain.CHEMISTRY_BIOLOGY,
                sourceLabel = "Molecular Bio Review",
                author = "Dr. J. Doudna Lab",
                pubDate = "2024"
            )
        )
        SemanticKnowledgeRetriever.updateApprovedLibraryChunks("uid_ce_1", chunks)

        val engine = ConversationEngine(GeminiApiService(), app)
        var callbackDiagnostics: RetrievalDiagnosticsSummary? = null
        var callbackReasoning: KnowledgeReasoningReport? = null
        engine.onKnowledgeIntelligenceTurn = { diag, reasoning, _ ->
            callbackDiagnostics = diag
            callbackReasoning = reasoning
        }

        val profile = UserProfile(
            ownerId = "uid_ce_1",
            userName = "Aarav",
            primaryLanguage = "English"
        )
        val resp = engine.getResponse(
            userMessage = "How does CRISPR-Cas9 target DNA sequences?",
            profile = profile,
            personality = PersonalityProfile.Default,
            memories = emptyList(),
            recentMessages = emptyList()
        )
        assertFalse(resp.isLiveGemini)
        assertTrue(resp.replyText.contains("guide RNA", ignoreCase = true))
        assertTrue(resp.structuredKnowledgeCitations.isNotEmpty())
        assertEquals("c_crispr_1", resp.structuredKnowledgeCitations.first().chunkId)
        assertTrue(resp.diagnostic.knowledgeCitations.isNotEmpty())
        assertNotNull(callbackDiagnostics)
        assertNotNull(callbackReasoning)

        // Streaming flow preserves identical Phase 26 knowledge citations and reasoning
        val streamEvents = engine.streamResponse(
            userMessage = "How does CRISPR-Cas9 target DNA sequences?",
            profile = profile,
            personality = PersonalityProfile.Default,
            memories = emptyList(),
            recentMessages = emptyList()
        ).toList()
        val completed = streamEvents.filterIsInstance<ConversationStreamEvent.Completed>().firstOrNull()
        assertNotNull(completed)
        assertTrue(completed!!.response.structuredKnowledgeCitations.isNotEmpty())
        assertTrue(completed.response.diagnostic.knowledgeCitations.isNotEmpty())

        // Verify SafeDiagnostics reflects Phase 26 RAG status cleanly
        val safeDiag = SafeDiagnosticsCollector.collect(
            context = app,
            profile = profile,
            authState = AuthState.SignedIn("uid_ce_1", "aarav@example.com", "Aarav"),
            syncSummary = SyncStatusSummary(),
            syncConflictCount = 0,
            isNetworkOnline = true,
            speechState = SpeechRecognitionState.Idle,
            wakeStatus = WakeServiceStatus.DISABLED,
            pendingRemindersCount = 0,
            activeTimersCount = 0,
            lastErrorCategory = "NONE",
            lastErrorTimestampMillis = null
        )
        assertEquals(EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED.name, safeDiag.ragEmbeddingStatus)
        assertEquals(1, safeDiag.ragApprovedLibraryChunksCount)
        assertTrue(safeDiag.formatHumanReadableReport().contains("[Knowledge Intelligence & RAG]"))
    }

    @Test
    fun `16 TrainingLabScreen RAG Intelligence tab displays honest embedding status Guest lock and Signed-In evaluation`() {
        val vm = YuzinViewModel(app).also { createdViewModels.add(it) }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                TrainingLabScreen(viewModel = vm, onBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("training_tab_intelligence").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("rag_embedding_status_card").assertIsDisplayed()
        composeRule.onNodeWithTag("rag_config_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("rag_run_eval_btn").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("rag_connectors_card").performScrollTo().assertIsDisplayed()

        // Sign in -> Evaluation button enables and displays real Precision/Recall/MRR metrics
        runBlocking {
            val authField = vm.authManager.javaClass.getDeclaredField("_authState").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val flow = authField.get(vm.authManager) as MutableStateFlow<AuthState>
            flow.value = AuthState.SignedIn(uid = "uid_ui_rag", email = "ragui@example.com", displayName = "RAG UI User")
            delay(80L)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("rag_run_eval_btn").performScrollTo().assertIsEnabled().performClick()
        composeRule.waitUntil(timeoutMillis = 5000L) {
            composeRule.onAllNodesWithText("Precision@", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("rag_eval_card").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Precision@", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithText("Recall@", substring = true).fetchSemanticsNodes().isNotEmpty())
    }
}
