package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.AuthState
import com.example.data.model.ConversationMessage
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.AiTaskCategory
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.ConversationGear
import com.example.domain.ai.ConversationStreamEvent
import com.example.domain.ai.DialogueContextTracker
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.PersonalityPromptBuilder
import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.proactive.ProactiveManager
import com.example.domain.training.DatasetFormat
import com.example.domain.training.DatasetRecord
import com.example.domain.training.DatasetType
import com.example.domain.training.DatasetLifecycleStatus
import com.example.domain.training.PrivacyClassification
import com.example.domain.training.behaviour.*
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.TrainingLabScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.AppCheckRuntimeStatus
import com.example.util.AppCheckStatusTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase27BehaviourTrainingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private val createdViewModels = mutableListOf<YuzinViewModel>()
    private val createdManagers = mutableListOf<BehaviourTrainingManager>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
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
                AppDatabase.MIGRATION_14_15,
                AppDatabase.MIGRATION_15_16
            )
            .allowMainThreadQueries()
            .build()
        installDatabaseSingleton(db)
        ProactiveManager.clearDeliveredCacheForTest()
        SemanticKnowledgeRetriever.clearApprovedLibraryChunks()
        AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus()
    }

    @After
    fun tearDown() {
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
        Thread.sleep(40L)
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
        uid: String = "uid_bh_1",
        email: String = "bh1@example.com",
        authFlow: MutableStateFlow<AuthState> = MutableStateFlow(
            AuthState.SignedIn(uid = uid, email = email, displayName = "Behaviour Owner")
        )
    ): BehaviourTrainingManager {
        return BehaviourTrainingManager(
            dao = db.behaviourTrainingDao(),
            trainingLabDao = db.trainingLabDao(),
            authStateFlow = authFlow
        ).also { createdManagers.add(it) }
    }

    @Test
    fun `01 Conversation feedback saves issue tags separately without auto-entering training datasets`() = runBlocking {
        val mgr = newManager(uid = "uid_fb_1")

        val res = mgr.submitConversationFeedback(
            sessionId = "sess_1",
            messageId = 101L,
            messageTimestamp = 1700000001000L,
            userPrompt = "Explain photosynthesis in Hinglish",
            assistantReply = "Photosynthesis ek process hai jisme plants sunlight use karte hain.",
            rating = FeedbackRating.NEGATIVE,
            reasons = setOf(FeedbackIssueType.INCOMPLETE_ANSWER, FeedbackIssueType.POOR_TONE),
            userCorrection = "Photosynthesis woh process hai jisme chlorophyll aur sunlight ki help se plants CO2 aur water ko glucose mein convert karte hain.",
            writtenNote = "Answer accurate hai par thoda incomplete tha",
            language = "Hinglish",
            taskCategory = "SCIENCE_AND_TECH"
        )
        assertTrue(res.success)

        val feedbackList = db.behaviourTrainingDao().getFeedbackForOwnerSync("uid_fb_1").map { it.toDomain() }
        assertEquals(1, feedbackList.size)
        val fb = feedbackList.first()
        assertFalse(fb.optedInForTraining)
        assertNull(fb.promotedExampleId)
        assertEquals(FeedbackRating.NEGATIVE, fb.rating)
        assertTrue(FeedbackIssueType.INCOMPLETE_ANSWER in fb.reasons)
        assertTrue(FeedbackIssueType.POOR_TONE in fb.reasons)
        // Feedback must NOT create a behaviour example automatically
        assertTrue(db.behaviourTrainingDao().getExamplesForOwnerSync("uid_fb_1").isEmpty())

        // Delete feedback cleans it cleanly
        val delRes = mgr.deleteFeedback(fb.feedbackId)
        assertTrue(delRes.success)
        assertTrue(db.behaviourTrainingDao().getFeedbackForOwnerSync("uid_fb_1").isEmpty())
    }

    @Test
    fun `02 Privacy consent gates private feedback promotion and Guest mode is strictly excluded`() = runBlocking {
        val authFlow = MutableStateFlow<AuthState>(
            AuthState.SignedIn("uid_priv_1", "priv@example.com", "Priv User")
        )
        val mgr = newManager(authFlow = authFlow)

        val fbRes = mgr.submitConversationFeedback(
            sessionId = "sess_p",
            messageId = 201L,
            messageTimestamp = 1700000002000L,
            userPrompt = "Why am I tired today?",
            assistantReply = "Maybe you need a short break and water.",
            rating = FeedbackRating.POSITIVE
        )
        val fbId = fbRes.affectedId!!

        // Attempting promotion without global consent + explicit confirmation must fail
        val denied1 = mgr.promoteFeedbackToDraftExample(fbId, explicitUserOptInConfirmed = false)
        assertFalse(denied1.success)
        val denied2 = mgr.promoteFeedbackToDraftExample(fbId, explicitUserOptInConfirmed = true)
        assertFalse(denied2.success)

        // Enable private conversation opt-in setting and pass explicit confirmation -> succeeds as PENDING_REVIEW
        val consentRes = mgr.updatePrivacyConsentSettings(
            BehaviourConsentSettings(ownerId = "uid_priv_1", allowPrivateConversationTrainingOptIn = true)
        )
        assertTrue(consentRes.success)
        val promoted = mgr.promoteFeedbackToDraftExample(fbId, explicitUserOptInConfirmed = true)
        assertTrue(promoted.success)

        val examples = db.behaviourTrainingDao().getExamplesForOwnerSync("uid_priv_1").map { it.toDomain() }
        assertEquals(1, examples.size)
        assertEquals(BehaviourReviewStatus.PENDING_REVIEW, examples.first().reviewStatus)
        assertTrue(examples.first().explicitConsentConfirmed)

        // Switch to Guest mode -> all dataset mutations & exports are strictly blocked
        authFlow.value = AuthState.Guest
        delay(60L)
        assertFalse(mgr.createBehaviourExample("Hi", "Hello friend, how is your day?").success)
        assertFalse(mgr.approveExample(examples.first().exampleId).success)
        assertFalse(mgr.exportApprovedBehaviourDataset(BehaviourExportFormat.SFT_JSONL).success)
        assertTrue(mgr.getApprovedExamplesForRuntime("local_user").isEmpty())
    }

    @Test
    fun `03 Behaviour example curation supports create edit approve reject delete and PII redaction`() = runBlocking {
        val mgr = newManager(uid = "uid_cur_1")

        val created = mgr.createBehaviourExample(
            userInstruction = "My email is test.user@example.com and phone +91-9876543210, explain coroutines clearly",
            assistantResponse = "Certainly! As an AI language model I will help.",
            preferredCorrectedResponse = "Coroutines in Kotlin are lightweight suspendable computations sharing threads cleanly via api_key=AIzaDummySecretToken123456.",
            languageHint = "English",
            behaviourCategory = BehaviourCategory.CLARITY_AND_EXPLANATION,
            expectedCharacteristics = listOf("Direct", "No boilerplate", "Accurate"),
            qualityNotes = "Replaces AI boilerplate with crisp Kotlin explanation"
        )
        assertTrue(created.success)
        val exId = created.affectedId!!
        val saved = db.behaviourTrainingDao().getExampleByIdForOwner(exId, "uid_cur_1")!!.toDomain()

        // PII/secrets must be automatically redacted
        assertTrue(saved.piiRedacted)
        assertFalse(saved.userInstruction.contains("test.user@example.com"))
        assertFalse(saved.preferredCorrectedResponse.contains("AIzaDummySecretToken123456"))
        assertEquals(BehaviourReviewStatus.PENDING_REVIEW, saved.reviewStatus)

        // Edit moves it back to Pending Review and updates fields
        val edited = mgr.updateBehaviourExample(
            exampleId = exId,
            userInstruction = "Explain Kotlin coroutines cleanly",
            preferredCorrectedResponse = "Coroutines let Kotlin code suspend cleanly without blocking threads, using structured concurrency.",
            behaviourCategory = BehaviourCategory.REASONING_STEP_BY_STEP,
            languageHint = "English",
            expectedCharacteristics = listOf("Concise", "Accurate"),
            qualityNotes = "Verified clean prompt"
        )
        assertTrue(edited.success)

        // Approve makes it export-eligible
        val approved = mgr.approveExample(exId)
        assertTrue(approved.success)
        val afterApprove = db.behaviourTrainingDao().getExampleByIdForOwner(exId, "uid_cur_1")!!.toDomain()
        assertEquals(BehaviourReviewStatus.APPROVED, afterApprove.reviewStatus)
        assertTrue(afterApprove.exportEligible)

        // Reject removes export eligibility
        assertTrue(mgr.rejectExample(exId, "Needs better Hindi balance").success)
        val afterReject = db.behaviourTrainingDao().getExampleByIdForOwner(exId, "uid_cur_1")!!.toDomain()
        assertEquals(BehaviourReviewStatus.REJECTED, afterReject.reviewStatus)
        assertFalse(afterReject.exportEligible)

        // Delete removes example completely
        assertTrue(mgr.deleteExample(exId).success)
        assertNull(db.behaviourTrainingDao().getExampleByIdForOwner(exId, "uid_cur_1"))
    }

    @Test
    fun `04 Dataset versioning schema-mixing guard duplicate detection and health report work accurately`() = runBlocking {
        val mgr = newManager(uid = "uid_ds_1")
        val dsRes = mgr.createOrBumpDatasetVersion(
            name = "Yuzin Bilingual Tone",
            description = "Curated EN/HI/Hinglish replies",
            version = "1.2.0",
            targetMethod = BehaviourTargetMethod.QLORA
        )
        assertTrue(dsRes.success)
        val datasetId = dsRes.affectedId!!

        // Schema-mixing protection against Knowledge RAG Corpus
        val ragDataset = DatasetRecord(
            id = "ds_rag_ext",
            name = "Physics Textbook Corpus",
            description = "RAG chunks",
            ownerId = "uid_ds_1",
            subject = "Physics",
            domain = "Science",
            datasetType = DatasetType.RAG_CORPUS,
            language = "English",
            source = "Manual upload",
            provenance = "Test",
            license = "CC-BY-4.0",
            fileFormat = DatasetFormat.TXT,
            storageReference = "ref",
            fileSizeBytes = 100L,
            recordCount = 1,
            version = "1.0.0",
            checksumSha256 = "abcdef1234567890abcdef1234567890",
            privacyClassification = PrivacyClassification.PUBLIC_OPEN,
            validationStatus = "VALID",
            lifecycleStatus = DatasetLifecycleStatus.APPROVED,
            createdAt = 1L,
            updatedAt = 1L
        )
        val mixCheck = mgr.validateAgainstExternalKnowledgeDataset(datasetId, ragDataset)
        assertFalse(mixCheck.success)
        assertTrue(mixCheck.message.contains("Cannot mix knowledge-document", ignoreCase = true))

        // Duplicate detection
        val ex1 = mgr.createBehaviourExample(
            userInstruction = "Explain Newton second law of motion",
            assistantResponse = "Force equals mass times acceleration in classical mechanics.",
            preferredCorrectedResponse = "Newton's second law states that Force equals mass multiplied by acceleration (F = ma).",
            datasetId = datasetId
        )
        val ex2 = mgr.createBehaviourExample(
            userInstruction = "Explain Newton second law of motion please",
            assistantResponse = "Force equals mass times acceleration in classical mechanics.",
            preferredCorrectedResponse = "Newton's second law states that Force equals mass multiplied by acceleration (F = ma).",
            datasetId = datasetId
        )
        assertTrue(ex1.success && ex2.success)
        val secondSaved = db.behaviourTrainingDao().getExampleByIdForOwner(ex2.affectedId!!, "uid_ds_1")!!.toDomain()
        assertEquals(ex1.affectedId, secondSaved.duplicateOfExampleId)
        assertTrue(secondSaved.duplicateSimilarity >= BehaviourExampleCuratorAndExporter.DUPLICATE_SIMILARITY_THRESHOLD)

        val state = mgr.uiState.first { it.examples.size == 2 }
        assertTrue(state.healthReport.duplicateFlaggedCount >= 1)
        assertEquals(TrainingReadinessStatus.INSUFFICIENT_APPROVED_EXAMPLES, state.healthReport.readinessStatus)
        assertEquals(TrainingReadinessStatus.TRAINING_PROVIDER_NOT_CONFIGURED, state.healthReport.fineTuningExecutionStatus)
    }

    @Test
    fun `05 Multilingual classification preserves scientific terms and DialogueContext avoids permanent memory pollution`() = runBlocking {
        assertEquals("Hindi", BehaviourExampleCuratorAndExporter.detectLanguageLabel("क्वांटम कंप्यूटिंग क्या है?"))
        assertEquals("Hinglish", BehaviourExampleCuratorAndExporter.detectLanguageLabel("Arre yaar ye database query optimize kaise karein?"))
        assertEquals("English", BehaviourExampleCuratorAndExporter.detectLanguageLabel("Explain gradient descent"))

        assertTrue(
            BehaviourExampleCuratorAndExporter.preservesScientificOrTechnicalTerms(
                "Explain photosynthesis and equation balance in Hinglish",
                "Yaar photosynthesis mein plants chlorophyll use karke CO2 aur water ki equation balance karte hain."
            )
        )

        val recent = listOf(
            ConversationMessage(id = 1, sessionId = "s", sender = "user", text = "Explain algorithms in Hinglish"),
            ConversationMessage(id = 2, sessionId = "s", sender = "yuzin", text = "Algorithms step-by-step instructions hote hain...")
        )
        val ctx = DialogueContextTracker.analyze("Iske fayde batao", recentMessages = recent, profileLanguage = "English")
        assertEquals("Hinglish", ctx.effectiveLanguage)
        // Ephemeral dialogue context tracking must not write anything into permanent Room memories table
        assertTrue(db.memoryDao().getMemoriesForOwnerSync("uid_ds_1").isEmpty())
    }

    @Test
    fun `06 All 6 JSONL export formats include only approved eligible examples and exclude rejected or PII items`() = runBlocking {
        val mgr = newManager(uid = "uid_exp_1")
        val dsId = mgr.createOrBumpDatasetVersion("Export Suite", "Multilingual", "1.0.0").affectedId!!

        // Approved example with distinct preferredCorrectedResponse for DPO pair export
        val idApproved = mgr.createBehaviourExample(
            userInstruction = "Yaar coroutine aur thread mein difference batao",
            assistantResponse = "Certainly! As an AI language model I would be happy to tell you that coroutines are threads.",
            preferredCorrectedResponse = "Simple shabdon mein: thread OS resource hota hai (heavyweight), jabki Kotlin coroutine lightweight suspendable task hai jo shared thread pool par chal sakta hai.",
            languageHint = "Hinglish",
            behaviourCategory = BehaviourCategory.HINGLISH_NATURALNESS,
            expectedCharacteristics = listOf("Hinglish natural", "Technical terms preserved"),
            datasetId = dsId
        ).affectedId!!
        assertTrue(mgr.approveExample(idApproved).success)

        // Rejected example must NEVER appear in export
        val idRejected = mgr.createBehaviourExample(
            userInstruction = "Give a short answer on TCP",
            assistantResponse = "Long rambling essay",
            preferredCorrectedResponse = "TCP guarantees ordered, reliable packet delivery via a 3-way handshake.",
            datasetId = dsId
        ).affectedId!!
        assertTrue(mgr.rejectExample(idRejected).success)

        // Pending example must NEVER appear in export
        mgr.createBehaviourExample(
            userInstruction = "What is entropy?",
            assistantResponse = "Entropy measures disorder.",
            preferredCorrectedResponse = "Entropy quantifies the number of microscopic states consistent with a macroscopic state.",
            datasetId = dsId
        )

        BehaviourExportFormat.entries.forEach { fmt ->
            val res = mgr.exportApprovedBehaviourDataset(fmt, dsId)
            assertTrue("Expected export success for ${fmt.name}: ${res.message}", res.success)
            val bundle = mgr.uiState.value.latestExportBundle!!
            assertEquals(1, bundle.recordCount)
            assertTrue(bundle.skippedCount >= 2)
            assertTrue(bundle.checksumSha256.length == 64)
            val json = JSONObject(bundle.payloadJsonl.lines().first())
            assertEquals(idApproved, json.getString("id"))
        }
    }

    @Test
    fun `07 Strict per-owner data isolation prevents cross-user reads mutations or exports`() = runBlocking {
        val mgr1 = newManager(uid = "uid_owner_A", email = "a@example.com")
        val exRes = mgr1.createBehaviourExample(
            userInstruction = "How do I say good morning warmly?",
            assistantResponse = "Good morning.",
            preferredCorrectedResponse = "Good morning! Hope your day starts smoothly—what are we tackling first?"
        )
        assertTrue(exRes.success)
        assertTrue(mgr1.approveExample(exRes.affectedId!!).success)

        val mgr2 = newManager(uid = "uid_owner_B", email = "b@example.com")
        val approveCross = mgr2.approveExample(exRes.affectedId!!)
        assertFalse(approveCross.success)
        assertTrue(mgr2.getApprovedExamplesForRuntime("uid_owner_A").isEmpty())
        assertTrue(db.behaviourTrainingDao().getExamplesForOwnerSync("uid_owner_B").isEmpty())
        assertFalse(mgr2.exportApprovedBehaviourDataset(BehaviourExportFormat.SFT_JSONL).success)
    }

    @Test
    fun `08 Room MIGRATION_15_16 creates all 4 Phase 27 tables cleanly and preserves v15 data`() {
        val dbFile = File(app.cacheDir, "test_v15_to_v16_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(app)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(15) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS user_notes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, content TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, ownerId TEXT NOT NULL DEFAULT 'local_user', cloudId TEXT NOT NULL DEFAULT '', syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY', isDeleted INTEGER NOT NULL DEFAULT 0, updatedByDeviceId TEXT NOT NULL DEFAULT '')")
                        db.execSQL("INSERT INTO user_notes (title, content, createdAt, updatedAt) VALUES ('KeepMe', 'Intact across v16 upgrade', 100, 100)")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        val sqlDb = helper.writableDatabase
        AppDatabase.MIGRATION_15_16.migrate(sqlDb)

        val tables = mutableSetOf<String>()
        sqlDb.query("SELECT name FROM sqlite_master WHERE type='table'").use { c ->
            while (c.moveToNext()) tables.add(c.getString(0))
        }
        assertTrue("conversation_feedback" in tables)
        assertTrue("behaviour_examples" in tables)
        assertTrue("behaviour_datasets" in tables)
        assertTrue("behaviour_privacy_consent" in tables)

        sqlDb.query("SELECT title FROM user_notes").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("KeepMe", c.getString(0))
        }
        sqlDb.close()
        helper.close()
        dbFile.delete()
    }

    @Test
    fun `09 ConversationEngine injects max 2 approved examples respects RAG precedence and distress boundaries`() = runBlocking {
        val mgr = newManager(uid = "uid_ce_bh")
        val ids = (1..4).map { idx ->
            val id = mgr.createBehaviourExample(
                userInstruction = "Explain quantum computing concept #$idx cleanly",
                assistantResponse = "Basic draft $idx",
                preferredCorrectedResponse = "Quantum computing uses qubits in superposition to evaluate parallel state amplitudes cleanly #$idx.",
                languageHint = "English",
                behaviourCategory = BehaviourCategory.CLARITY_AND_EXPLANATION,
                expectedCharacteristics = listOf("Direct", "Accurate")
            ).affectedId!!
            assertTrue(mgr.approveExample(id).success)
            id
        }
        assertEquals(4, ids.size)

        val engine = ConversationEngine(GeminiApiService(), app).apply {
            approvedBehaviourExamplesProvider = { owner -> mgr.getApprovedExamplesForRuntime(owner) }
        }

        // 1. Bounded selection checks max 2 examples even when 4 approved exist
        val selection = PersonalityBehaviourFramework.selectRelevantBehaviourDirectivesAndExamples(
            approvedExamples = mgr.getApprovedExamplesForRuntime("uid_ce_bh"),
            ownerId = "uid_ce_bh",
            userMessage = "Explain quantum computing superposition",
            effectiveLanguage = "English",
            gear = ConversationGear.ASSISTANT,
            taskCategory = AiTaskCategory.GENERAL_KNOWLEDGE,
            dialogueContext = null,
            isDistress = false,
            spokenOnlyMode = false
        )
        assertTrue(selection.selectedExamples.size <= PersonalityBehaviourFramework.MAX_PROMPT_EXAMPLES)
        assertTrue(selection.promptDirective.contains("Approved Style Calibration Cues"))

        // 2. Distress suspends humour & style cue examples cleanly
        val distressPrompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = UserProfile(ownerId = "uid_ce_bh"),
            personality = PersonalityProfile.Default,
            memories = emptyList(),
            isDistress = true,
            userMessage = "I feel hopeless and overwhelmed",
            behaviourGuidanceDirective = PersonalityBehaviourFramework.selectRelevantBehaviourDirectivesAndExamples(
                approvedExamples = mgr.getApprovedExamplesForRuntime("uid_ce_bh"),
                ownerId = "uid_ce_bh",
                userMessage = "I feel hopeless",
                effectiveLanguage = "English",
                gear = ConversationGear.FRIEND,
                taskCategory = AiTaskCategory.CASUAL_CHAT,
                dialogueContext = null,
                isDistress = true,
                spokenOnlyMode = false
            ).promptDirective
        )
        assertTrue(distressPrompt.contains("CRITICAL DISTRESS CONTEXT DETECTED"))
        assertFalse(distressPrompt.contains("Approved Style Calibration Cues"))

        // 3. Knowledge Library RAG citations still ground ConversationEngine getResponse & streamResponse seamlessly
        SemanticKnowledgeRetriever.updateApprovedLibraryChunks(
            "uid_ce_bh",
            listOf(
                SemanticKnowledgeRetriever.LibraryIndexedChunk(
                    chunkId = "c_q_1",
                    docId = "doc_q",
                    ownerId = "uid_ce_bh",
                    sectionTitle = "Superposition",
                    content = "Quantum computers store information in qubits capable of coherent superposition and entanglement.",
                    contentHashSha256 = "hash_q_1",
                    domainTitle = KnowledgeDomain.SCIENCE_PHYSICS.title,
                    mappedDomain = KnowledgeDomain.SCIENCE_PHYSICS,
                    language = "English",
                    sourceLabel = "Physics Dept Notes",
                    documentTitle = "Quantum Primer"
                )
            )
        )
        val resp = engine.getResponse(
            userMessage = "How does quantum superposition work?",
            profile = UserProfile(ownerId = "uid_ce_bh"),
            personality = PersonalityProfile.Default,
            memories = emptyList(),
            recentMessages = emptyList()
        )
        assertTrue(resp.structuredKnowledgeCitations.isNotEmpty())
        assertTrue(resp.replyText.contains("qubits", ignoreCase = true))

        val streamCompleted = engine.streamResponse(
            userMessage = "How does quantum superposition work?",
            profile = UserProfile(ownerId = "uid_ce_bh"),
            personality = PersonalityProfile.Default,
            memories = emptyList(),
            recentMessages = emptyList()
        ).toList().filterIsInstance<ConversationStreamEvent.Completed>().firstOrNull()
        assertNotNull(streamCompleted)
        assertTrue(streamCompleted!!.response.structuredKnowledgeCitations.isNotEmpty())
    }

    private fun drainMain(advanceMs: Long = 0L) {
        if (advanceMs > 0L) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(advanceMs))
        } else {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun waitForCondition(
        timeoutMs: Long = 6000L,
        message: () -> String = { "Condition timed out after ${timeoutMs}ms" },
        condition: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            drainMain(50L)
            if (condition()) return
            Thread.sleep(20L)
        }
        drainMain(50L)
        assertTrue(message(), condition())
    }

    @Test
    fun `10 TrainingLabScreen Behaviour tab shows Guest restrictions and enables signed-in export and review`() {
        val vm = YuzinViewModel(app).also { createdViewModels.add(it) }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                TrainingLabScreen(viewModel = vm, onBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("training_tab_behaviour").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("behaviour_guest_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("behaviour_readiness_status").assertIsDisplayed()

        // Examples tab -> New Example disabled in Guest mode
        composeRule.onNodeWithTag("behaviour_subtab_examples").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("create_behaviour_example_btn").performScrollTo().assertIsNotEnabled()

        // Sign in -> controls unlock cleanly
        val authField = vm.authManager.javaClass.getDeclaredField("_authState").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val flow = authField.get(vm.authManager) as MutableStateFlow<AuthState>
        flow.value = AuthState.SignedIn("uid_ui_bh", "ui_bh@example.com", "UI Tester")
        waitForCondition { !vm.behaviourTrainingState.value.isGuestMode && vm.behaviourTrainingState.value.activeOwnerId == "uid_ui_bh" }

        vm.createBehaviourExample(
            userInstruction = "Explain HTTP status 404 concisely",
            assistantResponse = "404 means not found.",
            preferredCorrectedResponse = "HTTP 404 Not Found means the server reached your request, but no resource exists at that URL.",
            languageHint = "English",
            behaviourCategory = BehaviourCategory.SHORT_DIRECT_ANSWER
        )
        waitForCondition(
            message = {
                val st = vm.behaviourTrainingState.value
                "Timed out waiting for created example: count=${st.examples.size}, guest=${st.isGuestMode}, owner=${st.activeOwnerId}, banner=${st.lastBanner}"
            }
        ) {
            vm.behaviourTrainingState.value.examples.isNotEmpty()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("create_behaviour_example_btn").performScrollTo().assertIsEnabled()
        val exampleId = vm.behaviourTrainingState.value.examples.first().exampleId
        composeRule.onNodeWithTag("approve_example_$exampleId").performScrollTo().performClick()
        waitForCondition(
            message = {
                val st = vm.behaviourTrainingState.value
                "Timed out waiting for approvedCount==1: approved=${st.healthReport.approvedCount}, statuses=${st.examples.map { it.exampleId to it.reviewStatus }}, banner=${st.lastBanner}, err=${st.isLastBannerError}"
            }
        ) {
            vm.behaviourTrainingState.value.healthReport.approvedCount == 1
        }
        composeRule.waitForIdle()

        // Export subtab -> generate JSONL & verify preview
        composeRule.onNodeWithTag("behaviour_subtab_export").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_behaviour_jsonl_btn").performScrollTo().performClick()
        waitForCondition(
            message = {
                val st = vm.behaviourTrainingState.value
                "Timed out waiting for export preview: bundle=${st.latestExportBundle?.recordCount}, banner=${st.lastBanner}"
            }
        ) {
            composeRule.onAllNodesWithText("1 exported", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("behaviour_export_preview").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `11 ChatScreen assistant bubble displays feedback buttons and stores structured negative feedback locally`() {
        val vm = YuzinViewModel(app).also { createdViewModels.add(it) }
        waitForCondition { vm.currentSessionId.value.isNotBlank() }
        val sid = vm.currentSessionId.value
        runBlocking {
            db.conversationDao().insertMessage(
                ConversationMessage(
                    sessionId = sid,
                    ownerId = "local_user",
                    sender = "user",
                    text = "Explain RAM vs ROM",
                    timestamp = 1700000000000L
                )
            )
            db.conversationDao().insertMessage(
                ConversationMessage(
                    sessionId = sid,
                    ownerId = "local_user",
                    sender = "yuzin",
                    text = "RAM is volatile working memory while ROM is non-volatile firmware storage.",
                    timestamp = 1700000005000L,
                    isLiveGemini = true
                )
            )
        }
        waitForCondition(
            message = { "Timed out waiting for inserted yuzin message in sid=$sid (msgs=${vm.messages.value.size})" }
        ) {
            vm.messages.value.any { it.sender == "yuzin" }
        }
        val assistantMsgId = vm.messages.value.first { it.sender == "yuzin" }.id

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                ChatScreen(
                    viewModel = vm,
                    onNavigateToMemories = {},
                    onNavigateToPersonality = {},
                    onNavigateToVoice = {},
                    onNavigateToHistory = {},
                    onNavigateToPrivacy = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("feedback_pos_$assistantMsgId").assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_neg_$assistantMsgId").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("feedback_reason_INCOMPLETE_ANSWER").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_note_input").performTextInput("Needs a real-world analogy")
        composeRule.onNodeWithTag("feedback_submit_btn").performClick()

        waitForCondition(
            message = {
                val st = vm.behaviourTrainingState.value
                "Timed out waiting for feedback for msg=$assistantMsgId: count=${st.feedbackList.size}, banner=${st.lastBanner}, err=${st.isLastBannerError}"
            }
        ) {
            vm.behaviourTrainingState.value.feedbackList.any { it.messageId == assistantMsgId }
        }
        val recorded = vm.behaviourTrainingState.value.feedbackList.first { it.messageId == assistantMsgId }
        assertEquals(FeedbackRating.NEGATIVE, recorded.rating)
        assertTrue(FeedbackIssueType.INCOMPLETE_ANSWER in recorded.reasons)
        assertFalse(recorded.optedInForTraining)
    }
}
