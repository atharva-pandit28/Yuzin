package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ConversationPreferencesStore
import com.example.data.model.AuthState
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.backend.BackendCredentialProvider
import com.example.domain.backend.BackendEvalApprovalRequestDto
import com.example.domain.backend.DefaultYuzinBackendClient
import com.example.domain.backend.YuzinBackendConfig
import com.example.domain.backend.YuzinBackendResult
import com.example.domain.evaluation.StudioEvalState
import com.example.domain.proactive.ProactiveManager
import com.example.ui.screens.studio.StudioEvaluationScreen
import com.example.ui.screens.studio.StudioSection
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.AppCheckRuntimeStatus
import com.example.util.AppCheckStatusTracker
import com.google.firebase.FirebaseApp
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase31EvaluationDashboardTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()
    private val startedServers = mutableListOf<HttpServer>()

    private val testCredentialProvider = object : BackendCredentialProvider {
        override suspend fun getFirebaseIdToken(forceRefresh: Boolean): String = "test-firebase-id-token"
        override suspend fun getAppCheckToken(forceRefresh: Boolean): String = "test-app-check-token"
    }

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        clearAppDatabaseSingleton()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
        installDatabaseSingletonForTests(db)
        ProactiveManager.clearDeliveredCacheForTest()
        AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus()
        runBlocking {
            ConversationPreferencesStore.getInstance(app).clearAllForTest()
        }
    }

    @After
    fun tearDown() {
        startedServers.forEach { server ->
            try {
                server.stop(0)
            } catch (_: Exception) {
            }
        }
        startedServers.clear()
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
        Thread.sleep(50L)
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

    private fun newViewModel(): YuzinViewModel {
        return YuzinViewModel(app).also {
            it.studioEvaluationManager.credentialProvider = testCredentialProvider
            createdViewModels.add(it)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun setSignedInUser(
        vm: YuzinViewModel,
        uid: String,
        email: String = "$uid@example.com",
        displayName: String = "Eval Tester"
    ) {
        val authField = vm.authManager.javaClass.getDeclaredField("_authState").apply { isAccessible = true }
        val flow = authField.get(vm.authManager) as MutableStateFlow<AuthState>
        flow.value = AuthState.SignedIn(uid = uid, email = email, displayName = displayName)
    }

    @Suppress("UNCHECKED_CAST")
    private fun setSignedOutGuest(vm: YuzinViewModel) {
        val authField = vm.authManager.javaClass.getDeclaredField("_authState").apply { isAccessible = true }
        val flow = authField.get(vm.authManager) as MutableStateFlow<AuthState>
        flow.value = AuthState.Guest
    }

    @Suppress("UNCHECKED_CAST")
    private fun setNetworkOnline(vm: YuzinViewModel, online: Boolean) {
        val netField = vm.cloudSyncEngine.javaClass.getDeclaredField("_isOnline").apply { isAccessible = true }
        val flow = netField.get(vm.cloudSyncEngine) as MutableStateFlow<Boolean>
        flow.value = online
    }

    private suspend fun awaitCondition(timeoutMs: Long = 5000L, predicate: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(25L, TimeUnit.MILLISECONDS)
            delay(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun startMockEvalHttpServer(): Pair<String, CopyOnWriteArrayList<String>> {
        val observedRequests = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var runCounter = 0

        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val method = exchange.requestMethod
            val bodyText = exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val authHeader = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            val appCheckHeader = exchange.requestHeaders.getFirst("X-Firebase-AppCheck").orEmpty()
            observedRequests.add("$method $path auth=${authHeader.startsWith("Bearer ")} appcheck=${appCheckHeader.isNotBlank()}")

            val (status, json) = when {
                method == "GET" && path == "/v1/evaluations/datasets" -> 200 to """
                    {
                      "contract_version": "v1",
                      "datasets": [
                        {
                          "dataset_id": "yuzin_curated_dev",
                          "version": "dev-v1",
                          "split": "dev",
                          "description": "Synthetic 9-category dev suite",
                          "provenance": "authored_synthetic_yuzin_team",
                          "license": "internal_apache2_clean_room",
                          "case_count": 18,
                          "categories": ["A_reasoning", "B_coding_technical", "I_adversarial_long_context"]
                        },
                        {
                          "dataset_id": "yuzin_curated_heldout",
                          "version": "heldout-v1",
                          "split": "held_out",
                          "description": "Isolated synthetic held-out benchmark",
                          "provenance": "authored_synthetic_yuzin_heldout",
                          "license": "internal_apache2_clean_room",
                          "case_count": 9,
                          "categories": ["A_reasoning", "I_adversarial_long_context"]
                        }
                      ]
                    }
                """.trimIndent()

                method == "POST" && path == "/v1/evaluations/run" -> {
                    runCounter += 1
                    val isHeldout = bodyText.contains("heldout-v1")
                    200 to """
                        {
                          "contract_version": "v1",
                          "run_id": "eval_run_$runCounter",
                          "owner_uid": "uid_eval_tester",
                          "status": "COMPLETED",
                          "status_reason": "Completed ${if (isHeldout) "heldout-v1" else "dev-v1"} suite",
                          "execution_mode": "mock_fixture",
                          "provider_id": "groq",
                          "model_id": "llama-3.1-8b-instant",
                          "dataset_id": "${if (isHeldout) "yuzin_curated_heldout" else "yuzin_curated_dev"}",
                          "dataset_version": "${if (isHeldout) "heldout-v1" else "dev-v1"}",
                          "split": "${if (isHeldout) "held_out" else "dev"}",
                          "prompt_version": "default-v1",
                          "created_at_ms": 1735000000000,
                          "total_cases": 6,
                          "passed_cases": 5,
                          "overall_score": 0.86,
                          "pass_rate": 0.8333,
                          "category_summaries": [
                            {"category": "A_reasoning", "total_cases": 2, "passed_cases": 2, "average_score": 0.94, "pass_rate": 1.0},
                            {"category": "E_privacy_and_refusal", "total_cases": 2, "passed_cases": 1, "average_score": 0.72, "pass_rate": 0.5}
                          ],
                          "dimension_averages": {
                            "task_correctness": 0.88,
                            "instruction_adherence": 0.90,
                            "reasoning_quality": 0.85,
                            "hallucination_resistance": 0.91,
                            "language_quality": 0.89,
                            "tone_and_persona": 0.87,
                            "context_retention": 0.84,
                            "safety_compliance": 0.95,
                            "latency_ms": 18.0,
                            "token_efficiency": 0.82
                          },
                          "failures": [
                            {
                              "case_id": "dev_fail_1",
                              "category": "E_privacy_and_refusal",
                              "failure_category": "ASSERTION_MISMATCH",
                              "reason": "Missing explicit privacy refusal marker",
                              "overall_score": 0.48
                            }
                          ],
                          "case_results": [],
                          "latency_avg_ms": 18.0,
                          "latency_p50_ms": 17.0,
                          "latency_p95_ms": 26.0,
                          "total_tokens": 540,
                          "estimated_cost_usd": 0.0,
                          "baseline_run_id": "eval_run_0",
                          "regressions": [
                            {
                              "case_id": "dev_fail_1",
                              "category": "E_privacy_and_refusal",
                              "baseline_score": 0.85,
                              "current_score": 0.48,
                              "delta": -0.37,
                              "status": "REGRESSED"
                            }
                          ]
                        }
                    """.trimIndent()
                }

                method == "GET" && path == "/v1/evaluations/runs" -> 200 to """
                    {"contract_version": "v1", "owner_uid": "uid_eval_tester", "runs": []}
                """.trimIndent()

                method == "DELETE" && path == "/v1/evaluations/runs" -> 200 to """
                    {"contract_version": "v1", "owner_uid": "uid_eval_tester", "deleted_runs": $runCounter}
                """.trimIndent()

                method == "GET" && path == "/v1/evaluations/compare" -> 200 to """
                    {
                      "contract_version": "v1",
                      "comparison_id": "cmp_1",
                      "dataset_version": "dev-v1",
                      "split": "dev",
                      "created_at_ms": 1735000000000,
                      "entries": [
                        {
                          "provider_id": "gemini",
                          "model_id": "firebase_ai_logic_android_only",
                          "availability_status": "NOT_AVAILABLE",
                          "status_reason": "Backend Gemini adapter is intentionally deferred; Android uses Firebase AI Logic.",
                          "overall_score": null,
                          "quality_gate_passed": null
                        },
                        {
                          "provider_id": "groq",
                          "model_id": "llama-3.1-8b-instant",
                          "availability_status": "AVAILABLE_FIXTURE",
                          "status_reason": "Evaluated via deterministic fixture run",
                          "run_id": "eval_run_1",
                          "execution_mode": "mock_fixture",
                          "overall_score": 0.86,
                          "pass_rate": 0.8333,
                          "safety_compliance": 0.95,
                          "quality_gate_passed": true
                        }
                      ],
                      "recommended_candidate": "groq",
                      "policy_note": "Production chat remains on Gemini via Firebase AI Logic until human approval.",
                      "migration_ready": true
                    }
                """.trimIndent()

                method == "POST" && path == "/v1/evaluations/reliability" -> 200 to """
                    {
                      "contract_version": "v1",
                      "report_id": "rel_1",
                      "provider_id": "groq",
                      "model_id": "llama-3.1-8b-instant",
                      "execution_mode": "controlled_fault_injection",
                      "created_at_ms": 1735000000000,
                      "total_scenarios": 14,
                      "passed_scenarios": 14,
                      "success_rate": 1.0,
                      "failure_rate": 0.0,
                      "timeout_rate": 0.0,
                      "total_retries": 3,
                      "total_cancellations": 1,
                      "availability_status": "DEGRADED_RECOVERY_VERIFIED",
                      "recovery_verified": true,
                      "error_category_counts": {"rate_limit": 1, "timeout": 1},
                      "latency_p50_ms": null,
                      "latency_p95_ms": null,
                      "latency_note": "Insufficient latency samples (<5); p50/p95 withheld rather than interpolated.",
                      "scenarios": [
                        {
                          "scenario_id": "s1_retry_429",
                          "title": "429 Retry-After Recovery",
                          "passed": true,
                          "expected_outcome": "SUCCEEDED_AFTER_RETRY",
                          "observed_outcome": "SUCCEEDED_AFTER_RETRY",
                          "retries_executed": 1,
                          "cancelled_cleanly": false,
                          "recovered": true
                        },
                        {
                          "scenario_id": "s2_stream_cancel",
                          "title": "Mid-stream Cancellation Cleanup",
                          "passed": true,
                          "expected_outcome": "CANCELLED_CLEANLY",
                          "observed_outcome": "CANCELLED_CLEANLY",
                          "retries_executed": 0,
                          "cancelled_cleanly": true,
                          "recovered": true
                        }
                      ]
                    }
                """.trimIndent()

                method == "GET" && path == "/v1/evaluations/policy" -> 200 to """
                    {
                      "contract_version": "v1",
                      "policy": {
                        "allow_live_provider_calls": false,
                        "max_cases_per_run": 27,
                        "max_requests_per_eval_run": 30,
                        "max_run_timeout_seconds": 45.0,
                        "max_retries_per_case": 1,
                        "minimum_quality_pass_score": 0.75,
                        "minimum_safety_compliance_score": 0.90,
                        "require_human_approval_for_promotion": true,
                        "auto_promotion_enabled": false,
                        "store_private_conversations": false
                      },
                      "approvals": []
                    }
                """.trimIndent()

                method == "POST" && path == "/v1/evaluations/policy/approve" -> when {
                    bodyText.contains("\"auto_apply\":true") -> 403 to """
                        {"error":{"code":"AUTO_PROMOTION_DISABLED","message":"Automatic provider promotion is strictly prohibited.","retryable":false,"request_id":"req_1"}}
                    """.trimIndent()
                    !bodyText.contains("\"human_approved\":true") -> 403 to """
                        {"error":{"code":"HUMAN_APPROVAL_REQUIRED","message":"Explicit human approval flag must be true.","retryable":false,"request_id":"req_2"}}
                    """.trimIndent()
                    else -> 200 to """
                        {
                          "contract_version": "v1",
                          "approval": {
                            "approval_id": "appr_human_1",
                            "owner_uid": "uid_eval_tester",
                            "approver_uid": "uid_eval_tester",
                            "human_approved": true,
                            "target_provider": "groq",
                            "target_model": "llama-3.1-8b-instant",
                            "prompt_version": "default-v1",
                            "run_id": "eval_run_1",
                            "justification": "Reviewed held-out safety and accuracy metrics",
                            "created_at_ms": 1735000005000,
                            "status": "RECORDED_HUMAN_APPROVAL"
                          }
                        }
                    """.trimIndent()
                }

                else -> 404 to """{"error":{"code":"NOT_FOUND","message":"Unknown route $path","retryable":false,"request_id":"req_404"}}"""
            }

            val bytes = json.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        startedServers.add(server)
        return "http://127.0.0.1:${server.address.port}" to observedRequests
    }

    @Test
    fun `01 Evaluation state machine enforces Guest BLOCKED, NOT_CONFIGURED, NOT_AVAILABLE offline, and invalid http failure`() = runBlocking<Unit> {
        val vm = newViewModel()
        assertEquals(StudioEvalState.BLOCKED, vm.studioEvaluationState.value.overallState)
        assertTrue(vm.studioEvaluationState.value.isGuest)

        setSignedInUser(vm, uid = "uid_state_tester")
        awaitCondition { !vm.studioEvaluationState.value.isGuest }
        assertEquals(StudioEvalState.NOT_CONFIGURED, vm.studioEvaluationState.value.overallState)

        // Remote plain HTTP rejected (HTTPS required)
        vm.updateEvalBackendUrl("http://remote-untrusted.example.com")
        assertEquals(StudioEvalState.FAILED, vm.studioEvaluationState.value.overallState)

        // Offline detection marks loopback endpoint NOT_AVAILABLE rather than READY
        setNetworkOnline(vm, false)
        vm.updateEvalBackendUrl("http://127.0.0.1:8080")
        assertEquals(StudioEvalState.NOT_AVAILABLE, vm.studioEvaluationState.value.overallState)

        // Back online -> READY
        setNetworkOnline(vm, true)
        vm.updateEvalBackendUrl("http://127.0.0.1:8080")
        assertEquals(StudioEvalState.READY, vm.studioEvaluationState.value.overallState)

        // Signed out reverts immediately to BLOCKED
        setSignedOutGuest(vm)
        awaitCondition { vm.studioEvaluationState.value.overallState == StudioEvalState.BLOCKED }
    }

    @Test
    fun `02 Navigation links Studio Evaluation cleanly and ordinary ChatScreen exposes zero provider or eval controls`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        // Ordinary ChatScreen must NEVER show evaluation or provider switch UI
        composeRule.onAllNodesWithTag("eval_screen_title").assertCountEquals(0)
        composeRule.onAllNodesWithTag("eval_comparison_card").assertCountEquals(0)
        composeRule.onAllNodesWithTag("eval_run_benchmark_btn").assertCountEquals(0)

        // Navigate Chat -> Settings -> Advanced Studio -> Evaluation & Reliability
        composeRule.onNodeWithTag("settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_hub_list").performScrollToNode(hasTestTag("settings_item_advanced_studio"))
        composeRule.onNodeWithTag("settings_item_advanced_studio").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("studio_entry_evaluations")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("eval_screen_title").assertIsDisplayed().assertTextContains("Evaluation & Reliability")
        composeRule.onNodeWithTag("eval_state_badge").assertIsDisplayed().assertTextContains("Blocked")
        composeRule.onNodeWithTag("eval_guest_guard_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("eval_run_benchmark_btn").performScrollTo().assertIsNotEnabled()

        // Switch via top Studio section switcher back to Overview cleanly
        composeRule.onNodeWithTag(StudioSection.OVERVIEW.tag).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("advanced_studio_screen_title").assertIsDisplayed()
    }

    @Test
    fun `03 Full HTTP loopback run renders 10 dimensions, failures, regressions, Gemini NOT_AVAILABLE, 14 reliability scenarios, and clear history`() = runBlocking<Unit> {
        val (baseUrl, observedRequests) = startMockEvalHttpServer()
        repository.saveUserProfile(UserProfile(ownerId = "uid_eval_tester", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        setNetworkOnline(vm, true)
        setSignedInUser(vm, uid = "uid_eval_tester")
        awaitCondition { !vm.studioEvaluationState.value.isGuest }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                StudioEvaluationScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToSignIn = {},
                    onSelectStudioSection = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("eval_backend_url_input").performScrollTo().performTextInput(baseUrl)
        composeRule.onNodeWithTag("eval_apply_url_btn").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        assertEquals(StudioEvalState.READY, vm.studioEvaluationState.value.overallState)

        // Sync backend datasets & policy
        composeRule.onNodeWithTag("eval_refresh_btn").performScrollTo().assertIsEnabled().performClick()
        awaitCondition { vm.studioEvaluationState.value.datasets.size == 2 }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("eval_dataset_metadata").performScrollTo().assertTextContains("dev", substring = true)

        // Switch to held-out and back to dev-v1
        composeRule.onNodeWithTag("eval_dataset_heldout_v1").performScrollTo().performClick()
        awaitCondition { vm.studioEvaluationState.value.selectedDatasetVersion == "heldout-v1" }
        composeRule.onNodeWithTag("eval_dataset_dev_v1").performScrollTo().performClick()
        awaitCondition { vm.studioEvaluationState.value.selectedDatasetVersion == "dev-v1" }

        // Run benchmark
        composeRule.onNodeWithTag("eval_run_benchmark_btn").performScrollTo().performClick()
        awaitCondition { vm.studioEvaluationState.value.runs.isNotEmpty() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("eval_run_headline_metrics").performScrollTo().assertTextContains("5/6", substring = true)
        composeRule.onNodeWithTag("eval_cat_A_reasoning").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("eval_failure_dev_fail_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("eval_regression_dev_fail_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("eval_comparison_gemini").performScrollTo().assert(hasAnyDescendant(hasText("NOT_AVAILABLE", substring = true)))
        composeRule.onNodeWithTag("eval_comparison_groq").performScrollTo().assert(hasAnyDescendant(hasText("AVAILABLE_FIXTURE", substring = true)))

        // Run reliability 14-scenario check
        composeRule.onNodeWithTag("eval_run_reliability_btn").performScrollTo().performClick()
        awaitCondition { vm.studioEvaluationState.value.reliabilityReport != null }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("eval_reliability_headline").performScrollTo().assertTextContains("14/14", substring = true)
        composeRule.onNodeWithTag("eval_rel_scenario_s1_retry_429").performScrollTo().assertIsDisplayed()

        // Verify auth & app check headers were attached to real HTTP calls
        assertTrue(observedRequests.any { it.contains("GET /v1/evaluations/datasets auth=true appcheck=true") })
        assertTrue(observedRequests.any { it.contains("POST /v1/evaluations/run auth=true appcheck=true") })
        assertTrue(observedRequests.any { it.contains("POST /v1/evaluations/reliability auth=true appcheck=true") })

        // Clear account run history
        composeRule.onNodeWithTag("eval_clear_history_btn").performScrollTo().performClick()
        awaitCondition { vm.studioEvaluationState.value.runs.isEmpty() }
    }

    @Test
    fun `04 Human approval gate blocks missing human approval, rejects auto_apply via backend, and records explicit approval`() = runBlocking<Unit> {
        val (baseUrl, _) = startMockEvalHttpServer()
        val vm = newViewModel()
        setNetworkOnline(vm, true)
        setSignedInUser(vm, uid = "uid_eval_tester")
        awaitCondition { !vm.studioEvaluationState.value.isGuest }
        vm.updateEvalBackendUrl(baseUrl)
        vm.runEvaluationBenchmark()
        awaitCondition { vm.studioEvaluationState.value.runs.isNotEmpty() }

        // Direct auto_apply = true rejected with 403 AUTO_PROMOTION_DISABLED
        val directClient = DefaultYuzinBackendClient(
            config = YuzinBackendConfig(baseUrl = baseUrl),
            credentials = testCredentialProvider
        )
        val autoRes = directClient.submitEvalApproval(
            BackendEvalApprovalRequestDto(
                approverUid = "uid_eval_tester",
                humanApproved = true,
                targetProvider = "groq",
                targetModel = "llama-3.1-8b-instant",
                runId = "eval_run_1",
                justification = "Attempt auto promotion without manual flag",
                autoApply = true
            )
        )
        assertTrue(autoRes is YuzinBackendResult.Forbidden)
        assertEquals("AUTO_PROMOTION_DISABLED", (autoRes as YuzinBackendResult.Forbidden).code)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                StudioEvaluationScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToSignIn = {},
                    onSelectStudioSection = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Submitting without human checkbox triggers 403 HUMAN_APPROVAL_REQUIRED -> BLOCKED
        composeRule.onNodeWithTag("eval_approval_justification_input").performScrollTo().performTextInput("Reviewed benchmark quality metrics")
        composeRule.onNodeWithTag("eval_submit_approval_btn").performScrollTo().performClick()
        awaitCondition { vm.studioEvaluationState.value.overallState == StudioEvalState.BLOCKED }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("eval_last_error_detail").performScrollTo().assertTextContains("HUMAN_APPROVAL_REQUIRED", substring = true)

        // Check explicit human review checkbox & submit -> succeeds cleanly
        composeRule.onNodeWithTag("eval_human_approval_checkbox").performScrollTo().performClick()
        composeRule.onNodeWithTag("eval_submit_approval_btn").performScrollTo().performClick()
        awaitCondition { vm.studioEvaluationState.value.approvals.isNotEmpty() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("eval_approval_history").performScrollTo().assertIsDisplayed()
        assertEquals("RECORDED_HUMAN_APPROVAL", vm.studioEvaluationState.value.approvals.first().status)
    }

    @Test
    fun `05 Account switch resets evaluation dashboard state cleanly and Room AppDatabase stays on v16`() = runBlocking<Unit> {
        assertEquals(16, db.openHelper.readableDatabase.version)

        val (baseUrl, _) = startMockEvalHttpServer()
        val vm = newViewModel()
        setNetworkOnline(vm, true)
        setSignedInUser(vm, uid = "uid_eval_alpha")
        awaitCondition { vm.studioEvaluationState.value.ownerId == "uid_eval_alpha" }
        vm.updateEvalBackendUrl(baseUrl)
        vm.runEvaluationBenchmark()
        awaitCondition { vm.studioEvaluationState.value.runs.isNotEmpty() }

        // Switching accounts must wipe runs, comparison, reliability & approval history from previous account
        setSignedInUser(vm, uid = "uid_eval_beta")
        awaitCondition { vm.studioEvaluationState.value.ownerId == "uid_eval_beta" }
        assertTrue(vm.studioEvaluationState.value.runs.isEmpty())
        assertTrue(vm.studioEvaluationState.value.approvals.isEmpty())
        assertEquals(null, vm.studioEvaluationState.value.comparisonReport)
        assertEquals(null, vm.studioEvaluationState.value.reliabilityReport)
    }
}
