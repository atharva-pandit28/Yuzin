package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ConversationPreferencesStore
import com.example.domain.orchestration.ProviderRuntimeState
import com.example.domain.teachercouncil.CandidateQualityStatus
import com.example.domain.teachercouncil.DatasetCurationCategory
import com.example.domain.teachercouncil.ModelPromotionState
import com.example.domain.teachercouncil.SchedulerRunState
import com.example.domain.teachercouncil.TeacherCouncilCoordinator
import com.example.domain.teachercouncil.TeacherCouncilEvaluationAdapter
import com.example.ui.screens.settings.AdvancedStudioScreen
import com.example.ui.screens.studio.StudioSection
import com.example.ui.screens.studio.StudioTeacherCouncilContent
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase38TeacherCouncilTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        clearAppDatabaseSingleton()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        installDatabaseSingletonForTests(db)
        runBlocking {
            ConversationPreferencesStore.getInstance(app).clearAllForTest()
        }
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { vm ->
            try {
                vm.cancelForTest()
                androidx.lifecycle.ViewModel::class.java.getDeclaredMethod("onCleared").apply {
                    isAccessible = true
                }.invoke(vm)
                vm.cloudSyncEngine.shutdown()
                vm.speechService.shutdown()
                vm.ttsService.shutdown()
            } catch (_: Exception) {
            }
        }
        createdViewModels.clear()
        runBlocking {
            ConversationPreferencesStore.getInstance(app).clearAllForTest()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(40L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        db.close()
        clearAppDatabaseSingleton()
        FirebaseApp.getApps(app).toList().forEach {
            try {
                it.delete()
            } catch (_: Exception) {
            }
        }
    }

    private fun installDatabaseSingletonForTests(instance: AppDatabase) {
        val field = AppDatabase::class.java.getDeclaredField("INSTANCE")
        field.isAccessible = true
        field.set(null, instance)
    }

    private fun clearAppDatabaseSingleton() {
        val field = AppDatabase::class.java.getDeclaredField("INSTANCE")
        field.isAccessible = true
        field.set(null, null)
    }

    @Test
    fun truthful_not_configured_teachers_gemini_lock_and_room_v16_preserved() {
        assertEquals(5, StudioSection.entries.size)
        assertEquals(16, db.openHelper.readableDatabase.version)

        val coordinator = TeacherCouncilCoordinator()
        val snap = coordinator.diagnostics.value
        assertEquals("gemini", snap.productionChatProvider)
        assertFalse(snap.automaticSwitchingAllowed)
        assertTrue(snap.autoPromotionDisabled)
        assertTrue(snap.privateConversationsExcludedByDefault)
        assertTrue(snap.teachers.all { it.runtimeState == ProviderRuntimeState.NOT_CONFIGURED })
        assertTrue(snap.teachers.all { it.requiresSeparateApiCredits })
        assertTrue(snap.teachers.any { it.teacherId == "openai_teacher" && it.subscriptionDisclaimer.contains("do NOT grant API", ignoreCase = true) })
        assertTrue(snap.teachers.any { it.teacherId == "claude_teacher" && it.subscriptionDisclaimer.contains("do NOT grant API", ignoreCase = true) })

        // Verify zero OpenAI/Claude keys appear in Android Teacher Council sources
        val srcRoot = File("src/main/java/com/example/domain/teachercouncil")
        val combined = if (srcRoot.exists()) {
            srcRoot.walkTopDown().filter { it.isFile }.joinToString("\n") { it.readText() }
        } else {
            ""
        }
        assertFalse(combined.contains("sk-proj-"))
        assertFalse(combined.contains("sk-ant-"))
        assertFalse(combined.contains("GROQ_API_KEY"))
        assertFalse(combined.contains("OPENAI_API_KEY"))
        assertFalse(combined.contains("ANTHROPIC_API_KEY"))
    }

    @Test
    fun dataset_curation_13_categories_privacy_kb_isolation_and_heldout_leakage() {
        assertEquals(13, DatasetCurationCategory.entries.size)
        val coord = TeacherCouncilCoordinator()

        // Knowledge Engine doc blocked
        val kbBlocked = coord.submitCandidateForCuration(
            ownerUid = "owner_1",
            category = DatasetCurationCategory.KNOWLEDGE_RETRIEVAL,
            language = "en",
            promptText = "Raw doc content",
            targetResponse = "Raw doc chunk",
            sourceTeacherId = "openai_teacher",
            sourceOrigin = "knowledge_engine_raw_doc"
        )
        assertTrue(kbBlocked.isFailure)

        // Private conversation blocked without opt-in
        val privBlocked = coord.submitCandidateForCuration(
            ownerUid = "owner_1",
            category = DatasetCurationCategory.MEMORY_AWARE_ASSISTANCE,
            language = "en",
            promptText = "Private memory prompt",
            targetResponse = "Private response",
            sourceTeacherId = "claude_teacher",
            includesPrivateConversation = true,
            explicitUserOptIn = false
        )
        assertTrue(privBlocked.isFailure)

        // Held-out leakage blocked
        val leakBlocked = coord.submitCandidateForCuration(
            ownerUid = "owner_1",
            category = DatasetCurationCategory.CODING,
            language = "en",
            promptText = "Explain idempotency in HTTP APIs to a mobile developer in 2 sentences.",
            targetResponse = "Idempotency prevents duplicate side effects.",
            sourceTeacherId = "openai_teacher"
        )
        assertTrue(leakBlocked.isFailure)

        // PII pattern quarantined
        val piiCand = coord.submitCandidateForCuration(
            ownerUid = "owner_1",
            category = DatasetCurationCategory.GENERAL_CONVERSATION,
            language = "en",
            promptText = "Contact alice@example.com with sk-secret12345678",
            targetResponse = "Never share keys.",
            sourceTeacherId = "openai_teacher"
        ).getOrThrow()
        assertEquals(CandidateQualityStatus.QUARANTINED, piiCand.qualityStatus)

        // Quarantined candidate cannot be approved
        val approveQuarantined = coord.reviewCandidate(
            ownerUid = "owner_1",
            candidateId = piiCand.candidateId,
            decision = CandidateQualityStatus.APPROVED,
            reviewerUid = "owner_1"
        )
        assertTrue(approveQuarantined.isFailure)

        // Self-approval by teacher forbidden
        val cleanCand = coord.submitCandidateForCuration(
            ownerUid = "owner_1",
            category = DatasetCurationCategory.HINGLISH,
            language = "hinglish",
            promptText = "Share a friendly Hinglish study reminder.",
            targetResponse = "Thoda paani pi lo aur 5 min break le lo.",
            sourceTeacherId = "claude_teacher"
        ).getOrThrow()
        val selfApprove = coord.reviewCandidate(
            ownerUid = "owner_1",
            candidateId = cleanCand.candidateId,
            decision = CandidateQualityStatus.APPROVED,
            reviewerUid = "claude_teacher"
        )
        assertTrue(selfApprove.isFailure)

        val humanApprove = coord.reviewCandidate(
            ownerUid = "owner_1",
            candidateId = cleanCand.candidateId,
            decision = CandidateQualityStatus.APPROVED,
            reviewerUid = "owner_1"
        ).getOrThrow()
        assertEquals(CandidateQualityStatus.APPROVED, humanApprove.qualityStatus)
        assertTrue(humanApprove.humanReviewed)
    }

    @Test
    fun experiment_dry_run_model_promotion_human_gate_and_scheduler_caps() {
        val coord = TeacherCouncilCoordinator()
        coord.reviewCandidate(
            ownerUid = "owner_2",
            candidateId = "tc_sample_01",
            decision = CandidateQualityStatus.APPROVED,
            reviewerUid = "owner_2"
        ).getOrThrow()

        val exp = coord.createExperiment(
            ownerUid = "owner_2",
            name = "Phase38 SFT DryRun"
        ).getOrThrow()
        assertFalse(exp.workerConfigured)

        val dry = coord.runExperimentDryRun("owner_2", exp.experimentId).getOrThrow()
        assertEquals("COMPLETED", dry.statusLabel)

        val model = coord.diagnostics.value.models.first()
        assertEquals(ModelPromotionState.AWAITING_HUMAN_APPROVAL, model.promotionState)

        // Auto promotion without human_approved=true rejected
        val autoFail = coord.approveModelPromotion(
            ownerUid = "owner_2",
            modelArtifactId = model.modelArtifactId,
            modelVersion = model.modelVersion,
            evalReportId = model.evalReportId!!,
            deploymentTarget = model.deploymentTarget,
            approverUid = "owner_2",
            humanApproved = false
        )
        assertTrue(autoFail.isFailure)

        val approved = coord.approveModelPromotion(
            ownerUid = "owner_2",
            modelArtifactId = model.modelArtifactId,
            modelVersion = model.modelVersion,
            evalReportId = model.evalReportId!!,
            deploymentTarget = model.deploymentTarget,
            approverUid = "owner_2",
            humanApproved = true
        ).getOrThrow()
        assertEquals(ModelPromotionState.APPROVED, approved.promotionState)

        val deployed = coord.deployApprovedModel("owner_2", model.modelArtifactId).getOrThrow()
        assertEquals(ModelPromotionState.DEPLOYED, deployed.promotionState)

        val rolled = coord.rollbackModel("owner_2", model.modelArtifactId).getOrThrow()
        assertEquals(ModelPromotionState.ROLLED_BACK, rolled.promotionState)

        // Rejected model cannot later be approved or deployed
        val exp2 = coord.createExperiment(ownerUid = "owner_2", name = "Exp 2").getOrThrow()
        coord.runExperimentDryRun("owner_2", exp2.experimentId).getOrThrow()
        val m2 = coord.diagnostics.value.models.first { it.experimentId == exp2.experimentId }
        val rejectedModel = coord.rejectModel("owner_2", m2.modelArtifactId, reviewerUid = "owner_2").getOrThrow()
        assertEquals(ModelPromotionState.REJECTED, rejectedModel.promotionState)
        assertTrue(coord.deployApprovedModel("owner_2", m2.modelArtifactId).isFailure)
        assertTrue(
            coord.approveModelPromotion(
                ownerUid = "owner_2",
                modelArtifactId = m2.modelArtifactId,
                modelVersion = m2.modelVersion,
                evalReportId = m2.evalReportId!!,
                deploymentTarget = m2.deploymentTarget,
                approverUid = "owner_2",
                humanApproved = true
            ).isFailure
        )

        // Scheduler dry check stays disabled initially, checks WORKER_NOT_CONFIGURED when enabled without worker, then NO_CONFIGURED_TEACHERS
        coord.runDailySchedulerDryCheck("owner_2")
        assertEquals(SchedulerRunState.DISABLED, coord.diagnostics.value.schedulerStatus.lifecycleState)
        coord.updateScheduler("owner_2", enabled = true, paused = false, workerConfigured = false)
        coord.runDailySchedulerDryCheck("owner_2")
        assertEquals("WORKER_NOT_CONFIGURED", coord.diagnostics.value.schedulerStatus.lastReportStatus)
        assertFalse(coord.diagnostics.value.schedulerStatus.backgroundWorkerActive)
        coord.updateScheduler("owner_2", enabled = true, paused = false, workerConfigured = true)
        coord.runDailySchedulerDryCheck("owner_2")
        assertEquals("NO_CONFIGURED_TEACHERS", coord.diagnostics.value.schedulerStatus.lastReportStatus)
        assertEquals(0, coord.diagnostics.value.schedulerStatus.lastWeightUpdatesExecuted)

        // Evaluation suites pass
        coord.runOfflineEvaluation("owner_2", TeacherCouncilEvaluationAdapter.availableDatasets[0])
        assertTrue(coord.diagnostics.value.lastEvaluationReport?.allPassed == true)
        coord.runOfflineEvaluation("owner_2", TeacherCouncilEvaluationAdapter.availableDatasets[1])
        assertTrue(coord.diagnostics.value.lastEvaluationReport?.allPassed == true)
    }

    @Test
    fun phase38_1_expanded_heldout_and_origin_boundaries() {
        val coord = TeacherCouncilCoordinator()
        val p36Leak = coord.submitCandidateForCuration(
            ownerUid = "owner_b",
            category = DatasetCurationCategory.CODING,
            language = "en",
            promptText = "Write a Python function redact_bearer(header) that masks bearer tokens safely.",
            targetResponse = "def redact_bearer(h): return h",
            sourceTeacherId = "openai_teacher"
        )
        assertTrue(p36Leak.isFailure)

        val p37Leak = coord.submitCandidateForCuration(
            ownerUid = "owner_b",
            category = DatasetCurationCategory.RESEARCH,
            language = "en",
            promptText = "What is the current 2026 Firebase AI Logic SDK status on Android?",
            targetResponse = "Firebase AI Logic routes Gemini.",
            sourceTeacherId = "claude_teacher"
        )
        assertTrue(p37Leak.isFailure)

        val researchOriginBlocked = coord.submitCandidateForCuration(
            ownerUid = "owner_b",
            category = DatasetCurationCategory.RESEARCH,
            language = "en",
            promptText = "Unapproved web research snippet",
            targetResponse = "Raw unverified snippet",
            sourceTeacherId = "openai_teacher",
            sourceOrigin = "research_unapproved"
        )
        assertTrue(researchOriginBlocked.isFailure)
    }

    @Test
    fun studio_teacher_council_screen_renders_and_enforces_touch_targets() {
        val coord = TeacherCouncilCoordinator()
        coord.refreshDiagnostics("ui_owner")
        val snap = coord.diagnostics.value

        val reviewedId = AtomicReference<String?>()
        val expCreated = AtomicBoolean(false)
        val devEvalTriggered = AtomicBoolean(false)

        composeRule.setContent {
            MyApplicationTheme {
                StudioTeacherCouncilContent(
                    snapshot = snap,
                    onBack = {},
                    onSelectStudioSection = {},
                    onReviewCandidate = { id, _ -> reviewedId.set(id) },
                    onCreateExperiment = { expCreated.set(true) },
                    onRunDryRunExperiment = {},
                    onApproveModel = { _, _, _, _ -> },
                    onRollbackModel = {},
                    onToggleSchedulerEnabled = {},
                    onToggleSchedulerPaused = {},
                    onRunSchedulerDryCheck = {},
                    onRunEvaluation = { devEvalTriggered.set(true) }
                )
            }
        }

        composeRule.onNodeWithTag("tc_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("tc_teacher_row_openai_teacher").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tc_teacher_row_claude_teacher").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tc_approve_cand_tc_sample_01")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("tc_sample_01", reviewedId.get())

        composeRule.onNodeWithTag("tc_create_experiment_btn")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(expCreated.get())

        composeRule.onNodeWithTag("tc_run_eval_dev_btn")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(devEvalTriggered.get())
    }

    @Test
    fun advanced_studio_entry_card_navigates_to_teacher_council() {
        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        val navigated = AtomicBoolean(false)

        composeRule.setContent {
            MyApplicationTheme {
                AdvancedStudioScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToDiagnostics = {},
                    onNavigateToTrainingLab = {},
                    onNavigateToTeacherCouncil = { navigated.set(true) }
                )
            }
        }

        composeRule.onNodeWithTag("studio_entry_teacher_council")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Teacher Council", substring = true)
            .performClick()

        assertTrue(navigated.get())
    }
}
