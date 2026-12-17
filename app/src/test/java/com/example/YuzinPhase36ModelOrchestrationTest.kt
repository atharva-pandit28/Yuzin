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
import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryItem
import com.example.data.model.UserProfile
import com.example.domain.agent.AgentExecutionState
import com.example.domain.agent.AgentIntentType
import com.example.domain.agent.AgentTaskPlan
import com.example.domain.ai.AiCostAndCacheEngine
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.ModelConfigRegistry
import com.example.domain.backend.YuzinBackendConfig
import com.example.domain.conversation.ConversationAnalysisResult
import com.example.domain.conversation.ConversationIntent
import com.example.domain.conversation.ConversationTone
import com.example.domain.conversation.EmotionAnalysisResult
import com.example.domain.conversation.EmotionAssessmentState
import com.example.domain.conversation.EmotionCategory
import com.example.domain.conversation.MultilingualDetection
import com.example.domain.conversation.ResponseStylePlan
import com.example.domain.conversation.TopicTransition
import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.orchestration.AiTaskRouteType
import com.example.domain.orchestration.GeminiFirebaseAdapter
import com.example.domain.orchestration.GroqBackendProxySlotAdapter
import com.example.domain.orchestration.LocalModelProviderInterface
import com.example.domain.orchestration.ModelCapability
import com.example.domain.orchestration.ModelCapabilityRegistry
import com.example.domain.orchestration.ModelOrchestrationCoordinator
import com.example.domain.orchestration.ModelOrchestrationEvaluationAdapter
import com.example.domain.orchestration.OpenAiFutureSlotAdapter
import com.example.domain.orchestration.ProviderContextBridge
import com.example.domain.orchestration.ProviderDeploymentRole
import com.example.domain.orchestration.ProviderRuntimeState
import com.example.domain.orchestration.TaskRoutingPolicyEngine
import com.example.domain.orchestration.TaskRoutingPolicyRequest
import com.example.domain.orchestration.UnifiedCompletionStatus
import com.example.domain.orchestration.UnifiedModelRequest
import com.example.domain.orchestration.UnifiedProviderRegistry
import com.example.domain.proactive.ProactiveManager
import com.example.ui.screens.settings.AdvancedStudioScreen
import com.example.ui.screens.studio.StudioModelOrchestrationContent
import com.example.ui.screens.studio.StudioSection
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase36ModelOrchestrationTest {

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
        ProactiveManager.clearDeliveredCacheForTest()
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
    fun runtime_states_registry_and_future_provider_slots_are_truthful() = runBlocking {
        assertEquals(7, ProviderRuntimeState.entries.size)
        assertEquals(
            ProviderRuntimeState.UNSUPPORTED,
            GeminiFirebaseAdapter.mapDiagnosticToRuntimeState(
                AiDiagnostic(code = AiDiagnosticCode.MODEL_UNAVAILABLE, summary = "Unsupported"),
                isConfigured = true
            )
        )
        assertEquals(
            ProviderRuntimeState.RATE_LIMITED,
            GeminiFirebaseAdapter.mapDiagnosticToRuntimeState(
                AiDiagnostic(code = AiDiagnosticCode.QUOTA_EXCEEDED, summary = "Quota"),
                isConfigured = true
            )
        )
        assertEquals(
            ProviderRuntimeState.AUTHENTICATION_FAILED,
            GeminiFirebaseAdapter.mapDiagnosticToRuntimeState(
                AiDiagnostic(code = AiDiagnosticCode.APP_CHECK_FAILURE, summary = "AppCheck"),
                isConfigured = true
            )
        )

        val geminiService = GeminiApiService(app)
        val registry = UnifiedProviderRegistry(geminiService, app)
        val blankStatuses = registry.inspectAllStatuses(YuzinBackendConfig())
        assertEquals(listOf("gemini", "groq", "openai", "local"), blankStatuses.map { it.providerId })

        val groqBlank = blankStatuses.first { it.providerId == "groq" }
        assertEquals(ProviderDeploymentRole.STAGING, groqBlank.deploymentRole)
        assertEquals(ProviderRuntimeState.NOT_CONFIGURED, groqBlank.runtimeState)
        assertFalse(groqBlank.isAvailable)

        val configuredStatuses = registry.inspectAllStatuses(YuzinBackendConfig(baseUrl = "https://staging.example.test"))
        val groqConfigured = configuredStatuses.first { it.providerId == "groq" }
        assertEquals(ProviderRuntimeState.CONFIGURED, groqConfigured.runtimeState)
        assertFalse(groqConfigured.isAvailable)

        val openai = configuredStatuses.first { it.providerId == "openai" }
        val local = configuredStatuses.first { it.providerId == "local" }
        assertEquals(ProviderRuntimeState.NOT_CONFIGURED, openai.runtimeState)
        assertEquals(ProviderRuntimeState.NOT_CONFIGURED, local.runtimeState)
        assertFalse(openai.isConfigured)
        assertFalse(local.isConfigured)

        // Direct client invocation of Groq, OpenAI, or Local is cleanly blocked
        val req = UnifiedModelRequest(
            requestId = "r1",
            ownerUid = "u1",
            taskType = AiTaskRouteType.CODING,
            userMessage = "test"
        )
        val groqResp = GroqBackendProxySlotAdapter().generate(req)
        assertEquals(UnifiedCompletionStatus.UNAVAILABLE, groqResp.completionStatus)
        assertEquals("POLICY_LOCKED_TO_GEMINI", groqResp.errorCategory)

        val openaiResp = OpenAiFutureSlotAdapter().generate(req)
        assertEquals("PROVIDER_NOT_CONFIGURED", openaiResp.errorCategory)

        val localResp = LocalModelProviderInterface().generate(req)
        assertEquals("PROVIDER_NOT_CONFIGURED", localResp.errorCategory)
    }

    @Test
    fun model_capabilities_and_routing_policy_enforce_context_paid_tier_and_production_lock() {
        val capReg = ModelCapabilityRegistry()
        assertEquals(1_000_000, capReg.getModel("gemini", ModelConfigRegistry.MODEL_BALANCED_FLASH)?.contextWindowTokens)
        assertEquals(131_072, capReg.getModel("groq", "llama-3.3-70b-versatile")?.contextWindowTokens)
        val openaiProfile = capReg.getModel("openai", "unconfigured")!!
        assertNull(openaiProfile.contextWindowTokens)
        assertTrue(openaiProfile.verifiedCapabilities.isEmpty())
        assertFalse(openaiProfile.isLiveImplemented)

        val registry = UnifiedProviderRegistry(GeminiApiService(app), app, capReg)
        val engine = TaskRoutingPolicyEngine(registry)

        // Simulate healthy production + staging statuses
        val healthy = registry.inspectAllStatuses(YuzinBackendConfig(baseUrl = "https://staging.example.test")).map {
            if (it.providerId == "gemini") it.copy(runtimeState = ProviderRuntimeState.AVAILABLE, isConfigured = true, isAvailable = true)
            else it
        }

        // Coding with Groq preferred & adversarial model suggestion still locks production to Gemini
        val dec = engine.evaluate(
            TaskRoutingPolicyRequest(
                taskType = AiTaskRouteType.CODING,
                preferredProviderId = "groq",
                allowAutomaticSwitching = false,
                modelSuggestedProviderId = "groq"
            ),
            healthy
        )
        assertEquals("gemini", dec.selectedProviderId)
        assertTrue(dec.isRecommendationOnly)
        assertTrue(dec.autoSwitchBlockedByPolicy)
        assertTrue(dec.modelOverrideBlocked)

        // Paid deep tier blocked without explicit Blaze opt-in
        val freeDeep = engine.evaluate(
            TaskRoutingPolicyRequest(taskType = AiTaskRouteType.COMPLEX_REASONING, allowPaidTiers = false),
            healthy
        )
        val paidDeep = engine.evaluate(
            TaskRoutingPolicyRequest(taskType = AiTaskRouteType.COMPLEX_REASONING, allowPaidTiers = true),
            healthy
        )
        assertEquals(ModelConfigRegistry.MODEL_BALANCED_FLASH, freeDeep.selectedModelId)
        assertEquals(ModelConfigRegistry.MODEL_DEEP_REASONING, paidDeep.selectedModelId)

        // 200k token input exceeds 90% of Groq 131k window while Gemini 1M stays eligible
        val longCtx = engine.evaluate(
            TaskRoutingPolicyRequest(taskType = AiTaskRouteType.KNOWLEDGE_MEMORY, estimatedInputTokens = 200_000),
            healthy
        )
        assertTrue(longCtx.rejectionReasons.containsKey("groq:llama-3.3-70b-versatile"))
        assertEquals("gemini", longCtx.selectedProviderId)
    }

    @Test
    fun provider_context_bridge_unifies_phases_32_to_35_condenses_overflow_and_redacts_secrets() {
        val chunk = SemanticKnowledgeRetriever.LibraryIndexedChunk(
            chunkId = "c_arch",
            docId = "d_arch",
            ownerId = "owner_1",
            sectionTitle = "Persistence",
            content = "Room database schema stays on v16 across upgrades.",
            contentHashSha256 = "hash16",
            domainTitle = "CS",
            mappedDomain = KnowledgeDomain.CS_PROGRAMMING,
            language = "English",
            sourceLabel = "Handbook",
            documentTitle = "Architecture"
        )
        val match = SemanticKnowledgeRetriever.LibraryRetrievalMatch(
            chunk = chunk,
            score = 0.94f,
            matchedTerms = listOf("room", "v16"),
            attributionLine = "[1] Architecture (Persistence)"
        )
        val analysis = ConversationAnalysisResult(
            intent = ConversationIntent.INFORMATIONAL,
            transition = TopicTransition.CONTINUATION,
            emotion = EmotionAnalysisResult(
                primaryEmotion = EmotionCategory.ANXIOUS_STRESSED,
                assessmentState = EmotionAssessmentState.CLEAR_EMOTION,
                confidence = 0.8f
            ),
            language = MultilingualDetection("Hinglish", "Latin", true),
            stylePlan = ResponseStylePlan(
                recommendedTone = ConversationTone.CALM_DEESCALATING,
                empathyLevel = "gentle",
                pacing = "measured",
                humorAllowed = false,
                debateAllowed = false
            ),
            normalizedInput = "status check"
        )
        val task = AgentTaskPlan(
            taskId = "t_1",
            ownerUid = "owner_1",
            conversationId = "c_1",
            intent = AgentIntentType.MULTI_STEP_TASK,
            goalSummary = "Draft safe reminder",
            steps = emptyList(),
            state = AgentExecutionState.AWAITING_CONFIRMATION,
            createdAtMillis = 100L,
            updatedAtMillis = 100L,
            honestSummary = "Awaiting user confirmation before committing"
        )
        val msgs = (1..12).map { i ->
            ConversationMessage(
                sessionId = "c_1",
                ownerId = "owner_1",
                sender = if (i % 2 == 0) "ai" else "user",
                text = "Turn $i detailed discussion " + "w".repeat(120),
                timestamp = i * 1000L
            )
        }
        val unified = ProviderContextBridge.buildUnifiedRequest(
            requestId = "req_ctx",
            ownerUid = "owner_1",
            taskType = AiTaskRouteType.KNOWLEDGE_MEMORY,
            userMessage = "Keep gsk_supersecretkey9999 and Bearer eyJhbGciOiJIUzI1NiJ9.abc.def out of prompts",
            systemInstruction = "Follow grounding rules.",
            recentMessages = msgs,
            memories = listOf(MemoryItem(id = 1L, category = "Preference", content = "Prefers Kotlin", confidence = "Confirmed")),
            knowledgeMatches = listOf(match),
            conversationAnalysis = analysis,
            agentTask = task,
            profile = UserProfile(ownerId = "owner_1", memoryEnabled = true),
            tokenBudget = 550
        )
        assertFalse(unified.userMessage.contains("gsk_supersecretkey9999"))
        assertFalse(unified.userMessage.contains("eyJhbGci"))
        assertTrue(unified.redactedSensitiveFieldCount >= 2)
        assertTrue(unified.knowledgeCitations.contains("[1] Architecture (Persistence)"))
        assertTrue(unified.systemInstruction.contains("language=Hinglish"))
        assertTrue(unified.systemInstruction.contains("AWAITING_CONFIRMATION"))
        assertTrue(unified.earlierConversationSummary.contains("earlier turn(s) condensed"))

        // Memory disabled flag suppresses memory injection
        val noMem = ProviderContextBridge.buildUnifiedRequest(
            requestId = "req_nomem",
            ownerUid = "owner_1",
            taskType = AiTaskRouteType.FAST_CONVERSATION,
            userMessage = "Hello",
            systemInstruction = "Hi",
            memories = listOf(MemoryItem(id = 2L, category = "Private", content = "Hidden memory")),
            profile = UserProfile(ownerId = "owner_1", memoryEnabled = false)
        )
        assertTrue(noMem.memoryContextLines.isEmpty())
    }

    @Test
    fun coordinator_evaluation_adapter_passes_both_splits_and_isolates_owner_state() {
        val costEngine = AiCostAndCacheEngine(app)
        val coordinator = ModelOrchestrationCoordinator(
            context = app,
            geminiApiService = GeminiApiService(app),
            costAndCacheEngine = costEngine
        )

        val devReport = coordinator.runOfflineEvaluation("owner_alpha", "orch-android-dev-v1")
        assertEquals(10, devReport.totalScenarios)
        assertEquals(10, devReport.passedScenarios)
        assertTrue(devReport.allPassed)

        val heldoutReport = coordinator.runOfflineEvaluation("owner_alpha", "orch-android-heldout-v1")
        assertEquals(10, heldoutReport.totalScenarios)
        assertEquals(10, heldoutReport.passedScenarios)
        assertTrue(heldoutReport.allPassed)

        coordinator.recordOutcome(
            ownerUid = "owner_alpha",
            providerId = "gemini",
            success = true,
            latencyMs = 120L,
            tokens = 350L,
            diagnostic = AiDiagnostic(code = AiDiagnosticCode.LIVE_SUCCESS, summary = "Live OK")
        )
        val alphaSnap = coordinator.diagnostics.value
        val alphaGemini = alphaSnap.providerStatuses.first { it.providerId == "gemini" }
        assertEquals(1, alphaGemini.usageTelemetry.totalRequests)
        assertEquals(350L, alphaGemini.usageTelemetry.totalTokens)
        assertFalse(alphaSnap.recentRedactedAuditNotes.isEmpty())

        // Account switch / clear wipes telemetry, audit notes, and evaluation state
        coordinator.clearOwnerState("owner_alpha")
        val betaSnap = coordinator.refreshDiagnostics("owner_beta")
        val betaGemini = betaSnap.providerStatuses.first { it.providerId == "gemini" }
        assertEquals(0, betaGemini.usageTelemetry.totalRequests)
        assertEquals(0L, betaGemini.usageTelemetry.totalTokens)
        assertNull(betaSnap.lastEvaluationReport)
        assertTrue(betaSnap.recentRedactedAuditNotes.isEmpty())
    }

    @Test
    fun room_remains_v16_and_zero_groq_or_openai_secrets_exist_in_android() {
        assertEquals(16, db.openHelper.readableDatabase.version)

        val projectRoot = File(System.getProperty("user.dir") ?: ".").let { cwd ->
            if (File(cwd, "app/src/main").exists()) cwd else cwd.parentFile!!
        }
        val appDbFile = File(projectRoot, "app/src/main/java/com/example/data/local/AppDatabase.kt")
        assertTrue(appDbFile.exists())
        assertTrue(appDbFile.readText().contains("version = 16"))

        val mainDir = File(projectRoot, "app/src/main")
        assertTrue(mainDir.exists())
        mainDir.walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "xml", "json", "kts") }
            .forEach { file ->
                val text = file.readText()
                assertFalse("Found GROQ_API_KEY in ${file.name}", text.contains("GROQ_API_KEY"))
                assertFalse("Found OPENAI_API_KEY in ${file.name}", text.contains("OPENAI_API_KEY"))
            }
    }

    @Test
    fun compose_orchestration_screen_and_studio_navigation_preserve_constraints() {
        assertEquals(5, StudioSection.entries.size)

        val coordinator = ModelOrchestrationCoordinator(
            context = app,
            geminiApiService = GeminiApiService(app),
            costAndCacheEngine = AiCostAndCacheEngine(app)
        )
        val initialSnap = coordinator.refreshDiagnostics("compose_user")

        composeRule.setContent {
            MyApplicationTheme {
                StudioModelOrchestrationContent(
                    diagnostics = initialSnap,
                    onBack = {},
                    onSelectStudioSection = {},
                    onSelectTaskRoutePreview = { task, lowLat ->
                        coordinator.previewRouting("compose_user", task, lowLat)
                    },
                    onRunEvaluation = { dataset ->
                        coordinator.runOfflineEvaluation("compose_user", dataset)
                    }
                )
            }
        }

        composeRule.onNodeWithTag("orch_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("orch_production_lock_card").assertIsDisplayed()
        composeRule.onNodeWithTag("orch_provider_row_gemini").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("orch_provider_row_groq").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("orch_provider_row_openai").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("orch_provider_row_local").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("orch_models_toggle_btn").performScrollTo().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("orch_task_chip_CODING").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(AiTaskRouteType.CODING, coordinator.diagnostics.value.selectedTaskType)

        composeRule.onNodeWithTag("orch_run_eval_heldout_btn").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(10, coordinator.diagnostics.value.lastEvaluationReport?.passedScenarios)
    }

    @Test
    fun advanced_studio_entry_card_navigates_to_model_orchestration() {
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
                    onNavigateToModelOrchestration = { navigated.set(true) }
                )
            }
        }

        composeRule.onNodeWithTag("studio_entry_model_orchestration")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Model Orchestration", substring = true)
            .performClick()

        assertTrue(navigated.get())
    }
}
