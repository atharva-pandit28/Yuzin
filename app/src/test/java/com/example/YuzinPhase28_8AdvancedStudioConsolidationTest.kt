package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
import com.example.domain.ai.AiBudgetMode
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.knowledge.rag.EmbeddingProviderStatus
import com.example.domain.knowledge.studio.DocumentImportMetadataInput
import com.example.domain.proactive.ProactiveManager
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.TrainingLabScreen
import com.example.ui.screens.settings.AdvancedStudioScreen
import com.example.ui.screens.studio.AdvancedStudioCatalog
import com.example.ui.screens.studio.KnowledgeStudioScreen
import com.example.ui.screens.studio.StudioSection
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.AppCheckRuntimeStatus
import com.example.util.AppCheckStatusTracker
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase28_8AdvancedStudioConsolidationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("yuzin_training_lab_infra", Context.MODE_PRIVATE).edit().clear().commit()
        SemanticKnowledgeRetriever.clearApprovedLibraryChunks()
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
        SemanticKnowledgeRetriever.clearApprovedLibraryChunks()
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
        Thread.sleep(60L)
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
        return YuzinViewModel(app).also { createdViewModels.add(it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun setSignedInUser(
        vm: YuzinViewModel,
        uid: String,
        email: String = "$uid@example.com",
        displayName: String = "Studio Tester"
    ) {
        val authField = vm.authManager.javaClass.getDeclaredField("_authState").apply { isAccessible = true }
        val flow = authField.get(vm.authManager) as MutableStateFlow<AuthState>
        flow.value = AuthState.SignedIn(
            uid = uid,
            email = email,
            displayName = displayName
        )
    }

    private suspend fun awaitCondition(timeoutMs: Long = 3500L, predicate: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(25L, TimeUnit.MILLISECONDS)
            delay(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `01 YuzinApp navigates seamlessly through Consolidated Advanced Studio sections and returns cleanly`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        // Chat -> Settings -> Advanced Studio Overview
        composeRule.onNodeWithTag("settings_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_hub_list").performScrollToNode(hasTestTag("settings_item_advanced_studio"))
        composeRule.onNodeWithTag("settings_item_advanced_studio").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("advanced_studio_screen_title").assertIsDisplayed().assertTextContains("Advanced Studio")
        composeRule.onNodeWithTag("studio_section_switcher").assertIsDisplayed()

        // Studio Overview -> Knowledge Studio
        composeRule.onNodeWithTag("studio_entry_knowledge_studio")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("knowledge_studio_title").assertIsDisplayed().assertTextContains("Knowledge Studio")
        composeRule.onNodeWithTag("knowledge_rag_boundary_banner").assertIsDisplayed()

        // Knowledge Studio -> Training Lab via section switcher
        composeRule.onNodeWithTag(StudioSection.TRAINING.tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("training_lab_title").assertIsDisplayed()
        composeRule.onAllNodesWithTag("training_tab_knowledge").assertCountEquals(0)

        // Training Lab -> Diagnostics via section switcher
        composeRule.onNodeWithTag(StudioSection.DIAGNOSTICS.tag).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("diagnostics_screen_title").assertIsDisplayed()

        // Back from Diagnostics returns to Advanced Studio Overview (without stacked Studio clutter), then back to Settings
        composeRule.onNodeWithTag("diagnostics_back_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("advanced_studio_screen_title").assertIsDisplayed()

        composeRule.onNodeWithTag("advanced_studio_back_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen_title").assertIsDisplayed()
    }

    @Test
    fun `02 Chat AI status pill opens Diagnostics and switcher navigates cleanly back to Chat or Overview`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "LIGHT"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT") {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chat_ai_status_pill").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("diagnostics_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_section_switcher").assertIsDisplayed()

        // Switch from Diagnostics to Overview via switcher bar -> Back goes cleanly to Chat
        composeRule.onNodeWithTag(StudioSection.OVERVIEW.tag).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("advanced_studio_screen_title").assertIsDisplayed()

        composeRule.onNodeWithTag("advanced_studio_back_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_ai_status_pill").assertIsDisplayed()
    }

    @Test
    fun `03 AdvancedStudioScreen reports truthful initial telemetry, updates recent activity on real ingest, and persists AI budget policy`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                AdvancedStudioScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToDiagnostics = {},
                    onNavigateToTrainingLab = {},
                    onNavigateToKnowledgeStudio = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("studio_entry_knowledge_studio").assertIsDisplayed().assertTextContains("0/0 approved docs", substring = true)
        composeRule.onNodeWithTag("settings_training_lab_entry").assertIsDisplayed().assertTextContains("0 datasets", substring = true)
        composeRule.onNodeWithTag("studio_recent_activity_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("studio_recent_activity_empty").assertIsDisplayed()

        // Future Intelligence Readiness & AI budget controls present
        composeRule.onNodeWithTag("studio_future_readiness_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("studio_future_knowledge_engine").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_future_emotional_intelligence").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_future_memory_intelligence").assertIsDisplayed()

        composeRule.onNodeWithTag("ai_budget_btn_ECONOMY").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        awaitCondition { vm.aiUsageSnapshot.value.budgetMode == AiBudgetMode.ECONOMY }
        assertEquals(AiBudgetMode.ECONOMY, vm.aiUsageSnapshot.value.budgetMode)

        // Real sign-in + ingest updates recent activity truthfully without fake items
        setSignedInUser(vm, uid = "uid_studio_activity")
        delay(50L)
        vm.knowledgeStudioManager.ingestBytes(
            bytes = "Hybrid RAG combines sparse BM25 lexical matching with semantic reciprocal rank fusion.".toByteArray(Charsets.UTF_8),
            fileName = "hybrid_rag_spec.txt",
            metadata = DocumentImportMetadataInput(source = "Architecture Spec", license = "Apache-2.0")
        )
        awaitCondition { vm.knowledgeStudioState.value.documents.isNotEmpty() }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("studio_recent_activity_empty").assertCountEquals(0)
        composeRule.onNodeWithTag("studio_entry_knowledge_studio").performScrollTo().assertTextContains("0/1 approved docs", substring = true)
    }

    @Test
    fun `04 KnowledgeStudioScreen supports Guest guard, 5 tabs, Signed-In ingest approve retrieval testing, and delete confirmation dialog`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                KnowledgeStudioScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToSignIn = {},
                    onSelectStudioSection = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Guest Read-Only checks on Overview
        composeRule.onNodeWithTag("knowledge_studio_guest_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("knowledge_overview_card").assertIsDisplayed()
        composeRule.onNodeWithTag("knowledge_overview_import_btn").assertIsNotEnabled()
        assertEquals(
            EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED,
            vm.knowledgeStudioState.value.intelligence.embeddingStatus
        )

        // Sign in and ingest real document
        setSignedInUser(vm, uid = "uid_ks_user")
        delay(60L)
        vm.knowledgeStudioManager.ingestBytes(
            bytes = "Kepler planetary laws describe elliptical orbits with equal areas swept in equal times.".toByteArray(Charsets.UTF_8),
            fileName = "kepler_orbits.txt",
            metadata = DocumentImportMetadataInput(source = "Astronomy Primer", license = "CC-BY-4.0")
        )
        awaitCondition { vm.knowledgeStudioState.value.documents.isNotEmpty() }
        val doc = vm.knowledgeStudioState.value.documents.first()

        // Switch to Sources & Docs tab, approve doc
        composeRule.onNodeWithTag("knowledge_tab_sources").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("knowledge_doc_card_${doc.docId}").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("knowledge_approve_btn_${doc.docId}").performScrollTo().performClick()
        awaitCondition {
            db.knowledgeStudioDao().getDocumentById(doc.docId)?.approvalStatus == "APPROVED"
        }

        // Switch to Retrieval Testing tab and verify live search retrieves approved chunks
        composeRule.onNodeWithTag("knowledge_tab_testing").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("knowledge_search_input").performScrollTo().performTextInput("Kepler elliptical")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("knowledge_search_results").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Astronomy Primer", substring = true).fetchSemanticsNodes().isNotEmpty())

        // Switch to Indexing & Config and Ingestion & Feeds
        composeRule.onNodeWithTag("knowledge_tab_indexing").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rag_embedding_status_card").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("knowledge_tab_ingestion").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("knowledge_live_empty_card").performScrollTo().assertIsDisplayed()

        // Return to Sources & Docs, verify Delete confirmation dialog protects against accidental deletion
        composeRule.onNodeWithTag("knowledge_tab_sources").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("knowledge_delete_btn_${doc.docId}").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("knowledge_confirm_delete_btn_${doc.docId}").assertIsDisplayed()

        // Dismiss first via Cancel -> document still exists
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        assertNotNull(db.knowledgeStudioDao().getDocumentById(doc.docId))

        // Confirm delete -> document securely removed
        composeRule.onNodeWithTag("knowledge_delete_btn_${doc.docId}").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("knowledge_confirm_delete_btn_${doc.docId}").performClick()
        awaitCondition { db.knowledgeStudioDao().getDocumentById(doc.docId) == null }
        assertNull(db.knowledgeStudioDao().getDocumentById(doc.docId))
    }

    @Test
    fun `05 TrainingLabScreen focused consolidation hides Knowledge tabs, exposes Teacher Council readiness and preserves truthful infra state`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        var openedKnowledge = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                TrainingLabScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToSignIn = {},
                    onNavigateToKnowledgeStudio = { openedKnowledge = true },
                    onSelectStudioSection = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Redundant Knowledge tabs omitted in focused mode
        composeRule.onAllNodesWithTag("training_tab_knowledge").assertCountEquals(0)
        composeRule.onAllNodesWithTag("training_tab_intelligence").assertCountEquals(0)
        composeRule.onAllNodesWithTag("training_tab_ingestion").assertCountEquals(0)

        // Overview shortcut links cleanly to Knowledge Studio
        composeRule.onNodeWithTag("training_open_knowledge_studio_btn")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(openedKnowledge)

        // Governance tab renders Future Teacher Council Readiness truthfully (OpenAI & Claude Not configured)
        composeRule.onNodeWithTag("training_tab_history").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("training_teacher_council_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("teacher_council_teacher_openai")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("Not configured", substring = true)))
        composeRule.onNodeWithTag("teacher_council_teacher_claude")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("Not configured", substring = true)))
        assertEquals(2, AdvancedStudioCatalog.teacherCouncilSpecs.size)

        // Infra tab shows truthful unconfigured cloud infra summary
        composeRule.onNodeWithTag("training_tab_infra").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("training_infra_summary_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `06 DiagnosticsScreen renders all 8 categorized cards, 8 checks, and PII-redacted diagnostics copy`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", userName = "PrivateTesterName", isOnboardingCompleted = true, themeMode = "LIGHT"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.userName == "PrivateTesterName" }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT") {
                DiagnosticsScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToSignIn = {},
                    onSelectStudioSection = {}
                )
            }
        }
        composeRule.waitForIdle()

        val expectedCategories = listOf(
            "diag_category_app_health",
            "diag_category_backend_providers",
            "diag_category_auth_sync",
            "diag_category_knowledge_system",
            "diag_category_voice_audio",
            "diag_category_database_storage",
            "diag_category_permissions",
            "diag_category_recent_errors"
        )
        expectedCategories.forEach { tag ->
            composeRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
        }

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

        composeRule.onNodeWithTag("copy_safe_diagnostics_btn").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(copied.contains("=== YUZIN SAFE DEVICE DIAGNOSTICS ==="))
        assertFalse(copied.contains("PrivateTesterName"))
    }

    @Test
    @Config(sdk = [36], qualifiers = "w900dp-h1200dp")
    fun `07 Tablet EXPANDED layout renders AdvancedStudio Overview and Diagnostics categories cleanly with 48dp touch targets`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                AdvancedStudioScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToDiagnostics = {},
                    onNavigateToTrainingLab = {},
                    onNavigateToKnowledgeStudio = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("studio_overview_status_grid").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_entry_knowledge_studio").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("settings_training_lab_entry").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("settings_ai_diagnostics_entry").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        StudioSection.entries.forEach { sec ->
            composeRule.onNodeWithTag(sec.tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun `08 Account ownership boundaries isolate Studio data per ownerId and Room AppDatabase stays on v16`() = runBlocking<Unit> {
        val dbVersion = db.openHelper.readableDatabase.version
        assertEquals(16, dbVersion)

        val vm = newViewModel()
        setSignedInUser(vm, uid = "uid_alpha_owner")
        delay(50L)
        vm.knowledgeStudioManager.ingestBytes(
            bytes = "Alpha owner isolated document content about quantum electrodynamics.".toByteArray(Charsets.UTF_8),
            fileName = "alpha_only.txt",
            metadata = DocumentImportMetadataInput(source = "Alpha Corpus", license = "MIT")
        )
        awaitCondition { vm.knowledgeStudioState.value.documents.size == 1 }
        assertEquals("uid_alpha_owner", vm.knowledgeStudioState.value.documents.first().ownerId)

        // Switch to Beta account -> Alpha's document must NEVER leak into Beta's state
        setSignedInUser(vm, uid = "uid_beta_owner")
        awaitCondition { vm.knowledgeStudioState.value.documents.isEmpty() }
        assertTrue(vm.knowledgeStudioState.value.documents.isEmpty())
    }
}
