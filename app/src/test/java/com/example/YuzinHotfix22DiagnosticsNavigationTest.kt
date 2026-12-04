package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.AuthState
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.GeminiDiagnosticResult
import com.example.domain.ai.ModelGenerationProfile
import com.example.domain.proactive.ProactiveManager
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.settings.AdvancedStudioScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.TestButtonPhase
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.AppCheckRuntimeStatus
import com.example.util.AppCheckStatusTracker
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.delay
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
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinHotfix22DiagnosticsNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        clearAppDatabaseSingleton()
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
                AppDatabase.MIGRATION_12_13
            )
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
        installDatabaseSingletonForTests(db)
        ProactiveManager.clearDeliveredCacheForTest()
        AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus()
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
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(60L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        db.close()
        clearAppDatabaseSingleton()
        FirebaseApp.getApps(app).toList().forEach {
            try { it.delete() } catch (_: Exception) {}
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
        return YuzinViewModel(app).also { createdViewModels.add(it) }
    }

    private suspend fun awaitCondition(timeoutMs: Long = 2500L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(25L, TimeUnit.MILLISECONDS)
            delay(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun swapProbeService(vm: YuzinViewModel, fake: GeminiApiService) {
        val engineField = YuzinViewModel::class.java.getDeclaredField("conversationEngine")
        engineField.isAccessible = true
        engineField.set(vm, ConversationEngine(fake, app))

        val geminiField = YuzinViewModel::class.java.getDeclaredField("geminiService")
        geminiField.isAccessible = true
        geminiField.set(vm, fake)
    }

    private class FakeProbeService(
        private val probeProvider: () -> GeminiDiagnosticResult
    ) : GeminiApiService() {
        override suspend fun runLiveConnectivityProbe(context: Context?): GeminiDiagnosticResult {
            val res = probeProvider()
            lastRuntimeDiagnostic = res.diagnostic
            return res
        }

        override suspend fun generateContentWithProfile(
            context: Context?,
            systemInstruction: String,
            conversationHistory: List<Pair<String, String>>,
            userMessage: String,
            profile: ModelGenerationProfile
        ): GeminiDiagnosticResult = runLiveConnectivityProbe(context)
    }

    @Test
    fun `01 AdvancedStudioScreen displays AI Connectivity & Diagnostics entry cleanly`() {
        val vm = newViewModel()
        var openedDiagnostics = false

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                AdvancedStudioScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToDiagnostics = { openedDiagnostics = true },
                    onNavigateToTrainingLab = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_ai_diagnostics_entry")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()

        assertTrue(openedDiagnostics)
    }

    @Test
    fun `02 YuzinApp full navigation from Chat settings button to Settings to Advanced Studio to DiagnosticsScreen and back`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        // 1. Open Settings Hub from Chat top-bar gear icon
        composeRule.onNodeWithTag("settings_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen_title").assertIsDisplayed()

        // 2. Open Advanced Studio -> AI Connectivity & Diagnostics
        composeRule.onNodeWithTag("settings_hub_list").performScrollToNode(hasTestTag("settings_item_advanced_studio"))
        composeRule.onNodeWithTag("settings_item_advanced_studio").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_ai_diagnostics_entry").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // 3. Dedicated Diagnostics screen opens in Guest mode with Back button returning to Advanced Studio -> Settings
        composeRule.onNodeWithTag("diagnostics_screen_title")
            .assertIsDisplayed()
            .assertTextContains("AI Connectivity & Diagnostics", substring = true)
        composeRule.onNodeWithTag("diagnostics_guest_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("diagnostics_test_gemini_btn").assertIsDisplayed().assertHeightIsAtLeast(48.dp)

        composeRule.onNodeWithTag("diagnostics_back_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("advanced_studio_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_ai_diagnostics_entry").assertIsDisplayed()

        composeRule.onNodeWithTag("advanced_studio_back_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen_title").assertIsDisplayed()
    }

    @Test
    fun `03 YuzinApp Chat AI status pill navigates directly to dedicated DiagnosticsScreen`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chat_ai_status_pill").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("diagnostics_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("diagnostics_test_gemini_btn").assertIsDisplayed()
    }

    @Test
    fun `04 DiagnosticsScreen renders all 8 required checks and Copy Diagnostics Report redacts PII in Guest mode`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", userName = "AtharvaSecretName", themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.userName == "AtharvaSecretName" }
        assertEquals(AuthState.Guest, vm.authState.value)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                DiagnosticsScreen(viewModel = vm, onBack = {}, onNavigateToSignIn = {})
            }
        }
        composeRule.waitForIdle()

        listOf(
            "firebase_init",
            "live_gemini",
            "google_search",
            "google_sign_in",
            "speech_recognition",
            "text_to_speech",
            "reminder_alerts",
            "app_launching"
        ).forEach { id ->
            composeRule.onNodeWithTag("diagnostic_check_$id").performScrollTo().assertIsDisplayed()
        }

        composeRule.onNodeWithTag("copy_safe_diagnostics_btn")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()

        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(copied.contains("=== YUZIN SAFE DEVICE DIAGNOSTICS ==="))
        assertTrue(copied.contains("Auth Mode: GUEST"))
        assertFalse(copied.contains("AtharvaSecretName"))
        assertFalse(copied.contains("AIza"))
    }

    @Test
    fun `05 DiagnosticsScreen displays exact failure category and actionable guidance for all 8 failure types`() = runBlocking<Unit> {
        val cases = listOf(
            AiDiagnostic.configOrAuthFailure("API disabled", 401) to "Configuration / Authentication Failure",
            AiDiagnostic.appCheckFailure("403 App Check token rejected") to "App Check Failure",
            AiDiagnostic.networkFailure("Unable to resolve host") to "Network Failure",
            AiDiagnostic.modelUnavailable("gemini-3.8-flash", "404 Not Found", 404) to "Model Unavailable",
            AiDiagnostic.quotaExceeded("429 RESOURCE_EXHAUSTED") to "Rate Limited",
            AiDiagnostic.serviceUnavailable("gemini-3.8-flash", "503 Service Unavailable", 503) to "Service Unavailable",
            AiDiagnostic.emptyResponse("gemini-3.8-flash") to "Empty Response",
            AiDiagnostic.unknownFailure("gemini-3.8-flash", "Mystery exception") to "Unknown Failure"
        )

        var currentDiag = cases.first().first
        val vm = newViewModel()
        swapProbeService(vm, FakeProbeService {
            GeminiDiagnosticResult(
                isSuccess = false,
                text = null,
                diagnostic = currentDiag,
                modelUsed = currentDiag.modelAttempted ?: GeminiApiService.FALLBACK_MODEL
            )
        })

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                DiagnosticsScreen(viewModel = vm, onBack = {}, onNavigateToSignIn = {})
            }
        }
        composeRule.waitForIdle()

        for ((diag, expectedCategory) in cases) {
            currentDiag = diag
            composeRule.onNodeWithTag("diagnostics_test_gemini_btn").performScrollTo().performClick()
            awaitCondition { vm.liveProbeStatus.value.phase != TestButtonPhase.REQUESTING && vm.latestDiagnostic.value == diag }
            composeRule.waitForIdle()

            assertEquals(TestButtonPhase.ERROR, vm.liveProbeStatus.value.phase)
            composeRule.onNodeWithTag("diagnostics_live_probe_card").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("diagnostics_probe_category")
                .assertIsDisplayed()
                .assertTextContains(expectedCategory, substring = true)
            composeRule.onNodeWithTag("diagnostics_probe_guidance")
                .assertIsDisplayed()
                .assertTextContains(diag.actionableGuidance.take(18), substring = true)
        }
    }

    @Test
    fun `06 GeminiApiService classifyException maps gRPC RESOURCE_EXHAUSTED, SSLHandshake, developer_error, and no candidates accurately`() {
        assertEquals(
            AiDiagnosticCode.QUOTA_EXCEEDED,
            GeminiApiService.classifyException(RuntimeException("gRPC RESOURCE_EXHAUSTED quota exceeded")).code
        )
        assertEquals(
            AiDiagnosticCode.NETWORK_FAILURE,
            GeminiApiService.classifyException(SSLHandshakeException("Connection closed by peer")).code
        )
        assertEquals(
            AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE,
            GeminiApiService.classifyException(RuntimeException("DEVELOPER_ERROR unauthorized caller")).code
        )
        assertEquals(
            AiDiagnosticCode.MODEL_UNAVAILABLE,
            GeminiApiService.classifyException(RuntimeException("Model is not supported for generateContent")).code
        )
        assertEquals(
            AiDiagnosticCode.SERVICE_UNAVAILABLE,
            GeminiApiService.classifyException(RuntimeException("Model overloaded right now")).code
        )
        assertEquals(
            AiDiagnosticCode.EMPTY_RESPONSE,
            GeminiApiService.classifyException(RuntimeException("Server returned no candidates")).code
        )
    }

    @Test
    fun `07 Genuine GeminiApiService runLiveConnectivityProbe never returns fake success when FirebaseApp is absent`() = runBlocking<Unit> {
        FirebaseApp.getApps(app).toList().forEach {
            try { it.delete() } catch (_: Exception) {}
        }
        val realService = GeminiApiService(app)
        val probeResult = realService.runLiveConnectivityProbe(app)

        assertFalse("Real connectivity probe must never fake success when unconfigured", probeResult.isSuccess)
        assertFalse(probeResult.diagnostic.isLiveVerified)
        assertEquals(AiDiagnosticCode.FIREBASE_NOT_INITIALIZED, probeResult.diagnostic.code)
    }
}
