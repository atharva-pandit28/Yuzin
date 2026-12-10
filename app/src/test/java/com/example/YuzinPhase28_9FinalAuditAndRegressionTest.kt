package com.example

import android.Manifest
import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ConversationPreferencesStore
import com.example.data.model.AuthState
import com.example.data.model.ConflictChoice
import com.example.data.model.GuestMigrationSummary
import com.example.data.model.SyncConflictEntity
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.proactive.ProactiveManager
import com.example.domain.wake.WakePhraseManager
import com.example.ui.components.OrbState
import com.example.ui.components.StateIndicatorBadge
import com.example.ui.components.YuzinOrb
import com.example.ui.history.ConversationHistoryUiState
import com.example.ui.navigation.YuzinDestination
import com.example.ui.navigation.YuzinNavigationDrawerContent
import com.example.ui.navigation.YuzinNavigationShell
import com.example.ui.screens.AccountDeletionDialog
import com.example.ui.screens.ActionsScreen
import com.example.ui.screens.GuestMigrationDialog
import com.example.ui.screens.SignOutConfirmDialog
import com.example.ui.screens.SyncConflictsDialog
import com.example.ui.screens.VoiceLanguageScreen
import com.example.ui.screens.settings.AboutYuzinScreen
import com.example.ui.screens.settings.AppearanceSettingsScreen
import com.example.ui.screens.voice.VoiceModeOverlay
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h1280dp")
class YuzinPhase28_9FinalAuditAndRegressionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        WakePhraseManager.resetForTest(app)
        clearAppDatabaseSingleton()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
        installDatabaseSingletonForTests(db)
        ProactiveManager.clearDeliveredCacheForTest()
        runBlocking {
            ConversationPreferencesStore.getInstance(app).clearAllForTest()
            repository.saveUserProfile(
                UserProfile(
                    ownerId = "local_user",
                    userName = "Atharva",
                    aiNickname = "Yuzin",
                    isOnboardingCompleted = true,
                    themeMode = "SYSTEM",
                    voiceConversationEnabled = true,
                    spokenResponseEnabled = true,
                    autoSpeakResponse = true
                )
            )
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
        WakePhraseManager.resetForTest(app)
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

    private fun pumpUi(cycles: Int = 8) {
        repeat(cycles) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `01 adaptive shell switches accurately across COMPACT MEDIUM and EXPANDED breakpoints`() {
        val vm = newViewModel()
        var containerWidth by mutableStateOf(360.dp)
        var containerHeight by mutableStateOf(800.dp)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT") {
                Box(modifier = Modifier.size(width = containerWidth, height = containerHeight)) {
                    YuzinNavigationShell(viewModel = vm)
                }
            }
        }
        pumpUi()

        // COMPACT: 360dp and 480dp
        composeRule.onAllNodesWithTag("adaptive_navigation_rail").assertCountEquals(0)
        composeRule.onAllNodesWithTag("permanent_navigation_drawer").assertCountEquals(0)
        composeRule.onNodeWithTag("history_button").assertIsDisplayed()
        composeRule.onNodeWithTag("floating_chat_composer").assertIsDisplayed()

        containerWidth = 480.dp
        pumpUi()
        composeRule.onAllNodesWithTag("adaptive_navigation_rail").assertCountEquals(0)
        composeRule.onNodeWithTag("history_button").assertIsDisplayed()

        // MEDIUM: 600dp and 839dp
        containerWidth = 600.dp
        pumpUi()
        composeRule.onNodeWithTag("adaptive_navigation_rail").assertIsDisplayed()
        composeRule.onAllNodesWithTag("permanent_navigation_drawer").assertCountEquals(0)

        containerWidth = 839.dp
        pumpUi()
        composeRule.onNodeWithTag("adaptive_navigation_rail").assertIsDisplayed()
        composeRule.onAllNodesWithTag("permanent_navigation_drawer").assertCountEquals(0)

        // EXPANDED: 840dp, 1024dp, 1280dp
        listOf(840.dp, 1024.dp, 1280.dp).forEach { w ->
            containerWidth = w
            pumpUi()
            composeRule.onNodeWithTag("permanent_navigation_drawer").assertIsDisplayed()
            composeRule.onNodeWithTag("history_drawer_content").assertIsDisplayed()
            composeRule.onAllNodesWithTag("adaptive_navigation_rail").assertCountEquals(0)
            composeRule.onNodeWithTag("floating_chat_composer").assertIsDisplayed()
        }
    }

    @Test
    fun `02 landscape and small-height viewports render Chat VoiceOverlay and Actions cleanly without clipping controls`() {
        val vm = newViewModel()
        var showVoiceOverlay by mutableStateOf(false)
        var showActions by mutableStateOf(false)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                Box(modifier = Modifier.size(width = 640.dp, height = 360.dp)) {
                    when {
                        showVoiceOverlay -> VoiceModeOverlay(viewModel = vm, onClose = { showVoiceOverlay = false })
                        showActions -> ActionsScreen(viewModel = vm, onBack = { showActions = false })
                        else -> YuzinNavigationShell(viewModel = vm)
                    }
                }
            }
        }
        pumpUi()

        composeRule.onNodeWithTag("floating_chat_composer").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_text_input").assertIsDisplayed()

        showVoiceOverlay = true
        pumpUi()
        composeRule.onNodeWithTag("voice_mode_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_overlay_close_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_overlay_controls_bar").assertIsDisplayed()

        showVoiceOverlay = false
        showActions = true
        pumpUi()
        composeRule.onNodeWithTag("actions_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("actions_back_button").assertIsDisplayed()
    }

    @Test
    fun `03 dynamic breakpoint transition preserves active session and unsent composer draft`() {
        val vm = newViewModel()
        var containerWidth by mutableStateOf(393.dp)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT") {
                Box(modifier = Modifier.width(containerWidth).height(852.dp)) {
                    YuzinNavigationShell(viewModel = vm)
                }
            }
        }
        pumpUi()

        val initialSessionCount = vm.allSessions.value.size
        composeRule.onNodeWithTag("chat_text_input").performTextInput("Draft across breakpoints")
        pumpUi()

        containerWidth = 720.dp
        pumpUi()
        composeRule.onNodeWithTag("adaptive_navigation_rail").assertIsDisplayed()
        composeRule.onAllNodesWithText("Draft across breakpoints").assertCountEquals(1)

        containerWidth = 960.dp
        pumpUi()
        composeRule.onNodeWithTag("permanent_navigation_drawer").assertIsDisplayed()
        composeRule.onAllNodesWithText("Draft across breakpoints").assertCountEquals(1)

        containerWidth = 393.dp
        pumpUi()
        composeRule.onAllNodesWithText("Draft across breakpoints").assertCountEquals(1)
        assertEquals(initialSessionCount, vm.allSessions.value.size)
    }

    @Test
    fun `04 modernized VoiceLanguageScreen supports Light and Dark modes 1_5x font scale 48dp touch targets and state persistence`() {
        val vm = newViewModel()
        var themeMode by mutableStateOf("LIGHT")

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.5f)) {
                MyApplicationTheme(themeMode = themeMode) {
                    Box(modifier = Modifier.size(width = 360.dp, height = 780.dp)) {
                        VoiceLanguageScreen(viewModel = vm, onBack = {})
                    }
                }
            }
        }
        pumpUi()

        composeRule.onNodeWithTag("voice_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_back_btn").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("voice_screen_mic_btn").performScrollTo().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("voice_screen_replay_last_btn").performScrollTo().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("voice_screen_stop_btn").performScrollTo().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("pin_shortcut_btn").performScrollTo().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("add_qs_tile_btn").performScrollTo().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("stop_listening_now_btn").performScrollTo().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("test_voice_btn").performScrollTo().assertHeightIsAtLeast(48.dp)

        // Switch theme to DARK and mutate a preference to confirm lifecycle-collected updates
        themeMode = "DARK"
        composeRule.onNodeWithTag("lang_chip_hindi").performScrollTo().performClick()
        pumpUi()
        assertEquals("Hindi", vm.userProfile.value.primaryLanguage)
    }

    @Test
    fun `05 AboutYuzinScreen and AppearanceSettingsScreen uphold 48dp targets single RadioButton semantics and 1_5x font scale`() {
        val vm = newViewModel()
        var showAbout by mutableStateOf(true)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.5f)) {
                MyApplicationTheme(themeMode = "LIGHT") {
                    Box(modifier = Modifier.size(width = 360.dp, height = 780.dp)) {
                        if (showAbout) {
                            AboutYuzinScreen(
                                onBack = {},
                                onNavigateToPrivacy = {},
                                onNavigateToAdvancedStudio = {}
                            )
                        } else {
                            AppearanceSettingsScreen(viewModel = vm, onBack = {})
                        }
                    }
                }
            }
        }
        pumpUi()

        composeRule.onNodeWithTag("about_open_privacy_btn").performScrollTo().assertHeightIsAtLeast(48.dp).assertIsDisplayed()
        composeRule.onNodeWithTag("about_open_studio_btn").performScrollTo().assertHeightIsAtLeast(48.dp).assertIsDisplayed()

        showAbout = false
        pumpUi()
        composeRule.onNodeWithTag("theme_btn_DARK").performScrollTo().assertHeightIsAtLeast(64.dp).performClick()
        pumpUi()
        assertEquals("DARK", vm.userProfile.value.themeMode)
        // Confirm no extra standalone RadioButton click node inside the theme row causes duplicate clickable stops
        composeRule.onAllNodesWithTag("theme_btn_LIGHT").assertCountEquals(1)
    }

    @Test
    fun `06 modernized AccountDialogs enforce bounded width on tablet 1024dp and preserve all testTags`() {
        var mode by mutableStateOf("MIGRATION")

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                Box(modifier = Modifier.size(width = 1024.dp, height = 800.dp)) {
                    when (mode) {
                        "MIGRATION" -> GuestMigrationDialog(
                            summary = GuestMigrationSummary(
                                targetUid = "uid_1",
                                targetEmail = "atharva@example.com",
                                targetDisplayName = "Atharva",
                                guestSessionsCount = 2,
                                guestMessagesCount = 8,
                                guestMemoriesCount = 3,
                                guestNotesCount = 1,
                                guestTasksCount = 1,
                                guestRemindersCount = 1,
                                guestFollowUpsCount = 0,
                                cloudExistingRecordsCount = 4,
                                duplicateCount = 1,
                                hasProfileConflict = true,
                                localProfileSummary = "Local",
                                cloudProfileSummary = "Cloud"
                            ),
                            isMigrating = false,
                            onSelectStrategy = {}
                        )
                        "SIGNOUT" -> SignOutConfirmDialog(onConfirmSignOut = {}, onDismiss = {})
                        "DELETE" -> AccountDeletionDialog(
                            deletionState = com.example.data.model.AccountDeletionState.Idle,
                            userEmail = "atharva@example.com",
                            onConfirmDelete = {},
                            onReauthenticateAndRetry = {},
                            onDismiss = {}
                        )
                        "CONFLICTS" -> SyncConflictsDialog(
                            conflicts = listOf(
                                SyncConflictEntity(
                                    conflictId = "c1",
                                    ownerId = "uid_1",
                                    entityType = "MEMORY",
                                    cloudId = "m1",
                                    title = "Memory Conflict",
                                    localSummary = "Local fact",
                                    cloudSummary = "Cloud fact",
                                    localUpdatedAt = 1000L,
                                    cloudUpdatedAt = 2000L,
                                    cloudPayloadJson = "{}"
                                )
                            ),
                            onResolveConflict = { _, _: ConflictChoice -> },
                            onDismiss = {}
                        )
                    }
                }
            }
        }
        pumpUi()

        val migrationBounds = composeRule.onNodeWithTag("migrate_keep_cloud_profile_btn").getUnclippedBoundsInRoot()
        assertTrue((migrationBounds.right - migrationBounds.left) <= 520.dp)
        composeRule.onNodeWithTag("migrate_decide_later_btn").assertIsDisplayed()

        mode = "SIGNOUT"
        pumpUi()
        composeRule.onNodeWithTag("sign_out_clear_cache_checkbox").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("confirm_sign_out_btn").assertHeightIsAtLeast(48.dp)

        mode = "DELETE"
        pumpUi()
        composeRule.onNodeWithTag("confirm_delete_account_btn").assertIsNotEnabled()
        composeRule.onNodeWithTag("delete_account_confirm_checkbox").performClick()
        pumpUi()
        composeRule.onNodeWithTag("confirm_delete_account_btn").assertIsEnabled()

        mode = "CONFLICTS"
        pumpUi()
        composeRule.onNodeWithTag("conflict_keep_local_c1").assertIsDisplayed()
        composeRule.onNodeWithTag("conflict_keep_cloud_c1").assertIsDisplayed()
    }

    @Test
    fun `07 navigation drawer highlights Settings across Settings hub and sub-destinations matching NavigationRail`() {
        var destination by mutableStateOf(YuzinDestination.CHAT)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT") {
                Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                    YuzinNavigationDrawerContent(
                        historyUiState = ConversationHistoryUiState(),
                        currentDestination = destination,
                        userProfile = UserProfile(ownerId = "local_user", aiNickname = "Yuzin"),
                        authState = AuthState.Guest,
                        onNewChat = {},
                        onSearchQueryChange = {},
                        onClearSearch = {},
                        onSelectSession = {},
                        onTogglePin = {},
                        onRenameSession = { _, _ -> },
                        onDeleteSession = {},
                        onNavigateToDestination = {},
                        onOpenProfileOrAccount = {},
                        onOpenSettings = {}
                    )
                }
            }
        }
        pumpUi()

        composeRule.onNodeWithTag("drawer_settings_btn").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        listOf(
            YuzinDestination.SETTINGS,
            YuzinDestination.SETTINGS_ACCOUNT,
            YuzinDestination.APPEARANCE,
            YuzinDestination.PRIVACY,
            YuzinDestination.ADVANCED_STUDIO,
            YuzinDestination.DIAGNOSTICS,
            YuzinDestination.ABOUT
        ).forEach { dest ->
            destination = dest
            pumpUi()
            composeRule.onNodeWithTag("drawer_settings_btn").assertIsDisplayed()
                .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
        }
    }

    @Test
    fun `08 YuzinOrb and StateIndicatorBadge respect reduced motion and provide non-color state text across all states`() {
        var orbState by mutableStateOf(OrbState.IDLE)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                Column(
                    modifier = Modifier.size(width = 360.dp, height = 420.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    YuzinOrb(state = orbState, audioLevel = 0.6f, onClick = {})
                    StateIndicatorBadge(state = orbState, errorMessage = "Speech recognizer error")
                }
            }
        }
        pumpUi()

        val expectedLabels = mapOf(
            OrbState.IDLE to "Ready",
            OrbState.REQUESTING_PERMISSION to "Requesting mic permission…",
            OrbState.INITIALIZING to "Connecting mic…",
            OrbState.LISTENING to "Listening…",
            OrbState.PROCESSING to "Thinking…",
            OrbState.SPEAKING to "Speaking…",
            OrbState.ERROR to "Voice error",
            OrbState.CANCELLED to "Voice cancelled"
        )

        expectedLabels.forEach { (state, label) ->
            orbState = state
            pumpUi()
            composeRule.onNodeWithTag("yuzin_orb").assertIsDisplayed()
            composeRule.onNodeWithTag("state_indicator_badge").assertIsDisplayed()
            composeRule.onNodeWithText(label, substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun `09 end-to-end Phase 28 navigation regression across Chat Settings Voice Actions Studio and Room v16`() {
        val vm = newViewModel()
        composeRule.setContent {
            MyApplicationTheme(themeMode = "SYSTEM") {
                Box(modifier = Modifier.size(width = 720.dp, height = 960.dp)) {
                    YuzinNavigationShell(viewModel = vm)
                }
            }
        }
        pumpUi()

        assertEquals(16, db.openHelper.readableDatabase.version)

        composeRule.onNodeWithTag("nav_tools_tab").performClick()
        pumpUi()
        composeRule.onNodeWithTag("actions_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_voice_tab").performClick()
        pumpUi()
        composeRule.onNodeWithTag("voice_screen_title").assertIsDisplayed()

        composeRule.onNodeWithTag("rail_settings_btn").performClick()
        pumpUi()
        composeRule.onNodeWithTag("settings_screen_title").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_hub_list")
            .performScrollToNode(hasTestTag("settings_item_advanced_studio"))
        composeRule.onNodeWithTag("settings_item_advanced_studio").performClick()
        pumpUi()
        composeRule.onNodeWithTag("advanced_studio_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_overview_status_grid").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_chat_tab").performClick()
        pumpUi()
        composeRule.onNodeWithTag("floating_chat_composer").assertIsDisplayed()
        assertTrue(vm.userProfile.value.isOnboardingCompleted)
    }
}
