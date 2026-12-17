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
import com.example.domain.adaptation.AdaptationStrategyOption
import com.example.domain.adaptation.ControlledExperimentLifecycle
import com.example.domain.adaptation.HardwareFeasibilityState
import com.example.domain.adaptation.ModelAdaptationCoordinator
import com.example.domain.adaptation.ModelAdaptationSection
import com.example.domain.teachercouncil.CandidateQualityStatus
import com.example.domain.teachercouncil.CuratedCandidateUi
import com.example.domain.teachercouncil.DatasetCurationCategory
import com.example.domain.teachercouncil.ModelPromotionState
import com.example.ui.screens.settings.AdvancedStudioScreen
import com.example.ui.screens.studio.StudioModelAdaptationContent
import com.example.ui.screens.studio.StudioSection
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase39ModelAdaptationTest {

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

    private fun sampleApprovedCandidates(ownerUid: String = "owner_1"): List<CuratedCandidateUi> =
        (1..10).map { i ->
            CuratedCandidateUi(
                candidateId = "cand_$i",
                ownerUid = ownerUid,
                datasetVersion = "yuzin-sft-v1",
                category = DatasetCurationCategory.GENERAL_CONVERSATION,
                language = "en",
                promptText = "Question number $i about clean modular code.",
                targetResponse = "Clean modular code keeps components cohesive for case $i.",
                sourceTeacherId = "openai_teacher",
                teacherAttribution = listOf("openai_teacher"),
                licenseLabel = "TEACHER_ASSISTED_SYNTHETIC",
                contentHash = "hash_$i".padEnd(64, 'a'),
                qualityStatus = CandidateQualityStatus.APPROVED,
                qualityScore = 0.90f,
                humanReviewed = true,
                reviewerUid = ownerUid
            )
        }

    @Test
    fun invariants_room_v16_studio_tabs_gemini_lock_and_zero_client_secrets() {
        assertEquals(5, StudioSection.entries.size)
        assertEquals(16, db.openHelper.readableDatabase.version)

        val coord = ModelAdaptationCoordinator()
        val snap = coord.diagnostics.value
        assertEquals("gemini", snap.productionChatProvider)
        assertFalse(snap.automaticSwitchingAllowed)
        assertTrue(snap.autoPromotionDisabled)
        assertFalse(snap.realWeightTrainingExecuted)
        assertEquals(HardwareFeasibilityState.INSUFFICIENT_RESOURCES, snap.hardwareAndCost.androidFeasibility)
        assertEquals(7, snap.specializationProfiles.size)

        val androidSrcRoot = File("app/src/main/java").let {
            if (it.exists()) it else File("src/main/java")
        }
        if (androidSrcRoot.exists()) {
            val hits = androidSrcRoot.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .filter { file ->
                    val txt = file.readText()
                    txt.contains("OPENAI_API_KEY") ||
                        txt.contains("ANTHROPIC_API_KEY") ||
                        txt.contains("sk-proj-") ||
                        txt.contains("sk-ant-")
                }
                .toList()
            assertTrue("Android source must not embed external teacher secret literals", hits.isEmpty())
        }
    }

    @Test
    fun governance_dataset_splits_strategy_experiment_approval_eval_and_checksum_gates() {
        val coord = ModelAdaptationCoordinator()
        val summary = coord.prepareDatasetFromCandidates("owner_1", sampleApprovedCandidates("owner_1"))
        assertTrue(summary.trainCount >= 7)
        assertTrue(summary.validationCount >= 2)
        assertEquals(64, summary.manifestSha256.length)

        // RAG-vs-FT boundary enforced
        coord.setStrategyToggles("owner_1", knowledgeUpdateOnly = true)
        assertEquals(AdaptationStrategyOption.RAG_INSTEAD_OF_FINE_TUNING, coord.diagnostics.value.recommendedStrategy)
        coord.setStrategyToggles("owner_1", knowledgeUpdateOnly = false)
        assertEquals(AdaptationStrategyOption.QLORA, coord.diagnostics.value.recommendedStrategy)

        // Preference opt blocked without verified pairs
        assertTrue(
            coord.createControlledExperiment(
                "owner_1",
                strategy = AdaptationStrategyOption.PREFERENCE_OPTIMIZATION
            ).isFailure
        )

        // Valid QLoRA experiment requires explicit execution approval before dry-run
        val exp = coord.createControlledExperiment("owner_1", name = "Test QLoRA").getOrThrow()
        assertEquals(ControlledExperimentLifecycle.AWAITING_EXECUTION_APPROVAL, exp.lifecycle)
        assertTrue(coord.runControlledDryRun("owner_1", exp.experimentId).isFailure)
        assertTrue(coord.approveExperimentExecution("owner_1", exp.experimentId, "openai_teacher", true).isFailure)

        val approvedExp = coord.approveExperimentExecution("owner_1", exp.experimentId, "owner_1", true).getOrThrow()
        assertEquals(ControlledExperimentLifecycle.APPROVED_FOR_EXECUTION, approvedExp.lifecycle)
        val completedExp = coord.runControlledDryRun("owner_1", exp.experimentId).getOrThrow()
        assertEquals(ControlledExperimentLifecycle.COMPLETED, completedExp.lifecycle)

        // Eval rejects train split & candidate self-eval
        assertTrue(coord.runHeldOutEvaluation("owner_1", exp.experimentId, split = "train").isFailure)
        assertTrue(
            coord.runHeldOutEvaluation(
                "owner_1",
                exp.experimentId,
                independentEvaluatorId = "${exp.baseModelId}-adapter-candidate"
            ).isFailure
        )
        val evalRep = coord.runHeldOutEvaluation("owner_1", exp.experimentId, split = "held_out").getOrThrow()
        assertEquals(17, evalRep.dimensions.size)
        assertTrue(evalRep.passedGate)

        // Candidate registry validates SHA-256 & human promotion
        assertTrue(coord.registerCandidateArtifact("owner_1", "bad_art", "v1", exp.experimentId, "not-a-sha").isFailure)
        val validSha = "a".repeat(64)
        val cand = coord.registerCandidateArtifact("owner_1", "art_1", "v1", exp.experimentId, validSha).getOrThrow()
        assertEquals(ModelPromotionState.EVALUATION_PASSED, cand.promotionState)
        assertTrue(coord.deployCandidate("owner_1", "art_1").isFailure)

        coord.submitCandidateForHumanApproval("owner_1", "art_1").getOrThrow()
        coord.approveCandidatePromotion("owner_1", "art_1", "owner_1", true).getOrThrow()
        val deployed = coord.deployCandidate("owner_1", "art_1").getOrThrow()
        assertEquals(ModelPromotionState.DEPLOYED, deployed.promotionState)

        val rolledBack = coord.rollbackCandidate("owner_1", "art_1").getOrThrow()
        assertEquals(ModelPromotionState.ROLLED_BACK, rolledBack.promotionState)
    }

    @Test
    fun ui_model_adaptation_studio_sections_touch_targets_and_advanced_studio_entry() {
        val coord = ModelAdaptationCoordinator()
        coord.prepareDatasetFromCandidates("local_user", sampleApprovedCandidates("local_user"))

        val selectedModelRef = AtomicReference("")
        val createdExpCount = AtomicBoolean(false)

        composeRule.setContent {
            MyApplicationTheme {
                StudioModelAdaptationContent(
                    snapshot = coord.diagnostics.value,
                    onBack = {},
                    onSelectStudioSection = {},
                    onSelectModel = { selectedModelRef.set(it) },
                    onToggleKnowledgeOnly = {},
                    onToggleVerifiedPrefPairs = {},
                    onPrepareDatasetSplits = {},
                    onCreateExperiment = { createdExpCount.set(true) },
                    onApproveExperiment = {},
                    onRunDryRunExperiment = {},
                    onCancelExperiment = {},
                    onRunHeldOutEvaluation = {},
                    onRegisterCandidate = {},
                    onSubmitCandidateForApproval = {},
                    onApproveCandidatePromotion = {},
                    onDeployCandidate = {},
                    onRollbackCandidate = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Verify overview + 7 profiles + 48.dp touch target on section chips
        composeRule.onNodeWithTag("ma_screen_title").assertTextContains("Model Adaptation")
        composeRule.onNodeWithTag("ma_overview_card").assertIsDisplayed()
        ModelAdaptationSection.entries.forEach { sec ->
            composeRule.onNodeWithTag("ma_tab_${sec.name}").assertHeightIsAtLeast(48.dp)
        }

        // Navigate across tabs cleanly
        composeRule.onNodeWithTag("ma_tab_DATASETS").performClick()
        composeRule.onNodeWithTag("ma_prepare_dataset_btn").assertHeightIsAtLeast(48.dp).assertIsDisplayed()

        composeRule.onNodeWithTag("ma_tab_MODELS").performClick()
        composeRule.onNodeWithTag("ma_model_card_qwen2.5-1.5b-instruct").assertIsDisplayed()
        composeRule.onNodeWithTag("ma_select_model_qwen2.5-1.5b-instruct").performClick()
        assertEquals("qwen2.5-1.5b-instruct", selectedModelRef.get())

        composeRule.onNodeWithTag("ma_tab_STRATEGY").performClick()
        composeRule.onNodeWithTag("ma_strategy_card").assertIsDisplayed()

        composeRule.onNodeWithTag("ma_tab_HARDWARE_COST").performClick()
        composeRule.onNodeWithTag("ma_hardware_cost_card").assertIsDisplayed()

        composeRule.onNodeWithTag("ma_tab_EXPERIMENTS").performClick()
        composeRule.onNodeWithTag("ma_create_experiment_btn").assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(createdExpCount.get())

        composeRule.onNodeWithTag("ma_tab_EVALUATION").performClick()
        composeRule.onNodeWithTag("ma_evaluation_empty").assertIsDisplayed()

        composeRule.onNodeWithTag("ma_tab_CANDIDATES").performClick()
        composeRule.onNodeWithTag("ma_candidates_empty").assertIsDisplayed()

        composeRule.onNodeWithTag("ma_tab_APPROVAL_STATUS").performClick()
        composeRule.onNodeWithTag("ma_approval_status_card").assertIsDisplayed()
    }

    @Test
    fun advanced_studio_navigates_to_model_adaptation() {
        val vm = YuzinViewModel(app).also { createdViewModels += it }
        val navigated = AtomicBoolean(false)

        composeRule.setContent {
            MyApplicationTheme {
                AdvancedStudioScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToDiagnostics = {},
                    onNavigateToTrainingLab = {},
                    onNavigateToModelAdaptation = { navigated.set(true) }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_entry_model_adaptation").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(navigated.get())
    }
}
