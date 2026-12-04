package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.MemoryItem
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.proactive.ProactiveManager
import com.example.domain.speech.SpeechRecognitionState
import com.example.ui.screens.MemoriesScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PersonalityScreen
import com.example.ui.screens.PrivacyScreen
import com.example.ui.screens.SignInScreenContent
import com.example.ui.screens.settings.AboutYuzinScreen
import com.example.ui.screens.settings.AdvancedStudioScreen
import com.example.ui.screens.settings.AppearanceSettingsScreen
import com.example.ui.screens.settings.NotificationsSettingsScreen
import com.example.ui.screens.settings.SettingsAccountScreen
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.TestButtonPhase
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class YuzinPhase28_6SettingsAndOnboardingTest {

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
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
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

    private suspend fun awaitCondition(timeoutMs: Long = 3500L, predicate: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(25L, TimeUnit.MILLISECONDS)
            delay(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `01 SettingsHub renders all 9 categories cleanly without exposing raw developer diagnostics on Home`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        val clicked = mutableListOf<String>()
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                SettingsScreen(
                    viewModel = vm,
                    onBack = { clicked.add("back") },
                    onNavigateToAccount = { clicked.add("account") },
                    onNavigateToAppearance = { clicked.add("appearance") },
                    onNavigateToVoice = { clicked.add("voice") },
                    onNavigateToPersonality = { clicked.add("personality") },
                    onNavigateToMemories = { clicked.add("memories") },
                    onNavigateToPrivacy = { clicked.add("privacy") },
                    onNavigateToNotifications = { clicked.add("notifications") },
                    onNavigateToAdvancedStudio = { clicked.add("advanced_studio") },
                    onNavigateToAbout = { clicked.add("about") }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_screen_title").assertIsDisplayed().assertTextContains("Settings")
        composeRule.onNodeWithTag("settings_search_input").assertIsDisplayed()

        // Everyday Settings must NOT render raw diagnostics, training lab, or AI budget telemetry cards directly
        composeRule.onAllNodesWithTag("settings_ai_diagnostics_entry").assertCountEquals(0)
        composeRule.onAllNodesWithTag("settings_training_lab_entry").assertCountEquals(0)
        composeRule.onAllNodesWithTag("ai_budget_card").assertCountEquals(0)
        composeRule.onAllNodesWithTag("safe_diagnostics_card").assertCountEquals(0)

        val expectedTags = listOf(
            "settings_item_account",
            "settings_item_appearance",
            "settings_item_voice",
            "settings_item_personality",
            "settings_item_memories",
            "settings_item_privacy",
            "settings_item_notifications",
            "settings_item_advanced_studio",
            "settings_item_about"
        )
        expectedTags.forEach { tag ->
            composeRule.onNodeWithTag("settings_hub_list").performScrollToNode(hasTestTag(tag))
            composeRule.onNodeWithTag(tag).assertIsDisplayed().assertHeightIsAtLeast(64.dp)
        }

        composeRule.onNodeWithTag("settings_hub_list").performScrollToNode(hasTestTag("settings_item_appearance"))
        composeRule.onNodeWithTag("settings_item_appearance").performClick()
        composeRule.onNodeWithTag("settings_hub_list").performScrollToNode(hasTestTag("settings_item_advanced_studio"))
        composeRule.onNodeWithTag("settings_item_advanced_studio").performClick()
        composeRule.onNodeWithTag("settings_hub_list").performScrollToNode(hasTestTag("settings_item_about"))
        composeRule.onNodeWithTag("settings_item_about").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("appearance", "advanced_studio", "about"), clicked)
    }

    @Test
    fun `02 Settings search filters matching categories and shows clearable empty state`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "LIGHT"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT") {
                SettingsScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToAccount = {},
                    onNavigateToAppearance = {},
                    onNavigateToVoice = {},
                    onNavigateToPersonality = {},
                    onNavigateToMemories = {},
                    onNavigateToPrivacy = {},
                    onNavigateToNotifications = {},
                    onNavigateToAdvancedStudio = {},
                    onNavigateToAbout = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_search_input").performTextInput("theme")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_item_appearance").assertIsDisplayed()
        composeRule.onAllNodesWithTag("settings_item_notifications").assertCountEquals(0)

        composeRule.onNodeWithTag("settings_search_clear_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_item_account").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_search_input").performTextInput("xyznomatch")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_search_empty_card").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_empty_clear_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_item_account").assertIsDisplayed()
    }

    @Test
    fun `03 AppearanceSettingsScreen updates theme mode immediately across System Dark and Light`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.themeMode == "DARK" }

        var observedDark: Boolean? = null
        composeRule.setContent {
            val profile by vm.userProfile.collectAsState()
            MyApplicationTheme(themeMode = profile.themeMode) {
                observedDark = YuzinTheme.colors.isDark
                AppearanceSettingsScreen(viewModel = vm, onBack = {})
            }
        }
        composeRule.waitForIdle()
        assertEquals(true, observedDark)
        composeRule.onNodeWithTag("appearance_preview_card").assertIsDisplayed()

        composeRule.onNodeWithTag("theme_btn_LIGHT").assertIsDisplayed().assertHeightIsAtLeast(64.dp).performClick()
        awaitCondition { vm.userProfile.value.themeMode == "LIGHT" }
        composeRule.waitForIdle()
        assertEquals("LIGHT", repository.getUserProfileSync().themeMode)
        assertEquals(false, observedDark)

        composeRule.onNodeWithTag("theme_btn_DARK").performClick()
        awaitCondition { vm.userProfile.value.themeMode == "DARK" }
        composeRule.waitForIdle()
        assertEquals(true, observedDark)

        composeRule.onNodeWithTag("theme_btn_SYSTEM").performClick()
        awaitCondition { vm.userProfile.value.themeMode == "SYSTEM" }
        composeRule.waitForIdle()
        assertEquals("SYSTEM", repository.getUserProfileSync().themeMode)
    }

    @Test
    fun `04 AdvancedStudioScreen isolates Diagnostics Training Lab and AI budget controls cleanly`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        var openedDiagnostics = false
        var openedTrainingLab = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                AdvancedStudioScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToDiagnostics = { openedDiagnostics = true },
                    onNavigateToTrainingLab = { openedTrainingLab = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("advanced_studio_screen_title").assertIsDisplayed().assertTextContains("Advanced Studio")
        composeRule.onNodeWithTag("settings_ai_diagnostics_entry").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_training_lab_entry").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("ai_budget_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ai_budget_btn_ECONOMY").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertTrue(openedDiagnostics)
        assertTrue(openedTrainingLab)
    }

    @Test
    fun `05 PersonalityScreen clarifies future-turns-only effect and never mutates existing messages`() = runBlocking<Unit> {
        repository.saveUserProfile(
            UserProfile(
                ownerId = "local_user",
                isOnboardingCompleted = true,
                conversationGear = "ADAPTIVE",
                themeMode = "DARK"
            )
        )
        db.conversationDao().insertSession(
            ConversationSession(sessionId = "s_hist", title = "Existing Chat", ownerId = "local_user")
        )
        db.conversationDao().insertMessage(
            ConversationMessage(
                sessionId = "s_hist",
                sender = "yuzin",
                text = "Original calm reply before gear change.",
                ownerId = "local_user"
            )
        )

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        var voiceOpened = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                PersonalityScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToVoice = { voiceOpened = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("personality_active_summary_card").assertIsDisplayed()
        composeRule.onNodeWithTag("personality_future_turns_note").assertIsDisplayed()
        composeRule.onNodeWithTag("personality_open_voice_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(voiceOpened)

        composeRule.onNodeWithTag("gear_card_DEBATE").performScrollTo().performClick()
        awaitCondition { vm.userProfile.value.conversationGear == "DEBATE" }
        composeRule.waitForIdle()

        assertEquals("DEBATE", repository.getUserProfileSync().conversationGear)
        val savedMessages = repository.getMessagesRawSync("local_user")
        assertEquals(1, savedMessages.size)
        assertEquals("Original calm reply before gear change.", savedMessages.first().text)
    }

    @Test
    fun `06 MemoriesScreen shows account scope pause toggle and requires confirmation for single delete and clear all`() = runBlocking<Unit> {
        repository.saveUserProfile(
            UserProfile(ownerId = "local_user", isOnboardingCompleted = true, memoryEnabled = true, themeMode = "DARK")
        )
        val id1 = repository.addMemory(MemoryItem(category = "Preference", content = "Prefers green tea over soda", ownerId = "local_user"))
        val id2 = repository.addMemory(MemoryItem(category = "Project", content = "Building Yuzin 2.0", ownerId = "local_user"))

        val vm = newViewModel()
        awaitCondition { vm.memories.value.size == 2 }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                MemoriesScreen(viewModel = vm, onBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("memories_owner_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("memories_scope_explainer").assertIsDisplayed()

        // Pause memories toggle updates profile cleanly
        composeRule.onNodeWithTag("memories_enabled_switch").performClick()
        awaitCondition { !vm.userProfile.value.memoryEnabled }
        assertFalse(repository.getUserProfileSync().memoryEnabled)

        // Single delete shows confirmation dialog first; cancelling preserves the memory
        composeRule.onNodeWithTag("delete_memory_btn_$id1").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_delete_memory_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        assertEquals(2, repository.getAllMemoriesSync().size)

        // Confirming single delete removes only that memory
        composeRule.onNodeWithTag("delete_memory_btn_$id1").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_delete_memory_btn").performClick()
        awaitCondition { vm.memories.value.size == 1 }
        assertEquals(listOf(id2), repository.getAllMemoriesSync().map { it.id })

        // Clear all memories requires confirmation dialog
        composeRule.onNodeWithTag("clear_memories_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_clear_all_memories_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_clear_all_memories_btn").performClick()
        awaitCondition { vm.memories.value.isEmpty() }
        assertTrue(repository.getAllMemoriesSync().isEmpty())
    }

    @Test
    fun `07 PrivacyScreen explains storage scope exports memories and requires confirmation to erase local data`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        repository.addMemory(MemoryItem(category = "Fact", content = "Drinks black coffee", ownerId = "local_user"))
        db.followUpDao().insertFollowUp(
            ProactiveFollowUp(
                title = "Dentist check",
                normalizedKey = "dentist_check",
                contextSnippet = "How did the dentist appointment go?",
                category = "GENERAL",
                suggestedTimeEpochMillis = System.currentTimeMillis() + 60_000L,
                status = "APPROVED",
                isUserApproved = true,
                ownerId = "local_user"
            )
        )

        val vm = newViewModel()
        awaitCondition { vm.memories.value.isNotEmpty() && vm.allFollowUps.value.isNotEmpty() }

        var memoriesNav = false
        var accountNav = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                PrivacyScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToAccount = { accountNav = true },
                    onNavigateToMemories = { memoriesNav = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("privacy_screen_title").assertIsDisplayed().assertTextContains("Privacy & Data")
        composeRule.onNodeWithTag("privacy_storage_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("privacy_scope_card").assertIsDisplayed()

        composeRule.onNodeWithTag("privacy_open_memories_btn").performClick()
        composeRule.onNodeWithTag("privacy_open_account_btn").performClick()
        assertTrue(memoriesNav)
        assertTrue(accountNav)

        // Export writes memories to clipboard
        composeRule.onNodeWithTag("export_data_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val exportedText = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(exportedText.contains("Drinks black coffee"))

        // Clear followups clears followups while preserving memories
        composeRule.onNodeWithTag("clear_followups_btn").performScrollTo().performClick()
        awaitCondition { vm.allFollowUps.value.isEmpty() }
        assertEquals(1, repository.getAllMemoriesSync().size)

        // Purge local data requires confirmation dialog before deleting
        composeRule.onNodeWithTag("purge_data_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_purge_data_btn").assertIsDisplayed().performClick()
        awaitCondition { vm.memories.value.isEmpty() }
        assertTrue(repository.getAllMemoriesSync().isEmpty())
    }

    @Test
    fun `08 NotificationsSettingsScreen toggles persist cleanly and navigate to Actions`() = runBlocking<Unit> {
        repository.saveUserProfile(
            UserProfile(
                ownerId = "local_user",
                isOnboardingCompleted = true,
                globalNotificationsPaused = false,
                proactiveEnabled = true,
                quietHoursEnabled = true
            )
        )
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        var openedActions = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                NotificationsSettingsScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToActions = { openedActions = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("notifications_screen_title").assertIsDisplayed().assertTextContains("Notifications")
        composeRule.onNodeWithTag("notif_settings_pause_all_switch").performClick()
        awaitCondition { vm.userProfile.value.globalNotificationsPaused }
        composeRule.onNodeWithTag("notifications_paused_banner").assertIsDisplayed()

        composeRule.onNodeWithTag("notif_settings_quiet_hours_switch").performScrollTo().performClick()
        awaitCondition { !vm.userProfile.value.quietHoursEnabled }

        composeRule.onNodeWithTag("notif_open_actions_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(openedActions)
    }

    @Test
    fun `09 AboutYuzinScreen shows real version BuildConfig metadata and navigation links`() {
        var privacyClicked = false
        var studioClicked = false

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT") {
                AboutYuzinScreen(
                    onBack = {},
                    onNavigateToPrivacy = { privacyClicked = true },
                    onNavigateToAdvancedStudio = { studioClicked = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("about_screen_title").assertIsDisplayed().assertTextContains("About Yuzin")
        composeRule.onNodeWithTag("about_version_text")
            .assertIsDisplayed()
            .assertTextContains("Version ${BuildConfig.VERSION_NAME}", substring = true)

        composeRule.onNodeWithTag("about_open_privacy_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("about_open_studio_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(privacyClicked)
        assertTrue(studioClicked)
    }

    @Test
    fun `10 OnboardingScreen offers welcome theme selection TTS preview without auto mic permission and skip`() = runBlocking<Unit> {
        val vm = newViewModel()
        delay(100L)

        var finished = false
        composeRule.setContent {
            val profile by vm.userProfile.collectAsState()
            MyApplicationTheme(themeMode = profile.themeMode) {
                OnboardingScreen(
                    viewModel = vm,
                    onFinished = { finished = true }
                )
            }
        }
        composeRule.waitForIdle()

        // No automatic microphone permission or speech capture starts during onboarding launch
        assertEquals(SpeechRecognitionState.Idle, vm.speechState.value)

        composeRule.onNodeWithTag("onboarding_theme_card").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_theme_LIGHT").assertHeightIsAtLeast(48.dp).performClick()
        awaitCondition { vm.userProfile.value.themeMode == "LIGHT" }

        composeRule.onNodeWithText("Step 1 of 9").assertIsDisplayed()

        // Advance to Step 4 Voice Presentation & Preview
        repeat(3) {
            composeRule.onNodeWithTag("onboarding_continue_button").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("preview_voice_btn").performScrollTo().assertIsDisplayed().performClick()
        awaitCondition {
            val status = vm.buttonTestStatuses.value["onboarding_preview"]
            status != null && status.phase != TestButtonPhase.IDLE
        }
        assertEquals(SpeechRecognitionState.Idle, vm.speechState.value)

        // Skip finishes onboarding cleanly
        composeRule.onNodeWithTag("skip_onboarding_button").assertIsDisplayed().performClick()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }
        assertTrue(finished)
    }

    @Test
    fun `11 SettingsAccountScreen and SignInScreenContent handle Guest SignedIn and Error states cleanly`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        var openDedicated = false
        var signedOutClicked = false
        var screenMode by mutableIntStateOf(0)

        composeRule.setContent {
            when (screenMode) {
                0 -> MyApplicationTheme(themeMode = "DARK") {
                    SettingsAccountScreen(
                        viewModel = vm,
                        onBack = {},
                        onNavigateToSignIn = { openDedicated = true }
                    )
                }
                1 -> MyApplicationTheme(themeMode = "LIGHT") {
                    SignInScreenContent(
                        authState = AuthState.SignedIn(
                            uid = "uid_123",
                            displayName = "Alex Rivera",
                            email = "alex@example.com"
                        ),
                        syncSummary = SyncStatusSummary(),
                        isNetworkOnline = true,
                        accountStatusMessage = "Cloud backup healthy",
                        onSignInWithGoogle = {},
                        onContinueAsGuest = {},
                        onSyncNow = {},
                        onRequestSignOut = { signedOutClicked = true },
                        onDismissStatusMessage = {},
                        onBack = {}
                    )
                }
                else -> MyApplicationTheme(themeMode = "DARK") {
                    SignInScreenContent(
                        authState = AuthState.Error("Google sign-in timed out"),
                        syncSummary = SyncStatusSummary(),
                        isNetworkOnline = false,
                        accountStatusMessage = null,
                        onSignInWithGoogle = {},
                        onContinueAsGuest = {},
                        onSyncNow = {},
                        onRequestSignOut = {},
                        onDismissStatusMessage = {},
                        onBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_account_screen_title").assertIsDisplayed().assertTextContains("Your Account")
        composeRule.onNodeWithTag("account_google_signin_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("open_dedicated_signin_btn").performScrollTo().performClick()
        assertTrue(openDedicated)

        // Render SignInScreenContent in SignedIn state and verify Sign Out action
        screenMode = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signin_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("signin_account_name").assertTextContains("Alex Rivera")
        composeRule.onNodeWithTag("signin_signout_button").performClick()
        assertTrue(signedOutClicked)

        // Render SignInScreenContent in Error state
        screenMode = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signin_error_text").assertIsDisplayed().assertTextContains("Google sign-in timed out")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w900dp-h1200dp")
    fun `12 SettingsHub renders cleanly on wide tablet screen without clipping or missing categories`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true, themeMode = "DARK"))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                SettingsScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToAccount = {},
                    onNavigateToAppearance = {},
                    onNavigateToVoice = {},
                    onNavigateToPersonality = {},
                    onNavigateToMemories = {},
                    onNavigateToPrivacy = {},
                    onNavigateToNotifications = {},
                    onNavigateToAdvancedStudio = {},
                    onNavigateToAbout = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_hub_list").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_item_account").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("settings_hub_list").performScrollToNode(hasTestTag("settings_item_about"))
        composeRule.onNodeWithTag("settings_item_about").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        assertNotNull(vm.userProfile.value)
    }
}
